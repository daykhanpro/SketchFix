package com.sketchfix.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as NativeCanvas
import android.graphics.Color as NativeColor
import android.graphics.Paint
import android.graphics.Path as NativePath
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

internal data class InkStroke(val points: List<Offset>, val color: Int, val width: Float)

private val PALETTE = listOf(0xFF17191F, 0xFFD32F2F, 0xFF1565C0, 0xFF2E7D32, 0xFFEF6C00, 0xFF6A1B9A, 0xFF6D4C41).map { it.toInt() }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { SketchFixScreen() } }
    }
}

@Composable
private fun Btn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, filled: Boolean = false) {
    val pad = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
    if (filled) Button(onClick = onClick, modifier = modifier, enabled = enabled, contentPadding = pad) { Text(text, fontSize = 11.sp, maxLines = 1) }
    else OutlinedButton(onClick = onClick, modifier = modifier, enabled = enabled, contentPadding = pad) { Text(text, fontSize = 11.sp, maxLines = 1) }
}

@Composable
private fun SketchFixScreen() {
    val activity = LocalContext.current as ComponentActivity
    val file = remember { File(activity.filesDir, "sketch.txt") }
    var strokes by remember { mutableStateOf(runCatching { parseStrokes(file.readText()) }.getOrDefault(emptyList())) }
    var original by remember { mutableStateOf<List<InkStroke>?>(null) }
    var current by remember { mutableStateOf(listOf<Offset>()) }
    var undo by remember { mutableStateOf(listOf<List<InkStroke>>()) }
    var redo by remember { mutableStateOf(listOf<List<InkStroke>>()) }
    var strength by remember { mutableFloatStateOf(0.45f) }
    var width by remember { mutableFloatStateOf(5f) }
    var color by remember { mutableIntStateOf(PALETTE[0]) }
    var eraser by remember { mutableStateOf(false) }
    var showOriginal by remember { mutableStateOf(false) }
    var transparent by remember { mutableStateOf(false) }
    var bg by remember { mutableStateOf<ImageBitmap?>(null) }
    var status by remember { mutableStateOf("Çyz, soň AUTO DÜZET ýa-da ŞEKIL bas.") }
    var canvasW by remember { mutableIntStateOf(900) }
    var canvasH by remember { mutableIntStateOf(1200) }
    val erasedFlag = remember { booleanArrayOf(false) }
    var harpMode by remember { mutableStateOf(HarpMode.UPPER) }
    var nusga by remember { mutableFloatStateOf(0.55f) }
    var align by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(strokes) {
        withContext(Dispatchers.IO) { runCatching { file.writeText(serializeStrokes(strokes)) } }
    }

    fun saveUndo() { undo = undo + listOf(strokes); redo = emptyList() }
    fun displayed() = if (showOriginal) original ?: strokes else strokes
    fun runHarp(alpha: Float) {
        if (strokes.isEmpty()) { status = "Ilki harp ýaz."; return }
        val src = strokes
        val mode = harpMode
        val al = align
        status = "Harplar tanalýar..."
        scope.launch {
            val r = withContext(Dispatchers.Default) { LetterAI.beautifyAll(src, mode, alpha, al) }
            if (r.second.isBlank()) status = "Harp tanalmady. Dogry ABC / abc / 123 saýla we has anyk ýaz."
            else { saveUndo(); original = src; strokes = r.first; showOriginal = false; status = "Tanaldy: ${r.second}" }
        }
    }
    fun eraseAt(p: Offset) {
        val kept = strokes.filter { !hit(it, p, 24f + it.width / 2) }
        if (kept.size != strokes.size) {
            if (!erasedFlag[0]) { saveUndo(); erasedFlag[0] = true }
            strokes = kept
        }
    }

    val svgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/svg+xml")) { uri: Uri? ->
        if (uri != null) runCatching {
            val xml = buildSvg(displayed(), canvasW, canvasH, transparent)
            activity.contentResolver.openOutputStream(uri)!!.use { it.write(xml.toByteArray()) }
        }.onSuccess { status = "SVG saklandy." }.onFailure { status = "SVG saklanmady." }
    }
    val pngLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri: Uri? ->
        if (uri != null) runCatching {
            val bmp = buildBitmap(displayed(), canvasW, canvasH, transparent)
            activity.contentResolver.openOutputStream(uri)!!.use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bmp.recycle()
        }.onSuccess { status = "PNG saklandy." }.onFailure { status = "PNG saklanmady." }
    }
    val imgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val b = loadImage(activity, uri)
            if (b != null) { bg = b.asImageBitmap(); status = "Surat açyldy. Üstünden çyz." } else status = "Surat açylmady."
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFFF4F5F7)).safeDrawingPadding().padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("SketchFix+", style = MaterialTheme.typography.titleLarge, color = Color(0xFF151922))
                Text("Oflaýn eskiz redaktory", color = Color(0xFF687080), style = MaterialTheme.typography.bodySmall)
            }
            Text("OFLAÝN", color = Color(0xFF167A50), style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            Btn("AUTO DÜZET", onClick = {
                if (strokes.isNotEmpty()) {
                    saveUndo(); original = strokes
                    strokes = strokes.map { it.copy(points = Smoother.smooth(it.points, strength)) }
                    showOriginal = false; status = "Çyzyklar tekizlendi."
                } else status = "Ilki bir zat çyz."
            }, modifier = Modifier.weight(1f), filled = true)
            Btn("ŞEKIL", onClick = {
                var n = 0
                val res = strokes.map { s ->
                    val r = ShapeFix.recognize(s.points)
                    if (r != null) { n++; s.copy(points = r) } else s
                }
                if (n == 0) status = "Şekil tapylmady (çyzyk, tegelek, üçburç, gönüburç)."
                else { saveUndo(); original = strokes; strokes = res; showOriginal = false; status = "$n şekil düzedildi." }
            }, modifier = Modifier.weight(1.2f), filled = true)
            Btn("WEKTOR", onClick = {
                if (strokes.isEmpty()) status = "Ilki bir zat çyz."
                else {
                    val res = strokes.map { st ->
                        st.copy(points = ShapeFix.recognize(st.points) ?: Beautify.stroke(st.points) ?: st.points)
                    }.let { Beautify.joinEnds(it) }
                    saveUndo(); original = strokes; strokes = res; showOriginal = false
                    status = "Wektor: çyzyklar, egriler we burçlar düzedildi."
                }
            }, modifier = Modifier.weight(1f), filled = true)
            Btn(if (showOriginal) "DÜZEDILEN" else "ÖŇ / SOŇ", onClick = {
                showOriginal = !showOriginal
                status = if (showOriginal) "Asyl çyzgy görkezilýär." else "Düzedilen çyzgy görkezilýär."
            }, modifier = Modifier.weight(1f), enabled = original != null)
        }
        Spacer(Modifier.height(5.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            Btn("ABC", onClick = { harpMode = HarpMode.UPPER }, modifier = Modifier.weight(1f), filled = harpMode == HarpMode.UPPER)
            Btn("abc", onClick = { harpMode = HarpMode.LOWER }, modifier = Modifier.weight(1f), filled = harpMode == HarpMode.LOWER)
            Btn("123", onClick = { harpMode = HarpMode.DIGIT }, modifier = Modifier.weight(1f), filled = harpMode == HarpMode.DIGIT)
            Btn("HARP", onClick = { runHarp(nusga) }, modifier = Modifier.weight(1.1f), filled = true)
            Btn("NUSGA", onClick = { runHarp(1f) }, modifier = Modifier.weight(1.2f), filled = true)
            Btn("HATAR", onClick = { align = !align; status = if (align) "Hatar tekizlemek: açyk." else "Hatar tekizlemek: ýapyk." }, modifier = Modifier.weight(1.1f), filled = align)
        }
        Spacer(Modifier.height(5.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            Btn("GALAM", onClick = { eraser = false }, modifier = Modifier.weight(1f), filled = !eraser)
            Btn("PÖZGÜÇ", onClick = { eraser = true }, modifier = Modifier.weight(1f), filled = eraser)
            Btn("YZYNA", onClick = {
                if (undo.isNotEmpty()) { redo = redo + listOf(strokes); strokes = undo.last(); undo = undo.dropLast(1) }
            }, modifier = Modifier.weight(1f), enabled = undo.isNotEmpty())
            Btn("ÖŇE", onClick = {
                if (redo.isNotEmpty()) { undo = undo + listOf(strokes); strokes = redo.last(); redo = redo.dropLast(1) }
            }, modifier = Modifier.weight(1f), enabled = redo.isNotEmpty())
            Btn("ARASSALA", onClick = {
                if (strokes.isNotEmpty()) { saveUndo(); strokes = emptyList(); current = emptyList(); original = null; showOriginal = false; status = "Kanwa arassalandy." }
            }, modifier = Modifier.weight(1.2f))
        }
        Spacer(Modifier.height(8.dp))
        Card(Modifier.weight(1f).fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Canvas(
                Modifier.fillMaxSize().padding(8.dp)
                    .onSizeChanged { canvasW = it.width.coerceAtLeast(1); canvasH = it.height.coerceAtLeast(1) }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                if (!showOriginal) {
                                    if (eraser) { erasedFlag[0] = false; eraseAt(it) } else current = listOf(it)
                                }
                            },
                            onDrag = { change, _ ->
                                if (!showOriginal) {
                                    if (eraser) eraseAt(change.position) else current = current + change.position
                                }
                            },
                            onDragEnd = {
                                if (!eraser && current.size > 1) { saveUndo(); strokes = strokes + InkStroke(current, color, width) }
                                current = emptyList()
                            },
                            onDragCancel = { current = emptyList() }
                        )
                    }
            ) {
                bg?.let { img ->
                    val sc = min(size.width / img.width, size.height / img.height)
                    val dw = (img.width * sc).toInt(); val dh = (img.height * sc).toInt()
                    drawImage(img, dstOffset = IntOffset(((size.width - dw) / 2).toInt(), ((size.height - dh) / 2).toInt()), dstSize = IntSize(dw, dh), alpha = 0.45f)
                }
                displayed().forEach { drawInk(it.points, Color(it.color), it.width) }
                if (!showOriginal && !eraser) drawInk(current, Color(color), width)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            PALETTE.forEach { c ->
                Box(
                    Modifier.size(30.dp).background(Color(c), CircleShape)
                        .border(if (c == color && !eraser) 3.dp else 1.dp, if (c == color && !eraser) Color(0xFF42A5F5) else Color(0x33000000), CircleShape)
                        .clickable { color = c; eraser = false }
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Galyňlyk ${width.toInt()}", fontSize = 12.sp, color = Color(0xFF343A46), modifier = Modifier.width(92.dp))
            Slider(value = width, onValueChange = { width = it }, valueRange = 2f..24f, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tekizlik ${(strength * 100).toInt()}%", fontSize = 12.sp, color = Color(0xFF343A46), modifier = Modifier.width(92.dp))
            Slider(value = strength, onValueChange = { strength = it }, valueRange = 0.1f..0.9f, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Nusga ${(nusga * 100).toInt()}%", fontSize = 12.sp, color = Color(0xFF343A46), modifier = Modifier.width(92.dp))
            Slider(value = nusga, onValueChange = { nusga = it }, valueRange = 0f..1f, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
            Btn(if (bg == null) "SURAT" else "SURATY AÝYR", onClick = {
                if (bg == null) imgLauncher.launch("image/*") else { bg = null; status = "Surat aýryldy." }
            }, modifier = Modifier.weight(1f))
            Btn("AÝNA FON", onClick = { transparent = !transparent; status = if (transparent) "Eksport: aýna fon." else "Eksport: ak fon." }, modifier = Modifier.weight(1f), filled = transparent)
            Btn("SVG", onClick = { svgLauncher.launch("sketchfix.svg") }, modifier = Modifier.weight(0.7f))
            Btn("PNG", onClick = { pngLauncher.launch("sketchfix.png") }, modifier = Modifier.weight(0.7f))
        }
        Spacer(Modifier.height(4.dp))
        Text(status, style = MaterialTheme.typography.bodySmall, color = Color(0xFF687080))
    }
}

private fun DrawScope.drawInk(points: List<Offset>, color: Color, width: Float) {
    if (points.isEmpty()) return
    if (points.size == 1) { drawCircle(color, width / 2, points[0]); return }
    val p = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    }
    drawPath(p, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun hit(s: InkStroke, p: Offset, r: Float): Boolean {
    val pts = s.points
    if (pts.size == 1) return ShapeFix.dist(pts[0], p) < r
    for (i in 0 until pts.size - 1) if (ShapeFix.segDist(p, pts[i], pts[i + 1]) < r) return true
    return false
}

private fun serializeStrokes(s: List<InkStroke>): String =
    s.joinToString("\n") { st -> "${st.color} ${st.width} " + st.points.joinToString(";") { "${it.x},${it.y}" } }

private fun parseStrokes(text: String): List<InkStroke> = text.lines().mapNotNull { line ->
    runCatching {
        val parts = line.split(" ")
        check(parts.size >= 3)
        val pts = parts[2].split(";").map { val xy = it.split(","); Offset(xy[0].toFloat(), xy[1].toFloat()) }
        InkStroke(pts, parts[0].toInt(), parts[1].toFloat())
    }.getOrNull()
}

private fun loadImage(act: ComponentActivity, uri: Uri): Bitmap? = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    act.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
    var s = 1
    while (max(o.outWidth, o.outHeight) / s > 1600) s *= 2
    val o2 = BitmapFactory.Options().apply { inSampleSize = s }
    act.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o2) }
}.getOrNull()

private fun hex(c: Int) = String.format("#%06X", c and 0xFFFFFF)

private fun buildSvg(strokes: List<InkStroke>, w: Int, h: Int, transparent: Boolean): String {
    val paths = strokes.filter { it.points.isNotEmpty() }.joinToString("\n") { s ->
        val d = s.points.mapIndexed { i, p -> "${if (i == 0) "M" else "L"} ${p.x} ${p.y}" }.joinToString(" ")
        """<path d="$d" fill="none" stroke="${hex(s.color)}" stroke-width="${s.width}" stroke-linecap="round" stroke-linejoin="round"/>"""
    }
    val rect = if (transparent) "" else """<rect width="100%" height="100%" fill="#fff"/>"""
    return """<?xml version="1.0" encoding="UTF-8"?><svg xmlns="http://www.w3.org/2000/svg" width="$w" height="$h" viewBox="0 0 $w $h">$rect$paths</svg>"""
}

private fun buildBitmap(strokes: List<InkStroke>, w: Int, h: Int, transparent: Boolean): Bitmap {
    val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = NativeCanvas(bmp)
    if (!transparent) canvas.drawColor(NativeColor.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    strokes.forEach { s ->
        if (s.points.isEmpty()) return@forEach
        paint.color = s.color; paint.strokeWidth = s.width
        if (s.points.size == 1) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(s.points[0].x, s.points[0].y, s.width / 2, paint)
            paint.style = Paint.Style.STROKE
        } else {
            val path = NativePath(); path.moveTo(s.points.first().x, s.points.first().y)
            for (i in 1 until s.points.size) path.lineTo(s.points[i].x, s.points[i].y)
            canvas.drawPath(path, paint)
        }
    }
    return bmp
}

private object Smoother {
    fun smooth(input: List<Offset>, amount: Float): List<Offset> {
        if (input.size < 5) return input
        val closed = hypot((input.first().x - input.last().x).toDouble(), (input.first().y - input.last().y).toDouble()) < 28.0
        var pts = input
        repeat(1 + (amount * 3f).toInt()) { pts = pass(pts, amount, closed) }
        return pts
    }
    private fun pass(points: List<Offset>, amount: Float, closed: Boolean): List<Offset> {
        val radius = if (amount > 0.68f) 3 else 2
        return points.mapIndexed { i, p ->
            if (!closed && (i < radius || i >= points.size - radius)) return@mapIndexed p
            var x = 0f; var y = 0f; var sum = 0f
            for (d in -radius..radius) {
                val raw = i + d
                val j = if (closed) ((raw % points.size) + points.size) % points.size else raw.coerceIn(0, points.lastIndex)
                val weight = (radius + 1 - abs(d)).toFloat()
                x += points[j].x * weight; y += points[j].y * weight; sum += weight
            }
            val avg = Offset(x / sum, y / sum)
            Offset(p.x + (avg.x - p.x) * amount * 0.72f, p.y + (avg.y - p.y) * amount * 0.72f)
        }
    }
}
