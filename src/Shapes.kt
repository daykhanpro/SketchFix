package com.sketchfix.app

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal object ShapeFix {
    fun dist(a: Offset, b: Offset): Float = hypot(a.x - b.x, a.y - b.y)

    fun segDist(p: Offset, a: Offset, b: Offset): Float {
        val dx = b.x - a.x; val dy = b.y - a.y
        val l2 = dx * dx + dy * dy
        if (l2 == 0f) return dist(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0f, 1f)
        return dist(p, Offset(a.x + t * dx, a.y + t * dy))
    }

    private fun pathLen(p: List<Offset>): Float {
        var s = 0f
        for (i in 1 until p.size) s += dist(p[i - 1], p[i])
        return s
    }

    private fun rdp(p: List<Offset>, eps: Float): List<Offset> {
        if (p.size < 3) return p
        var maxD = 0f; var idx = 0
        for (i in 1 until p.size - 1) {
            val d = segDist(p[i], p.first(), p.last())
            if (d > maxD) { maxD = d; idx = i }
        }
        return if (maxD > eps) rdp(p.subList(0, idx + 1), eps).dropLast(1) + rdp(p.subList(idx, p.size), eps)
        else listOf(p.first(), p.last())
    }

    /** Returns a perfect line / ellipse / circle / triangle / rectangle, or null if not recognized. */
    fun recognize(pts: List<Offset>): List<Offset>? {
        if (pts.size < 8) return null
        val len = pathLen(pts)
        if (len < 40f) return null
        val first = pts.first(); val last = pts.last()
        val gap = dist(first, last)
        if (gap > len * 0.18f) {
            var dev = 0f
            for (p in pts) dev = max(dev, segDist(p, first, last))
            return if (dev < gap * 0.07f) listOf(first, last) else null
        }
        return closed(pts)
    }

    private fun closed(pts: List<Offset>): List<Offset>? {
        val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
        val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
        val w = maxX - minX; val h = maxY - minY
        if (w < 12f || h < 12f) return null
        val cx = (minX + maxX) / 2; val cy = (minY + maxY) / 2
        val a = w / 2; val b = h / 2

        var sum = 0f; var worst = 0f
        for (p in pts) {
            val nx = (p.x - cx) / a; val ny = (p.y - cy) / b
            val d = abs(sqrt(nx * nx + ny * ny) - 1f)
            sum += d; worst = max(worst, d)
        }
        if (sum / pts.size < 0.09f && worst < 0.28f) {
            val round = abs(a - b) / max(a, b) < 0.12f
            val ra = if (round) (a + b) / 2 else a
            val rb = if (round) (a + b) / 2 else b
            return List(73) { i ->
                val t = (i % 72) * (2 * Math.PI / 72)
                Offset(cx + ra * cos(t).toFloat(), cy + rb * sin(t).toFloat())
            }
        }

        val diag = hypot(w, h)
        val ring = pts + pts.first()
        var far = 0; var farD = 0f
        for (i in ring.indices) { val d = dist(ring[i], ring[0]); if (d > farD) { farD = d; far = i } }
        val eps = diag * 0.045f
        val poly = rdp(ring.subList(0, far + 1), eps).dropLast(1) + rdp(ring.subList(far, ring.size), eps)
        val n = poly.size - 1
        if (n !in 3..4) return null
        for (i in 0 until n) if (dist(poly[i], poly[i + 1]) < diag * 0.12f) return null

        if (n == 4) {
            var rect = true
            var axis = true
            for (i in 0 until 4) {
                val p0 = poly[(i + 3) % 4]; val p1 = poly[i]; val p2 = poly[i + 1]
                val v1 = Offset(p0.x - p1.x, p0.y - p1.y); val v2 = Offset(p2.x - p1.x, p2.y - p1.y)
                val c = (v1.x * v2.x + v1.y * v2.y) / (hypot(v1.x, v1.y) * hypot(v2.x, v2.y))
                if (abs(c) > 0.35f) rect = false
                val ex = abs(p2.x - p1.x); val ey = abs(p2.y - p1.y)
                if (min(ex, ey) > 0.2f * max(ex, ey)) axis = false
            }
            if (rect && axis) {
                return listOf(Offset(minX, minY), Offset(maxX, minY), Offset(maxX, maxY), Offset(minX, maxY), Offset(minX, minY))
            }
        }
        return poly.dropLast(1) + poly.first()
    }
}
