package com.sketchfix.app

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal enum class HarpMode { UPPER, LOWER, DIGIT }

/**
 * Letter recognizer + handwriting beautifier (offline, no model files).
 *
 *  1. group strokes into glyphs (x-overlap)            -> group()
 *  2. split small marks (dots, caron, cedilla)          -> splitMarks()
 *  3. recognize the base glyph: point-cloud matching
 *     ($P style, order/direction independent) against
 *     skeleton templates, tolerant to slant (shear)     -> recognize()
 *  4. Turkmen letters from base + mark (A+dots=Ä ...)   -> resolveLabel()
 *  5. fit the template skeleton onto the user's glyph
 *     (same slant, same box) and pull the user's own
 *     points toward it by `alpha`, then smooth          -> pull()
 *     alpha ~0.5 keeps the handwriting style, 1.0 = clean letter
 *  6. clean marks are redrawn; letters on a line get
 *     the same baseline / height                        -> makeMarks(), alignLines()
 */
internal object LetterAI {
    private const val N = 48
    private const val REJECT = 2.5f
    private val SHEARS = floatArrayOf(-0.25f, 0f, 0.25f)

    private fun dist(a: Offset, b: Offset): Float = hypot(a.x - b.x, a.y - b.y)
    private fun pathLen(p: List<Offset>): Float { var s = 0f; for (i in 1 until p.size) s += dist(p[i - 1], p[i]); return s }

    private class Tpl(val key: String, val strokes: List<List<Offset>>, val cloud: List<Offset>, val expected: Int)
    private class Rec(val key: String, val shear: Float, val score: Float)
    private class Split(val base: List<List<Offset>>, val above: List<List<Offset>>, val below: List<List<Offset>>)
    private enum class MarkKind { NONE, DOT, DOTS2, CARON, ACUTE, CEDILLA }
    private class Glyph(
        var out: List<List<Offset>>, var bx0: Float, var bx1: Float, var by0: Float, var by1: Float,
        val label: String, val color: Int, val width: Float, val ok: Boolean
    )

    // ---------- templates ----------
    private fun parseGlyph(s: String): List<List<Offset>> = s.split(";").map { st ->
        st.trim().split(" ").map { xy ->
            val p = xy.split(",")
            Offset(p[0].toFloat(), p[1].toFloat())
        }
    }

    private fun build(src: Map<String, String>): List<Tpl> = src.map { (k, v) ->
        val st = parseGlyph(v)
        Tpl(k, st, normCloud(st, 0f) ?: emptyList(), st.size)
    }

    private val upper: List<Tpl> by lazy { build(GlyphData.UPPER) }
    private val lower: List<Tpl> by lazy { build(GlyphData.LOWER) }
    private val digit: List<Tpl> by lazy { build(GlyphData.DIGIT) }

    // ---------- point cloud ----------
    private fun resampleStroke(p: List<Offset>, n: Int): List<Offset> {
        if (p.isEmpty()) return emptyList()
        if (p.size < 2) return List(n) { p[0] }
        val cum = FloatArray(p.size)
        for (i in 1 until p.size) cum[i] = cum[i - 1] + dist(p[i - 1], p[i])
        val tot = cum[p.size - 1]
        if (tot <= 0f) return List(n) { p[0] }
        val out = ArrayList<Offset>(n)
        var j = 0
        for (k in 0 until n) {
            val t = if (n == 1) 0f else tot * k / (n - 1)
            while (j < p.size - 2 && cum[j + 1] < t) j++
            val seg = cum[j + 1] - cum[j]
            val u = if (seg <= 0f) 0f else ((t - cum[j]) / seg).coerceIn(0f, 1f)
            out.add(Offset(p[j].x + (p[j + 1].x - p[j].x) * u, p[j].y + (p[j + 1].y - p[j].y) * u))
        }
        return out
    }

    private fun resampleStep(p: List<Offset>, step: Float): List<Offset> {
        val n = max(8, (pathLen(p) / max(step, 0.5f)).toInt() + 1)
        return resampleStroke(p, n)
    }

    /** Shear -> N points spread over the strokes -> centre + scale -> mild aspect stretch. */
    private fun normCloud(strokes: List<List<Offset>>, shear: Float): List<Offset>? {
        if (strokes.isEmpty() || strokes.size > 16) return null
        val ss = strokes.map { s -> s.map { Offset(it.x - shear * it.y, it.y) } }
        val lens = ss.map { pathLen(it) }
        val tot = lens.sum()
        if (tot <= 1e-3f) return null
        val cnt = IntArray(ss.size) { max(2, (N * lens[it] / tot).roundToInt()) }
        var sum = cnt.sum()
        while (sum > N) {
            var bi = 0
            for (i in cnt.indices) if (cnt[i] > cnt[bi]) bi = i
            if (cnt[bi] <= 2) break
            cnt[bi]--; sum--
        }
        while (sum < N) {
            var bi = 0
            for (i in cnt.indices) if (lens[i] / cnt[i] > lens[bi] / cnt[bi]) bi = i
            cnt[bi]++; sum++
        }
        if (sum != N) return null
        val pts = ArrayList<Offset>(N)
        for (i in ss.indices) pts.addAll(resampleStroke(ss[i], cnt[i]))
        if (pts.size != N) return null
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        for (p in pts) { minX = min(minX, p.x); maxX = max(maxX, p.x); minY = min(minY, p.y); maxY = max(maxY, p.y) }
        val sc = max(maxX - minX, maxY - minY)
        if (sc < 1e-3f) return null
        val cx = (minX + maxX) / 2; val cy = (minY + maxY) / 2
        var c = pts.map { Offset((it.x - cx) / sc, (it.y - cy) / sc) }
        val w = (maxX - minX) / sc; val h = (maxY - minY) / sc
        if (w > 0.02f && h > 0.02f && min(w, h) / max(w, h) > 0.25f) {
            val sx = if (w < h) (1f / w).pow(0.8f) else 1f
            val sy = if (h < w) (1f / h).pow(0.8f) else 1f
            c = c.map { Offset(it.x * sx, it.y * sy) }
        }
        return c
    }

    private fun cloudDist(a: List<Offset>, b: List<Offset>, start: Int): Float {
        val n = a.size
        val matched = BooleanArray(n)
        var s = 0f
        var i = start
        do {
            var mn = Float.MAX_VALUE; var idx = 0
            for (j in 0 until n) if (!matched[j]) { val d = dist(a[i], b[j]); if (d < mn) { mn = d; idx = j } }
            matched[idx] = true
            val w = 1f - ((i - start + n) % n).toFloat() / n
            s += w * mn
            i = (i + 1) % n
        } while (i != start)
        return s
    }

    private fun greedy(a: List<Offset>, b: List<Offset>): Float {
        val step = max(1, sqrt(a.size.toFloat()).toInt())
        var mn = Float.MAX_VALUE
        var i = 0
        while (i < a.size) {
            mn = min(mn, min(cloudDist(a, b, i), cloudDist(b, a, i)))
            i += step
        }
        return mn
    }

    private fun strokePenalty(n: Int, expected: Int): Float =
        if (n < expected) 0.03f * (expected - n) else if (n > expected + 1) 0.03f * (n - expected - 1) else 0f

    private fun recognize(strokes: List<List<Offset>>, tpls: List<Tpl>): Rec? {
        var best: Rec? = null
        for (sh in SHEARS) {
            val c = normCloud(strokes, sh) ?: continue
            for (t in tpls) {
                if (t.cloud.size != c.size) continue
                val sc = greedy(c, t.cloud) + strokePenalty(strokes.size, t.expected)
                val b = best
                if (b == null || sc < b.score) best = Rec(t.key, sh, sc)
            }
        }
        return best
    }

    /** Fine slant estimate around the coarse one (only for the winning template). */
    private fun refineShear(strokes: List<List<Offset>>, tpl: Tpl, coarse: Float): Float {
        var bestS = coarse
        var bestD = Float.MAX_VALUE
        for (s in floatArrayOf(coarse - 0.125f, coarse, coarse + 0.125f)) {
            val c = normCloud(strokes, s) ?: continue
            if (c.size != tpl.cloud.size) continue
            val d = greedy(c, tpl.cloud)
            if (d < bestD) { bestD = d; bestS = s }
        }
        return bestS
    }

    // ---------- grouping and marks ----------
    private fun group(strokes: List<InkStroke>): List<List<InkStroke>> {
        val n = strokes.size
        if (n == 0) return emptyList()
        val x0 = FloatArray(n); val x1 = FloatArray(n); val y0 = FloatArray(n); val y1 = FloatArray(n)
        for (i in 0 until n) {
            val pts = strokes[i].points
            if (pts.isEmpty()) continue
            x0[i] = pts.minOf { it.x }; x1[i] = pts.maxOf { it.x }
            y0[i] = pts.minOf { it.y }; y1[i] = pts.maxOf { it.y }
        }
        val parent = IntArray(n) { it }
        fun find(a: Int): Int { var r = a; while (parent[r] != r) r = parent[r]; return r }
        for (i in 0 until n) for (j in i + 1 until n) {
            val ref = max(max(y1[i] - y0[i], y1[j] - y0[j]), max(x1[i] - x0[i], x1[j] - x0[j]))
            val margin = max(4f, 0.1f * ref)
            val gx = max(x0[i], x0[j]) - min(x1[i], x1[j])
            val gy = max(y0[i], y0[j]) - min(y1[i], y1[j])
            if (gx <= margin && gy <= 0.45f * ref + margin) {
                val a = find(i); val b = find(j)
                if (a != b) parent[b] = a
            }
        }
        val map = LinkedHashMap<Int, MutableList<InkStroke>>()
        for (i in 0 until n) map.getOrPut(find(i)) { mutableListOf() }.add(strokes[i])
        return map.values.sortedBy { g -> g.minOf { s -> if (s.points.isEmpty()) 0f else s.points.minOf { it.x } } }
    }

    private fun bbox(strokes: List<List<Offset>>): FloatArray {
        var a = Float.MAX_VALUE; var b = -Float.MAX_VALUE; var c = Float.MAX_VALUE; var d = -Float.MAX_VALUE
        for (s in strokes) for (p in s) { a = min(a, p.x); b = max(b, p.x); c = min(c, p.y); d = max(d, p.y) }
        if (a > b) return floatArrayOf(0f, 0f, 0f, 0f)
        return floatArrayOf(a, b, c, d)
    }

    private fun splitMarks(strokes: List<List<Offset>>): Split {
        if (strokes.size < 2) return Split(strokes, emptyList(), emptyList())
        val lens = strokes.map { pathLen(it) }
        val longest = lens.maxOrNull() ?: 0f
        val big = ArrayList<List<Offset>>()
        val small = ArrayList<List<Offset>>()
        for (i in strokes.indices) if (lens[i] < 0.3f * longest) small.add(strokes[i]) else big.add(strokes[i])
        if (small.isEmpty() || big.isEmpty()) return Split(strokes, emptyList(), emptyList())
        val bb = bbox(big)
        val bh = max(bb[3] - bb[2], 1f)
        val above = ArrayList<List<Offset>>(); val below = ArrayList<List<Offset>>()
        for (s in small) {
            val cy = (s.minOf { it.y } + s.maxOf { it.y }) / 2
            if (cy < bb[2] + 0.08f * bh) above.add(s)
            else if (cy > bb[3] - 0.08f * bh) below.add(s)
            else big.add(s)
        }
        return Split(big, above, below)
    }

    private fun resolveLabel(key: String, mode: HarpMode, nAbove: Int, nBelow: Int): Pair<String, MarkKind> {
        if (mode == HarpMode.UPPER) {
            if (nAbove > 0) when (key) {
                "A" -> return Pair("Ä", MarkKind.DOTS2)
                "O" -> return Pair("Ö", MarkKind.DOTS2)
                "U" -> return Pair("Ü", MarkKind.DOTS2)
                "N" -> return Pair("Ň", MarkKind.CARON)
                "Z" -> return Pair("Ž", MarkKind.CARON)
                "Y" -> return Pair("Ý", MarkKind.ACUTE)
            }
            if (nBelow > 0) when (key) {
                "C" -> return Pair("Ç", MarkKind.CEDILLA)
                "S" -> return Pair("Ş", MarkKind.CEDILLA)
            }
        } else if (mode == HarpMode.LOWER) {
            if (nAbove > 0) when (key) {
                "a" -> return Pair("ä", MarkKind.DOTS2)
                "o" -> return Pair("ö", MarkKind.DOTS2)
                "u" -> return Pair("ü", MarkKind.DOTS2)
                "n" -> return Pair("ň", MarkKind.CARON)
                "z" -> return Pair("ž", MarkKind.CARON)
                "y" -> return Pair("ý", MarkKind.ACUTE)
                "l" -> return Pair("i", MarkKind.DOT)
                "j" -> return Pair("j", MarkKind.DOT)
            }
            if (nBelow > 0) when (key) {
                "c" -> return Pair("ç", MarkKind.CEDILLA)
                "s" -> return Pair("ş", MarkKind.CEDILLA)
            }
        }
        return Pair(key, MarkKind.NONE)
    }

    private fun dot(x: Float, y: Float): List<Offset> = listOf(Offset(x, y), Offset(x + 0.5f, y))

    /** Clean replacement marks placed relative to the (beautified) base glyph box. */
    private fun makeMarks(kind: MarkKind, bb: FloatArray): List<List<Offset>> {
        val w = bb[1] - bb[0]; val h = max(bb[3] - bb[2], 1f)
        val cx = (bb[0] + bb[1]) / 2
        val u = max(w, h * 0.5f)
        val top = bb[2]; val bot = bb[3]
        return when (kind) {
            MarkKind.DOT -> listOf(dot(cx, top - 0.2f * h))
            MarkKind.DOTS2 -> listOf(dot(cx - 0.2f * u, top - 0.2f * h), dot(cx + 0.2f * u, top - 0.2f * h))
            MarkKind.CARON -> listOf(listOf(
                Offset(cx - 0.18f * u, top - 0.32f * h), Offset(cx, top - 0.18f * h), Offset(cx + 0.18f * u, top - 0.32f * h)))
            MarkKind.ACUTE -> listOf(listOf(Offset(cx - 0.02f * u, top - 0.14f * h), Offset(cx + 0.2f * u, top - 0.32f * h)))
            MarkKind.CEDILLA -> listOf(listOf(
                Offset(cx, bot - 0.02f * h), Offset(cx + 0.12f * u, bot + 0.08f * h),
                Offset(cx + 0.06f * u, bot + 0.17f * h), Offset(cx - 0.1f * u, bot + 0.2f * h)))
            MarkKind.NONE -> emptyList()
        }
    }

    // ---------- beautifier ----------
    private fun smooth(p: List<Offset>, passes: Int): List<Offset> {
        var q = p
        repeat(passes) {
            val src = q
            if (src.size >= 3) q = List(src.size) { i ->
                if (i == 0 || i == src.size - 1) src[i]
                else Offset((src[i - 1].x + 2f * src[i].x + src[i + 1].x) / 4f, (src[i - 1].y + 2f * src[i].y + src[i + 1].y) / 4f)
            }
        }
        return q
    }

    private fun nearest(p: Offset, polys: List<List<Offset>>): Pair<Float, Offset> {
        var bd = Float.MAX_VALUE
        var bq = p
        for (poly in polys) for (i in 1 until poly.size) {
            val a = poly[i - 1]; val b = poly[i]
            val dx = b.x - a.x; val dy = b.y - a.y
            val l2 = dx * dx + dy * dy
            val t = if (l2 <= 0f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0f, 1f)
            val q = Offset(a.x + t * dx, a.y + t * dy)
            val d = dist(p, q)
            if (d < bd) { bd = d; bq = q }
        }
        return Pair(bd, bq)
    }

    /** Template skeleton placed on the user's glyph: same box, same slant. */
    private fun target(strokes: List<List<Offset>>, tpl: Tpl, shear: Float): List<List<Offset>> {
        var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (s in strokes) for (p in s) {
            val x = p.x - shear * p.y
            x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, p.y); y1 = max(y1, p.y)
        }
        var a0 = Float.MAX_VALUE; var a1 = -Float.MAX_VALUE; var b0 = Float.MAX_VALUE; var b1 = -Float.MAX_VALUE
        for (s in tpl.strokes) for (p in s) { a0 = min(a0, p.x); a1 = max(a1, p.x); b0 = min(b0, p.y); b1 = max(b1, p.y) }
        val tw = a1 - a0; val th = b1 - b0
        return tpl.strokes.map { s ->
            s.map { p ->
                val x = if (tw < 1e-3f) (x0 + x1) / 2 else x0 + (p.x - a0) / tw * (x1 - x0)
                val y = if (th < 1e-3f) (y0 + y1) / 2 else y0 + (p.y - b0) / th * (y1 - y0)
                Offset(x + shear * y, y)
            }
        }
    }

    /** alpha = 0: only smoothing (own style). alpha = 1: points land on the clean letter. */
    private fun pull(strokes: List<List<Offset>>, tpl: Tpl, shear: Float, alpha: Float): List<List<Offset>> {
        val tg = target(strokes, tpl, shear)
        val bb = bbox(strokes)
        val size = max(max(bb[1] - bb[0], bb[3] - bb[2]), 1f)
        return strokes.map { s ->
            val d = smooth(resampleStep(s, size / 40f), 2)
            val r = d.map { p ->
                val (dd, q) = nearest(p, tg)
                val a = alpha * (if (dd < 0.3f * size) 1f else 0.3f)
                Offset(p.x + (q.x - p.x) * a, p.y + (q.y - p.y) * a)
            }
            smooth(r, 4)
        }
    }

    private fun alignLines(glyphs: List<Glyph>, mode: HarpMode) {
        val rec = glyphs.filter { it.ok }
        if (rec.size < 2) return
        val sorted = rec.sortedBy { (it.by0 + it.by1) / 2 }
        val medH = sorted.map { it.by1 - it.by0 }.sorted()[sorted.size / 2]
        val lines = ArrayList<MutableList<Glyph>>()
        for (g in sorted) {
            val cy = (g.by0 + g.by1) / 2
            val cur = lines.lastOrNull()
            if (cur != null && abs(cy - cur.map { (it.by0 + it.by1) / 2 }.average().toFloat()) < 0.7f * medH) cur.add(g)
            else lines.add(mutableListOf(g))
        }
        for (line in lines) {
            val descenders = "gjpqyý"
            val ref = if (mode == HarpMode.LOWER) line.filter { descenders.indexOf(it.label[0]) < 0 } else line
            if (ref.isEmpty()) continue
            val hm = ref.map { it.by1 - it.by0 }.sorted()[ref.size / 2]
            val bm = ref.map { it.by1 }.sorted()[ref.size / 2]
            for (g in line) {
                if (mode == HarpMode.LOWER && descenders.indexOf(g.label[0]) >= 0) continue
                val h = max(g.by1 - g.by0, 1f)
                val f = if (mode == HarpMode.LOWER) 1f else (hm / h).coerceIn(0.75f, 1.35f)
                val cx = (g.bx0 + g.bx1) / 2; val base = g.by1; val dy = bm - g.by1
                g.out = g.out.map { s -> s.map { Offset(cx + (it.x - cx) * f, base + (it.y - base) * f + dy) } }
                g.bx0 = cx + (g.bx0 - cx) * f; g.bx1 = cx + (g.bx1 - cx) * f
                g.by0 = base + (g.by0 - base) * f + dy; g.by1 = base + dy
            }
        }
    }

    /**
     * Main entry. Returns the new strokes and the recognized text ("" if nothing was recognized).
     * alpha 0..1 = how strongly the letters are pulled toward the clean template.
     */
    fun beautifyAll(strokes: List<InkStroke>, mode: HarpMode, alpha: Float, align: Boolean): Pair<List<InkStroke>, String> {
        val tpls = when (mode) { HarpMode.UPPER -> upper; HarpMode.LOWER -> lower; HarpMode.DIGIT -> digit }
        val glyphs = ArrayList<Glyph>()
        var recognized = 0
        for (grp in group(strokes)) {
            val pts = grp.map { it.points }.filter { it.size >= 2 }
            val color = grp[0].color; val width = grp[0].width
            val sp = if (pts.isEmpty()) null else if (mode == HarpMode.DIGIT) Split(pts, emptyList(), emptyList()) else splitMarks(pts)
            val rec = if (sp == null) null else recognize(sp.base, tpls)
            if (sp == null || rec == null || rec.score > REJECT) {
                glyphs.add(Glyph(grp.map { it.points }, 0f, 0f, 0f, 0f, "?", color, width, false))
                continue
            }
            recognized++
            val tpl = tpls.first { it.key == rec.key }
            val shear = refineShear(sp.base, tpl, rec.shear)
            val base2 = pull(sp.base, tpl, shear, alpha)
            val bb = bbox(base2)
            val (text, kind) = resolveLabel(rec.key, mode, sp.above.size, sp.below.size)
            val out = ArrayList<List<Offset>>(base2)
            if (kind == MarkKind.NONE) { out.addAll(sp.above); out.addAll(sp.below) }
            else if (kind == MarkKind.CEDILLA) { out.addAll(sp.above); out.addAll(makeMarks(kind, bb)) }
            else { out.addAll(makeMarks(kind, bb)); out.addAll(sp.below) }
            glyphs.add(Glyph(out, bb[0], bb[1], bb[2], bb[3], text, color, width, true))
        }
        if (recognized == 0) return Pair(strokes, "")
        if (align) alignLines(glyphs, mode)
        val result = ArrayList<InkStroke>()
        for (g in glyphs) for (s in g.out) if (s.size >= 2) result.add(InkStroke(s, g.color, g.width))
        return Pair(result, glyphs.joinToString(" ") { it.label })
    }
}
