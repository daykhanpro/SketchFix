@file:OptIn(ExperimentalMaterial3Api::class)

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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private class Suggest(val stroke: InkStroke, val pts: List<Offset>, val name: String)

private val PALETTE = listOf(0xFF17191F, 0xFFD32F2F, 0xFF1565C0, 0xFF2E7D32, 0xFFEF6C00, 0xFF6A1B9A, 0xFF6D4C41).map { it.toInt() }

private val BLUE = Color(0xFF2B5CE6)
private val INK = Color(0xFF151922)
private val GREY = Color(0xFF687080)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scheme = lightColorScheme(
            primary = BLUE,
            onPrimary = Color.White,
            secondaryContainer = Color(0xFFE3EAFF),
            onSecondaryContainer = Color(0xFF1B3A9E)
        )
        setContent { MaterialTheme(colorScheme = scheme) { SketchFixScreen() } }
    }
}

// ---------------------------------------------------------------- icons (drawn with code)

private enum class Ic { MENU, UNDO, REDO, EXPORT, PEN, WAND, TEXT, PALETTE }

@Composable
private fun Ico(k: Ic, tint: Color, modifier: Modifier = Modifier, sz: Dp = 24.dp) {
    Canvas(modifier.size(sz)) {
        val s = size.width / 24f
        val st = Stroke(width = 2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(tint, Offset(x1 * s, y1 * s), Offset(x2 * s, y2 * s), strokeWidth = 2f * s, cap = StrokeCap.Round)
        }
        fun poly(close: Boolean, vararg v: Float) {
            val p = Path()
            p.moveTo(v[0] * s, v[1] * s)
            var i = 2
            while (i + 1 < v.size) { p.lineTo(v[i] * s, v[i + 1] * s); i += 2 }
            if (close) p.close()
            drawPath(p, tint, style = st)
        }
        when (k) {
            Ic.MENU -> { line(4f, 6f, 20f, 6f); line(4f, 12f, 20f, 12f); line(4f, 18f, 20f, 18f) }
            Ic.UNDO -> {
                poly(false, 9f, 7f, 4f, 12f, 9f, 17f)
                poly(false, 4f, 12f, 14f, 12f, 18f, 14f, 20f, 18f)
            }
            Ic.REDO -> {
                poly(false, 15f, 7f, 20f, 12f, 15f, 17f)
                poly(false, 20f, 12f, 10f, 12f, 6f, 14f, 4f, 18f)
            }
            Ic.EXPORT -> {
                poly(false, 5f, 14f, 5f, 19f, 19f, 19f, 19f, 14f)
                line(12f, 4f, 12f, 15f)
                poly(false, 8f, 8f, 12f, 4f, 16f, 8f)
            }
            Ic.PEN -> {
                poly(true, 4f, 20f, 5f, 15f, 16f, 4f, 20f, 8f, 9f, 19f)
                line(13f, 7f, 17f, 11f)
            }
            Ic.WAND -> {
                line(5f, 19f, 14f, 10f)
                line(17f, 3f, 17f, 9f); line(14f, 6f, 20f, 6f)
                line(19f, 13f, 19f, 17f); line(17f, 15f, 21f, 15f)
            }
            Ic.TEXT -> {
                poly(false, 5f, 19f, 12f, 5f, 19f, 19f)
                line(8f, 14f, 16f, 14f)
            }
            Ic.PALETTE -> {
                drawCircle(tint, radius = 9f * s, center = Offset(12f * s, 12f * s), style = st)
                drawCircle(tint, radius = 1.5f * s, center = Offset(8f * s, 10f * s))
                drawCircle(tint, radius = 1.5f * s, center = Offset(12f * s, 7.5f * s))
                drawCircle(tint, radius = 1.5f * s, center = Offset(16f * s, 10f * s))
            }
        }
    }
}

@Composable
private fun IconBtn(ic: Ic, desc: String, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).semantics { contentDescription = desc }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Ico(ic, if (enabled) INK else Color(0x55151922)) }
}

@Composable
private fun NavTab(ic: Ic, label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = if (selected) BLUE else GREY
    Column(
        modifier.height(60.dp).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Ico(ic, c)
        Text(label, fontSize = 11.sp, color = c, fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal)
    }
}

@Composable
private fun SegBar(items: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color(0xFFEEF0F4), RoundedCornerShape(12.dp)).padding(3.dp)) {
        items.forEachIndexed { i, t ->
            val on = i == selected
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (on) Color.White else Color.Transparent)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center
            ) {
                Text(t, fontSize = 14.sp, color = if (on) INK else GREY, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = Color(0xFF343A46), modifier = Modifier.width(108.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ExportCard(title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp))
            .border(1.dp, Color(0x22000000), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = INK)
        Text(sub, fontSize = 12.sp, color = GREY)
    }
}

private fun shapeName(r: List<Offset>): String = when {
    r.size == 2 -> "Cyzyk"
    r.size >= 60 -> "Tegelek"
    r.size == 4 -> "Uburc"
    r.size == 5 -> "Gonuburc"
    else -> "Sekil"
}

// ---------------------------------------------------------------- main screen

@Composable
private fun SketchFixScreen() {
    val activity = LocalContext.current as ComponentActivity
    val haptic = LocalHapticFeedback.current
    val file = remember { File(activity.filesDir, "sketch.txt") }
    val savedText = remember { runCatching { file.readText() }.getOrDefault("") }
    val savedPage = remember { parsePage(savedText) }

    var strokes by remember { mutableStateOf(parseStrokes(savedText)) }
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
    var viewW by remember { mutableIntStateOf(0) }
    var viewH by remember { mutableIntStateOf(0) }
    var pageW by remember { mutableIntStateOf(savedPage?.first ?: 0) }
    var pageH by remember { mutableIntStateOf(savedPage?.second ?: 0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var fitted by remember { mutableStateOf(false) }
    var pageDialog by remember { mutableStateOf(false) }
    var pngScale by remember { mutableIntStateOf(1) }
    val erasedFlag = remember { booleanArrayOf(false) }
    var harpMode by remember { mutableStateOf(HarpMode.UPPER) }
    var nusga by remember { mutableFloatStateOf(0.55f) }
    var align by remember { mutableStateOf(true) }

    var tab by remember { mutableIntStateOf(0) }
    var sheetOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var exportOpen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var colorDialog by remember { mutableStateOf(false) }
    var cr by remember { mutableFloatStateOf(0f) }
    var cg by remember { mutableFloatStateOf(0f) }
    var cb by remember { mutableFloatStateOf(0f) }

    var drawing by remember { mutableStateOf(false) }
    var snapPts by remember { mutableStateOf<List<Offset>?>(null) }
    var lastMove by remember { mutableLongStateOf(0L) }
    var suggest by remember { mutableStateOf<Suggest?>(null) }

    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun toast(msg: String) {
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            snack.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    // shape recognition works in screen pixels, so zoom does not change the result
    fun recog(pts: List<Offset>): List<Offset>? =
        ShapeFix.recognize(pts.map { it * zoom })?.map { it / zoom }

    LaunchedEffect(strokes, pageW, pageH) {
        val snapshot = strokes; val pw = pageW; val ph = pageH
        withContext(Dispatchers.IO) { runCatching { file.writeText("P $pw $ph\n" + serializeStrokes(snapshot)) } }
    }

    // hold the finger still at the end of a stroke -> perfect shape
    LaunchedEffect(drawing) {
        while (drawing) {
            delay(100)
            if (snapPts == null && current.size > 8 && System.currentTimeMillis() - lastMove > 550) {
                val r = recog(current)
                if (r != null) {
                    snapPts = r
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                } else lastMove = System.currentTimeMillis()
            }
        }
    }

    LaunchedEffect(suggest) {
        if (suggest != null) { delay(4500); suggest = null }
    }

    BackHandler(enabled = sheetOpen) { sheetOpen = false }

    fun saveUndo() { undo = undo + listOf(strokes); redo = emptyList() }
    fun displayed() = if (showOriginal) original ?: strokes else strokes

    fun doUndo() {
        if (undo.isNotEmpty()) { redo = redo + listOf(strokes); strokes = undo.last(); undo = undo.dropLast(1); suggest = null }
    }
    fun doRedo() {
        if (redo.isNotEmpty()) { undo = undo + listOf(strokes); strokes = redo.last(); redo = redo.dropLast(1); suggest = null }
    }

    fun runSmooth() {
        if (strokes.isEmpty()) { toast("Ilki bir zat cyz."); return }
        saveUndo(); original = strokes
        strokes = strokes.map { it.withPoints(Smoother.smooth(it.points, strength)) }
        showOriginal = false; suggest = null
        toast("Cyzyklar tekizlendi.")
    }
    fun runShape() {
        var n = 0
        val res = strokes.map { s ->
            val r = ShapeFix.recognize(s.points)
            if (r != null) { n++; s.withPoints(r, segsFromShape(r)) } else s
        }
        if (n == 0) toast("Sekil tapylmady (cyzyk, tegelek, uburc, gonuburc).")
        else { saveUndo(); original = strokes; strokes = res; showOriginal = false; suggest = null; toast("$n sekil duzedildi.") }
    }
    fun runMagic() {
        if (strokes.isEmpty()) { toast("Ilki bir zat cyz."); return }
        val res = strokes.map { st ->
            val sh = ShapeFix.recognize(st.points)
            if (sh != null) st.withPoints(sh, segsFromShape(sh))
            else {
                val v = Beautify.strokeVec(st.points)
                if (v != null) st.withPoints(v.points, v.segs) else st
            }
        }.let { Beautify.joinEnds(it) }
        saveUndo(); original = strokes; strokes = res; showOriginal = false; suggest = null
        toast("Wektor: cyzyklar, egriler we burclar duzedildi.")
    }
    fun runHarp(alpha: Float) {
        if (strokes.isEmpty()) { toast("Ilki harp yaz."); return }
        val src = strokes
        val mode = harpMode
        val al = align
        toast("Harplar tanalyar...")
        scope.launch {
            val r = withContext(Dispatchers.Default) { LetterAI.beautifyAll(src, mode, alpha, al) }
            if (r.second.isBlank()) toast("Harp tanalmady. Dogry ABC / abc / 123 sayla we has anyk yaz.")
            else { saveUndo(); original = src; strokes = r.first; showOriginal = false; suggest = null; toast("Tanaldy: ${r.second}") }
        }
    }
    fun eraseAt(p: Offset) {
        val kept = strokes.filter { !hit(it, p, 24f / zoom + it.width / 2) }
        if (kept.size != strokes.size) {
            if (!erasedFlag[0]) { saveUndo(); erasedFlag[0] = true }
            strokes = kept
        }
    }
    fun pick(i: Int) {
        if (sheetOpen && tab == i) sheetOpen = false else { tab = i; sheetOpen = true }
    }
    fun fitView() {
        if (pageW <= 0 || pageH <= 0 || viewW <= 0 || viewH <= 0) return
        val z = min(viewW.toFloat() / pageW, viewH.toFloat() / pageH) * 0.94f
        zoom = z
        pan = Offset((viewW - pageW * z) / 2f, (viewH - pageH * z) / 2f)
    }

    val svgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/svg+xml")) { uri: Uri? ->
        if (uri != null) runCatching {
            val xml = buildSvg(displayed(), pageW, pageH, transparent)
            activity.contentResolver.openOutputStream(uri)!!.use { it.write(xml.toByteArray()) }
        }.onSuccess { toast("SVG saklandy.") }.onFailure { toast("SVG saklanmady.") }
    }
    val pngLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri: Uri? ->
        if (uri != null) runCatching {
            val bmp = buildBitmap(displayed(), pageW, pageH, transparent, pngScale.toFloat())
            activity.contentResolver.openOutputStream(uri)!!.use { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bmp.recycle()
        }.onSuccess { toast("PNG saklandy.") }.onFailure { toast("PNG saklanmady.") }
    }
    val imgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val b = loadImage(activity, uri)
            if (b != null) { bg = b.asImageBitmap(); toast("Surat acyldy. Ustunden cyz.") } else toast("Surat acylmady.")
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFFF4F5F7)).safeDrawingPadding()) {

        // ---- top bar
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                IconBtn(Ic.MENU, "Menu", { menuOpen = true })
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(if (bg == null) "Surat gos" else "Suraty ayyr") },
                        onClick = {
                            menuOpen = false
                            if (bg == null) imgLauncher.launch("image/*") else { bg = null; toast("Surat ayryldy.") }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (transparent) "Ayna fon: acyk" else "Ayna fon: yapyk") },
                        onClick = { menuOpen = false; transparent = !transparent; toast(if (transparent) "Eksport: ayna fon." else "Eksport: ak fon.") }
                    )
                    DropdownMenuItem(
                        text = { Text("Kanwa olcegi") },
                        onClick = { menuOpen = false; pageDialog = true }
                    )
                    DropdownMenuItem(
                        text = { Text("Arassala") },
                        onClick = { menuOpen = false; confirmClear = true }
                    )
                }
            }
            Text("SketchFix+", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = INK, modifier = Modifier.weight(1f))
            IconBtn(Ic.UNDO, "Yzyna", { doUndo() }, enabled = undo.isNotEmpty())
            IconBtn(Ic.REDO, "Yone", { doRedo() }, enabled = redo.isNotEmpty())
            IconBtn(Ic.EXPORT, "Eksport", { exportOpen = true })
        }

        // ---- canvas
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Card(
                Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE6E8ED))
            ) {
                Box(Modifier.fillMaxSize()) {
                    Canvas(
                        Modifier.fillMaxSize()
                            .onSizeChanged {
                                viewW = it.width.coerceAtLeast(1); viewH = it.height.coerceAtLeast(1)
                                if (pageW <= 0 || pageH <= 0) { pageW = viewW; pageH = viewH }
                                if (!fitted) { fitted = true; fitView() }
                            }
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    fun toWorld(p: Offset): Offset = (p - pan) / zoom
                                    var multi = false
                                    var lastP = down.position
                                    if (!showOriginal) {
                                        suggest = null
                                        if (eraser) { erasedFlag[0] = false; eraseAt(toWorld(down.position)) }
                                        else { current = listOf(toWorld(down.position)); snapPts = null; drawing = true; lastMove = System.currentTimeMillis() }
                                    }
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.size >= 2) {
                                            // two fingers: zoom + pan (the stroke that was just started is dropped)
                                            if (!multi) { multi = true; current = emptyList(); snapPts = null; drawing = false }
                                            val z = event.calculateZoom()
                                            val pn = event.calculatePan()
                                            val c = event.calculateCentroid()
                                            val nz = (zoom * z).coerceIn(0.2f, 24f)
                                            val real = nz / zoom
                                            pan = c - (c - pan) * real + pn
                                            zoom = nz
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        } else if (!multi && pressed.size == 1 && !showOriginal) {
                                            val ch = pressed[0]
                                            if (ch.positionChanged()) {
                                                if (eraser) eraseAt(toWorld(ch.position))
                                                else if (snapPts == null && (ch.position - lastP).getDistance() > 3f) {
                                                    lastP = ch.position
                                                    current = current + toWorld(ch.position)
                                                    lastMove = System.currentTimeMillis()
                                                }
                                                ch.consume()
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })

                                    if (!multi && !eraser && drawing) {
                                        val sp = snapPts
                                        val pts = sp ?: current
                                        if (pts.size > 1) {
                                            saveUndo()
                                            val st = if (sp != null) InkStroke(sp, color, width, segsFromShape(sp)) else InkStroke(pts, color, width)
                                            st.vec
                                            strokes = strokes + st
                                            if (sp == null) {
                                                val r = recog(pts)
                                                if (r != null) suggest = Suggest(st, r, shapeName(r))
                                            }
                                        }
                                    }
                                    current = emptyList(); snapPts = null; drawing = false
                                }
                            }
                    ) {
                        withTransform({
                            translate(pan.x, pan.y)
                            scale(zoom, zoom, Offset.Zero)
                        }) {
                            val pw = pageW.toFloat()
                            val ph = pageH.toFloat()
                            drawRect(Color.White, Offset.Zero, Size(pw, ph))
                            clipRect(0f, 0f, pw, ph) {
                                bg?.let { img ->
                                    val sc = min(pw / img.width, ph / img.height)
                                    val dw = (img.width * sc).toInt(); val dh = (img.height * sc).toInt()
                                    drawImage(img, dstOffset = IntOffset(((pw - dw) / 2).toInt(), ((ph - dh) / 2).toInt()), dstSize = IntSize(dw, dh), alpha = 0.45f)
                                }
                                displayed().forEach { st ->
                                    drawPath(st.path, Color(st.color), style = Stroke(width = st.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                                if (!showOriginal && !eraser) drawInk(snapPts ?: current, Color(color), width)
                            }
                            drawRect(Color(0x22000000), Offset.Zero, Size(pw, ph), style = Stroke(width = 1f / zoom))
                        }
                    }

                    if (strokes.isEmpty() && current.isEmpty()) {
                        Text("Barmak bilen cyz", color = Color(0xFFB0B6C2), fontSize = 16.sp, modifier = Modifier.align(Alignment.Center))
                    }

                    // hold = show the original drawing
                    if (original != null) {
                        Box(
                            Modifier.align(Alignment.TopStart).padding(10.dp)
                                .background(Color(0xFFEEF0F4), RoundedCornerShape(20.dp))
                                .pointerInput(Unit) {
                                    detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) { Text("Asyl: basyp sakla", fontSize = 12.sp, color = Color(0xFF343A46)) }
                    }

                    // shape suggestion chip
                    suggest?.let { sg ->
                        Box(
                            Modifier.align(Alignment.BottomStart).padding(12.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFFE3EAFF))
                                .clickable {
                                    saveUndo(); original = strokes
                                    strokes = strokes.map { if (it === sg.stroke) it.withPoints(sg.pts, segsFromShape(sg.pts)) else it }
                                    suggest = null
                                }
                                .padding(horizontal = 16.dp, vertical = 11.dp)
                        ) { Text("${sg.name}?", fontSize = 14.sp, color = Color(0xFF1B3A9E), fontWeight = FontWeight.Medium) }
                    }

                    // zoom indicator: tap = fit the page to the screen
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFFEEF0F4))
                            .clickable { fitView() }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) { Text("${(zoom * 100f).roundToInt()}%", fontSize = 12.sp, color = Color(0xFF343A46)) }

                    // magic button
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(12.dp).size(56.dp)
                            .shadow(4.dp, CircleShape).clip(CircleShape).background(BLUE)
                            .semantics { contentDescription = "Wektor" }
                            .clickable { runMagic() },
                        contentAlignment = Alignment.Center
                    ) { Ico(Ic.WAND, Color.White) }
                }
            }
            SnackbarHost(snack, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
        }

        // ---- tool sheet
        if (sheetOpen) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(Modifier.fillMaxWidth().height(24.dp).clickable { sheetOpen = false }, contentAlignment = Alignment.Center) {
                    Box(Modifier.width(36.dp).height(4.dp).background(Color(0x22000000), RoundedCornerShape(2.dp)))
                }
                when (tab) {
                    0 -> {
                        SegBar(listOf("Galam", "Pozguc"), if (eraser) 1 else 0, { eraser = it == 1 })
                        LabeledSlider("Galynlyk ${width.toInt()}", width, { width = it }, 2f..24f)
                    }
                    1 -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { runSmooth() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Awto tekiz", fontSize = 13.sp, maxLines = 1) }
                            FilledTonalButton(onClick = { runShape() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Sekil", fontSize = 13.sp, maxLines = 1) }
                            FilledTonalButton(onClick = { runMagic() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Wektor", fontSize = 13.sp, maxLines = 1) }
                        }
                        LabeledSlider("Tekizlik ${(strength * 100).toInt()}%", strength, { strength = it }, 0.1f..0.9f)
                    }
                    2 -> {
                        SegBar(listOf("ABC", "abc", "123"), harpMode.ordinal, { harpMode = HarpMode.values()[it] })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { runHarp(nusga) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Harpy duzet", fontSize = 13.sp, maxLines = 1) }
                            FilledTonalButton(onClick = { runHarp(1f) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Arassa harp", fontSize = 13.sp, maxLines = 1) }
                        }
                        LabeledSlider("Nusga ${(nusga * 100).toInt()}%", nusga, { nusga = it }, 0f..1f)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Hatar tekizle", fontSize = 14.sp, color = Color(0xFF343A46), modifier = Modifier.weight(1f))
                            Switch(checked = align, onCheckedChange = { align = it })
                        }
                    }
                    else -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            PALETTE.forEach { c ->
                                val on = c == color
                                Box(
                                    Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                                        .border(if (on) 3.dp else 1.dp, if (on) BLUE else Color(0x33000000), CircleShape)
                                        .clickable { color = c; eraser = false }
                                )
                            }
                            val custom = color !in PALETTE
                            Box(
                                Modifier.size(34.dp).clip(CircleShape)
                                    .background(if (custom) Color(color) else Color.White)
                                    .border(if (custom) 3.dp else 1.dp, if (custom) BLUE else Color(0x33000000), CircleShape)
                                    .clickable {
                                        cr = ((color shr 16) and 0xFF).toFloat()
                                        cg = ((color shr 8) and 0xFF).toFloat()
                                        cb = (color and 0xFF).toFloat()
                                        colorDialog = true
                                    },
                                contentAlignment = Alignment.Center
                            ) { if (!custom) Text("+", fontSize = 20.sp, color = Color(0xFF444B59)) }
                        }
                        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
                            drawLine(Color(color), Offset(24f, size.height / 2), Offset(size.width - 24f, size.height / 2), strokeWidth = width, cap = StrokeCap.Round)
                        }
                    }
                }
            }
        }

        // ---- bottom tabs
        Row(Modifier.fillMaxWidth().background(Color.White)) {
            NavTab(Ic.PEN, "Cyz", sheetOpen && tab == 0, { pick(0) }, Modifier.weight(1f))
            NavTab(Ic.WAND, "Duzet", sheetOpen && tab == 1, { pick(1) }, Modifier.weight(1f))
            NavTab(Ic.TEXT, "Harp", sheetOpen && tab == 2, { pick(2) }, Modifier.weight(1f))
            NavTab(Ic.PALETTE, "Stil", sheetOpen && tab == 3, { pick(3) }, Modifier.weight(1f))
        }
    }

    // ---- export sheet
    if (exportOpen) {
        ModalBottomSheet(onDismissRequest = { exportOpen = false }) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Eksport", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = INK)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExportCard("SVG", "Wektor, islendik ulylyk", Modifier.weight(1f)) { exportOpen = false; showOriginal = false; svgLauncher.launch("sketchfix.svg") }
                    ExportCard("PNG", "Surat", Modifier.weight(1f)) { exportOpen = false; showOriginal = false; pngLauncher.launch("sketchfix.png") }
                }
                Text("PNG olcegi", fontSize = 13.sp, color = GREY)
                SegBar(listOf("1x", "2x", "4x"), when (pngScale) { 2 -> 1; 4 -> 2; else -> 0 }, { pngScale = intArrayOf(1, 2, 4)[it] })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ayna fon", fontSize = 15.sp, color = Color(0xFF343A46), modifier = Modifier.weight(1f))
                    Switch(checked = transparent, onCheckedChange = { transparent = it })
                }
            }
        }
    }

    // ---- page size
    if (pageDialog) {
        AlertDialog(
            onDismissRequest = { pageDialog = false },
            title = { Text("Kanwa olcegi") },
            text = {
                Column {
                    listOf(
                        "Ekran" to Pair(viewW, viewH),
                        "Kwadrat 1080 x 1080" to Pair(1080, 1080),
                        "Portret 1080 x 1350" to Pair(1080, 1350),
                        "Yatyk 1920 x 1080" to Pair(1920, 1080),
                        "Dik 1080 x 1920" to Pair(1080, 1920)
                    ).forEach { (name, wh) ->
                        TextButton(onClick = { pageW = wh.first; pageH = wh.second; pageDialog = false; fitView() }) { Text(name) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pageDialog = false }) { Text("Yap") } }
        )
    }

    // ---- confirm clear
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Kanwany arassalamalymy?") },
            text = { Text("Hemme cyzyklar pozular. Yzyna basyp yzyna getirip bolar.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    if (strokes.isNotEmpty()) { saveUndo(); strokes = emptyList(); current = emptyList(); original = null; showOriginal = false; suggest = null; toast("Kanwa arassalandy.") }
                }) { Text("Arassala") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Yatyr") } }
        )
    }

    // ---- custom colour
    if (colorDialog) {
        AlertDialog(
            onDismissRequest = { colorDialog = false },
            title = { Text("Reng sayla") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.fillMaxWidth().height(40.dp).background(Color(NativeColor.rgb(cr.toInt(), cg.toInt(), cb.toInt())), RoundedCornerShape(10.dp)))
                    LabeledSlider("R ${cr.toInt()}", cr, { cr = it }, 0f..255f)
                    LabeledSlider("G ${cg.toInt()}", cg, { cg = it }, 0f..255f)
                    LabeledSlider("B ${cb.toInt()}", cb, { cb = it }, 0f..255f)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    color = NativeColor.rgb(cr.toInt(), cg.toInt(), cb.toInt()); eraser = false; colorDialog = false
                }) { Text("Sayla") }
            },
            dismissButton = { TextButton(onClick = { colorDialog = false }) { Text("Yatyr") } }
        )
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
    s.joinToString("\n") { st ->
        "${st.color} ${st.width} " + st.points.joinToString(";") { "${it.x},${it.y}" } + " " + encodeSegs(st.vec)
    }

private fun parseStrokes(text: String): List<InkStroke> = text.lines().mapNotNull { line ->
    runCatching {
        val parts = line.split(" ")
        check(parts.size >= 3)
        val pts = parts[2].split(";").map { val xy = it.split(","); Offset(xy[0].toFloat(), xy[1].toFloat()) }
        val segs = if (parts.size >= 4 && parts[3].isNotEmpty()) runCatching { decodeSegs(parts[3]) }.getOrNull() else null
        InkStroke(pts, parts[0].toInt(), parts[1].toFloat(), segs)
    }.getOrNull()
}

private fun parsePage(text: String): Pair<Int, Int>? = runCatching {
    val f = text.lineSequence().first().split(" ")
    check(f.size >= 3 && f[0] == "P")
    val w = f[1].toInt()
    val h = f[2].toInt()
    check(w > 0 && h > 0)
    Pair(w, h)
}.getOrNull()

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
    val paths = strokes.filter { it.vec.isNotEmpty() }.joinToString("\n") { s ->
        """<path d="${segsToSvg(s.vec)}" fill="none" stroke="${hex(s.color)}" stroke-width="${num(s.width)}" stroke-linecap="round" stroke-linejoin="round"/>"""
    }
    val rect = if (transparent) "" else """<rect width="100%" height="100%" fill="#fff"/>"""
    return """<?xml version="1.0" encoding="UTF-8"?><svg xmlns="http://www.w3.org/2000/svg" width="$w" height="$h" viewBox="0 0 $w $h">$rect$paths</svg>"""
}

private fun buildBitmap(strokes: List<InkStroke>, w: Int, h: Int, transparent: Boolean, scale: Float): Bitmap {
    val maxPx = 16_000_000f
    val sc = min(scale, sqrt(maxPx / (w.coerceAtLeast(1).toFloat() * h.coerceAtLeast(1).toFloat())))
    val bw = (w * sc).toInt().coerceAtLeast(1)
    val bh = (h * sc).toInt().coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val canvas = NativeCanvas(bmp)
    if (!transparent) canvas.drawColor(NativeColor.WHITE)
    canvas.scale(sc, sc)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    strokes.forEach { s ->
        val v = s.vec
        if (v.isEmpty()) return@forEach
        paint.color = s.color; paint.strokeWidth = s.width
        canvas.drawPath(segsToNative(v), paint)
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
