package com.example.halfcut

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Procedural, resolution-independent artwork for every item.
 *
 * Everything is drawn in the item's unit coordinates (centre 0,0, longest side 1) mapped to pixels by
 * (cx, cy, size). Because the art is anchored to the whole item, a cut piece shows exactly the part of
 * the picture that lies inside it, so the cross-section lines up with where the cut was made.
 */
object Art {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()

    private class F(
        val c: Canvas, val cx: Float, val cy: Float, val s: Float, val dp: Float,
        val whole: Path, val item: Item,
    ) {
        fun x(u: Float) = cx + u * s
        fun y(v: Float) = cy + v * s
    }

    private fun k(v: Long): Int = v.toInt()
    private fun al(alpha: Int, color: Int): Int = (alpha shl 24) or (color and 0xFFFFFF)

    // ---------- drawing helpers (all draw inside the current clip) ----------

    private fun F.fillRadial(u: Float, v: Float, r: Float, vararg cols: Int) {
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(x(u), y(v), max(1f, r * s), cols, null, Shader.TileMode.CLAMP)
        c.drawPaint(p); p.shader = null
    }

    private fun F.fillLinear(u0: Float, v0: Float, u1: Float, v1: Float, vararg cols: Int) {
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(x(u0), y(v0), x(u1), y(v1), cols, null, Shader.TileMode.CLAMP)
        c.drawPaint(p); p.shader = null
    }

    private fun F.ell(u: Float, v: Float, rw: Float, rh: Float, color: Int, deg: Float = 0f) {
        p.style = Paint.Style.FILL; p.color = color
        c.save(); c.rotate(deg, x(u), y(v))
        rf.set(x(u) - rw * s, y(v) - rh * s, x(u) + rw * s, y(v) + rh * s)
        c.drawOval(rf, p); c.restore()
    }

    private fun F.line(u0: Float, v0: Float, u1: Float, v1: Float, w: Float, color: Int) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = max(0.8f, w * s); p.color = color
        c.drawLine(x(u0), y(v0), x(u1), y(v1), p)
    }

    private fun F.ring(u: Float, v: Float, r: Float, w: Float, color: Int) {
        p.style = Paint.Style.STROKE; p.strokeWidth = max(0.8f, w * s); p.color = color
        c.drawCircle(x(u), y(v), r * s, p)
    }

    /** Stroke the whole item's outline; only the inner half shows inside the clip. */
    private fun F.rim(widthU: Float, color: Int) {
        p.style = Paint.Style.STROKE; p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = widthU * s * 2; p.color = color
        c.drawPath(whole, p)
    }

    private fun F.vignette(color: Int, widthU: Float, alpha: Int = 40) {
        for (i in 0 until 5) rim(widthU * (1 - i / 5f), al(alpha, color))
    }

    private fun F.scatter(
        seed: Long, n: Int, u0: Float, v0: Float, u1: Float, v1: Float,
        sz: Float, color: Int, stretch: Float = 1f,
    ) {
        val r = Random(seed)
        for (i in 0 until n) {
            val u = u0 + r.nextFloat() * (u1 - u0)
            val v = v0 + r.nextFloat() * (v1 - v0)
            val z = sz * (0.6f + r.nextFloat() * 0.8f)
            ell(u, v, z * stretch, z, color, r.nextFloat() * 180f)
        }
    }

    private fun F.specular(u: Float, v: Float, w: Float, h: Float, deg: Float, alpha: Int = 110) {
        ell(u, v, w, h, Color.argb(alpha, 255, 255, 255), deg)
    }

    /** Line across the banana at [frac] between its outer and inner edge. */
    private fun F.ridge(frac: Float, w: Float, color: Int) {
        val u = item.unit
        val path = Path()
        for (i in 0 until 41) {
            val o = u[i]; val inn = u[81 - i]
            val px = x(o.x + (inn.x - o.x) * frac); val py = y(o.y + (inn.y - o.y) * frac)
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = max(0.8f, w * s); p.color = color
        c.drawPath(path, p)
    }

    // ---------- public entry ----------

    /**
     * @param interior false = outside of the whole item, true = cut face of a piece
     * @param piece    outline of what to paint (the whole item or one half), in pixels
     * @param whole    outline of the uncut item, in pixels (used for the skin/rind edges)
     */
    fun draw(
        c: Canvas, item: Item, interior: Boolean, piece: Path, whole: Path,
        cx: Float, cy: Float, size: Float, dp: Float, shadow: Boolean,
    ) {
        val f = F(c, cx, cy, size, dp, whole, item)
        if (shadow) {
            p.style = Paint.Style.FILL; p.color = Color.argb(26, 0, 0, 0)
            for (i in 3 downTo 1) {
                c.save(); c.translate(dp * 1.5f * i, dp * 2.5f * i); c.drawPath(piece, p); c.restore()
            }
        }
        c.save()
        c.clipPath(piece)
        when (item.name) {
            "Apple" -> if (interior) f.appleIn() else f.appleOut()
            "Orange" -> if (interior) f.orangeIn() else f.orangeOut()
            "Egg" -> if (interior) f.eggIn() else f.eggOut()
            "Chocolate bar" -> if (interior) f.chocIn() else f.chocOut()
            "Pear" -> if (interior) f.pearIn() else f.pearOut()
            "Pizza slice" -> f.pizza()
            "Cheese wedge" -> f.cheese()
            "Watermelon slice" -> f.melon()
            "Bread loaf" -> if (interior) f.breadIn() else f.breadOut()
            "Banana" -> if (interior) f.bananaIn() else f.bananaOut()
            "Carrot" -> if (interior) f.carrotIn() else f.carrotOut()
            "Sausage" -> if (interior) f.sausageIn() else f.sausageOut()
            else -> f.fillLinear(0f, -0.5f, 0f, 0.5f, item.flesh, item.skin)
        }
        c.restore()
        p.style = Paint.Style.STROKE; p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = max(1f, dp * 1.1f); p.color = Color.argb(110, 0, 0, 0)
        c.drawPath(piece, p)
        if (!interior) f.extras()
    }

    // ---------- parts that stick out of the outline (stems, leaves) ----------

    private fun F.extras() {
        when (item.name) {
            "Apple" -> {
                line(0f, -0.34f, 0.02f, -0.53f, 0.03f, k(0xFF5D4037))
                ell(0.10f, -0.50f, 0.08f, 0.035f, k(0xFF43A047), -25f)
            }
            "Pear" -> line(0f, -0.46f, 0.045f, -0.59f, 0.026f, k(0xFF5D4037))
            "Orange" -> ell(0.05f, -0.50f, 0.07f, 0.03f, k(0xFF388E3C), -20f)
            "Carrot" -> {
                line(-0.5f, 0f, -0.63f, -0.08f, 0.022f, k(0xFF43A047))
                line(-0.5f, 0f, -0.65f, 0.005f, 0.022f, k(0xFF2E7D32))
                line(-0.5f, 0f, -0.62f, 0.08f, 0.022f, k(0xFF66BB6A))
            }
            else -> {}
        }
    }

    // ---------- items ----------

    private fun F.appleOut() {
        fillRadial(-0.12f, -0.14f, 0.7f, k(0xFFFF8A80), k(0xFFD32F2F), k(0xFF8E1B1B))
        for (i in 0 until 8) {
            val x0 = -0.32f + 0.09f * i
            line(x0, -0.40f, x0 - 0.04f + 0.01f * i, 0.42f, 0.014f, Color.argb(34, 255, 225, 110))
        }
        specular(-0.14f, -0.20f, 0.09f, 0.05f, -35f)
        vignette(k(0xFF3E0808), 0.08f, 36)
    }

    private fun F.appleIn() {
        fillRadial(0f, 0f, 0.55f, k(0xFFFFFDF2), k(0xFFFBF1CF), k(0xFFF0DFA6))
        ell(0f, 0f, 0.12f, 0.17f, Color.argb(70, 200, 170, 90))
        ell(0f, 0f, 0.085f, 0.13f, k(0xFFEBDDA8))
        scatter(11, 40, -0.4f, -0.4f, 0.4f, 0.4f, 0.004f, Color.argb(40, 170, 140, 70))
        ell(-0.035f, 0f, 0.018f, 0.036f, k(0xFF4E2A14), 15f)
        ell(0.035f, 0f, 0.018f, 0.036f, k(0xFF4E2A14), -15f)
        ell(0f, 0.07f, 0.016f, 0.032f, k(0xFF4E2A14))
        rim(0.02f, k(0xFFD32F2F))
        vignette(k(0xFF8A6A2A), 0.1f, 22)
    }

    private fun F.orangeOut() {
        fillRadial(-0.12f, -0.14f, 0.75f, k(0xFFFFB74D), k(0xFFF57C00), k(0xFFC25200))
        scatter(21, 170, -0.5f, -0.5f, 0.5f, 0.5f, 0.005f, Color.argb(70, 120, 50, 0))
        specular(-0.15f, -0.2f, 0.1f, 0.055f, -35f)
        vignette(k(0xFF6B2A00), 0.08f, 34)
    }

    private fun F.orangeIn() {
        fillRadial(0f, 0f, 0.5f, k(0xFFFFCC80), k(0xFFFFA726), k(0xFFFB8C00))
        scatter(22, 140, -0.5f, -0.5f, 0.5f, 0.5f, 0.007f, Color.argb(55, 255, 255, 255))
        for (i in 0 until 10) {
            val a = Math.toRadians(i * 36.0 + 8.0)
            line(0f, 0f, (cos(a) * 0.47).toFloat(), (sin(a) * 0.47).toFloat(), 0.012f, Color.argb(235, 255, 243, 224))
        }
        ell(0f, 0f, 0.03f, 0.03f, k(0xFFFFF3E0))
        rim(0.07f, k(0xFFFFF3E0))   // pith
        rim(0.035f, k(0xFFEF6C00))  // peel
    }

    private fun F.eggOut() {
        fillRadial(-0.1f, -0.15f, 0.8f, k(0xFFFFFFF5), k(0xFFF3E3C3), k(0xFFD9C29A))
        scatter(31, 26, -0.35f, -0.5f, 0.35f, 0.5f, 0.005f, Color.argb(75, 140, 100, 60))
        specular(-0.12f, -0.22f, 0.07f, 0.12f, 20f, 140)
        vignette(k(0xFF6B5532), 0.07f, 30)
    }

    private fun F.eggIn() {
        fillRadial(0f, 0f, 0.6f, k(0xFFFFFFFF), k(0xFFF7F7F0), k(0xFFE2E2D8))
        ell(0f, 0.07f, 0.205f, 0.215f, k(0xFFFF8F00))
        ell(-0.005f, 0.06f, 0.17f, 0.18f, k(0xFFFFB300))
        ell(-0.03f, 0.03f, 0.09f, 0.09f, k(0xFFFFD54F))
        rim(0.012f, k(0xFFEFE2C8))
        vignette(k(0xFF8C8C80), 0.06f, 18)
    }

    private fun F.chocOut() {
        fillLinear(-0.3f, -0.5f, 0.3f, 0.5f, k(0xFF7B5043), k(0xFF4E342E), k(0xFF3A2520))
        for (i in 1..2) {
            val x0 = -0.3f + 0.2f * i
            line(x0, -0.55f, x0, 0.55f, 0.014f, Color.argb(160, 20, 10, 8))
            line(x0 + 0.007f, -0.55f, x0 + 0.007f, 0.55f, 0.006f, Color.argb(70, 255, 220, 200))
        }
        for (j in 1..4) {
            val y0 = -0.5f + 0.2f * j
            line(-0.35f, y0, 0.35f, y0, 0.014f, Color.argb(160, 20, 10, 8))
            line(-0.35f, y0 + 0.007f, 0.35f, y0 + 0.007f, 0.006f, Color.argb(70, 255, 220, 200))
        }
        fillLinear(-0.3f, -0.5f, 0.1f, 0f, Color.argb(55, 255, 255, 255), Color.argb(0, 255, 255, 255))
        vignette(k(0xFF1A0E0A), 0.05f, 40)
    }

    private fun F.chocIn() {
        fillLinear(0f, -0.5f, 0f, 0.5f, k(0xFF5D4037), k(0xFF3E2723))
        scatter(41, 26, -0.3f, -0.5f, 0.3f, 0.5f, 0.005f, Color.argb(70, 20, 10, 5))
        scatter(42, 14, -0.3f, -0.5f, 0.3f, 0.5f, 0.012f, Color.argb(30, 255, 200, 160), 2.5f)
        rim(0.012f, k(0xFF2E1A14))
    }

    private fun F.pearOut() {
        fillRadial(-0.08f, 0.05f, 0.7f, k(0xFFE6EE9C), k(0xFF9CCC65), k(0xFF5E8A2A))
        scatter(51, 90, -0.33f, -0.5f, 0.33f, 0.5f, 0.005f, Color.argb(110, 90, 60, 20))
        ell(0.12f, 0.12f, 0.1f, 0.14f, Color.argb(40, 220, 120, 60), 15f)
        specular(-0.12f, 0.02f, 0.05f, 0.14f, 12f)
        vignette(k(0xFF2F4A10), 0.07f, 34)
    }

    private fun F.pearIn() {
        fillRadial(0f, 0.1f, 0.5f, k(0xFFFFFDE7), k(0xFFF5F0C0), k(0xFFE6DCA0))
        scatter(52, 30, -0.1f, -0.05f, 0.1f, 0.25f, 0.006f, Color.argb(95, 170, 150, 90))
        ell(0f, 0.08f, 0.07f, 0.16f, Color.argb(110, 210, 200, 150))
        ell(-0.016f, 0.1f, 0.014f, 0.03f, k(0xFF3E2723), 10f)
        ell(0.016f, 0.1f, 0.014f, 0.03f, k(0xFF3E2723), -10f)
        rim(0.02f, k(0xFF8BC34A))
        vignette(k(0xFF8A7A30), 0.08f, 20)
    }

    /** Pizza and cheese are drawn the same from outside and in. */
    private fun F.pizza() {
        fillLinear(0f, -0.5f, 0f, 0.5f, k(0xFFFFD54F), k(0xFFFFCA28), k(0xFFF9A825))
        scatter(61, 16, -0.25f, -0.4f, 0.25f, 0.45f, 0.045f, Color.argb(120, 255, 245, 157), 1.3f)
        scatter(62, 9, -0.2f, -0.4f, 0.2f, 0.4f, 0.025f, Color.argb(110, 211, 47, 47))
        // crust
        line(-0.32f, -0.455f, 0.32f, -0.455f, 0.1f, k(0xFFD2914B))
        line(-0.32f, -0.48f, 0.32f, -0.48f, 0.035f, k(0xFFE8B570))
        line(-0.32f, -0.408f, 0.32f, -0.408f, 0.012f, Color.argb(130, 120, 60, 10))
        scatter(63, 30, -0.3f, -0.52f, 0.3f, -0.42f, 0.008f, Color.argb(90, 120, 60, 10))
        // pepperoni
        val pep = arrayOf(floatArrayOf(-0.07f, -0.25f, 0.06f), floatArrayOf(0.08f, -0.10f, 0.055f),
            floatArrayOf(-0.02f, 0.05f, 0.05f), floatArrayOf(0f, 0.25f, 0.04f))
        for (q in pep) {
            ell(q[0], q[1], q[2], q[2], k(0xFF8E1313))
            ell(q[0] - 0.004f, q[1] - 0.004f, q[2] * 0.88f, q[2] * 0.88f, k(0xFFC62828))
            scatter((q[0] * 1000).toLong(), 4, q[0] - q[2] * 0.5f, q[1] - q[2] * 0.5f, q[0] + q[2] * 0.5f, q[1] + q[2] * 0.5f, 0.007f, Color.argb(130, 90, 10, 10))
        }
        ell(0.11f, -0.31f, 0.04f, 0.02f, k(0xFF2E7D32), 40f)
        ell(-0.12f, -0.12f, 0.04f, 0.02f, k(0xFF388E3C), -30f)
        vignette(k(0xFF5A3200), 0.04f, 30)
    }

    private fun F.cheese() {
        fillLinear(-0.5f, -0.25f, 0.5f, 0.25f, k(0xFFFFE082), k(0xFFFFCA28), k(0xFFF9A825))
        val holes = arrayOf(floatArrayOf(0.32f, -0.02f, 0.07f), floatArrayOf(0.12f, 0.1f, 0.05f),
            floatArrayOf(-0.1f, 0.15f, 0.045f), floatArrayOf(0.42f, 0.17f, 0.04f),
            floatArrayOf(-0.28f, 0.2f, 0.03f), floatArrayOf(0.22f, -0.12f, 0.03f))
        for (q in holes) {
            ell(q[0], q[1], q[2], q[2] * 0.9f, k(0xFFD99100))
            ell(q[0] + q[2] * 0.12f, q[1] + q[2] * 0.15f, q[2] * 0.8f, q[2] * 0.7f, k(0xFFF0AE1C))
        }
        scatter(71, 40, -0.5f, -0.25f, 0.5f, 0.25f, 0.004f, Color.argb(50, 160, 100, 0))
        line(-0.55f, 0.23f, 0.55f, 0.23f, 0.035f, k(0xFFD9901A))
        vignette(k(0xFF8A5A00), 0.03f, 28)
    }

    private fun F.melon() {
        fillRadial(0f, -0.25f, 0.5f, k(0xFFFF6B6B), k(0xFFE53935), k(0xFFC62828))
        scatter(81, 40, -0.5f, -0.25f, 0.5f, 0.25f, 0.006f, Color.argb(40, 255, 200, 200))
        val seeds = arrayOf(floatArrayOf(0.20f, 55f), floatArrayOf(0.28f, 100f), floatArrayOf(0.34f, 135f),
            floatArrayOf(0.30f, 35f), floatArrayOf(0.14f, 120f), floatArrayOf(0.36f, 75f),
            floatArrayOf(0.22f, 85f), floatArrayOf(0.38f, 155f), floatArrayOf(0.12f, 70f))
        for (q in seeds) {
            val a = Math.toRadians(q[1].toDouble())
            val u = (cos(a) * q[0]).toFloat(); val v = -0.25f + (sin(a) * q[0]).toFloat()
            ell(u, v, 0.014f, 0.03f, k(0xFF1B1B1B), q[1] - 90f)
            ell(u - 0.003f, v - 0.006f, 0.005f, 0.012f, Color.argb(120, 255, 255, 255), q[1] - 90f)
        }
        ring(0f, -0.25f, 0.405f, 0.02f, k(0xFFF8BBD0))
        ring(0f, -0.25f, 0.435f, 0.05f, k(0xFFE8F5E9))
        ring(0f, -0.25f, 0.485f, 0.06f, k(0xFF2E7D32))
        ring(0f, -0.25f, 0.5f, 0.02f, k(0xFF1B5E20))
        line(-0.55f, -0.25f, 0.55f, -0.25f, 0.012f, Color.argb(90, 120, 0, 0))
    }

    private fun F.breadOut() {
        fillLinear(0f, -0.2f, 0f, 0.2f, k(0xFFE0A15A), k(0xFFC27A32), k(0xFF8E521A))
        scatter(91, 90, -0.5f, -0.2f, 0.5f, 0.1f, 0.006f, Color.argb(75, 255, 248, 230))
        for (i in 0 until 3) {
            val x0 = -0.28f + 0.2f * i
            line(x0, -0.13f, x0 + 0.12f, -0.06f, 0.035f, Color.argb(170, 255, 222, 150))
            line(x0 + 0.01f, -0.12f, x0 + 0.11f, -0.07f, 0.012f, Color.argb(110, 120, 60, 10))
        }
        specular(-0.15f, -0.15f, 0.22f, 0.03f, -8f, 70)
        vignette(k(0xFF4A2508), 0.05f, 40)
    }

    private fun F.breadIn() {
        fillRadial(0f, 0f, 0.6f, k(0xFFFFF3DC), k(0xFFF6DFB5), k(0xFFE9C98F))
        scatter(92, 45, -0.45f, -0.15f, 0.45f, 0.17f, 0.014f, Color.argb(75, 170, 120, 60), 1.6f)
        scatter(93, 80, -0.45f, -0.15f, 0.45f, 0.17f, 0.005f, Color.argb(60, 150, 100, 40))
        rim(0.035f, k(0xFF8E521A))
        vignette(k(0xFF7A4A18), 0.08f, 18)
    }

    private fun F.bananaOut() {
        fillLinear(0f, -0.2f, 0f, 0.3f, k(0xFFFFF176), k(0xFFFFD835), k(0xFFF9A825))
        ridge(0.25f, 0.008f, Color.argb(80, 140, 100, 0))
        ridge(0.5f, 0.01f, Color.argb(95, 140, 100, 0))
        ridge(0.75f, 0.008f, Color.argb(80, 140, 100, 0))
        ridge(0.12f, 0.02f, Color.argb(45, 255, 255, 255))
        scatter(101, 40, -0.5f, -0.1f, 0.5f, 0.3f, 0.004f, Color.argb(80, 110, 70, 10))
        val u = item.unit
        for (i in intArrayOf(0, 40)) {
            val m = P((u[i].x + u[81 - i].x) / 2, (u[i].y + u[81 - i].y) / 2)
            ell(m.x, m.y, 0.03f, 0.03f, k(0xFF4E342E))
        }
        vignette(k(0xFF6B4A00), 0.04f, 34)
    }

    private fun F.bananaIn() {
        fillLinear(0f, -0.2f, 0f, 0.3f, k(0xFFFFFDE7), k(0xFFFFF3C4))
        val u = item.unit
        var i = 4
        while (i < 38) {
            val m = P((u[i].x + u[81 - i].x) / 2, (u[i].y + u[81 - i].y) / 2)
            ell(m.x, m.y, 0.006f, 0.006f, Color.argb(160, 60, 40, 10))
            i += 5
        }
        ridge(0.5f, 0.006f, Color.argb(40, 120, 90, 20))
        rim(0.022f, k(0xFFFBC02D))
        vignette(k(0xFF9A7A00), 0.05f, 18)
    }

    private fun F.carrotOut() {
        fillLinear(0f, -0.1f, 0f, 0.1f, k(0xFFFF9E40), k(0xFFF57C00), k(0xFFD35400))
        for (i in 0 until 11) {
            val x0 = -0.42f + 0.075f * i
            val h = 0.1f * Math.pow((1.0 - (x0 + 0.5)).coerceAtLeast(0.0), 0.8).toFloat()
            line(x0, -h * 0.95f, x0 - 0.005f, -h * 0.25f, 0.006f, Color.argb(95, 120, 40, 0))
            line(x0 + 0.035f, h * 0.25f, x0 + 0.03f, h * 0.95f, 0.006f, Color.argb(95, 120, 40, 0))
        }
        line(-0.4f, -0.04f, 0.35f, -0.012f, 0.014f, Color.argb(80, 255, 255, 255))
        vignette(k(0xFF6B2A00), 0.03f, 36)
    }

    private fun F.carrotIn() {
        fillLinear(0f, -0.1f, 0f, 0.1f, k(0xFFFFB74D), k(0xFFFFA726), k(0xFFFB8C00))
        line(-0.55f, 0f, 0.55f, 0f, 0.045f, Color.argb(130, 255, 224, 178))
        scatter(111, 40, -0.5f, -0.08f, 0.5f, 0.08f, 0.004f, Color.argb(60, 255, 255, 255))
        rim(0.014f, k(0xFFE65100))
    }

    private fun F.sausageOut() {
        fillLinear(0f, -0.13f, 0f, 0.13f, k(0xFFC96A5A), k(0xFF9E3D2E), k(0xFF6B2519))
        for (i in 0 until 6) {
            val x0 = -0.35f + 0.13f * i
            line(x0, -0.14f, x0 + 0.05f, 0.14f, 0.012f, Color.argb(110, 50, 15, 5))
        }
        line(-0.4f, -0.065f, 0.4f, -0.065f, 0.022f, Color.argb(115, 255, 255, 255))
        vignette(k(0xFF2A0A04), 0.05f, 38)
    }

    private fun F.sausageIn() {
        fillLinear(0f, -0.13f, 0f, 0.13f, k(0xFFE8A09A), k(0xFFD98880))
        scatter(121, 55, -0.5f, -0.13f, 0.5f, 0.13f, 0.008f, Color.argb(190, 255, 235, 225))
        scatter(122, 35, -0.5f, -0.13f, 0.5f, 0.13f, 0.005f, Color.argb(120, 110, 40, 35))
        rim(0.014f, k(0xFFA5483A))
    }
}
