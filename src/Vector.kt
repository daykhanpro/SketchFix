package com.sketchfix.app

import android.graphics.Path as NativePath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import java.util.Locale
import kotlin.math.hypot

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
    val segs: List<Seg>? = null
) {
    val vec: List<Seg> by lazy { segs ?: Beautify.fitFree(points) }
    val path: Path by lazy { segsToPath(vec) }
}

internal fun InkStroke.withPoints(p: List<Offset>, s: List<Seg>? = null): InkStroke = InkStroke(p, color, width, s)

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
