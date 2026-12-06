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

private fun c(v: Long) = v.toInt()

private fun simple(name: String, d: Difficulty, grams: Float, flesh: Long, skin: Long, shape: List<P>) =
    Item(name, d, grams, c(flesh), c(skin)) { listOf(shape) }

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
    )
}
