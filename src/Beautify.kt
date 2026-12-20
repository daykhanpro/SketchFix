package com.sketchfix.app

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Free-form vectorizer: any hand drawn stroke -> clean lines + smooth Bezier curves.
 * Steps: resample -> smooth -> corner detection -> split -> line test / Schneider Bezier fit
 *        -> snap lines to 0/45/90 deg -> join close endpoints.
 */
internal object Beautify {
    private fun len(v: Offset) = kotlin.math.hypot(v.x, v.y)
    private fun norm(v: Offset): Offset { val l = len(v); return if (l < 1e-6f) Offset(1f, 0f) else Offset(v.x / l, v.y / l) }
    private fun dot(a: Offset, b: Offset) = a.x * b.x + a.y * b.y
    private fun dist(a: Offset, b: Offset) = ShapeFix.dist(a, b)

    private fun pathLen(p: List<Offset>): Float { var s = 0f; for (i in 1 until p.size) s += dist(p[i - 1], p[i]); return s }

    private fun resample(p: List<Offset>, step: Float): List<Offset> {
        val out = arrayListOf(p[0])
        var prev = p[0]; var need = step; var i = 1
        while (i < p.size) {
            val d = dist(prev, p[i])
            if (d >= need && d > 0f) {
                val t = need / d
                val np = Offset(prev.x + (p[i].x - prev.x) * t, prev.y + (p[i].y - prev.y) * t)
                out.add(np); prev = np; need = step
            } else { need -= d; prev = p[i]; i++ }
        }
        if (dist(out.last(), p.last()) > step * 0.3f || out.size < 2) out.add(p.last()) else out[out.lastIndex] = p.last()
        return out
    }

    private fun smooth(p: List<Offset>, closed: Boolean, passes: Int): List<Offset> {
        var q = p
        repeat(passes) {
            val src = q; val n = src.size
            q = List(n) { i ->
                if (!closed && (i == 0 || i == n - 1)) src[i]
                else {
                    val a = src[(i - 1 + n) % n]; val c = src[(i + 1) % n]
                    Offset((a.x + 2 * src[i].x + c.x) / 4, (a.y + 2 * src[i].y + c.y) / 4)
                }
            }
        }
        return q
    }

    private fun corners(p: List<Offset>, closed: Boolean, wi: Int): List<Int> {
        val n = p.size
        val ang = FloatArray(n)
        val range = if (closed) 0 until n else wi until (n - wi)
        for (i in range) {
            val a = p[i] - p[((i - wi) % n + n) % n]
            val b = p[(i + wi) % n] - p[i]
            val la = len(a); val lb = len(b)
            if (la < 1e-3f || lb < 1e-3f) continue
            ang[i] = acos((dot(a, b) / (la * lb)).coerceIn(-1f, 1f)) * 57.29578f
        }
        val res = ArrayList<Int>()
        for (i in range) {
            if (ang[i] < 40f) continue
            var best = true
            for (d in -wi..wi) {
                val j = i + d
                val jj = if (closed) ((j % n) + n) % n else j
                if (jj < 0 || jj >= n || jj == i) continue
                if (ang[jj] > ang[i] || (ang[jj] == ang[i] && d < 0)) { best = false; break }
            }
            if (best) res.add(i)
        }
        return res
    }

    // ---------- cubic Bezier fitting (Schneider) ----------
    private fun bez(b: Array<Offset>, t: Float): Offset {
        val s = 1 - t
        val w0 = s * s * s; val w1 = 3 * s * s * t; val w2 = 3 * s * t * t; val w3 = t * t * t
        return Offset(b[0].x * w0 + b[1].x * w1 + b[2].x * w2 + b[3].x * w3, b[0].y * w0 + b[1].y * w1 + b[2].y * w2 + b[3].y * w3)
    }
    private fun bez1(b: Array<Offset>, t: Float): Offset {
        val s = 1 - t
        return (b[1] - b[0]) * (3 * s * s) + (b[2] - b[1]) * (6 * s * t) + (b[3] - b[2]) * (3 * t * t)
    }
    private fun bez2(b: Array<Offset>, t: Float): Offset {
        val s = 1 - t
        return (b[2] - b[1] * 2f + b[0]) * (6 * s) + (b[3] - b[2] * 2f + b[1]) * (6 * t)
    }

    private fun chordParam(d: List<Offset>, first: Int, last: Int): FloatArray {
        val u = FloatArray(last - first + 1)
        for (i in 1 until u.size) u[i] = u[i - 1] + dist(d[first + i], d[first + i - 1])
        val total = u[u.lastIndex]
        for (i in u.indices) u[i] = if (total > 0f) u[i] / total else i.toFloat() / u.lastIndex
        return u
    }

    private fun generate(d: List<Offset>, first: Int, last: Int, u: FloatArray, t1: Offset, t2: Offset): Array<Offset> {
        val p0 = d[first]; val p3 = d[last]
        var c00 = 0f; var c01 = 0f; var c11 = 0f; var x0 = 0f; var x1 = 0f
        for (i in u.indices) {
            val t = u[i]; val s = 1 - t
            val b0 = s * s * s; val b1 = 3 * s * s * t; val b2 = 3 * s * t * t; val b3 = t * t * t
            val a1 = t1 * b1; val a2 = t2 * b2
            c00 += dot(a1, a1); c01 += dot(a1, a2); c11 += dot(a2, a2)
            val tmp = d[first + i] - (p0 * (b0 + b1) + p3 * (b2 + b3))
            x0 += dot(a1, tmp); x1 += dot(a2, tmp)
        }
        val det = c00 * c11 - c01 * c01
        val seg = dist(p0, p3)
        var al = seg / 3; var ar = seg / 3
        if (abs(det) > 1e-9f) {
            val l = (x0 * c11 - x1 * c01) / det
            val r = (c00 * x1 - c01 * x0) / det
            if (l > 1e-6f * seg && r > 1e-6f * seg) { al = min(l, seg * 1.5f); ar = min(r, seg * 1.5f) }
        }
        return arrayOf(p0, p0 + t1 * al, p3 + t2 * ar, p3)
    }

    private fun maxErr(d: List<Offset>, first: Int, last: Int, b: Array<Offset>, u: FloatArray): Pair<Float, Int> {
        var m = 0f; var idx = (first + last) / 2
        for (i in first + 1 until last) {
            val e = dist(bez(b, u[i - first]), d[i])
            if (e >= m) { m = e; idx = i }
        }
        return Pair(m, idx)
    }

    private fun reparam(d: List<Offset>, first: Int, last: Int, u: FloatArray, b: Array<Offset>): FloatArray =
        FloatArray(u.size) { i ->
            val t = u[i]; val diff = bez(b, t) - d[first + i]
            val q1 = bez1(b, t); val q2 = bez2(b, t)
            val den = dot(q1, q1) + dot(diff, q2)
            if (abs(den) < 1e-9f) t else (t - dot(diff, q1) / den).coerceIn(0f, 1f)
        }

    private fun fitRec(d: List<Offset>, first: Int, last: Int, t1: Offset, t2: Offset, err: Float, res: MutableList<Array<Offset>>) {
        if (last - first == 1) {
            val k = dist(d[first], d[last]) / 3
            res.add(arrayOf(d[first], d[first] + t1 * k, d[last] + t2 * k, d[last])); return
        }
        var u = chordParam(d, first, last)
        var b = generate(d, first, last, u, t1, t2)
        var (maxD, split) = maxErr(d, first, last, b, u)
        if (maxD < err) { res.add(b); return }
        if (maxD < err * 4) {
            for (k in 0 until 4) {
                u = reparam(d, first, last, u, b)
                b = generate(d, first, last, u, t1, t2)
                val r = maxErr(d, first, last, b, u)
                maxD = r.first; split = r.second
                if (maxD < err) { res.add(b); return }
            }
        }
        val c = norm(d[split - 1] - d[split + 1])
        fitRec(d, first, split, t1, c, err, res)
        fitRec(d, split, last, -c, t2, err, res)
    }

    private fun fit(d: List<Offset>, err: Float, tl: Offset? = null, tr: Offset? = null): List<Array<Offset>> {
        val res = ArrayList<Array<Offset>>()
        val n = d.size
        if (n < 2) return res
        val t1 = tl ?: norm(d[min(3, n - 1)] - d[0])
        val t2 = tr ?: norm(d[max(0, n - 4)] - d[n - 1])
        fitRec(d, 0, n - 1, t1, t2, err, res)
        return res
    }

    private fun sample(beziers: List<Array<Offset>>): List<Offset> {
        val out = ArrayList<Offset>()
        for (b in beziers) {
            val approx = dist(b[0], b[1]) + dist(b[1], b[2]) + dist(b[2], b[3])
            val cnt = max(6, (approx / 5f).toInt())
            for (i in (if (out.isEmpty()) 0 else 1)..cnt) out.add(bez(b, i.toFloat() / cnt))
        }
        return out
    }

    // ---------- main entry ----------

    /** Result of vectorizing: dense points (for the helpers) + exact lines/Bezier curves. */
    class Vec(val points: List<Offset>, val segs: List<Seg>)

    private fun bzSeg(b: Array<Offset>) = Seg(b[0], b[1], b[2], b[3])

    fun stroke(input: List<Offset>): List<Offset>? = strokeVec(input)?.points

    fun strokeVec(input: List<Offset>): Vec? {
        if (input.size < 6) return null
        val total = pathLen(input)
        if (total < 30f) return null
        val closed = dist(input.first(), input.last()) < total * 0.1f && total > 80f
        val step = (total / 100f).coerceIn(3f, 9f)
        var pts = resample(input, step)
        if (closed && pts.size > 3) pts = pts.dropLast(1)
        pts = smooth(pts, closed, 2)
        val n = pts.size
        if (n < 8) return null
        val wi = max(2, (max(14f, total * 0.03f).coerceAtMost(34f) / step).roundToInt())
        val cs = corners(pts, closed, wi)
        val tol = (total * 0.012f).coerceIn(2.5f, 7f)
        val errB = tol * 1.5f

        if (closed && cs.isEmpty()) {
            val h = n / 2
            val t0 = norm(pts[1] - pts[n - 1]); val th = norm(pts[h + 1] - pts[h - 1])
            val s0 = pts.subList(0, h + 1)
            val s1 = pts.subList(h, n) + pts[0]
            val b0 = fit(s0, errB, t0, -th)
            val b1 = fit(s1, errB, th, -t0)
            val out = sample(b0) + sample(b1).drop(1)
            return Vec(out + out.first(), (b0 + b1).map { bzSeg(it) })
        }

        // segments between breakpoints
        val segs = ArrayList<List<Offset>>()
        if (closed) {
            val m = cs.size
            for (k in 0 until m) {
                val a = cs[k]; var b = cs[(k + 1) % m]
                if (b <= a) b += n
                segs.add(List(b - a + 1) { pts[(a + it) % n] })
            }
        } else {
            val bp = listOf(0) + cs.filter { it in 1 until n - 1 } + listOf(n - 1)
            for (k in 0 until bp.size - 1) segs.add(pts.subList(bp[k], bp[k + 1] + 1))
        }
        val m = segs.size
        fun endIdx(k: Int) = if (closed) (k + 1) % m else k + 1
        val v = ArrayList<Offset>()
        for (s in segs) v.add(s.first())
        if (!closed) v.add(segs.last().last())

        val isLine = BooleanArray(m) { k ->
            val sp = segs[k]
            sp.size < 4 || sp.maxOf { p -> ShapeFix.segDist(p, sp.first(), sp.last()) } < tol
        }

        // snap straight pieces to 0/45/90 degrees
        for (k in 0 until m) {
            if (!isLine[k] || (closed && k == m - 1)) continue
            val a = v[k]; val b = v[endIdx(k)]
            val ang = atan2(b.y - a.y, b.x - a.x) * 57.29578f
            val snapped = (ang / 45f).roundToInt() * 45f
            if (abs(ang - snapped) < 7f && dist(a, b) > 1f) {
                val r = snapped / 57.29578f
                val u = Offset(cos(r), sin(r))
                v[endIdx(k)] = a + u * dot(b - a, u)
            }
        }

        val out = ArrayList<Offset>()
        val sg = ArrayList<Seg>()
        for (k in 0 until m) {
            val a = v[k]; val b = v[endIdx(k)]
            val piece: List<Offset>
            if (isLine[k]) {
                piece = listOf(a, b)
                sg.add(Seg(a, null, null, b))
            } else {
                val sp = segs[k].toMutableList()
                sp[0] = a; sp[sp.lastIndex] = b
                val bz = fit(sp, errB)
                piece = sample(bz)
                for (q in bz) sg.add(bzSeg(q))
            }
            if (out.isEmpty()) out.addAll(piece) else out.addAll(piece.drop(1))
        }
        if (closed) out.add(out.first())
        return if (out.size >= 2 && sg.isNotEmpty()) Vec(out, sg) else null
    }

    /**
     * Light fit for any polyline (hand drawn stroke, letters ...): keeps corners,
     * turns the rest into cubic curves with ~1 px tolerance. No snapping, no big changes.
     */
    fun fitFree(input: List<Offset>): List<Seg> {
        if (input.size < 2) return emptyList()
        val total = pathLen(input)
        val whole = listOf(Seg(input.first(), null, null, input.last()))
        if (input.size < 4 || total < 6f) return whole
        val step = (total / 80f).coerceIn(2f, 4f)
        var pts = resample(input, step)
        if (pts.size < 4) return whole
        pts = smooth(pts, false, 1)
        val wi = max(3, (max(10f, total * 0.03f).coerceAtMost(24f) / step).roundToInt())
        val cs = corners(pts, false, wi)
        val bp = listOf(0) + cs.filter { it in 1 until pts.size - 1 } + listOf(pts.size - 1)
        val out = ArrayList<Seg>()
        for (k in 0 until bp.size - 1) {
            val sp = pts.subList(bp[k], bp[k + 1] + 1)
            if (sp.size < 2) continue
            for (b in fit(sp, 1.3f)) out.add(bzSeg(b))
        }
        return if (out.isEmpty()) whole else out
    }

    /** Connects endpoints of different strokes that are close to each other. */
    fun joinEnds(strokes: List<InkStroke>, r: Float = 16f): List<InkStroke> {
        val pts = strokes.map { it.points.toMutableList() }
        for (i in pts.indices) for (j in i + 1 until pts.size) {
            if (pts[i].size < 2 || pts[j].size < 2) continue
            for (ei in listOf(0, pts[i].lastIndex)) for (ej in listOf(0, pts[j].lastIndex)) {
                val a = pts[i][ei]; val b = pts[j][ej]
                if (dist(a, b) in 0.01f..r) { val mid = (a + b) / 2f; pts[i][ei] = mid; pts[j][ej] = mid }
            }
        }
        return strokes.mapIndexed { k, s ->
            val np = pts[k]
            val sg = s.segs
            if (np.size < 2 || sg == null || sg.isEmpty()) InkStroke(np, s.color, s.width)
            else {
                val ns = sg.toMutableList()
                val ds = np.first() - sg.first().a
                val f = ns[0]
                ns[0] = Seg(np.first(), f.c1?.let { it + ds }, f.c2, f.b)
                val de = np.last() - sg.last().b
                val l = ns[ns.lastIndex]
                ns[ns.lastIndex] = Seg(l.a, l.c1, l.c2?.let { it + de }, np.last())
                InkStroke(np, s.color, s.width, ns)
            }
        }
    }
}
