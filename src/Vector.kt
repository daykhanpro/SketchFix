package com.sketchfix.app

import android.graphics.Path as NativePath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * One piece of a vector path: a straight line (c1 == null) or a cubic Bezier curve.
 * a = start point, b = end point. Pieces of one stroke are connected (next.a == prev.b).
 */
internal class Seg(val a: Offset, val c1: Offset?, val c2: Offset?, val b: Offset)

/**
 * A stroke. `points` = dense polyline (used by the smoothing / recognition helpers).
 * `segs` = exact vector description (lines + cubic curves). When `segs` is null the
 * vector form is fitted from `points` on first use (`vec`).
 * Never call copy(points = ...): use withPoints(...) so that old `segs` are not kept by mistake.
 */
internal data class InkStroke(
    val points: List<Offset>,
    val color: Int,
    val width: Float,
    val segs: List<Seg>? = null,
    /** Inner colour (ARGB). 0 = no fill. */
    val fill: Int = 0,
    /** Second gradient colour (ARGB). 0 = solid fill, otherwise linear gradient fill -> fill2. */
    val fill2: Int = 0,
    /** Gradient direction in degrees (0 = left to right, 90 = top to bottom). */
    val gradAngle: Float = 0f,
    /** Group id (0 = not grouped). Strokes with the same id move / rotate / scale together. */
    val group: Int = 0,
    /** Hidden layers are not drawn, not exported and cannot be hit. */
    val hidden: Boolean = false
) {
    val vec: List<Seg> by lazy { segs ?: Beautify.fitFree(points) }
    val path: Path by lazy { segsToPath(vec) }
}

internal fun InkStroke.withPoints(p: List<Offset>, s: List<Seg>? = null): InkStroke =
    InkStroke(p, color, width, s, fill, fill2, gradAngle, group, hidden)

/** Same stroke with a new vector description (used by the node editor). */
internal fun InkStroke.withSegs(s: List<Seg>): InkStroke =
    InkStroke(sampleSegs(s), color, width, s, fill, fill2, gradAngle, group, hidden)

/** Same stroke with a new fill / gradient. */
internal fun InkStroke.withFill(f1: Int, f2: Int, angle: Float): InkStroke =
    InkStroke(points, color, width, segs, f1, f2, angle, group, hidden)

internal fun segsToPath(segs: List<Seg>): Path {
    val p = Path()
    if (segs.isEmpty()) return p
    p.moveTo(segs[0].a.x, segs[0].a.y)
    for (s in segs) {
        val c1 = s.c1
        val c2 = s.c2
        if (c1 == null || c2 == null) p.lineTo(s.b.x, s.b.y)
        else p.cubicTo(c1.x, c1.y, c2.x, c2.y, s.b.x, s.b.y)
    }
    return p
}

internal fun segsToNative(segs: List<Seg>): NativePath {
    val p = NativePath()
    if (segs.isEmpty()) return p
    p.moveTo(segs[0].a.x, segs[0].a.y)
    for (s in segs) {
        val c1 = s.c1
        val c2 = s.c2
        if (c1 == null || c2 == null) p.lineTo(s.b.x, s.b.y)
        else p.cubicTo(c1.x, c1.y, c2.x, c2.y, s.b.x, s.b.y)
    }
    return p
}

/** Short decimal text for SVG (always a dot, max 2 decimals). */
internal fun num(v: Float): String = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

/** SVG path data: M, L and C commands. */
internal fun segsToSvg(segs: List<Seg>): String {
    if (segs.isEmpty()) return ""
    val sb = StringBuilder()
    sb.append('M').append(num(segs[0].a.x)).append(' ').append(num(segs[0].a.y))
    for (s in segs) {
        val c1 = s.c1
        val c2 = s.c2
        if (c1 == null || c2 == null) {
            sb.append(" L").append(num(s.b.x)).append(' ').append(num(s.b.y))
        } else {
            sb.append(" C").append(num(c1.x)).append(' ').append(num(c1.y)).append(' ')
                .append(num(c2.x)).append(' ').append(num(c2.y)).append(' ')
                .append(num(s.b.x)).append(' ').append(num(s.b.y))
        }
    }
    val f = segs.first().a
    val l = segs.last().b
    if (segs.size > 1 && hypot(f.x - l.x, f.y - l.y) < 0.5f) sb.append(" Z")
    return sb.toString()
}

/** Exact vector form of a recognized shape: line, ellipse (4 curves) or polygon. */
internal fun segsFromShape(r: List<Offset>): List<Seg> {
    if (r.size < 2) return emptyList()
    if (r.size >= 60) {
        val minX = r.minOf { it.x }; val maxX = r.maxOf { it.x }
        val minY = r.minOf { it.y }; val maxY = r.maxOf { it.y }
        val cx = (minX + maxX) / 2f; val cy = (minY + maxY) / 2f
        val rx = (maxX - minX) / 2f; val ry = (maxY - minY) / 2f
        val k = 0.5522847f
        val e = Offset(cx + rx, cy)
        val s = Offset(cx, cy + ry)
        val w = Offset(cx - rx, cy)
        val n = Offset(cx, cy - ry)
        return listOf(
            Seg(e, Offset(cx + rx, cy + k * ry), Offset(cx + k * rx, cy + ry), s),
            Seg(s, Offset(cx - k * rx, cy + ry), Offset(cx - rx, cy + k * ry), w),
            Seg(w, Offset(cx - rx, cy - k * ry), Offset(cx - k * rx, cy - ry), n),
            Seg(n, Offset(cx + k * rx, cy - ry), Offset(cx + rx, cy - k * ry), e)
        )
    }
    return (0 until r.size - 1).map { Seg(r[it], null, null, r[it + 1]) }
}

/** Text form used in the save file (no spaces). */
internal fun encodeSegs(segs: List<Seg>): String = segs.joinToString("|") { s ->
    val c1 = s.c1
    val c2 = s.c2
    if (c1 == null || c2 == null) "L,${s.a.x},${s.a.y},${s.b.x},${s.b.y}"
    else "C,${s.a.x},${s.a.y},${c1.x},${c1.y},${c2.x},${c2.y},${s.b.x},${s.b.y}"
}

internal fun decodeSegs(t: String): List<Seg> = t.split("|").map { part ->
    val f = part.split(",")
    if (f[0] == "L") Seg(Offset(f[1].toFloat(), f[2].toFloat()), null, null, Offset(f[3].toFloat(), f[4].toFloat()))
    else Seg(
        Offset(f[1].toFloat(), f[2].toFloat()),
        Offset(f[3].toFloat(), f[4].toFloat()),
        Offset(f[5].toFloat(), f[6].toFloat()),
        Offset(f[7].toFloat(), f[8].toFloat())
    )
}


// ---------------------------------------------------------------- fill / gradient

/** Start and end point of the gradient line for a stroke (user space). */
internal fun gradLine(segs: List<Seg>, angleDeg: Float): Pair<Offset, Offset> {
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    fun add(o: Offset?) {
        if (o == null) return
        if (o.x < minX) minX = o.x; if (o.x > maxX) maxX = o.x
        if (o.y < minY) minY = o.y; if (o.y > maxY) maxY = o.y
    }
    for (s in segs) { add(s.a); add(s.b); add(s.c1); add(s.c2) }
    if (minX > maxX) return Offset.Zero to Offset(1f, 0f)
    val cx = (minX + maxX) / 2f; val cy = (minY + maxY) / 2f
    val rad = Math.toRadians(angleDeg.toDouble())
    val dx = cos(rad).toFloat(); val dy = sin(rad).toFloat()
    val r = max(1f, (abs((maxX - minX) * dx) + abs((maxY - minY) * dy)) / 2f)
    return Offset(cx - dx * r, cy - dy * r) to Offset(cx + dx * r, cy + dy * r)
}

// ---------------------------------------------------------------- node editor geometry

private fun lerp(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

private fun cubicAt(s: Seg, t: Float): Offset {
    val c1 = s.c1 ?: return lerp(s.a, s.b, t)
    val c2 = s.c2 ?: return lerp(s.a, s.b, t)
    val u = 1f - t
    val x = u * u * u * s.a.x + 3 * u * u * t * c1.x + 3 * u * t * t * c2.x + t * t * t * s.b.x
    val y = u * u * u * s.a.y + 3 * u * u * t * c1.y + 3 * u * t * t * c2.y + t * t * t * s.b.y
    return Offset(x, y)
}

/** Dense polyline of a vector path (lines + sampled curves). */
internal fun sampleSegs(segs: List<Seg>): List<Offset> {
    if (segs.isEmpty()) return emptyList()
    val out = ArrayList<Offset>()
    out.add(segs[0].a)
    for (s in segs) {
        if (s.c1 == null || s.c2 == null) out.add(s.b)
        else for (i in 1..16) out.add(cubicAt(s, i / 16f))
    }
    return out
}

/** A path is closed when its last point lies on its first point. */
internal fun isClosedSegs(segs: List<Seg>): Boolean =
    segs.size > 1 && hypot(segs.first().a.x - segs.last().b.x, segs.first().a.y - segs.last().b.y) < 0.5f

/** Anchor k (0..segs.size): segs[k].a, the last one is segs.last().b. */
internal fun anchorAt(segs: List<Seg>, k: Int): Offset = if (k < segs.size) segs[k].a else segs.last().b

internal fun anchorCount(segs: List<Seg>): Int = segs.size + 1

/** Curve handle: segment index + 1 (c1) or 2 (c2) + position. */
internal class Handle(val seg: Int, val which: Int, val pos: Offset)

/** Handles shown for the selected anchor: c2 of the segment before it and c1 of the segment after it. */
internal fun handlesOf(segs: List<Seg>, k: Int): List<Handle> {
    val out = ArrayList<Handle>()
    val closed = isClosedSegs(segs)
    val n = segs.size
    val ks = if (closed && (k == 0 || k == n)) listOf(0, n) else listOf(k)
    for (g in ks) {
        if (g > 0) segs[g - 1].c2?.let { out.add(Handle(g - 1, 2, it)) }
        if (g < n) segs[g].c1?.let { out.add(Handle(g, 1, it)) }
    }
    return out
}

/** Move anchor k (with the handles next to it) by d. A closed path keeps its first and last point together. */
internal fun moveAnchor(segs: List<Seg>, k: Int, d: Offset): List<Seg> {
    val n = segs.size
    val m = segs.toMutableList()
    val group = if (isClosedSegs(segs) && (k == 0 || k == n)) listOf(0, n) else listOf(k)
    for (g in group) {
        if (g < n) { val s = m[g]; m[g] = Seg(s.a + d, s.c1?.let { it + d }, s.c2, s.b) }
        if (g > 0) { val s = m[g - 1]; m[g - 1] = Seg(s.a, s.c1, s.c2?.let { it + d }, s.b + d) }
    }
    return m
}

/** Move one curve handle by d. */
internal fun moveHandle(segs: List<Seg>, seg: Int, which: Int, d: Offset): List<Seg> {
    val m = segs.toMutableList()
    val s = m[seg]
    m[seg] = if (which == 1) Seg(s.a, s.c1?.let { it + d }, s.c2, s.b) else Seg(s.a, s.c1, s.c2?.let { it + d }, s.b)
    return m
}

/** Closest point of the path to p: segment index, parameter t and distance. */
internal class Nearest(val seg: Int, val t: Float, val dist: Float)

internal fun nearestOnSegs(segs: List<Seg>, p: Offset): Nearest? {
    var best: Nearest? = null
    for ((i, s) in segs.withIndex()) {
        val steps = if (s.c1 == null || s.c2 == null) 1 else 32
        var prev = cubicAt(s, 0f)
        for (j in 1..steps) {
            val cur = cubicAt(s, j / steps.toFloat())
            val dx = cur.x - prev.x; val dy = cur.y - prev.y
            val l2 = dx * dx + dy * dy
            val u = if (l2 == 0f) 0f else (((p.x - prev.x) * dx + (p.y - prev.y) * dy) / l2).coerceIn(0f, 1f)
            val q = Offset(prev.x + dx * u, prev.y + dy * u)
            val d = hypot(p.x - q.x, p.y - q.y)
            if (best == null || d < best.dist) best = Nearest(i, (j - 1 + u) / steps, d)
            prev = cur
        }
    }
    return best
}

/** Split segment `i` at parameter t. The new anchor has index i + 1. */
internal fun insertNode(segs: List<Seg>, i: Int, t: Float): List<Seg> {
    val s = segs[i]
    val c1 = s.c1
    val c2 = s.c2
    val parts: List<Seg> = if (c1 == null || c2 == null) {
        val m = lerp(s.a, s.b, t)
        listOf(Seg(s.a, null, null, m), Seg(m, null, null, s.b))
    } else {
        val p01 = lerp(s.a, c1, t); val p12 = lerp(c1, c2, t); val p23 = lerp(c2, s.b, t)
        val p012 = lerp(p01, p12, t); val p123 = lerp(p12, p23, t)
        val m = lerp(p012, p123, t)
        listOf(Seg(s.a, p01, p012, m), Seg(m, p123, p23, s.b))
    }
    return segs.subList(0, i) + parts + segs.subList(i + 1, segs.size)
}

private fun mergeSegs(p: Seg, q: Seg): Seg =
    if (p.c1 == null && q.c1 == null) Seg(p.a, null, null, q.b)
    else Seg(p.a, p.c1 ?: p.a, q.c2 ?: q.b, q.b)

/** Remove anchor k. Returns null when too few points would be left. */
internal fun deleteNode(segs: List<Seg>, k: Int): List<Seg>? {
    val n = segs.size
    if (n < 2) return null
    val closed = isClosedSegs(segs)
    return when {
        closed && (k == 0 || k == n) -> segs.subList(1, n - 1) + mergeSegs(segs[n - 1], segs[0])
        k == 0 -> segs.subList(1, n)
        k == n -> segs.subList(0, n - 1)
        else -> segs.subList(0, k - 1) + mergeSegs(segs[k - 1], segs[k]) + segs.subList(k + 1, n)
    }
}

/** Is p inside the polygon (used to select filled shapes by tapping inside)? */
internal fun pointInPoly(p: Offset, poly: List<Offset>): Boolean {
    var inside = false
    var j = poly.lastIndex
    for (i in poly.indices) {
        val a = poly[i]; val b = poly[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}


// ---------------------------------------------------------------- layers / object operations

internal fun InkStroke.withGroup(g: Int): InkStroke = InkStroke(points, color, width, segs, fill, fill2, gradAngle, g, hidden)

internal fun InkStroke.withHidden(h: Boolean): InkStroke = InkStroke(points, color, width, segs, fill, fill2, gradAngle, group, h)

/** Applies a point transform (move / rotate / scale) to the whole stroke. dAngle rotates the gradient too. */
internal fun InkStroke.transformed(f: (Offset) -> Offset, dAngle: Float = 0f): InkStroke {
    val ns = vec.map { Seg(f(it.a), it.c1?.let(f), it.c2?.let(f), f(it.b)) }
    val ang = (((gradAngle + dAngle) % 360f) + 360f) % 360f
    return InkStroke(points.map(f), color, width, ns, fill, fill2, ang, group, hidden)
}

/** Bounding box of the strokes (curves sampled, half the line width added). */
internal fun boundsOf(list: List<InkStroke>): Rect? {
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    var any = false
    for (st in list) {
        val hw = st.width / 2f
        for (p in sampleSegs(st.vec)) {
            any = true
            if (p.x - hw < minX) minX = p.x - hw
            if (p.y - hw < minY) minY = p.y - hw
            if (p.x + hw > maxX) maxX = p.x + hw
            if (p.y + hw > maxY) maxY = p.y + hw
        }
    }
    return if (any) Rect(minX, minY, maxX, maxY) else null
}
