package com.sketchfix.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.activity.ComponentActivity
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/** Offline Quick, Draw! recognizer. Needs assets/quickdraw_model.tflite (or quickdraw.tflite) and assets/labels.txt. */
internal class Recognizer(act: ComponentActivity) {
    private var interp: Interpreter? = null
    private var labels: List<String> = emptyList()
    private var invert = false   // the Hugging Face model expects black strokes on white background
    private var classes = 0

    init {
        runCatching {
            val name = if (act.assets.list("")?.contains("quickdraw_model.tflite") == true) "quickdraw_model.tflite" else "quickdraw.tflite"
            invert = name == "quickdraw_model.tflite"
            val bytes = act.assets.open(name).use { it.readBytes() }
            val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
            buf.put(bytes); buf.rewind()
            labels = act.assets.open("labels.txt").bufferedReader().readLines().filter { it.isNotBlank() }
            val ip = Interpreter(buf)
            classes = ip.getOutputTensor(0).shape()[1]
            interp = ip
        }.onFailure { interp = null }
    }

    val ready: Boolean get() = interp != null && labels.isNotEmpty()

    fun top(strokes: List<InkStroke>, k: Int = 3): List<Pair<String, Float>> {
        val it = interp ?: return emptyList()
        val pts = strokes.flatMap { s -> s.points }
        if (pts.isEmpty()) return emptyList()
        val minX = pts.minOf { p -> p.x }; val maxX = pts.maxOf { p -> p.x }
        val minY = pts.minOf { p -> p.y }; val maxY = pts.maxOf { p -> p.y }
        val w = maxX - minX; val h = maxY - minY
        val s = 24f / max(max(w, h), 1f)
        val ox = (28f - w * s) / 2f - minX * s
        val oy = (28f - h * s) / 2f - minY * s

        val bmp = Bitmap.createBitmap(28, 28, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        for (st in strokes) {
            if (st.points.size < 2) continue
            val path = Path()
            path.moveTo(st.points[0].x * s + ox, st.points[0].y * s + oy)
            for (i in 1 until st.points.size) path.lineTo(st.points[i].x * s + ox, st.points[i].y * s + oy)
            c.drawPath(path, paint)
        }
        val px = IntArray(784); bmp.getPixels(px, 0, 28, 0, 0, 28, 28); bmp.recycle()
        val input = Array(1) { Array(28) { y -> Array(28) { x -> floatArrayOf(((px[y * 28 + x] and 0xFF) / 255f).let { v -> if (invert) 1f - v else v }) } } }
        val out = Array(1) { FloatArray(classes) }
        return runCatching {
            it.run(input, out)
            out[0].withIndex().sortedByDescending { v -> v.value }.take(k).map { v -> (labels.getOrNull(v.index) ?: "?") to v.value }
        }.getOrDefault(emptyList())
    }
}
