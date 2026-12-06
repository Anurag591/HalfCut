package com.wraxius.halfcut

import kotlin.math.*

/**
 * Builds irregular outlines (branches, loops, holes) from simple blobs. A [Field] is negative inside the
 * shape; [trace] walks its zero line and returns the closed rings. Pure Kotlin, y points down.
 */
fun interface Field {
    fun at(x: Float, y: Float): Float
}

/** One point of a tapered limb: position and radius there. */
class K(val x: Float, val y: Float, val r: Float)

/** Plain square root: Math.hypot is many times slower on Android and this runs millions of times. */
private fun length(x: Float, y: Float) = sqrt(x * x + y * y)

fun circle(cx: Float, cy: Float, r: Float) = Field { x, y -> length(x - cx, y - cy) - r }

/** A limb through the given knots, its thickness blending from knot to knot. */
fun limb(vararg k: K) = limb(k.toList())

fun limb(k: List<K>) = Field { x, y ->
    var best = 1e9f
    for (i in 0 until k.size - 1) {
        val a = k[i]; val b = k[i + 1]
        // skip segments that are too far away to be the nearest
        val gap = max(max(min(a.x, b.x) - x, x - max(a.x, b.x)), max(min(a.y, b.y) - y, y - max(a.y, b.y)))
        if (gap - max(a.r, b.r) >= best) continue
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = dx * dx + dy * dy
        val t = if (len == 0f) 0f else (((x - a.x) * dx + (y - a.y) * dy) / len).coerceIn(0f, 1f)
        best = min(best, length(x - a.x - dx * t, y - a.y - dy * t) - (a.r + (b.r - a.r) * t))
    }
    best
}

/** Rounds a limb's corners with a Catmull-Rom curve through its knots. */
fun smooth(k: List<K>, steps: Int = 8): List<K> {
    val out = ArrayList<K>()
    for (i in 0 until k.size - 1) {
        val p0 = k[max(0, i - 1)]; val p1 = k[i]; val p2 = k[i + 1]; val p3 = k[min(k.size - 1, i + 2)]
        for (s in 0 until steps) {
            val t = s.toFloat() / steps
            fun cr(a: Float, b: Float, c: Float, d: Float) = 0.5f * (2 * b + (c - a) * t +
                (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
            out.add(K(cr(p0.x, p1.x, p2.x, p3.x), cr(p0.y, p1.y, p2.y, p3.y), p1.r + (p2.r - p1.r) * t))
        }
    }
    out.add(k.last())
    return out
}

fun polygon(vararg xy: Float) = Field { x, y ->
    var d = 1e9f
    var inside = false
    val n = xy.size / 2
    var j = n - 1
    for (i in 0 until n) {
        val ax = xy[i * 2]; val ay = xy[i * 2 + 1]; val bx = xy[j * 2]; val by = xy[j * 2 + 1]
        val dx = bx - ax; val dy = by - ay
        val t = (((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
        d = min(d, length(x - ax - dx * t, y - ay - dy * t))
        if ((ay > y) != (by > y) && x < ax + (y - ay) / (by - ay) * dx) inside = !inside
        j = i
    }
    if (inside) -d else d
}

/** Ellipse. Never overestimates the distance to its edge, which the tracer relies on. */
fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float) = Field { x, y ->
    (sqrt(((x - cx) / rx).let { it * it } + ((y - cy) / ry).let { it * it }) - 1f) * min(rx, ry)
}

/** Only where both fields are inside. */
fun Field.and(o: Field) = Field { x, y -> max(at(x, y), o.at(x, y)) }

fun union(vararg f: Field) = Field { x, y -> var d = 1e9f; for (q in f) d = min(d, q.at(x, y)); d }

fun Field.minus(vararg cut: Field) = Field { x, y ->
    var d = at(x, y)
    for (q in cut) d = max(d, -q.at(x, y))
    d
}

/** Marching squares over [-1.2, 1.2]². Returns the rings, largest (the outer edge) first, then any holes. */
fun trace(f: Field, n: Int = 220): List<List<P>> {
    val lo = -1.2f
    val step = 2.4f / n
    // Only the sign matters away from the edge, so sample block centres first and fill far blocks whole.
    val block = 4
    val reach = block * step * 1.2f                  // generous bound on a block's half-diagonal
    val v = Array(n + 1) { FloatArray(n + 1) }
    for (bj in 0..n step block) for (bi in 0..n step block) {
        val centre = f.at(lo + (bi + block / 2f) * step, lo + (bj + block / 2f) * step)
        for (j in bj until min(n + 1, bj + block)) for (i in bi until min(n + 1, bi + block)) {
            val d = if (abs(centre) > reach) centre else f.at(lo + i * step, lo + j * step)
            v[j][i] = if (d == 0f) 1e-6f else d
        }
    }

    // each crossed grid edge gets an id; every cell joins the ids of its crossed edges in pairs
    val points = HashMap<Int, P>()
    val links = HashMap<Int, MutableList<Int>>()
    fun edge(i: Int, j: Int, vertical: Boolean): Int {
        val id = (j * (n + 1) + i) * 2 + if (vertical) 1 else 0
        points.getOrPut(id) {
            val a = v[j][i]; val b = if (vertical) v[j + 1][i] else v[j][i + 1]
            val t = a / (a - b)
            P(lo + (i + if (vertical) 0f else t) * step, lo + (j + if (vertical) t else 0f) * step)
        }
        return id
    }
    fun join(a: Int, b: Int) {
        links.getOrPut(a) { ArrayList(2) }.add(b)
        links.getOrPut(b) { ArrayList(2) }.add(a)
    }
    for (j in 0 until n) for (i in 0 until n) {
        val tl = v[j][i] < 0; val tr = v[j][i + 1] < 0; val br = v[j + 1][i + 1] < 0; val bl = v[j + 1][i] < 0
        val crossed = ArrayList<Int>(4)
        if (tl != tr) crossed.add(edge(i, j, false))         // top
        if (tr != br) crossed.add(edge(i + 1, j, true))      // right
        if (br != bl) crossed.add(edge(i, j + 1, false))     // bottom
        if (bl != tl) crossed.add(edge(i, j, true))          // left
        if (crossed.size == 2) join(crossed[0], crossed[1])
        if (crossed.size == 4) {                             // saddle: keep the two inside corners apart
            if (tl) { join(crossed[0], crossed[3]); join(crossed[1], crossed[2]) }
            else { join(crossed[0], crossed[1]); join(crossed[2], crossed[3]) }
        }
    }

    val seen = HashSet<Int>()
    val rings = ArrayList<List<P>>()
    for (start in links.keys.sorted()) {
        if (start in seen) continue
        val ring = ArrayList<P>()
        var cur: Int? = start
        while (cur != null) {
            seen.add(cur); ring.add(points.getValue(cur))
            cur = links.getValue(cur).firstOrNull { it !in seen }
        }
        if (ring.size > 12) rings.add(simplify(ring, 0.003f))
    }
    return rings.sortedByDescending { ringArea(it) }
}

fun ringArea(pts: List<P>): Float {
    var a = 0f
    for (i in pts.indices) {
        val p = pts[i]; val q = pts[(i + 1) % pts.size]
        a += p.x * q.y - q.x * p.y
    }
    return abs(a) / 2f
}

/** Douglas-Peucker on a closed ring. */
private fun simplify(ring: List<P>, eps: Float): List<P> {
    val keep = BooleanArray(ring.size + 1)
    val pts = ring + ring[0]
    fun visit(a: Int, b: Int) {
        var worst = 0f; var at = -1
        val dx = pts[b].x - pts[a].x; val dy = pts[b].y - pts[a].y
        val len = hypot(dx, dy)
        for (i in a + 1 until b) {
            val d = if (len == 0f) hypot(pts[i].x - pts[a].x, pts[i].y - pts[a].y)
                    else abs(dx * (pts[i].y - pts[a].y) - dy * (pts[i].x - pts[a].x)) / len
            if (d > worst) { worst = d; at = i }
        }
        if (worst > eps) { keep[at] = true; visit(a, at); visit(at, b) }
    }
    val mid = ring.size / 2
    keep[0] = true; keep[mid] = true
    visit(0, mid); visit(mid, ring.size)
    return ring.filterIndexed { i, _ -> keep[i] }
}
