package com.example.halfcut

import kotlin.math.*

data class P(val x: Float, val y: Float)

/** A cuttable item. [unit] is a polygon centred on its bounding box, longest side = 1. */
enum class Difficulty { EASY, MEDIUM, HARD }

class Item(val name: String, val difficulty: Difficulty, val baseGrams: Float, val flesh: Int, val skin: Int, shape: List<P>) {
    val unit: List<P> = normalize(shape)
}

private fun normalize(pts: List<P>): List<P> {
    val minX = pts.minOf { it.x }; val maxX = pts.maxOf { it.x }
    val minY = pts.minOf { it.y }; val maxY = pts.maxOf { it.y }
    val cx = (minX + maxX) / 2; val cy = (minY + maxY) / 2
    val s = max(maxX - minX, maxY - minY)
    return pts.map { P((it.x - cx) / s, (it.y - cy) / s) }
}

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

private fun c(v: Long) = v.toInt()

val ITEMS: List<Item> by lazy {
    listOf(
        Item("Apple", Difficulty.EASY, 182f, c(0xFFF6E7B0), c(0xFFD32F2F),
            polar(sy = 0.93) { th ->
                1 - 0.18 * exp(-angDiff(th, -PI / 2).pow(2) / 0.06) - 0.05 * exp(-angDiff(th, PI / 2).pow(2) / 0.1)
            }),
        Item("Orange", Difficulty.EASY, 150f, c(0xFFFFB74D), c(0xFFEF6C00),
            polar { th -> 1 + 0.004 * cos(7 * th) }),
        Item("Pear", Difficulty.MEDIUM, 170f, c(0xFFF5F0B0), c(0xFF9CCC65),
            profile { v -> 0.5 * sqrt(sin(PI * v)) * (0.35 + 0.65 * v.pow(1.5)) }),
        Item("Egg", Difficulty.EASY, 58f, c(0xFFFFF3C4), c(0xFFF5E6C8),
            profile { v -> 0.36 * sqrt(sin(PI * v)) * (0.8 + 0.4 * v) }),
        Item("Banana", Difficulty.HARD, 118f, c(0xFFFFF59D), c(0xFFFBC02D), banana()),
        Item("Carrot", Difficulty.HARD, 72f, c(0xFFFF9800), c(0xFFE65100),
            profile(horizontal = true) { v -> (0.1 * (1 - v).pow(0.8) + 0.004) * min(1.0, sqrt(v * 15)) }),
        Item("Pizza slice", Difficulty.MEDIUM, 105f, c(0xFFFFCA28), c(0xFFBF7B30), pizza()),
        Item("Cheese wedge", Difficulty.MEDIUM, 90f, c(0xFFFFD54F), c(0xFFF9A825), poly(-1f, 0.5f, 1f, 0.5f, 1f, -0.5f)),
        Item("Chocolate bar", Difficulty.EASY, 100f, c(0xFF6D4C41), c(0xFF3E2723),
            poly(-0.4f, -0.75f, 0.35f, -0.75f, 0.45f, -0.65f, 0.45f, 0.75f, -0.45f, 0.75f, -0.45f, -0.7f)),
        Item("Bread loaf", Difficulty.HARD, 450f, c(0xFFFFE0B2), c(0xFFA1662F), loaf()),
        Item("Watermelon slice", Difficulty.MEDIUM, 480f, c(0xFFEF5350), c(0xFF2E7D32), semicircle()),
        Item("Sausage", Difficulty.HARD, 85f, c(0xFFE57373), c(0xFF8D3B2E),
            profile(horizontal = true) { v -> 0.13 * sqrt(1 - (2 * v - 1).pow(8)) }),
    )
}
