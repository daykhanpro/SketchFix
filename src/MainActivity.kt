@file:OptIn(ExperimentalMaterial3Api::class)

package com.sketchfix.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as NativeCanvas
import android.graphics.Color as NativeColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path as NativePath
import android.graphics.Shader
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private class Suggest(val stroke: InkStroke, val pts: List<Offset>, val name: String)

private val PALETTE = listOf(0xFF17191F, 0xFFD32F2F, 0xFF1565C0, 0xFF2E7D32, 0xFFEF6C00, 0xFF6A1B9A, 0xFF6D4C41).map { it.toInt() }

private val FILL_PALETTE = listOf(0xFFFFEB3B, 0xFFFF8A80, 0xFF80D8FF, 0xFFB9F6CA, 0xFFFFD180, 0xFFCE93D8, 0xFFBDBDBD).map { it.toInt() }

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

private enum class Ic { MENU, UNDO, REDO, EXPORT, PEN, WAND, TEXT, PALETTE, LAYERS }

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
            Ic.LAYERS -> {
                poly(true, 12f, 3f, 21f, 8f, 12f, 13f, 3f, 8f)
                poly(false, 3f, 12f, 12f, 17f, 21f, 12f)
                poly(false, 3f, 16f, 12f, 21f, 21f, 16f)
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
private fun SelChip(label: String, on: Boolean, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(20.dp))
            .background(if (on) BLUE else Color(0xFFEEF0F4))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            color = if (on) Color.White else if (enabled) INK else Color(0x66151922)
        )
    }
}

@Composable
private fun ColorRow(colors: List<Int>, current: Int, onPick: (Int) -> Unit, onCustom: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        colors.forEach { c ->
            val on = c == current
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Color(c))
                    .border(if (on) 3.dp else 1.dp, if (on) BLUE else Color(0x33000000), CircleShape)
                    .clickable { onPick(c) }
            )
        }
        val custom = current !in colors
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(if (custom) Color(current) else Color.White)
                .border(if (custom) 3.dp else 1.dp, if (custom) BLUE else Color(0x33000000), CircleShape)
                .clickable { onCustom() },
            contentAlignment = Alignment.Center
        ) { if (!custom) Text("+", fontSize = 20.sp, color = Color(0xFF444B59)) }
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

@Composable
private fun TopChip(label: String, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(36.dp).clip(RoundedCornerShape(18.dp))
            .background(if (on) BLUE else Color(0xFFEEF0F4))
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, color = if (on) Color.White else INK) }
}

private fun Modifier.dragPick(onPos: (Float, Float) -> Unit): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        val d = awaitFirstDown()
        onPos((d.position.x / size.width).coerceIn(0f, 1f), (d.position.y / size.height).coerceIn(0f, 1f))
        d.consume()
        do {
            val e = awaitPointerEvent()
            e.changes.forEach {
                if (it.pressed) {
                    onPos((it.position.x / size.width).coerceIn(0f, 1f), (it.position.y / size.height).coerceIn(0f, 1f))
                    it.consume()
                }
            }
        } while (e.changes.any { it.pressed })
    }
}

private fun shapeName(r: List<Offset>): String = when {
    r.size == 2 -> "Çyzyk"
    r.size >= 60 -> "Tegelek"
    r.size == 4 -> "Üçburç"
    r.size == 5 -> "Gönüburç"
    else -> "Şekil"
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
    var selectMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<InkStroke?>(null) }
    var selNode by remember { mutableStateOf<Int?>(null) }
    var addMode by remember { mutableStateOf(false) }
    var fillMode by remember { mutableIntStateOf(0) }
    var fillColor by remember { mutableIntStateOf(FILL_PALETTE[0]) }
    var fill2Color by remember { mutableIntStateOf(FILL_PALETTE[2]) }
    var gradAngle by remember { mutableFloatStateOf(0f) }
    var styleSub by remember { mutableIntStateOf(0) }
    var colorTarget by remember { mutableIntStateOf(0) }
    val dragInfo = remember { IntArray(3) }
    val moveFlag = remember { booleanArrayOf(false) }
    val angleUndo = remember { booleanArrayOf(false) }
    val dragLast = remember { arrayOf(Offset.Zero) }
    var objMode by remember { mutableStateOf(false) }
    var objSel by remember { mutableStateOf(listOf<InkStroke>()) }
    var multiSel by remember { mutableStateOf(false) }
    val dragOrig = remember { arrayOf(listOf<InkStroke>()) }
    val dragIdx = remember { arrayOf(IntArray(0)) }
    val objAux = remember { arrayOf(Offset.Zero, Offset.Zero, Offset.Zero) }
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
    var ch by remember { mutableFloatStateOf(0f) }
    var cs by remember { mutableFloatStateOf(0f) }
    var cv by remember { mutableFloatStateOf(0f) }
    var sheetH by remember { mutableIntStateOf(0) }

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
        if (strokes.isEmpty()) { toast("Ilki bir zat çyz."); return }
        saveUndo(); original = strokes
        strokes = strokes.map { it.withPoints(Smoother.smooth(it.points, strength)) }
        showOriginal = false; suggest = null
        toast("Çyzyklar tekizlendi.")
    }
    fun runShape() {
        var n = 0
        val res = strokes.map { s ->
            val r = ShapeFix.recognize(s.points)
            if (r != null) { n++; s.withPoints(r, segsFromShape(r)) } else s
        }
        if (n == 0) toast("Şekil tapylmady.")
        else { saveUndo(); original = strokes; strokes = res; showOriginal = false; suggest = null; toast("$n şekil düzedildi.") }
    }
    fun runMagic() {
        if (strokes.isEmpty()) { toast("Ilki bir zat çyz."); return }
        val res = strokes.map { st ->
            val sh = ShapeFix.recognize(st.points)
            if (sh != null) st.withPoints(sh, segsFromShape(sh))
            else {
                val v = Beautify.strokeVec(st.points)
                if (v != null) st.withPoints(v.points, v.segs) else st
            }
        }.let { Beautify.joinEnds(it) }
        saveUndo(); original = strokes; strokes = res; showOriginal = false; suggest = null
        toast("Wektor düzedildi.")
    }
    fun runHarp(alpha: Float) {
        if (strokes.isEmpty()) { toast("Ilki harp yaz."); return }
        val src = strokes
        val mode = harpMode
        val al = align
        toast("Harplar tanalýar...")
        scope.launch {
            val r = withContext(Dispatchers.Default) { LetterAI.beautifyAll(src, mode, alpha, al) }
            if (r.second.isBlank()) toast("Harp tanalmady. ABC / abc / 123 saýla.")
            else { saveUndo(); original = src; strokes = r.first; showOriginal = false; suggest = null; toast("Tanaldy: ${r.second}") }
        }
    }
    fun eraseAt(p: Offset) {
        val kept = strokes.filter { it.hidden || !hit(it, p, 24f / zoom + it.width / 2) }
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

    // ---------- selection + node editor
    fun selIdx(): Int { val sel = selected ?: return -1; return strokes.indexOfFirst { it === sel } }
    fun nodeTol() = 26f / zoom
    fun objLive(): List<InkStroke> = objSel.filter { s -> !s.hidden && strokes.any { it === s } }
    fun membersOf(st: InkStroke): List<InkStroke> =
        if (st.group == 0) listOf(st) else strokes.filter { it.group == st.group && !it.hidden }
    fun replaceStrokes(pairs: List<Pair<InkStroke, InkStroke>>) {
        fun nw(s: InkStroke): InkStroke = pairs.firstOrNull { it.first === s }?.second ?: s
        strokes = strokes.map { nw(it) }
        selected = selected?.let { nw(it) }
        objSel = objSel.map { nw(it) }
    }
    fun fillTargets(): List<InkStroke> {
        if (objMode) return objLive()
        val i = selIdx()
        return if (i >= 0) listOf(strokes[i]) else emptyList()
    }
    fun fillOfPanel(): Triple<Int, Int, Float> = when (fillMode) {
        1 -> Triple(fillColor, 0, 0f)
        2 -> Triple(fillColor, fill2Color, gradAngle)
        else -> Triple(0, 0, 0f)
    }
    fun replaceSel(i: Int, ns: InkStroke) {
        strokes = strokes.toMutableList().also { it[i] = ns }
        selected = ns
    }
    fun restyleSelected() {
        val t = fillTargets(); if (t.isEmpty()) return
        val (a, b, c) = fillOfPanel()
        replaceStrokes(t.map { it to it.withFill(a, b, c) })
    }
    fun styleChange() { if (fillTargets().isNotEmpty()) { saveUndo(); restyleSelected() } }
    fun syncFill(st: InkStroke) {
        fillMode = if (st.fill == 0) 0 else if (st.fill2 == 0) 1 else 2
        if (st.fill != 0) fillColor = st.fill
        if (st.fill2 != 0) { fill2Color = st.fill2; gradAngle = st.gradAngle }
    }
    fun selectStroke(st: InkStroke?) {
        selected = st; selNode = null
        if (st != null) syncFill(st)
    }
    fun nearestAnchor(segs: List<Seg>, w: Offset): Int {
        var best = -1; var bd = nodeTol()
        for (k in 0 until anchorCount(segs)) {
            val d = ShapeFix.dist(anchorAt(segs, k), w)
            if (d < bd) { bd = d; best = k }
        }
        return best
    }
    fun applyPick(members: List<InkStroke>) {
        if (multiSel) {
            val cur = objLive()
            val allIn = members.all { m -> cur.any { it === m } }
            objSel = if (allIn) cur.filter { c -> members.none { it === c } } else cur + members.filter { m -> cur.none { it === m } }
        } else {
            objSel = members
        }
        objLive().firstOrNull()?.let { syncFill(it) }
    }
    fun objDown(w: Offset) {
        dragInfo[0] = 0; moveFlag[0] = false
        val sel = objLive(); if (sel.isEmpty()) return
        val b = boundsOf(sel) ?: return
        val tol = nodeTol()
        val rotP = Offset(b.center.x, b.top - 36f / zoom)
        val corners = listOf(b.topLeft, b.topRight, b.bottomRight, b.bottomLeft)
        dragOrig[0] = sel
        dragIdx[0] = IntArray(sel.size) { k -> strokes.indexOfFirst { it === sel[k] } }
        objAux[0] = w
        if (ShapeFix.dist(w, rotP) < tol) { dragInfo[0] = 3; objAux[1] = b.center; return }
        val ci = corners.indexOfFirst { ShapeFix.dist(it, w) < tol }
        if (ci >= 0) { dragInfo[0] = 4; objAux[1] = corners[(ci + 2) % 4]; objAux[2] = corners[ci]; return }
        if (b.inflate(tol * 0.5f).contains(w)) dragInfo[0] = 5
    }
    fun objDrag(w: Offset) {
        val orig = dragOrig[0]; val idx = dragIdx[0]
        if (orig.isEmpty() || idx.any { it < 0 }) return
        if (!moveFlag[0]) { saveUndo(); moveFlag[0] = true }
        var dAng = 0f
        val f: (Offset) -> Offset
        when (dragInfo[0]) {
            3 -> {
                val c = objAux[1]
                val a0 = atan2(objAux[0].y - c.y, objAux[0].x - c.x)
                val a1 = atan2(w.y - c.y, w.x - c.x)
                var deg = Math.toDegrees((a1 - a0).toDouble()).toFloat()
                val snap = Math.round(deg / 15f) * 15f
                if (abs(deg - snap) < 3f) deg = snap
                dAng = deg
                val r = Math.toRadians(deg.toDouble())
                val cs = cos(r).toFloat(); val sn = sin(r).toFloat()
                f = { p -> Offset(c.x + (p.x - c.x) * cs - (p.y - c.y) * sn, c.y + (p.x - c.x) * sn + (p.y - c.y) * cs) }
            }
            4 -> {
                val pv = objAux[1]
                val d0 = max(1f, ShapeFix.dist(objAux[2], pv))
                val sc = (ShapeFix.dist(w, pv) / d0).coerceIn(0.05f, 50f)
                f = { p -> Offset(pv.x + (p.x - pv.x) * sc, pv.y + (p.y - pv.y) * sc) }
            }
            else -> {
                val d = w - objAux[0]
                f = { p -> p + d }
            }
        }
        val news = orig.map { it.transformed(f, dAng) }
        val l = strokes.toMutableList()
        for (k in orig.indices) l[idx[k]] = news[k]
        strokes = l
        objSel = news
    }
    fun objTap(w: Offset) {
        val idx = strokes.indexOfLast { !it.hidden && (hit(it, w, nodeTol() * 0.85f + it.width / 2) || (it.fill != 0 && pointInPoly(w, it.points))) }
        if (idx < 0) { if (!multiSel) objSel = emptyList(); return }
        applyPick(membersOf(strokes[idx]))
    }
    fun selectDown(w: Offset) {
        if (objMode) { objDown(w); return }
        dragInfo[0] = 0; moveFlag[0] = false; dragLast[0] = w
        val i = selIdx(); if (i < 0) return
        val segs = strokes[i].vec
        if (segs.isEmpty()) return
        val k0 = selNode
        if (k0 != null && k0 < anchorCount(segs)) {
            val h = handlesOf(segs, k0).minByOrNull { ShapeFix.dist(it.pos, w) }
            if (h != null && ShapeFix.dist(h.pos, w) < nodeTol()) {
                dragInfo[0] = 2; dragInfo[1] = h.seg; dragInfo[2] = h.which
                return
            }
        }
        val k = nearestAnchor(segs, w)
        if (k >= 0) { selNode = k; dragInfo[0] = 1; dragInfo[1] = k }
    }
    fun selectDrag(w: Offset) {
        if (objMode) { objDrag(w); return }
        val i = selIdx(); if (i < 0) return
        val d = w - dragLast[0]
        if (d == Offset.Zero) return
        if (!moveFlag[0]) { saveUndo(); moveFlag[0] = true }
        dragLast[0] = w
        val st = strokes[i]
        val segs = st.vec
        val ns = if (dragInfo[0] == 1) moveAnchor(segs, dragInfo[1], d) else moveHandle(segs, dragInfo[1], dragInfo[2], d)
        replaceSel(i, st.withSegs(ns))
    }
    fun selectTap(w: Offset) {
        if (objMode) { objTap(w); return }
        val i = selIdx()
        if (i >= 0) {
            val st = strokes[i]
            val segs = st.vec
            if (segs.isNotEmpty()) {
                val k = nearestAnchor(segs, w)
                if (k >= 0) { selNode = k; return }
                if (addMode) {
                    val nr = nearestOnSegs(segs, w)
                    if (nr != null && nr.dist < nodeTol() + st.width / 2) {
                        saveUndo()
                        replaceSel(i, st.withSegs(insertNode(segs, nr.seg, nr.t)))
                        selNode = nr.seg + 1
                        return
                    }
                }
            }
        }
        val idx = strokes.indexOfLast { !it.hidden && (hit(it, w, nodeTol() * 0.85f + it.width / 2) || (it.fill != 0 && pointInPoly(w, it.points))) }
        selectStroke(if (idx >= 0) strokes[idx] else null)
    }
    fun deleteSelNode() {
        val i = selIdx(); val k = selNode
        if (i < 0 || k == null) return
        val st = strokes[i]
        val ns = deleteNode(st.vec, k)
        if (ns == null) { toast("Çyzykda azyndan 2 bölek gerek."); return }
        saveUndo()
        replaceSel(i, st.withSegs(ns))
        selNode = null
    }
    fun deleteSelStroke() {
        val i = selIdx(); if (i < 0) return
        saveUndo()
        strokes = strokes.filterIndexed { idx, _ -> idx != i }
        selectStroke(null)
    }

    fun setObjMode(on: Boolean) {
        if (on == objMode) return
        if (on) {
            objSel = selected?.let { membersOf(it) } ?: emptyList()
            selected = null; selNode = null; addMode = false
        } else {
            val l = objLive()
            selected = if (l.size == 1) l[0] else null
            selNode = null; objSel = emptyList(); multiSel = false
        }
        objMode = on
    }
    fun doGroup() {
        val t = objLive()
        if (t.size < 2) { toast("2 obýekt saýla (Köplü)."); return }
        val gid = (strokes.maxOfOrNull { it.group } ?: 0) + 1
        saveUndo()
        replaceStrokes(t.map { it to it.withGroup(gid) })
        toast("Topar doredildi.")
    }
    fun doUngroup() {
        val t = objLive().filter { it.group != 0 }
        if (t.isEmpty()) return
        saveUndo()
        replaceStrokes(t.map { it to it.withGroup(0) })
        toast("Topar dargadyldy.")
    }
    fun doDuplicate() {
        val t = objLive(); if (t.isEmpty()) return
        saveUndo()
        var next = (strokes.maxOfOrNull { it.group } ?: 0) + 1
        val gmap = HashMap<Int, Int>()
        val off = Offset(24f, 24f)
        val copies = t.map { s ->
            val g = if (s.group == 0) 0 else gmap.getOrPut(s.group) { next++ }
            s.transformed({ p -> p + off }).withGroup(g)
        }
        strokes = strokes + copies
        objSel = copies
    }
    fun deleteObjs() {
        val t = objLive(); if (t.isEmpty()) return
        saveUndo()
        strokes = strokes.filter { s -> t.none { it === s } }
        objSel = emptyList()
    }
    // kind: 0 = to front, 1 = one step up, 2 = one step down, 3 = to back
    fun reorder(kind: Int) {
        val t = objLive(); if (t.isEmpty()) return
        fun isSel(s: InkStroke) = t.any { it === s }
        val l = strokes.toMutableList()
        when (kind) {
            0 -> { val sel = l.filter { isSel(it) }; l.removeAll { isSel(it) }; l.addAll(sel) }
            3 -> { val sel = l.filter { isSel(it) }; l.removeAll { isSel(it) }; l.addAll(0, sel) }
            1 -> for (i in l.size - 2 downTo 0) {
                if (isSel(l[i]) && !isSel(l[i + 1])) { val x = l[i]; l[i] = l[i + 1]; l[i + 1] = x }
            }
            else -> for (i in 1 until l.size) {
                if (isSel(l[i]) && !isSel(l[i - 1])) { val x = l[i]; l[i] = l[i - 1]; l[i - 1] = x }
            }
        }
        saveUndo()
        strokes = l
    }
    fun toggleHidden(st: InkStroke) {
        saveUndo()
        replaceStrokes(listOf(st to st.withHidden(!st.hidden)))
        objSel = objSel.filter { !it.hidden }
        if (selected?.hidden == true) { selected = null; selNode = null }
    }
    fun pickLayer(st: InkStroke) {
        if (st.hidden) return
        eraser = false; selectMode = true; objMode = true
        selected = null; selNode = null; addMode = false
        applyPick(membersOf(st))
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
            if (b != null) { bg = b.asImageBitmap(); toast("Surat açyldy. Üstünden çyz.") } else toast("Surat açylmady.")
        }
    }

    fun setTool(i: Int) {
        eraser = i == 1
        if (i == 2) {
            selectMode = true
        } else {
            if (selectMode) { selectStroke(null); addMode = false; fillMode = 0; objSel = emptyList(); objMode = false; multiSel = false }
            selectMode = false
        }
    }

    fun openColor(target: Int, c: Int) {
        colorTarget = target
        val a = FloatArray(3)
        NativeColor.colorToHSV(c, a)
        ch = a[0]; cs = a[1]; cv = a[2]
        colorDialog = true
    }
    val density = LocalDensity.current
    val sheetDp = if (sheetOpen) with(density) { sheetH.toDp() } else 0.dp

    Column(Modifier.fillMaxSize().background(Color(0xFFF4F5F7)).safeDrawingPadding()) {

        // ---- top bar
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                IconBtn(Ic.MENU, "Menýu", { menuOpen = true })
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(if (bg == null) "Surat goş" else "Suraty aýyr") },
                        onClick = {
                            menuOpen = false
                            if (bg == null) imgLauncher.launch("image/*") else { bg = null; toast("Surat aýryldy.") }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Kanwa ölçegi") },
                        onClick = { menuOpen = false; pageDialog = true }
                    )
                    Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(Color(0x22000000)))
                    DropdownMenuItem(
                        text = { Text("Arassala", color = Color(0xFFD32F2F)) },
                        onClick = { menuOpen = false; confirmClear = true }
                    )
                }
            }
            TopChip("${(zoom * 100f).roundToInt()}%", modifier = Modifier.padding(start = 4.dp)) { fitView() }
            Box(Modifier.weight(1f))
            if (original != null) {
                Box(
                    Modifier.padding(end = 4.dp).height(36.dp).clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFFEEF0F4))
                        .semantics { contentDescription = "Asyl: basyp sakla" }
                        .pointerInput(Unit) {
                            detectTapGestures(onPress = { showOriginal = true; tryAwaitRelease(); showOriginal = false })
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) { Text("Asyl", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = INK) }
            }
            TopChip("Saýla", selectMode, Modifier.padding(end = 4.dp)) { setTool(if (selectMode) 0 else 2) }
            IconBtn(Ic.UNDO, "Yzyna", { doUndo() }, enabled = undo.isNotEmpty())
            IconBtn(Ic.REDO, "Ýene", { doRedo() }, enabled = redo.isNotEmpty())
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
                                    var maxMove = 0f
                                    if (!showOriginal) {
                                        suggest = null
                                        if (selectMode) selectDown(toWorld(down.position))
                                        else if (eraser) { erasedFlag[0] = false; eraseAt(toWorld(down.position)) }
                                        else { current = listOf(toWorld(down.position)); snapPts = null; drawing = true; lastMove = System.currentTimeMillis() }
                                    }
                                    do {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.size >= 2) {
                                            // two fingers: zoom + pan (the stroke that was just started is dropped)
                                            if (!multi) { multi = true; current = emptyList(); snapPts = null; drawing = false; dragInfo[0] = 0 }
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
                                            val dd = (ch.position - down.position).getDistance()
                                            if (dd > maxMove) maxMove = dd
                                            if (ch.positionChanged()) {
                                                if (selectMode) {
                                                    if (dragInfo[0] != 0 && (dd > 6f || moveFlag[0])) selectDrag(toWorld(ch.position))
                                                }
                                                else if (eraser) eraseAt(toWorld(ch.position))
                                                else if (snapPts == null && (ch.position - lastP).getDistance() > 3f) {
                                                    lastP = ch.position
                                                    current = current + toWorld(ch.position)
                                                    lastMove = System.currentTimeMillis()
                                                }
                                                ch.consume()
                                            }
                                        }
                                    } while (event.changes.any { it.pressed })

                                    if (selectMode && !multi && !showOriginal && (dragInfo[0] == 0 || (objMode && dragInfo[0] == 5 && !moveFlag[0])) && maxMove < 12f) {
                                        selectTap(toWorld(down.position))
                                    }
                                    dragInfo[0] = 0
                                    if (!multi && !eraser && !selectMode && drawing) {
                                        val sp = snapPts
                                        val pts = sp ?: current
                                        if (pts.size > 1) {
                                            saveUndo()
                                            val (f1, f2, fa) = fillOfPanel()
                                            val st = if (sp != null) InkStroke(sp, color, width, segsFromShape(sp), f1, f2, fa) else InkStroke(pts, color, width, null, f1, f2, fa)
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
                                displayed().forEach { st -> if (!st.hidden) drawInkStroke(st) }
                                if (!showOriginal && !eraser && !selectMode) drawInk(snapPts ?: current, Color(color), width)
                            }
                            if (selectMode && !showOriginal) {
                                if (objMode) {
                                    boundsOf(objLive())?.let { drawObjBox(it, zoom) }
                                } else {
                                    val si = selIdx()
                                    if (si >= 0) drawNodes(strokes[si], selNode, zoom)
                                }
                            }
                            drawRect(Color(0x22000000), Offset.Zero, Size(pw, ph), style = Stroke(width = 1f / zoom))
                        }
                    }

                    if (strokes.isEmpty() && current.isEmpty()) {
                        Text("Barmak bilen çyz", color = Color(0xFFB0B6C2), fontSize = 16.sp, modifier = Modifier.align(Alignment.Center))
                    }

                    // shape suggestion chip
                    suggest?.let { sg ->
                        Box(
                            Modifier.align(Alignment.BottomStart).padding(bottom = sheetDp).padding(12.dp)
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

                    // selection bar: mode switch + actions
                    if (selectMode && !showOriginal) {
                        Column(
                            Modifier.align(Alignment.BottomCenter).padding(bottom = sheetDp).padding(start = 8.dp, end = 8.dp, bottom = 80.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (objMode) {
                                val liveSel = objLive()
                                if (liveSel.isNotEmpty()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SelChip("Toparla", false, liveSel.size >= 2) { doGroup() }
                                        SelChip("Dargat", false, liveSel.any { it.group != 0 }) { doUngroup() }
                                        SelChip("Kopya", false) { doDuplicate() }
                                        SelChip("Poz", false) { deleteObjs() }
                                    }
                                }
                            } else if (selIdx() >= 0) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SelChip("Nokat goş", addMode) { addMode = !addMode }
                                    SelChip("Nokat poz", false, selNode != null) { deleteSelNode() }
                                    SelChip("Çyzyk poz", false) { deleteSelStroke() }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SelChip("Nokat", !objMode) { setObjMode(false) }
                                SelChip("Obýekt", objMode) { setObjMode(true) }
                                if (objMode) SelChip("Köplü", multiSel) { multiSel = !multiSel }
                            }
                        }
                    }

                    // magic button
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(bottom = sheetDp).padding(12.dp).size(56.dp)
                            .shadow(4.dp, CircleShape).clip(CircleShape).background(BLUE)
                            .semantics { contentDescription = "Wektor" }
                            .clickable { runMagic() },
                        contentAlignment = Alignment.Center
                    ) { Ico(Ic.WAND, Color.White) }
                }
            }
        // ---- tool sheet
        if (sheetOpen) {
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .onSizeChanged { sheetH = it.height }
                    .shadow(8.dp, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(Color.White, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(Modifier.fillMaxWidth().height(24.dp).clickable { sheetOpen = false }, contentAlignment = Alignment.Center) {
                    Box(Modifier.width(36.dp).height(4.dp).background(Color(0x22000000), RoundedCornerShape(2.dp)))
                }
                when (tab) {
                    0 -> {
                        SegBar(listOf("Galam", "Pozguç"), if (selectMode) -1 else if (eraser) 1 else 0, { setTool(it) })
                        Text(
                            if (!selectMode) "Galyňlyk we reňk «Stil» tabynda."
                            else if (objMode) "Süýşür · burç: ululyk · tegelek: öwür"
                            else "Nokady süýşür. Täze nokat: «Nokat goş».",
                            fontSize = 12.sp, color = GREY
                        )
                    }
                    1 -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { runSmooth() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Awto tekiz", fontSize = 13.sp, maxLines = 1) }
                            FilledTonalButton(onClick = { runShape() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Şekil", fontSize = 13.sp, maxLines = 1) }
                        }
                        LabeledSlider("Tekizlik ${(strength * 100).toInt()}%", strength, { strength = it }, 0.1f..0.9f)
                    }
                    2 -> {
                        SegBar(listOf("ABC", "abc", "123"), harpMode.ordinal, { harpMode = HarpMode.values()[it] })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { runHarp(nusga) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Harpy düzet", fontSize = 13.sp, maxLines = 1) }
                            FilledTonalButton(onClick = { runHarp(1f) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Arassa harp", fontSize = 13.sp, maxLines = 1) }
                        }
                        LabeledSlider("Nusga ${(nusga * 100).toInt()}%", nusga, { nusga = it }, 0f..1f)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Hatar tekizle", fontSize = 14.sp, color = Color(0xFF343A46), modifier = Modifier.weight(1f))
                            Switch(checked = align, onCheckedChange = { align = it })
                        }
                    }
                    3 -> {
                        SegBar(listOf("Çyzyk reňk", "Içki reňk"), styleSub, { styleSub = it })
                        if (styleSub == 0) {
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
                                        openColor(0, color)
                                    },
                                contentAlignment = Alignment.Center
                            ) { if (!custom) Text("+", fontSize = 20.sp, color = Color(0xFF444B59)) }
                        }
                        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
                            drawLine(Color(color), Offset(24f, size.height / 2), Offset(size.width - 24f, size.height / 2), strokeWidth = width, cap = StrokeCap.Round)
                        }
                        LabeledSlider("Galyňlyk ${width.toInt()}", width, { width = it }, 2f..24f)
                        } else {
                            SegBar(listOf("Ýok", "Reňk", "Gradient"), fillMode, { fillMode = it; styleChange() })
                            if (fillMode >= 1) {
                                Text(if (fillMode == 2) "Birinji reňk" else "Içki reňk", fontSize = 12.sp, color = GREY)
                                ColorRow(FILL_PALETTE, fillColor, { fillColor = it; styleChange() }, {
                                    openColor(1, fillColor)
                                })
                            }
                            if (fillMode == 2) {
                                Text("Ikinji reňk", fontSize = 12.sp, color = GREY)
                                ColorRow(FILL_PALETTE, fill2Color, { fill2Color = it; styleChange() }, {
                                    openColor(2, fill2Color)
                                })
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Burç ${gradAngle.toInt()}", fontSize = 13.sp, color = Color(0xFF343A46), modifier = Modifier.width(108.dp))
                                    Slider(
                                        value = gradAngle,
                                        onValueChange = {
                                            gradAngle = it
                                            if (!angleUndo[0] && fillTargets().isNotEmpty()) { saveUndo(); angleUndo[0] = true }
                                            restyleSelected()
                                        },
                                        onValueChangeFinished = { angleUndo[0] = false },
                                        valueRange = 0f..360f,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            if (fillMode >= 1) {
                                Canvas(Modifier.fillMaxWidth().height(30.dp)) {
                                    val (a, b, ang) = fillOfPanel()
                                    val box = listOf(Seg(Offset.Zero, null, null, Offset(size.width, size.height)))
                                    val br = fillBrush(a, b, ang, box)
                                    if (br != null) drawRect(br) else drawRect(Color(a))
                                    drawRect(Color(0x33000000), style = Stroke(width = 2f))
                                }
                            }
                            Text(
                                if (fillTargets().isNotEmpty()) "Saýlanan obýekte ulanylýar." else "Täze çyzyklara. Bar bolany üçin «Saýla».",
                                fontSize = 12.sp, color = GREY
                            )
                        }
                    }
                    else -> {
                        val live = objLive()
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SelChip("Üstüne", false, live.isNotEmpty(), Modifier.weight(1f)) { reorder(0) }
                            SelChip("Ýokary", false, live.isNotEmpty(), Modifier.weight(1f)) { reorder(1) }
                            SelChip("Aşak", false, live.isNotEmpty(), Modifier.weight(1f)) { reorder(2) }
                            SelChip("Aşagyna", false, live.isNotEmpty(), Modifier.weight(1f)) { reorder(3) }
                        }
                        Text("${live.size} obýekt saýlandy", fontSize = 12.sp, color = GREY)
                        Column(Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
                            if (strokes.isEmpty()) Text("Heniz kat ýok.", fontSize = 13.sp, color = GREY)
                            for (i in strokes.indices.reversed()) {
                                val st = strokes[i]
                                val on = live.any { it === st } || selected === st
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                        .background(if (on) Color(0xFFE3EAFF) else Color.Transparent)
                                        .clickable { pickLayer(st) }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(Modifier.size(24.dp).clickable { toggleHidden(st) }, contentAlignment = Alignment.Center) {
                                        Box(
                                            Modifier.size(14.dp).clip(CircleShape)
                                                .background(if (st.hidden) Color.Transparent else BLUE)
                                                .border(2.dp, BLUE, CircleShape)
                                        )
                                    }
                                    Box(Modifier.size(14.dp).clip(CircleShape).background(Color(st.color)).border(1.dp, Color(0x33000000), CircleShape))
                                    Text(
                                        "Çyzyk ${i + 1}" + (if (st.group != 0) "  [T${st.group}]" else "") + (if (st.fill != 0) "  + içki" else ""),
                                        fontSize = 13.sp, color = if (st.hidden) GREY else INK, modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

            SnackbarHost(snack, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
        }

        // ---- bottom tabs
        Row(Modifier.fillMaxWidth().background(Color.White)) {
            NavTab(Ic.PEN, "Çyz", sheetOpen && tab == 0, { pick(0) }, Modifier.weight(1f))
            NavTab(Ic.WAND, "Düzet", sheetOpen && tab == 1, { pick(1) }, Modifier.weight(1f))
            NavTab(Ic.TEXT, "Harp", sheetOpen && tab == 2, { pick(2) }, Modifier.weight(1f))
            NavTab(Ic.PALETTE, "Stil", sheetOpen && tab == 3, { pick(3) }, Modifier.weight(1f))
            NavTab(Ic.LAYERS, "Katlar", sheetOpen && tab == 4, { pick(4) }, Modifier.weight(1f))
        }
    }

    // ---- export sheet
    if (exportOpen) {
        ModalBottomSheet(onDismissRequest = { exportOpen = false }) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Eksport", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = INK)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExportCard("SVG", "Wektor, islendik ululyk", Modifier.weight(1f)) { exportOpen = false; showOriginal = false; svgLauncher.launch("sketchfix.svg") }
                    ExportCard("PNG", "Surat", Modifier.weight(1f)) { exportOpen = false; showOriginal = false; pngLauncher.launch("sketchfix.png") }
                }
                Text("PNG ölçegi", fontSize = 13.sp, color = GREY)
                SegBar(listOf("1x", "2x", "4x"), when (pngScale) { 2 -> 1; 4 -> 2; else -> 0 }, { pngScale = intArrayOf(1, 2, 4)[it] })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Aýna fon", fontSize = 15.sp, color = Color(0xFF343A46), modifier = Modifier.weight(1f))
                    Switch(checked = transparent, onCheckedChange = { transparent = it })
                }
            }
        }
    }

    // ---- page size
    if (pageDialog) {
        AlertDialog(
            onDismissRequest = { pageDialog = false },
            title = { Text("Kanwa ölçegi") },
            text = {
                Column {
                    listOf(
                        "Ekran" to Pair(viewW, viewH),
                        "Kwadrat 1080 x 1080" to Pair(1080, 1080),
                        "Portret 1080 x 1350" to Pair(1080, 1350),
                        "Ýatyk 1920 x 1080" to Pair(1920, 1080),
                        "Dik 1080 x 1920" to Pair(1080, 1920)
                    ).forEach { (name, wh) ->
                        TextButton(onClick = { pageW = wh.first; pageH = wh.second; pageDialog = false; fitView() }) { Text(name) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pageDialog = false }) { Text("Ýap") } }
        )
    }

    // ---- confirm clear
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Kanwany arassalamalymy?") },
            text = { Text("Ähli çyzyklar pozular. Yzyna basyp yzyna getirip bolar.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    if (strokes.isNotEmpty()) { saveUndo(); strokes = emptyList(); current = emptyList(); original = null; showOriginal = false; suggest = null; toast("Kanwa arassalandy.") }
                }) { Text("Arassala") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Ýatyr") } }
        )
    }

    // ---- custom colour
    if (colorDialog) {
        AlertDialog(
            onDismissRequest = { colorDialog = false },
            title = { Text("Reňk saýla") },
            text = {
                var hexText by remember { mutableStateOf<String?>(null) }
                val picked = NativeColor.HSVToColor(floatArrayOf(ch, cs, cv))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(10.dp))
                            .dragPick { x, y -> cs = x; cv = 1f - y; hexText = null }
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawRect(Color(NativeColor.HSVToColor(floatArrayOf(ch, 1f, 1f))))
                            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.White.copy(alpha = 0f))))
                            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0f), Color.Black)))
                            val c = Offset(cs * size.width, (1f - cv) * size.height)
                            drawCircle(Color.Black, 11.dp.toPx(), c, style = Stroke(width = 4.dp.toPx()))
                            drawCircle(Color.White, 11.dp.toPx(), c, style = Stroke(width = 2.dp.toPx()))
                        }
                    }
                    Box(
                        Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(14.dp))
                            .dragPick { x, _ -> ch = x * 360f; hexText = null }
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawRect(Brush.horizontalGradient((0..6).map { Color(NativeColor.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }))
                            val c = Offset(ch / 360f * size.width, size.height / 2f)
                            drawCircle(Color.Black, 12.dp.toPx(), c, style = Stroke(width = 4.dp.toPx()))
                            drawCircle(Color.White, 12.dp.toPx(), c, style = Stroke(width = 2.dp.toPx()))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color(picked)).border(1.dp, Color(0x33000000), RoundedCornerShape(10.dp)))
                        OutlinedTextField(
                            value = hexText ?: hex(picked).removePrefix("#"),
                            onValueChange = { v ->
                                val t = v.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                                hexText = t
                                if (t.length == 6) {
                                    val a = FloatArray(3)
                                    NativeColor.colorToHSV((0xFF000000L or t.toLong(16)).toInt(), a)
                                    ch = a[0]; cs = a[1]; cv = a[2]
                                }
                            },
                            prefix = { Text("#") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val picked = NativeColor.HSVToColor(floatArrayOf(ch, cs, cv))
                    colorDialog = false
                    when (colorTarget) {
                        1 -> { fillColor = picked; styleChange() }
                        2 -> { fill2Color = picked; styleChange() }
                        else -> { color = picked; eraser = false }
                    }
                }) { Text("Saýla") }
            },
            dismissButton = { TextButton(onClick = { colorDialog = false }) { Text("Ýatyr") } }
        )
    }
}

private fun fillBrush(f1: Int, f2: Int, angle: Float, segs: List<Seg>): Brush? {
    if (f2 == 0) return null
    val (s, e) = gradLine(segs, angle)
    return Brush.linearGradient(listOf(Color(f1), Color(f2)), start = s, end = e)
}

private fun DrawScope.drawInkStroke(st: InkStroke) {
    if (st.fill != 0) {
        val br = fillBrush(st.fill, st.fill2, st.gradAngle, st.vec)
        if (br != null) drawPath(st.path, br) else drawPath(st.path, Color(st.fill))
    }
    drawPath(st.path, Color(st.color), style = Stroke(width = st.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Node editor overlay: highlighted stroke, anchor points, handles of the selected anchor. */
private fun DrawScope.drawNodes(st: InkStroke, sel: Int?, zoom: Float) {
    val segs = st.vec
    if (segs.isEmpty()) return
    drawPath(st.path, Color(0x552B5CE6), style = Stroke(width = st.width + 8f / zoom, cap = StrokeCap.Round, join = StrokeJoin.Round))
    val r = 7f / zoom
    val line = 1.5f / zoom
    val orange = Color(0xFFEF6C00)
    if (sel != null && sel < anchorCount(segs)) {
        val ap = anchorAt(segs, sel)
        for (h in handlesOf(segs, sel)) {
            drawLine(orange, ap, h.pos, strokeWidth = line)
            drawCircle(Color.White, r * 0.9f, h.pos)
            drawCircle(orange, r * 0.9f, h.pos, style = Stroke(width = line * 1.5f))
        }
    }
    for (k in 0 until anchorCount(segs)) {
        val p = anchorAt(segs, k)
        val on = k == sel
        val rr = if (on) r * 1.3f else r
        drawCircle(if (on) BLUE else Color.White, rr, p)
        drawCircle(BLUE, rr, p, style = Stroke(width = line * 1.5f))
    }
}

/** Object transform overlay: box, corner scale handles, rotate handle. */
private fun DrawScope.drawObjBox(r: Rect, zoom: Float) {
    val line = 1.5f / zoom
    val hr = 7f / zoom
    drawRect(BLUE, r.topLeft, r.size, style = Stroke(width = line))
    val rot = Offset(r.center.x, r.top - 36f / zoom)
    drawLine(BLUE, Offset(r.center.x, r.top), rot, strokeWidth = line)
    drawCircle(Color.White, hr, rot)
    drawCircle(BLUE, hr, rot, style = Stroke(width = line * 1.5f))
    for (c in listOf(r.topLeft, r.topRight, r.bottomRight, r.bottomLeft)) {
        drawRect(Color.White, Offset(c.x - hr, c.y - hr), Size(hr * 2, hr * 2))
        drawRect(BLUE, Offset(c.x - hr, c.y - hr), Size(hr * 2, hr * 2), style = Stroke(width = line * 1.5f))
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
        "${st.color} ${st.width} " + st.points.joinToString(";") { "${it.x},${it.y}" } + " " + encodeSegs(st.vec) + " ${st.fill} ${st.fill2} ${st.gradAngle} ${st.group} ${if (st.hidden) 1 else 0}"
    }

private fun parseStrokes(text: String): List<InkStroke> = text.lines().mapNotNull { line ->
    runCatching {
        val parts = line.split(" ")
        check(parts.size >= 3)
        val pts = parts[2].split(";").map { val xy = it.split(","); Offset(xy[0].toFloat(), xy[1].toFloat()) }
        val segs = if (parts.size >= 4 && parts[3].isNotEmpty()) runCatching { decodeSegs(parts[3]) }.getOrNull() else null
        InkStroke(
            pts, parts[0].toInt(), parts[1].toFloat(), segs,
            parts.getOrNull(4)?.toIntOrNull() ?: 0,
            parts.getOrNull(5)?.toIntOrNull() ?: 0,
            parts.getOrNull(6)?.toFloatOrNull() ?: 0f,
            parts.getOrNull(7)?.toIntOrNull() ?: 0,
            parts.getOrNull(8) == "1"
        )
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
    val list = strokes.filter { it.vec.isNotEmpty() && !it.hidden }
    val defs = StringBuilder()
    val paths = list.mapIndexed { i, s ->
        var fillAttr = "none"
        if (s.fill != 0) {
            if (s.fill2 != 0) {
                val (p0, p1) = gradLine(s.vec, s.gradAngle)
                defs.append("<linearGradient id=\"g$i\" gradientUnits=\"userSpaceOnUse\" x1=\"${num(p0.x)}\" y1=\"${num(p0.y)}\" x2=\"${num(p1.x)}\" y2=\"${num(p1.y)}\">")
                defs.append("<stop offset=\"0\" stop-color=\"${hex(s.fill)}\"/><stop offset=\"1\" stop-color=\"${hex(s.fill2)}\"/></linearGradient>")
                fillAttr = "url(#g$i)"
            } else fillAttr = hex(s.fill)
        }
        """<path d="${segsToSvg(s.vec)}" fill="$fillAttr" stroke="${hex(s.color)}" stroke-width="${num(s.width)}" stroke-linecap="round" stroke-linejoin="round"/>"""
    }.joinToString("\n")
    val defsXml = if (defs.isEmpty()) "" else "<defs>$defs</defs>"
    val rect = if (transparent) "" else """<rect width="100%" height="100%" fill="#fff"/>"""
    return """<?xml version="1.0" encoding="UTF-8"?><svg xmlns="http://www.w3.org/2000/svg" width="$w" height="$h" viewBox="0 0 $w $h">$defsXml$rect$paths</svg>"""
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
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    strokes.forEach { s ->
        val v = s.vec
        if (v.isEmpty() || s.hidden) return@forEach
        val np = segsToNative(v)
        if (s.fill != 0) {
            if (s.fill2 != 0) {
                val (p0, p1) = gradLine(v, s.gradAngle)
                fillPaint.shader = LinearGradient(p0.x, p0.y, p1.x, p1.y, s.fill, s.fill2, Shader.TileMode.CLAMP)
            } else {
                fillPaint.shader = null
                fillPaint.color = s.fill
            }
            canvas.drawPath(np, fillPaint)
        }
        paint.color = s.color; paint.strokeWidth = s.width
        canvas.drawPath(np, paint)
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
