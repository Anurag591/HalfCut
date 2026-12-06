package com.example.halfcut

import kotlin.math.*

data class P(val x: Float, val y: Float)

/**
 * Sorted by shape. EASY: two or more mirror lines. MEDIUM: one mirror line, or a simple lopsided shape.
 * HARD: no mirror line, with limbs, dents, holes or very uneven thickness.
 */
enum class Difficulty { EASY, MEDIUM, HARD }

/**
 * A cuttable item. [rings] holds the outer edge followed by any holes, in unit coordinates centred on
 * the outer bounding box with its longest side = 1. [mid] and [span] map the source coordinates the
 * shape was designed in onto unit coordinates.
 */
class Item(
    val name: String, val difficulty: Difficulty, val baseGrams: Float, val flesh: Int, val skin: Int,
    source: () -> List<List<P>>,
) {
    private class Geometry(val mid: P, val span: Float, val rings: List<List<P>>)

    // built on first use: tracing the irregular outlines takes a while (see MainActivity's warm-up)
    private val geometry by lazy {
        val raw = source()
        val outer = raw[0]
        val minX = outer.minOf { it.x }; val maxX = outer.maxOf { it.x }
        val minY = outer.minOf { it.y }; val maxY = outer.maxOf { it.y }
        val mid = P((minX + maxX) / 2, (minY + maxY) / 2)
        val span = max(maxX - minX, maxY - minY)
        Geometry(mid, span, raw.map { ring -> ring.map { P((it.x - mid.x) / span, (it.y - mid.y) / span) } })
    }
    val mid: P get() = geometry.mid
    val span: Float get() = geometry.span
    val rings: List<List<P>> get() = geometry.rings
    val unit: List<P> get() = rings[0]

    fun place(angle: Float = 0f, mirror: Boolean = false) = Placed(this, angle, mirror)
}

/** An item turned by [angle] degrees (after optional mirroring) and re-centred on its new bounding box. */
class Placed(val item: Item, val angle: Float, val mirror: Boolean) {
    val offset: P
    val rings: List<List<P>>
    val width: Float
    val height: Float

    init {
        val a = angle * PI.toFloat() / 180f
        val turned = item.rings.map { ring ->
            ring.map {
                val x = if (mirror) -it.x else it.x
                P(x * cos(a) - it.y * sin(a), x * sin(a) + it.y * cos(a))
            }
        }
        val outer = turned[0]
        val minX = outer.minOf { it.x }; val maxX = outer.maxOf { it.x }
        val minY = outer.minOf { it.y }; val maxY = outer.maxOf { it.y }
        offset = P((minX + maxX) / 2, (minY + maxY) / 2)
        width = maxX - minX; height = maxY - minY
        rings = turned.map { ring -> ring.map { P(it.x - offset.x, it.y - offset.y) } }
    }

    /** Maps a point in placed coordinates back to the item's own coordinates. */
    fun toItem(x: Float, y: Float): P {
        val a = -angle * PI.toFloat() / 180f
        val px = x + offset.x; val py = y + offset.y
        val rx = px * cos(a) - py * sin(a)
        return P(if (mirror) -rx else rx, px * sin(a) + py * cos(a))
    }
}

// ---------- simple outlines ----------

private fun angDiff(a: Double, b: Double) = atan2(sin(a - b), cos(a - b))

private fun polar(n: Int = 72, sy: Double = 1.0, r: (Double) -> Double): List<P> =
    (0 until n).map {
        val th = it * 2 * PI / n
        val rr = r(th)
        P((rr * cos(th)).toFloat(), (rr * sin(th) * sy).toFloat())
    }

/** Symmetric outline: half-width [hw] at position v in 0..1 along the axis. */
private fun profile(n: Int = 48, horizontal: Boolean = false, hw: (Double) -> Double): List<P> {
    val right = (0..n).map { val v = it.toDouble() / n; hw(v) to v }
    val left = (n downTo 0).map { val v = it.toDouble() / n; -hw(v) to v }
    return (right + left).map { (x, y) ->
        if (horizontal) P(y.toFloat(), x.toFloat()) else P(x.toFloat(), y.toFloat())
    }
}

private fun poly(vararg xy: Float): List<P> = (xy.indices step 2).map { P(xy[it], xy[it + 1]) }

/** Rectangle of half-size [a] x [b] with rounded corners. */
private fun roundRect(a: Double, b: Double, r: Double): List<P> {
    val pts = ArrayList<P>()
    val corners = listOf(a - r to b - r, -(a - r) to b - r, -(a - r) to -(b - r), a - r to -(b - r))
    corners.forEachIndexed { q, (cx, cy) ->
        for (i in 0..8) {
            val t = PI / 2 * (q + i / 8.0)
            pts.add(P((cx + r * cos(t)).toFloat(), (cy + r * sin(t)).toFloat()))
        }
    }
    return pts
}

private fun banana(): List<P> {
    val n = 40
    val outer = ArrayList<P>(); val inner = ArrayList<P>()
    for (i in 0..n) {
        val t = i.toDouble() / n
        val phi = PI / 2 + (-0.95 + 1.9 * t)
        val hw = 0.17 * sin(PI * t).pow(0.6) + 0.015
        val cx = cos(phi); val cy = sin(phi)
        outer.add(P((cx * (1 + hw)).toFloat(), (cy * (1 + hw)).toFloat()))
        inner.add(P((cx * (1 - hw)).toFloat(), (cy * (1 - hw)).toFloat()))
    }
    return outer + inner.reversed()
}

private fun pizza(): List<P> {
    val pts = arrayListOf(P(0f, 1f), P(-0.5f, -0.75f))
    for (i in 1 until 12) {
        val t = i / 12.0
        pts.add(P((-0.5 + t).toFloat(), (-0.75 - 0.16 * sin(PI * t)).toFloat()))
    }
    pts.add(P(0.5f, -0.75f))
    return pts
}

private fun loaf(): List<P> {
    val pts = arrayListOf(P(-1f, 0.35f), P(1f, 0.35f), P(1f, 0f))
    for (i in 1 until 30) {
        val x = 1 - 2.0 * i / 30
        pts.add(P(x.toFloat(), (-0.45 * sqrt(1 - x * x)).toFloat()))
    }
    pts.add(P(-1f, 0f))
    return pts
}

private fun semicircle(): List<P> = (0..40).map {
    val th = PI * it / 40
    P(cos(th).toFloat(), sin(th).toFloat())
}

// ---------- extreme outlines (designed in roughly -1..1 coordinates) ----------

/** Limb skeletons, shared with the artwork so suckers, segments and grooves follow the shape. */
object Skeleton {
    val octopusArms: List<List<K>> = listOf(
        listOf(K(-0.2f, -0.15f, 0.12f), K(-0.55f, -0.12f, 0.085f), K(-0.82f, -0.34f, 0.055f), K(-0.7f, -0.55f, 0.032f)),
        listOf(K(-0.22f, -0.08f, 0.12f), K(-0.52f, 0.16f, 0.085f), K(-0.88f, 0.18f, 0.05f), K(-0.96f, 0.0f, 0.03f)),
        listOf(K(-0.17f, 0.0f, 0.12f), K(-0.4f, 0.4f, 0.08f), K(-0.7f, 0.56f, 0.05f), K(-0.66f, 0.76f, 0.03f)),
        listOf(K(-0.06f, 0.03f, 0.11f), K(-0.14f, 0.45f, 0.075f), K(-0.02f, 0.74f, 0.05f), K(-0.24f, 0.9f, 0.028f)),
        listOf(K(0.07f, 0.03f, 0.11f), K(0.18f, 0.36f, 0.08f), K(0.4f, 0.6f, 0.055f), K(0.3f, 0.78f, 0.03f)),
        listOf(K(0.18f, -0.03f, 0.11f), K(0.5f, 0.2f, 0.08f), K(0.76f, 0.46f, 0.05f), K(0.96f, 0.4f, 0.028f)),
        listOf(K(0.22f, -0.13f, 0.11f), K(0.58f, -0.06f, 0.075f), K(0.86f, 0.04f, 0.045f), K(0.9f, -0.16f, 0.028f)),
        listOf(K(0.2f, -0.2f, 0.1f), K(0.48f, -0.36f, 0.06f), K(0.58f, -0.56f, 0.035f)),
    )

    val chilli: List<K> = smooth(listOf(
        K(-0.55f, -0.62f, 0.15f), K(-0.22f, -0.52f, 0.215f), K(0.02f, -0.2f, 0.19f), K(-0.06f, 0.18f, 0.14f),
        K(0.14f, 0.46f, 0.105f), K(0.46f, 0.54f, 0.07f), K(0.68f, 0.38f, 0.045f), K(0.62f, 0.2f, 0.025f),
    ))

    val coil: List<K> = (0..150).map {
        val t = it / 150f
        val th = t * 2.55f * 2 * PI.toFloat()
        val r = 0.07f + 0.74f * t
        K(r * cos(th), r * sin(th), 0.112f)
    }

    val pretzel: List<K> = smooth(listOf(
        K(0.5f, 0.66f, 0.09f), K(0.18f, 0.3f, 0.1f), K(-0.14f, -0.12f, 0.11f), K(-0.46f, -0.5f, 0.125f),
        K(-0.82f, -0.3f, 0.14f), K(-0.86f, 0.16f, 0.14f), K(-0.54f, 0.56f, 0.13f), K(0f, 0.7f, 0.115f),
        K(0.4f, 0.52f, 0.1f), K(0.64f, 0.22f, 0.085f), K(0.64f, -0.1f, 0.075f), K(0.4f, -0.24f, 0.07f),
        K(0.14f, -0.06f, 0.085f), K(-0.12f, 0.24f, 0.095f),     // this arm stops short: it has snapped off
    ), 10)

    val forkedLegs: List<List<K>> = listOf(
        smooth(listOf(K(-0.02f, -0.36f, 0.2f), K(-0.2f, 0.06f, 0.15f), K(-0.46f, 0.38f, 0.085f), K(-0.52f, 0.66f, 0.05f), K(-0.38f, 0.86f, 0.018f))),
        smooth(listOf(K(0.06f, -0.36f, 0.16f), K(0.2f, 0.0f, 0.1f), K(0.4f, 0.24f, 0.075f), K(0.3f, 0.46f, 0.05f), K(0.4f, 0.58f, 0.018f))),
    )

    val swissHoles = listOf(K(-0.36f, 0.14f, 0.2f), K(0.27f, 0.25f, 0.12f), K(0.2f, -0.2f, 0.09f))
}

private fun ginger() = union(
    limb(K(-0.62f, 0.14f, 0.2f), K(-0.3f, 0.02f, 0.25f), K(0.08f, 0.06f, 0.2f), K(0.46f, 0.18f, 0.2f)),
    limb(K(-0.3f, 0.0f, 0.18f), K(-0.38f, -0.34f, 0.11f), K(-0.5f, -0.52f, 0.13f)),
    circle(-0.3f, -0.5f, 0.09f),
    limb(K(0.12f, 0.02f, 0.14f), K(0.32f, -0.3f, 0.1f), K(0.34f, -0.58f, 0.125f)),
    limb(K(0.46f, 0.18f, 0.16f), K(0.72f, 0.12f, 0.085f), K(0.9f, -0.04f, 0.1f)),
    limb(K(0.04f, 0.1f, 0.17f), K(0.1f, 0.4f, 0.12f), K(0.02f, 0.54f, 0.14f)),
    circle(-0.72f, 0.3f, 0.12f), circle(0.62f, 0.34f, 0.1f),
)

private fun octopus() = union(
    circle(0.0f, -0.4f, 0.34f), circle(0.09f, -0.56f, 0.28f), circle(0f, -0.14f, 0.27f),
    *Skeleton.octopusArms.map { limb(smooth(it)) }.toTypedArray(),
)

private fun lobster() = union(
    // body and tail
    limb(K(0f, -0.24f, 0.17f), K(0.01f, 0.02f, 0.18f), K(0.03f, 0.3f, 0.13f), K(0.09f, 0.56f, 0.09f)),
    limb(K(0.09f, 0.56f, 0.07f), K(-0.08f, 0.8f, 0.085f)), limb(K(0.09f, 0.56f, 0.07f), K(0.16f, 0.84f, 0.09f)),
    limb(K(0.09f, 0.56f, 0.07f), K(0.32f, 0.72f, 0.07f)),
    // the crusher claw
    limb(K(-0.1f, -0.16f, 0.075f), K(-0.4f, -0.2f, 0.065f), K(-0.5f, -0.44f, 0.085f)),
    union(circle(-0.55f, -0.64f, 0.24f), limb(K(-0.55f, -0.64f, 0.18f), K(-0.4f, -0.94f, 0.055f)))
        .minus(limb(K(-0.52f, -0.7f, 0.012f), K(-0.62f, -1.08f, 0.11f))),
    limb(K(-0.66f, -0.72f, 0.09f), K(-0.76f, -0.9f, 0.04f)),
    // the little pincer
    limb(K(0.1f, -0.18f, 0.05f), K(0.36f, -0.24f, 0.038f), K(0.46f, -0.48f, 0.045f)),
    union(circle(0.48f, -0.56f, 0.085f), limb(K(0.48f, -0.56f, 0.07f), K(0.52f, -0.8f, 0.025f)))
        .minus(limb(K(0.48f, -0.6f, 0.008f), K(0.44f, -0.86f, 0.04f))),
    // legs
    limb(K(-0.1f, 0.02f, 0.045f), K(-0.4f, 0.08f, 0.035f), K(-0.56f, 0.26f, 0.025f)),
    limb(K(-0.08f, 0.18f, 0.045f), K(-0.34f, 0.32f, 0.033f), K(-0.42f, 0.52f, 0.024f)),
    limb(K(0.12f, 0.04f, 0.045f), K(0.42f, 0.04f, 0.034f), K(0.6f, 0.2f, 0.025f)),
    limb(K(0.1f, 0.2f, 0.045f), K(0.32f, 0.3f, 0.032f), K(0.42f, 0.48f, 0.024f)),
)

private fun coil() = union(
    limb(Skeleton.coil),
    // the loose end sticking out
    limb(Skeleton.coil.last(), K(0.76f, -0.34f, 0.108f), K(0.62f, -0.64f, 0.1f)),
)

private fun pretzelShape() = limb(Skeleton.pretzel)
    // a bite out of the thin loop
    .minus(circle(0.74f, 0.04f, 0.08f))

private fun swiss() = polygon(
    -0.9f, 0.12f, -0.66f, -0.34f, -0.3f, -0.3f, -0.12f, -0.66f, 0.3f, -0.5f, 0.92f, -0.56f,
    0.74f, -0.08f, 0.9f, 0.34f, 0.5f, 0.54f, 0.14f, 0.46f, -0.18f, 0.66f, -0.62f, 0.5f,
).minus(
    *Skeleton.swissHoles.map { circle(it.x, it.y, it.r) }.toTypedArray(),
    circle(0.5f, -0.62f, 0.2f), circle(0.96f, 0.1f, 0.14f), circle(-0.4f, -0.4f, 0.1f),
)

private fun gingerbread() = union(
    circle(0f, -0.6f, 0.25f),
    limb(K(0f, -0.36f, 0.17f), K(0f, 0.18f, 0.27f)),
    limb(K(0f, -0.22f, 0.15f), K(-0.68f, -0.32f, 0.13f)),
    limb(K(0f, -0.22f, 0.15f), K(0.46f, -0.18f, 0.13f)),
    limb(K(-0.1f, 0.22f, 0.18f), K(-0.46f, 0.74f, 0.15f)),
    limb(K(0.1f, 0.22f, 0.18f), K(0.4f, 0.78f, 0.15f)),
).minus(
    // bites: most of one arm, and a chunk of that side
    circle(0.54f, -0.2f, 0.19f), circle(0.42f, -0.36f, 0.09f), circle(0.42f, -0.03f, 0.09f),
    circle(0.38f, 0.2f, 0.15f), circle(0.31f, 0.34f, 0.07f),
)

private fun splat() = union(
    circle(-0.08f, 0f, 0.44f), circle(0.26f, -0.2f, 0.3f), circle(-0.42f, 0.22f, 0.24f), circle(0.18f, 0.28f, 0.24f),
    limb(K(0.3f, -0.2f, 0.16f), K(0.66f, -0.44f, 0.045f), K(0.82f, -0.46f, 0.1f)),
    limb(K(-0.4f, -0.1f, 0.15f), K(-0.64f, -0.38f, 0.07f), K(-0.7f, -0.58f, 0.09f)),
    limb(K(-0.4f, 0.26f, 0.13f), K(-0.76f, 0.44f, 0.05f)), circle(-0.8f, 0.46f, 0.075f),
    limb(K(0.16f, 0.3f, 0.15f), K(0.3f, 0.66f, 0.05f), K(0.5f, 0.74f, 0.085f)),
    limb(K(0.35f, 0.1f, 0.14f), K(0.72f, 0.16f, 0.07f)),
    circle(-0.14f, -0.46f, 0.16f), circle(-0.1f, 0.44f, 0.12f),
)

private fun chilliShape() = limb(Skeleton.chilli)

private fun forkedCarrot() = union(
    limb(K(0f, -0.66f, 0.25f), K(0.02f, -0.36f, 0.235f)),
    *Skeleton.forkedLegs.map { limb(it) }.toTypedArray(),
)

/** A circle of the given radius, for outlines and holes. */
private fun disc(r: Double, n: Int = 72): List<P> = (0 until n).map {
    val th = it * 2 * PI / n
    P((r * cos(th)).toFloat(), (r * sin(th)).toFloat())
}

/** A square with a crimped (scalloped) edge, like pasta cut with a stamp. */
private fun crimpedSquare(amp: Double = 0.04, bumps: Int = 5, steps: Int = 60): List<P> {
    val pts = ArrayList<P>()
    for (side in 0 until 4) {
        for (i in 0 until steps) {
            val s = -1.0 + 2.0 * i / steps
            val out = 1.0 + amp * cos(bumps * PI * s)
            val (x, y) = when (side) { 0 -> s to -out; 1 -> out to s; 2 -> -s to out; else -> -out to -s }
            pts.add(P(x.toFloat(), y.toFloat()))
        }
    }
    return pts
}

private fun heart(): List<P> = (0 until 100).map {
    val t = it * 2 * PI / 100
    P((16 * sin(t).pow(3)).toFloat(), (-(13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t))).toFloat())
}

// ---------- more traced outlines (designed in roughly -1..1 coordinates) ----------

object Skeleton2 {
    /** The croissant's crescent: centre line and thickness. */
    val croissant: List<K> = (0..30).map {
        val t = it / 30f
        val a = Math.toRadians(192.0 + 156.0 * t)
        K((0.62 * cos(a)).toFloat(), (0.2 + 0.62 * sin(a)).toFloat(), 0.035f + 0.2f * sin(PI * t).toFloat().pow(0.7f))
    }
}

/** Geometry shared between the extreme outlines and their artwork (design coordinates, y down). */
object Skeleton3 {
    val cherries = listOf(K(-0.55f, 0.45f, 0.28f), K(0.05f, 0.62f, 0.22f), K(0.6f, 0.35f, 0.25f))
    val cherryStems: List<List<K>> = listOf(
        smooth(listOf(K(-0.55f, 0.18f, 0.03f), K(-0.44f, -0.2f, 0.028f), K(-0.16f, -0.55f, 0.03f), K(0.02f, -0.66f, 0.035f))),
        smooth(listOf(K(0.05f, 0.42f, 0.03f), K(0.07f, 0.0f, 0.028f), K(0.04f, -0.4f, 0.03f), K(0.02f, -0.66f, 0.035f))),
        smooth(listOf(K(0.6f, 0.1f, 0.03f), K(0.5f, -0.2f, 0.028f), K(0.28f, -0.5f, 0.03f), K(0.02f, -0.66f, 0.035f))),
    )
    val cherryTop = listOf(K(0.02f, -0.66f, 0.04f), K(0.1f, -0.8f, 0.035f), K(0.2f, -0.95f, 0.03f))

    /** A bunch of grapes, a little irregular and leaning. */
    val grapes: List<K> = run {
        val rnd = java.util.Random(11)
        val rows = listOf(
            -0.6f to listOf(-0.2f, 0.06f), -0.38f to listOf(-0.36f, -0.1f, 0.15f, 0.38f),
            -0.16f to listOf(-0.52f, -0.26f, 0.0f, 0.26f, 0.5f), 0.06f to listOf(-0.42f, -0.16f, 0.1f),
            0.28f to listOf(-0.26f, 0.0f), 0.5f to listOf(0.08f), 0.68f to listOf(0.22f),
        )
        rows.flatMap { (y, xs) -> xs.map { x -> K(x + y * 0.3f + (rnd.nextFloat() - 0.5f) * 0.04f, y + (rnd.nextFloat() - 0.5f) * 0.04f, 0.15f + rnd.nextFloat() * 0.04f) } }
    }
    val grapeStem = listOf(K(0f, -0.72f, 0.04f), K(0.1f, -0.92f, 0.035f), K(0.34f, -1.0f, 0.03f), K(0.44f, -0.9f, 0.022f))

    val seahorse: List<K> = smooth(listOf(
        K(-0.18f, -0.8f, 0.17f), K(-0.05f, -0.56f, 0.16f), K(0.1f, -0.25f, 0.25f), K(0.1f, 0.1f, 0.22f),
        K(-0.02f, 0.4f, 0.13f), K(-0.26f, 0.58f, 0.095f), K(-0.2f, 0.78f, 0.075f), K(0.02f, 0.84f, 0.06f),
        K(0.14f, 0.7f, 0.045f), K(0.07f, 0.6f, 0.03f),
    ), 6)

    val snailShell = K(0.2f, 0.08f, 0.5f)
    val snailBody: List<List<K>> = listOf(
        listOf(K(-0.9f, 0.55f, 0.07f), K(-0.55f, 0.62f, 0.12f), K(0.15f, 0.68f, 0.15f), K(0.9f, 0.7f, 0.03f)),
        listOf(K(-0.55f, 0.62f, 0.12f), K(-0.75f, 0.35f, 0.1f), K(-0.8f, 0.1f, 0.085f)),
        listOf(K(-0.8f, 0.1f, 0.04f), K(-0.9f, -0.2f, 0.025f)),
        listOf(K(-0.74f, 0.1f, 0.04f), K(-0.66f, -0.18f, 0.025f)),
    )

    /** The shrimp's curled back, head first, plus its tail fan, feelers and legs. */
    val shrimp: List<K> = (0..22).map {
        val t = it / 22f
        val a = Math.toRadians(-150.0 + 215.0 * t)
        val rad = 0.42 + 0.3 * t * t                    // the curl opens up towards the tail
        K((rad * cos(a)).toFloat(), (rad * sin(a)).toFloat(), 0.1f + 0.075f * sin(PI * (t * 0.9)).toFloat())
    }
    val shrimpTail: List<List<K>> = listOf(
        listOf(shrimp.last(), K(shrimp.last().x - 0.2f, shrimp.last().y + 0.34f, 0.03f)),
        listOf(shrimp.last(), K(shrimp.last().x - 0.04f, shrimp.last().y + 0.4f, 0.03f)),
        listOf(shrimp.last(), K(shrimp.last().x + 0.14f, shrimp.last().y + 0.33f, 0.03f)),
    )
    val shrimpFeelers: List<List<K>> = listOf(
        smooth(listOf(K(shrimp[0].x - 0.02f, shrimp[0].y - 0.05f, 0.02f), K(-0.62f, -0.52f, 0.014f), K(-0.92f, -0.66f, 0.01f))),
        smooth(listOf(K(shrimp[0].x - 0.04f, shrimp[0].y - 0.02f, 0.02f), K(-0.7f, -0.3f, 0.012f), K(-0.98f, -0.14f, 0.01f))),
    )

    /** The broccoli's crown clouds. */
    val broccoli = listOf(
        K(-0.45f, -0.3f, 0.38f), K(0.02f, -0.52f, 0.25f), K(-0.78f, 0.0f, 0.2f),
        K(0.36f, -0.2f, 0.15f), K(-0.2f, -0.05f, 0.28f), K(-0.3f, -0.66f, 0.2f),
    )

    val honeyHoles = listOf(
        K(-0.5f, -0.12f, 0.2f), K(-0.05f, -0.2f, 0.17f), K(0.38f, -0.1f, 0.22f),
        K(-0.3f, 0.3f, 0.17f), K(0.15f, 0.28f, 0.2f), K(0.55f, 0.3f, 0.13f),
    )

    val wishLeft: List<K> = smooth(listOf(
        K(0f, 0.8f, 0.1f), K(-0.05f, 0.45f, 0.07f), K(-0.3f, 0.1f, 0.065f), K(-0.58f, -0.3f, 0.07f), K(-0.75f, -0.72f, 0.09f),
    ), 8)
    val wishRight: List<K> = smooth(listOf(
        K(0f, 0.8f, 0.1f), K(0.05f, 0.45f, 0.07f), K(0.25f, 0.15f, 0.065f), K(0.38f, -0.1f, 0.065f),
    ), 8)

    val bananas: List<List<K>> = listOf(
        smooth(listOf(K(0f, -0.7f, 0.07f), K(-0.15f, -0.3f, 0.13f), K(-0.3f, 0.15f, 0.15f), K(-0.42f, 0.55f, 0.12f), K(-0.5f, 0.82f, 0.04f)), 8),
        smooth(listOf(K(0f, -0.7f, 0.07f), K(0.02f, -0.3f, 0.12f), K(0.08f, 0.2f, 0.14f), K(0.2f, 0.6f, 0.11f), K(0.3f, 0.86f, 0.04f)), 8),
        smooth(listOf(K(0f, -0.7f, 0.07f), K(0.2f, -0.4f, 0.12f), K(0.5f, -0.1f, 0.14f), K(0.78f, 0.15f, 0.11f), K(1.0f, 0.4f, 0.04f)), 8),
    )
}

private fun hexagon(cx: Float, cy: Float, r: Float): Field = polygon(*FloatArray(12) {
    val a = Math.toRadians(90.0 + 60.0 * (it / 2)); (if (it % 2 == 0) cx + r * cos(a) else cy + r * sin(a)).toFloat()
})

private fun cherriesShape() = union(
    *Skeleton3.cherries.map { circle(it.x, it.y, it.r) }.toTypedArray(),
    *Skeleton3.cherryStems.map { limb(it) }.toTypedArray(),
    limb(Skeleton3.cherryTop), limb(K(0.1f, -0.78f, 0.01f), K(0.34f, -0.86f, 0.1f), K(0.62f, -0.8f, 0.012f)),
)

private fun grapesShape() = union(
    *Skeleton3.grapes.map { circle(it.x, it.y, it.r) }.toTypedArray(), limb(Skeleton3.grapeStem),
)

private fun seahorseShape() = union(
    limb(Skeleton3.seahorse),
    limb(K(-0.22f, -0.82f, 0.075f), K(-0.58f, -0.77f, 0.045f)),
    limb(K(0.3f, -0.35f, 0.07f), K(0.36f, -0.05f, 0.1f), K(0.3f, 0.2f, 0.07f)),
    circle(-0.1f, -0.98f, 0.05f), circle(-0.24f, -0.96f, 0.04f),
)

private fun snailShape() = union(
    circle(Skeleton3.snailShell.x, Skeleton3.snailShell.y, Skeleton3.snailShell.r),
    *Skeleton3.snailBody.map { limb(it) }.toTypedArray(),
    circle(-0.9f, -0.23f, 0.04f), circle(-0.66f, -0.21f, 0.04f),
)

private fun shrimpShape() = union(
    limb(Skeleton3.shrimp), limb(K(Skeleton3.shrimp[0].x, Skeleton3.shrimp[0].y, 0.07f), K(-0.72f, -0.34f, 0.01f)),
    *Skeleton3.shrimpTail.map { limb(it) }.toTypedArray(),
    *Skeleton3.shrimpFeelers.map { limb(it) }.toTypedArray(),
    *(0 until 5).map { i -> val q = Skeleton3.shrimp[4 + i * 3]
        limb(K(q.x * 0.9f, q.y * 0.9f, 0.02f), K(q.x * 0.55f, q.y * 0.55f + 0.04f, 0.014f)) }.toTypedArray(),
)

private fun broccoliShape(): Field {
    val rnd = java.util.Random(4)
    val buds = ArrayList<Field>()
    for (b in Skeleton3.broccoli) for (i in 0 until 9) {
        val a = (i + rnd.nextFloat() * 0.6f) * 2 * PI.toFloat() / 9
        buds.add(circle(b.x + cos(a) * b.r * 0.9f, b.y + sin(a) * b.r * 0.9f, 0.11f + rnd.nextFloat() * 0.03f))
    }
    return union(
        *Skeleton3.broccoli.map { circle(it.x, it.y, it.r) }.toTypedArray(), *buds.toTypedArray(),
        limb(K(0.3f, 0.92f, 0.14f), K(0.1f, 0.5f, 0.15f), K(-0.2f, 0.12f, 0.17f)),
        limb(K(-0.2f, 0.12f, 0.1f), K(-0.55f, -0.1f, 0.07f)), limb(K(-0.2f, 0.12f, 0.1f), K(0.2f, -0.05f, 0.08f)),
        limb(K(0.18f, 0.6f, 0.1f), K(0.45f, 0.42f, 0.07f)), circle(0.48f, 0.4f, 0.11f),
    )
}

private fun honeycombShape() = polygon(
    -0.95f, -0.2f, -0.6f, -0.7f, 0.0f, -0.45f, 0.25f, -0.85f, 0.85f, -0.6f, 0.95f, 0.1f,
    0.6f, 0.55f, 0.45f, 0.5f, 0.15f, 0.95f, -0.5f, 0.7f, -0.85f, 0.45f,
).minus(*Skeleton3.honeyHoles.map { hexagon(it.x, it.y, it.r) }.toTypedArray())

private fun brokenChocolate() = polygon(
    -0.95f, -0.55f, -0.4f, -0.7f, 0.2f, -0.1f, 0.95f, 0.15f, 0.8f, 0.6f, 0.1f, 0.45f,
    -0.1f, 0.9f, -0.6f, 0.2f, -0.3f, -0.1f,
)

private fun wishboneShape() = union(
    limb(Skeleton3.wishLeft), circle(-0.78f, -0.78f, 0.11f),
    limb(Skeleton3.wishRight),
    limb(K(0.38f, -0.1f, 0.06f), K(0.43f, -0.22f, 0.015f)), limb(K(0.4f, -0.08f, 0.05f), K(0.5f, -0.15f, 0.012f)),
    circle(0f, 0.85f, 0.12f),
)

private fun bananaBunch() = union(
    *Skeleton3.bananas.map { limb(it) }.toTypedArray(),
    circle(0f, -0.72f, 0.1f), limb(K(0f, -0.72f, 0.07f), K(0.05f, -0.95f, 0.06f)),
)

private fun mushroom() = union(
    ellipse(0f, -0.1f, 0.62f, 0.46f).and(Field { _, y -> y - 0.04f }),
    limb(K(0f, 0.0f, 0.17f), K(0.02f, 0.4f, 0.15f), K(0f, 0.62f, 0.2f)),
)

private fun pineapple() = union(
    ellipse(0f, 0.3f, 0.42f, 0.56f),
    limb(K(0f, -0.2f, 0.1f), K(-0.38f, -0.72f, 0.012f)), limb(K(0f, -0.2f, 0.1f), K(-0.2f, -0.92f, 0.012f)),
    limb(K(0f, -0.2f, 0.1f), K(0f, -1.0f, 0.012f)), limb(K(0f, -0.2f, 0.1f), K(0.2f, -0.92f, 0.012f)),
    limb(K(0f, -0.2f, 0.1f), K(0.38f, -0.72f, 0.012f)), limb(K(0f, -0.2f, 0.12f), K(-0.14f, -0.7f, 0.05f)),
    limb(K(0f, -0.2f, 0.12f), K(0.14f, -0.7f, 0.05f)),
)

private fun cupcake() = union(
    polygon(-0.46f, 0.0f, 0.46f, 0.0f, 0.34f, 0.58f, -0.34f, 0.58f),
    ellipse(0f, -0.02f, 0.52f, 0.2f),
    ellipse(0f, -0.2f, 0.42f, 0.2f), ellipse(0f, -0.4f, 0.31f, 0.18f), ellipse(0f, -0.57f, 0.18f, 0.15f),
    circle(0f, -0.75f, 0.1f),
)

private fun lolly() = union(
    limb(K(0f, -0.5f, 0.32f), K(0f, 0.24f, 0.32f)).and(Field { _, y -> y - 0.32f }),
    limb(K(0f, 0.3f, 0.09f), K(0f, 0.85f, 0.09f)),
)

private fun iceCreamCone() = union(
    polygon(-0.32f, -0.05f, 0.32f, -0.05f, 0.0f, 0.95f),
    circle(0f, -0.26f, 0.34f), circle(0f, -0.56f, 0.14f),
    circle(-0.3f, -0.03f, 0.11f), circle(-0.1f, 0.0f, 0.11f), circle(0.1f, 0.0f, 0.11f), circle(0.3f, -0.03f, 0.11f),
)

private fun drumstick() = union(
    circle(-0.22f, -0.3f, 0.36f),
    limb(K(-0.22f, -0.3f, 0.36f), K(0.12f, 0.12f, 0.22f), K(0.38f, 0.4f, 0.08f)),
    limb(K(0.38f, 0.4f, 0.06f), K(0.66f, 0.68f, 0.05f)),
    circle(0.72f, 0.64f, 0.075f), circle(0.64f, 0.76f, 0.075f),
)

private fun croissant() = limb(Skeleton2.croissant)

private fun taco() = union(
    ellipse(0f, 0f, 0.62f, 0.5f).and(Field { _, y -> -y }),
    circle(-0.45f, -0.03f, 0.12f), circle(-0.28f, -0.08f, 0.13f), circle(-0.1f, -0.1f, 0.13f),
    circle(0.1f, -0.1f, 0.13f), circle(0.28f, -0.08f, 0.13f), circle(0.45f, -0.03f, 0.12f),
)

private fun fish() = union(
    ellipse(-0.1f, 0f, 0.52f, 0.27f),
    polygon(0.36f, 0f, 0.74f, -0.3f, 0.62f, 0f, 0.74f, 0.3f),
    polygon(-0.2f, -0.24f, 0.0f, -0.46f, 0.22f, -0.22f),
    polygon(-0.1f, 0.24f, 0.06f, 0.4f, 0.18f, 0.22f),
)

private fun c(v: Long) = v.toInt()

private fun simple(name: String, d: Difficulty, grams: Float, flesh: Long, skin: Long, shape: List<P>) =
    Item(name, d, grams, c(flesh), c(skin)) { listOf(shape) }

private fun medium(name: String, grams: Float, flesh: Long, skin: Long, shape: () -> Field) =
    Item(name, Difficulty.MEDIUM, grams, c(flesh), c(skin)) { trace(shape()) }

private fun extreme(name: String, grams: Float, flesh: Long, skin: Long, shape: () -> Field) =
    Item(name, Difficulty.HARD, grams, c(flesh), c(skin)) { trace(shape()) }

val ITEMS: List<Item> by lazy {
    val easy = Difficulty.EASY
    val medium = Difficulty.MEDIUM
    listOf(
        // ---------- easy ----------
        simple("Orange", easy, 150f, 0xFFFFB74D, 0xFFEF6C00, polar { th -> 1 + 0.004 * cos(7 * th) }),
        simple("Chocolate bar", easy, 100f, 0xFF6D4C41, 0xFF3E2723,
            poly(-0.4f, -0.75f, 0.35f, -0.75f, 0.45f, -0.65f, 0.45f, 0.75f, -0.45f, 0.75f, -0.45f, -0.7f)),
        simple("Sausage", easy, 85f, 0xFFE57373, 0xFF8D3B2E,
            profile(horizontal = true) { v -> 0.13 * sqrt(1 - (2 * v - 1).pow(8)) }),
        simple("Cookie", easy, 40f, 0xFFE8B96A, 0xFFB57A35, polar(n = 96) { th -> 1 + 0.018 * cos(12 * th) }),
        simple("Waffle", easy, 75f, 0xFFF0C065, 0xFFB9772A, roundRect(1.0, 1.0, 0.18)),
        simple("Lemon", easy, 110f, 0xFFFFF29A, 0xFFF7D417,
            profile(horizontal = true) { v -> 0.34 * sin(PI * v).pow(0.62) + 0.045 * min(1.0, 14 * min(v, 1 - v)) }),
        simple("Kiwi", easy, 75f, 0xFF9CCC3C, 0xFF8A6230, polar(sy = 0.78) { 1.0 }),
        simple("Cucumber", easy, 300f, 0xFFD9EDB0, 0xFF2F6B2A,
            profile(horizontal = true) { v -> 0.12 * (1 - (2 * v - 1).pow(4)).pow(0.4) }),
        simple("Butter", easy, 250f, 0xFFFFE680, 0xFFE8C23A, roundRect(1.0, 0.56, 0.07)),
        simple("Macaron", easy, 20f, 0xFFF6A5B8, 0xFFE06C8A, roundRect(1.0, 0.62, 0.52)),
        Item("Donut", easy, 70f, c(0xFFF3D7A0), c(0xFFD9A05B)) { listOf(disc(1.0), disc(0.36)) },
        Item("Bagel", easy, 105f, c(0xFFFBEBCB), c(0xFFD8A25A)) { listOf(disc(1.0), disc(0.28)) },
        simple("Pancake", easy, 85f, 0xFFF6DDA0, 0xFFD9953A, polar(n = 96) { th -> 1 + 0.012 * cos(5 * th) }),
        simple("Whole pizza", easy, 380f, 0xFFFFC94A, 0xFFD58F3C, polar(n = 96) { th -> 1 + 0.01 * cos(11 * th) }),
        simple("Tomato", easy, 120f, 0xFFE5483B, 0xFFD2301E, polar(n = 96, sy = 0.86) { th -> 1 + 0.012 * cos(6 * th) }),
        simple("Lime", easy, 65f, 0xFFD4E8A0, 0xFF6F9F1C, polar(n = 96, sy = 0.84) { 1.0 }),
        simple("Sushi roll", easy, 40f, 0xFFFAF7EF, 0xFF1E2A22, polar(n = 96) { th -> 1 + 0.012 * cos(4 * th) }),
        simple("Baguette", easy, 250f, 0xFFFBEBC9, 0xFFD9923E,
            profile(horizontal = true) { v -> 0.09 * sqrt(1 - (2 * v - 1).pow(4)) }),
        simple("Cheese slice", easy, 20f, 0xFFFFB92E, 0xFFF59E0B, roundRect(1.0, 1.0, 0.07)),
        simple("Ravioli", easy, 30f, 0xFFB6CB82, 0xFFF1D58F, crimpedSquare()),

        // ---------- medium ----------
        simple("Apple", medium, 182f, 0xFFF6E7B0, 0xFFD32F2F,
            polar(sy = 0.93) { th ->
                1 - 0.18 * exp(-angDiff(th, -PI / 2).pow(2) / 0.06) - 0.05 * exp(-angDiff(th, PI / 2).pow(2) / 0.1)
            }),
        simple("Egg", medium, 58f, 0xFFFFF3C4, 0xFFF5E6C8,
            profile { v -> 0.36 * sqrt(sin(PI * v)) * (0.8 + 0.4 * v) }),
        simple("Pear", medium, 170f, 0xFFF5F0B0, 0xFF9CCC65,
            profile { v -> 0.5 * sqrt(sin(PI * v)) * (0.35 + 0.65 * v.pow(1.5)) }),
        simple("Strawberry", medium, 25f, 0xFFF2646A, 0xFFD81F2A,
            profile { v -> 0.43 * sqrt(sin(PI * v.pow(0.62))) * (1 - 0.22 * v) }),
        simple("Watermelon slice", medium, 480f, 0xFFEF5350, 0xFF2E7D32, semicircle()),
        simple("Pizza slice", medium, 105f, 0xFFFFCA28, 0xFFBF7B30, pizza()),
        simple("Banana", medium, 118f, 0xFFFFF59D, 0xFFFBC02D, banana()),
        simple("Carrot", medium, 72f, 0xFFFF9800, 0xFFE65100,
            profile(horizontal = true) { v -> (0.1 * (1 - v).pow(0.8) + 0.004) * min(1.0, sqrt(v * 15)) }),
        simple("Bread loaf", medium, 450f, 0xFFFFE0B2, 0xFFA1662F, loaf()),
        simple("Cheese wedge", medium, 90f, 0xFFFFD54F, 0xFFF9A825, poly(-1f, 0.5f, 1f, 0.5f, 1f, -0.5f)),
        medium("Mushroom", 40f, 0xFFF8F1E3, 0xFFC49A6C, ::mushroom),
        simple("Avocado", medium, 200f, 0xFFF2EE9A, 0xFF3E5A1E,
            profile { v -> 0.5 * sin(PI * v).pow(0.6) * (0.5 + 0.5 * v) }),
        simple("Bell pepper", medium, 170f, 0xFFF8F1D8, 0xFFD8261F,
            profile { v -> 0.46 * sin(PI * v).pow(0.4) * (1 + 0.018 * cos(6 * PI * v)) }),
        simple("Onion", medium, 150f, 0xFFFBF4E1, 0xFFD9993F,
            profile { v -> if (v < 0.22) 0.02 + 0.18 * (v / 0.22).pow(1.6) else { val u = (v - 0.22) / 0.78; 0.2 * (1 - u) + 0.34 * sqrt(sin(PI * u)) } }),
        medium("Pineapple", 900f, 0xFFFFE066, 0xFFE0A526, ::pineapple),
        medium("Cupcake", 90f, 0xFFF2D49A, 0xFFE87AA0, ::cupcake),
        medium("Ice lolly", 70f, 0xFFFF8A3C, 0xFFE8442A, ::lolly),
        medium("Ice-cream cone", 120f, 0xFFFAD0DC, 0xFFE0A855, ::iceCreamCone),
        medium("Drumstick", 130f, 0xFFF5E1C4, 0xFFC9782E, ::drumstick),
        medium("Croissant", 60f, 0xFFF3DDA8, 0xFFD8903A, ::croissant),
        simple("Heart cookie", medium, 30f, 0xFFD9A25E, 0xFFF8A9C2, heart()),
        medium("Taco", 150f, 0xFFB8D55A, 0xFFE7B24A, ::taco),
        medium("Fish", 400f, 0xFFF29A7A, 0xFF5A7FA0, ::fish),
        simple("Eggplant", medium, 300f, 0xFFEFEAC8, 0xFF4B1D59,
            profile { v -> if (v < 0.3) 0.07 + 0.05 * (v / 0.3) else { val u = (v - 0.3) / 0.7; 0.12 * (1 - u) + 0.3 * sqrt(sin(PI * u.pow(0.85))) } }),
        simple("Garlic bulb", medium, 50f, 0xFFF4EFE6, 0xFFE6DCD0,
            profile { v -> if (v < 0.26) 0.015 + 0.1 * (v / 0.26).pow(1.4) else { val u = (v - 0.26) / 0.74; 0.1 * (1 - u) + 0.36 * sqrt(sin(PI * u)) } }),

        // ---------- hard ----------
        extreme("Ginger root", 90f, 0xFFF3DC8C, 0xFFC9A46A, ::ginger),
        extreme("Octopus", 600f, 0xFFF3D3CF, 0xFFB5476B, ::octopus),
        extreme("Lobster", 650f, 0xFFFBEDE4, 0xFFC62F1C, ::lobster),
        extreme("Coil sausage", 400f, 0xFFD98477, 0xFF9A4524, ::coil),
        extreme("Broken pretzel", 60f, 0xFFF4DDB0, 0xFF9A5418, ::pretzelShape),
        extreme("Swiss cheese", 220f, 0xFFF8E39A, 0xFFD9AE3C, ::swiss),
        extreme("Gingerbread", 55f, 0xFFD9964C, 0xFFA65F24, ::gingerbread),
        extreme("Splattered egg", 65f, 0xFFFFFFFF, 0xFFD9A35A, ::splat),
        extreme("Hooked chilli", 15f, 0xFFF0623C, 0xFFC4151C, ::chilliShape),
        extreme("Forked carrot", 95f, 0xFFFF9A2E, 0xFFE0640C, ::forkedCarrot),
        extreme("Cherries", 45f, 0xFFD0283C, 0xFFC0182A, ::cherriesShape),
        extreme("Grape bunch", 220f, 0xFFE2E8A0, 0xFF5A2A6E, ::grapesShape),
        extreme("Seahorse", 30f, 0xFFF7E7C4, 0xFFE8A53A, ::seahorseShape),
        extreme("Snail", 80f, 0xFFF3E6C8, 0xFFC9752A, ::snailShape),
        extreme("Shrimp", 35f, 0xFFFBE9E0, 0xFFF08A6A, ::shrimpShape),
        extreme("Broccoli", 250f, 0xFFE3F0C4, 0xFF2E6B22, ::broccoliShape),
        extreme("Honeycomb", 160f, 0xFFF8C93A, 0xFFD98A00, ::honeycombShape),
        extreme("Broken chocolate", 45f, 0xFF5D4037, 0xFF7A4527, ::brokenChocolate),
        extreme("Wishbone", 12f, 0xFFF3EADA, 0xFFE8DCC4, ::wishboneShape),
        extreme("Banana bunch", 450f, 0xFFF2D8A0, 0xFFF6C61C, ::bananaBunch),
    )
}
