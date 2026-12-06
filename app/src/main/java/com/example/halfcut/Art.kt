package com.example.halfcut

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import java.util.Random
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Procedural 3D-looking artwork for every item (code only, no image assets).
 *
 * Each item has two textures, outside and cut face, rendered into a bitmap and cached:
 * the colours are painted in item unit coordinates, then lit from the top-left using a height map
 * derived from the outline. Because the texture is anchored to the whole item, a cut piece shows
 * exactly the part of the picture that lies inside it.
 */
object Art {
    private const val RES = 600          // texture pixels per item unit (longest side)
    private const val THUMB_RES = 240
    private const val PAD = 6
    private const val FINE = 1000f

    /**
     * @param round  true = domed body (fruit, sausage); false = flat top with a bevelled edge
     * @param relief how tall the dome or bevel is, relative to its radius
     * @param bevel  edge radius in item units for flat items
     * @param gloss  strength of the specular highlight
     * @param shine  tightness of the specular highlight
     * @param thick  visible side thickness of the whole item, in item units
     * @param cut    visible side thickness behind a cut face, in item units
     * @param side   colour of that side edge
     */
    private class Look(
        val round: Boolean, val relief: Float, val bevel: Float, val gloss: Float, val shine: Float,
        val thick: Float, val cut: Float, val side: Int,
    )

    private fun look(item: Item): Look = when (item.name) {
        "Apple" -> Look(true, 0.9f, 0f, 0.55f, 38f, 0f, 0.05f, k(0xFF9E1B20))
        "Orange" -> Look(true, 0.9f, 0f, 0.30f, 20f, 0f, 0.05f, k(0xFFD46A08))
        "Egg" -> Look(true, 0.9f, 0f, 0.28f, 24f, 0f, 0.05f, k(0xFFB98557))
        "Chocolate bar" -> Look(false, 1.0f, 0.022f, 0.30f, 18f, 0.045f, 0.05f, k(0xFF3B2013))
        "Pear" -> Look(true, 0.9f, 0f, 0.28f, 22f, 0f, 0.05f, k(0xFF8F9A25))
        "Pizza slice" -> Look(false, 0.8f, 0.02f, 0.16f, 14f, 0.03f, 0.03f, k(0xFFB4742E))
        "Cheese wedge" -> Look(false, 0.8f, 0.018f, 0.20f, 16f, 0.075f, 0.075f, k(0xFFD2931B))
        "Watermelon slice" -> Look(false, 0.8f, 0.016f, 0.22f, 26f, 0.065f, 0.065f, k(0xFF1F5A2A))
        "Bread loaf" -> Look(true, 0.65f, 0f, 0.14f, 12f, 0f, 0.05f, k(0xFF8A4B18))
        "Banana" -> Look(true, 0.95f, 0f, 0.22f, 20f, 0f, 0.032f, k(0xFFC99A12))
        "Carrot" -> Look(true, 0.95f, 0f, 0.22f, 20f, 0f, 0.025f, k(0xFFB9520C))
        "Cookie" -> Look(false, 0.8f, 0.045f, 0.10f, 12f, 0.04f, 0.045f, k(0xFFA0662A))
        "Waffle" -> Look(false, 0.9f, 0.03f, 0.20f, 16f, 0.05f, 0.055f, k(0xFFB06F22))
        "Lemon" -> Look(true, 0.9f, 0f, 0.32f, 22f, 0f, 0.045f, k(0xFFD9AE0A))
        "Kiwi" -> Look(true, 0.9f, 0f, 0.10f, 10f, 0f, 0.045f, k(0xFF6E4A22))
        "Cucumber" -> Look(true, 0.95f, 0f, 0.35f, 26f, 0f, 0.032f, k(0xFF1F4D1C))
        "Butter" -> Look(false, 0.8f, 0.045f, 0.22f, 14f, 0.12f, 0.12f, k(0xFFE0B52E))
        "Macaron" -> Look(true, 0.7f, 0f, 0.18f, 14f, 0f, 0.045f, k(0xFFC24C6E))
        "Strawberry" -> Look(true, 0.9f, 0f, 0.40f, 28f, 0f, 0.045f, k(0xFF9C1420))
        "Ginger root" -> Look(true, 0.85f, 0f, 0.08f, 10f, 0f, 0.035f, k(0xFF9A7842))
        "Octopus" -> Look(true, 0.95f, 0f, 0.40f, 24f, 0f, 0.028f, k(0xFF7C2A48))
        "Lobster" -> Look(true, 0.9f, 0f, 0.55f, 34f, 0f, 0.028f, k(0xFF86190E))
        "Coil sausage" -> Look(true, 0.95f, 0f, 0.55f, 28f, 0f, 0.028f, k(0xFF6E2A17))
        "Broken pretzel" -> Look(true, 0.95f, 0f, 0.35f, 22f, 0f, 0.03f, k(0xFF6C3A0E))
        "Swiss cheese" -> Look(false, 0.8f, 0.02f, 0.18f, 14f, 0.07f, 0.07f, k(0xFFC4982C))
        "Gingerbread" -> Look(false, 0.9f, 0.045f, 0.14f, 12f, 0.035f, 0.035f, k(0xFF84481A))
        "Splattered egg" -> Look(false, 0.8f, 0.035f, 0.30f, 28f, 0.014f, 0.016f, k(0xFFB98A4A))
        "Hooked chilli" -> Look(true, 0.95f, 0f, 0.65f, 36f, 0f, 0.028f, k(0xFF86101A))
        "Forked carrot" -> Look(true, 0.95f, 0f, 0.20f, 18f, 0f, 0.028f, k(0xFFA84A0A))
        "Donut" -> Look(true, 0.9f, 0f, 0.35f, 24f, 0f, 0.06f, k(0xFFB57A3A))
        "Bagel" -> Look(true, 0.9f, 0f, 0.12f, 14f, 0f, 0.06f, k(0xFFB8803A))
        "Pancake" -> Look(false, 0.8f, 0.05f, 0.22f, 18f, 0.09f, 0.09f, k(0xFFB5782A))
        "Whole pizza" -> Look(false, 0.8f, 0.02f, 0.14f, 14f, 0.035f, 0.035f, k(0xFFB4742E))
        "Tomato" -> Look(true, 0.9f, 0f, 0.55f, 30f, 0f, 0.05f, k(0xFF9E1C14))
        "Lime" -> Look(true, 0.9f, 0f, 0.30f, 22f, 0f, 0.045f, k(0xFF4F7A10))
        "Sushi roll" -> Look(false, 0.9f, 0.05f, 0.40f, 24f, 0.1f, 0.1f, k(0xFF121A16))
        "Baguette" -> Look(true, 0.8f, 0f, 0.12f, 12f, 0f, 0.03f, k(0xFF8C5518))
        "Cheese slice" -> Look(false, 0.8f, 0.015f, 0.35f, 26f, 0.02f, 0.02f, k(0xFFD18A12))
        "Ravioli" -> Look(true, 0.55f, 0f, 0.12f, 12f, 0f, 0.05f, k(0xFFC9A55A))
        "Mushroom" -> Look(true, 0.85f, 0f, 0.15f, 14f, 0f, 0.04f, k(0xFF7A5230))
        "Avocado" -> Look(true, 0.9f, 0f, 0.30f, 22f, 0f, 0.05f, k(0xFF1F2E10))
        "Bell pepper" -> Look(true, 0.9f, 0f, 0.60f, 32f, 0f, 0.05f, k(0xFF8A1210))
        "Onion" -> Look(true, 0.9f, 0f, 0.30f, 20f, 0f, 0.05f, k(0xFF8E5A1A))
        "Pineapple" -> Look(true, 0.8f, 0f, 0.10f, 12f, 0f, 0.04f, k(0xFF9A6410))
        "Cupcake" -> Look(true, 0.8f, 0f, 0.20f, 16f, 0f, 0.05f, k(0xFFC9648A))
        "Ice lolly" -> Look(false, 0.9f, 0.05f, 0.50f, 26f, 0.05f, 0.05f, k(0xFFB83A1C))
        "Ice-cream cone" -> Look(true, 0.8f, 0f, 0.25f, 18f, 0f, 0.04f, k(0xFFB07A2C))
        "Drumstick" -> Look(true, 0.95f, 0f, 0.35f, 22f, 0f, 0.04f, k(0xFF7A3E10))
        "Croissant" -> Look(true, 0.95f, 0f, 0.30f, 20f, 0f, 0.04f, k(0xFFA9641E))
        "Heart cookie" -> Look(false, 0.9f, 0.035f, 0.30f, 20f, 0.06f, 0.06f, k(0xFFB07A3A))
        "Taco" -> Look(true, 0.6f, 0f, 0.15f, 14f, 0f, 0.04f, k(0xFFC08A2C))
        "Fish" -> Look(true, 0.9f, 0f, 0.55f, 30f, 0f, 0.03f, k(0xFF3E5A78))
        "Eggplant" -> Look(true, 0.95f, 0f, 0.70f, 36f, 0f, 0.05f, k(0xFF2A0F35))
        "Garlic bulb" -> Look(true, 0.9f, 0f, 0.20f, 16f, 0f, 0.05f, k(0xFFC9BBA8))
        "Cherries" -> Look(true, 0.9f, 0f, 0.70f, 34f, 0f, 0.03f, k(0xFF7A0A18))
        "Grape bunch" -> Look(true, 0.9f, 0f, 0.60f, 30f, 0f, 0.03f, k(0xFF2E1240))
        "Seahorse" -> Look(true, 0.95f, 0f, 0.35f, 22f, 0f, 0.03f, k(0xFFB87420))
        "Snail" -> Look(true, 0.9f, 0f, 0.40f, 24f, 0f, 0.035f, k(0xFF8A4A12))
        "Shrimp" -> Look(true, 0.95f, 0f, 0.45f, 26f, 0f, 0.03f, k(0xFFB8321C))
        "Broccoli" -> Look(true, 0.8f, 0f, 0.10f, 10f, 0f, 0.04f, k(0xFF2E6B22))
        "Honeycomb" -> Look(false, 0.8f, 0.02f, 0.50f, 26f, 0.07f, 0.07f, k(0xFFC27A00))
        "Broken chocolate" -> Look(false, 0.9f, 0.02f, 0.30f, 18f, 0.06f, 0.06f, k(0xFF3B2013))
        "Wishbone" -> Look(true, 0.95f, 0f, 0.50f, 28f, 0f, 0.03f, k(0xFFB8A888))
        "Banana bunch" -> Look(true, 0.95f, 0f, 0.30f, 20f, 0f, 0.03f, k(0xFFC99A12))
        else -> Look(true, 0.95f, 0f, 0.60f, 30f, 0f, 0.032f, k(0xFF6E2A17))   // sausage
    }

    private fun k(v: Long): Int = v.toInt()
    private fun al(alpha: Int, color: Int): Int = (alpha shl 24) or (color and 0xFFFFFF)

    // ---------- public entry ----------

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val matrix = Matrix()

    private class Tex(val shader: BitmapShader, val minX: Float, val minY: Float, val res: Int, val bytes: Int)

    // keyed by item, side, resolution and orientation; old orientations of the hard items drop out
    private val cache = object : LruCache<String, Tex>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Tex) = value.bytes
    }

    /** Builds the thumbnail picture ahead of time (safe to call from a background thread). */
    fun warm(placed: Placed) { texture(placed, false, THUMB_RES) }

    /** How far (in item units) the side edge hangs below the drawn outline. */
    fun depth(item: Item, interior: Boolean): Float = look(item).let { if (interior) it.cut else it.thick }

    /**
     * @param interior false = outside of the whole item, true = cut face of a piece
     * @param piece    outline of what to paint (the whole item or one half), in pixels
     * @param cx       pixel position of the uncut item's centre
     * @param size     pixels per item unit
     * @param shadow   whether to cast a soft shadow onto the surface below
     */
    fun draw(
        c: Canvas, placed: Placed, interior: Boolean, piece: Path,
        cx: Float, cy: Float, size: Float, dp: Float, shadow: Boolean,
    ) {
        val item = placed.item
        val look = look(item)
        val depth = depth(item, interior) * size
        paint.shader = null
        paint.style = Paint.Style.FILL

        if (shadow) {
            paint.color = Color.argb(17, 40, 20, 0)
            for (i in 6 downTo 1) {
                c.save(); c.translate(size * 0.006f * i, depth + size * 0.009f * i)
                c.drawPath(piece, paint); c.restore()
            }
        }

        // side edge: stacked copies of the outline, darkest at the bottom
        if (depth > 0f) {
            val steps = max(2, min(48, ceil(depth / 1.5f).toInt()))
            for (i in steps downTo 1) {
                val t = i.toFloat() / steps
                paint.color = shade(look.side, 1.05f - 0.45f * t)
                c.save(); c.translate(0f, depth * t); c.drawPath(piece, paint); c.restore()
            }
        }

        // small drawings use a smaller texture
        val tex = texture(placed, interior, if (size < THUMB_RES * 1.3f) THUMB_RES else RES)
        val scale = size / tex.res
        matrix.setScale(scale, scale)
        matrix.postTranslate(cx + tex.minX * size - PAD * scale, cy + tex.minY * size - PAD * scale)
        tex.shader.setLocalMatrix(matrix)
        paint.color = Color.BLACK        // a shader is modulated by the paint's alpha, so keep it opaque
        paint.shader = tex.shader
        c.drawPath(piece, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = max(1f, dp * 0.7f)
        paint.color = al(90, shade(look.side, 0.45f))
        c.drawPath(piece, paint)

        if (!interior) extras(c, placed, cx, cy, size)
    }

    private fun shade(color: Int, f: Float): Int = Color.rgb(
        min(255, (Color.red(color) * f).toInt()),
        min(255, (Color.green(color) * f).toInt()),
        min(255, (Color.blue(color) * f).toInt()),
    )

    // ---------- parts that stick out of the outline (stems, leaves) ----------

    private fun extras(c: Canvas, placed: Placed, cx: Float, cy: Float, size: Float) {
        val item = placed.item
        c.save()
        c.translate(cx, cy); c.scale(size, size)
        orient(c, placed)
        val p = Pen(c, item)
        when (item.name) {
            "Apple" -> {
                p.stem(0f, -0.35f, -0.005f, -0.47f, 0.035f, -0.54f, 0.032f)
                p.leaf(0.018f, -0.47f, 0.19f, -0.52f, 0.06f)
            }
            "Pear" -> p.stem(0f, -0.47f, 0.0f, -0.55f, 0.055f, -0.60f, 0.028f)
            "Orange" -> {
                p.leaf(0.01f, -0.47f, 0.15f, -0.53f, 0.045f)
                p.oval(0f, -0.472f, 0.028f, 0.016f, k(0xFF5C7A22))
            }
            "Tomato" -> {
                for (i in 0 until 5) {
                    val a = Math.toRadians(i * 72.0 - 90.0)
                    p.leaf(0f, -0.42f, (cos(a) * 0.16).toFloat(), -0.42f + (sin(a) * 0.1).toFloat(), 0.04f)
                }
                p.oval(0f, -0.425f, 0.025f, 0.018f, k(0xFF4A6B1E))
            }
            "Bell pepper" -> p.stem(0f, -0.48f, 0.01f, -0.55f, 0.04f, -0.6f, 0.05f)
            "Eggplant" -> {
                for (a in intArrayOf(-62, -24, 24, 62)) {
                    val t = Math.toRadians(a.toDouble())
                    p.leaf(0f, -0.49f, (sin(t) * 0.12).toFloat(), -0.49f + (0.08 - cos(t) * 0.04).toFloat(), 0.03f)
                }
                p.oval(0f, -0.5f, 0.09f, 0.03f, k(0xFF4E8A2E))
                p.stem(0f, -0.5f, 0.0f, -0.55f, 0.03f, -0.6f, 0.045f)
            }
            "Strawberry" -> {
                for (a in intArrayOf(-80, -45, -12, 22, 55, 82)) {
                    val t = Math.toRadians(a.toDouble())
                    p.leaf(0f, -0.455f, (sin(t) * 0.2).toFloat(), -0.455f + (0.11 - cos(t) * 0.14).toFloat(), 0.04f)
                }
                p.stem(0f, -0.46f, -0.01f, -0.52f, 0.03f, -0.56f, 0.028f)
            }
            "Lobster" -> p.raw {
                for (side in floatArrayOf(-1f, 1f)) {
                    val feeler = Path().apply { moveTo(side * 0.05f, -0.36f); quadTo(side * 0.14f, -0.8f, side * 0.34f, -1.0f) }
                    p.stroke(feeler, 0.018f, k(0xFFB02A18))
                }
            }
            "Hooked chilli" -> p.raw { p.stem(-0.62f, -0.64f, -0.76f, -0.72f, -0.78f, -0.9f, 0.075f) }
            "Forked carrot" -> p.raw {
                p.leaf(-0.04f, -0.86f, -0.4f, -1.08f, 0.07f)
                p.leaf(0.04f, -0.86f, 0.34f, -1.1f, 0.07f)
                p.leaf(0f, -0.87f, -0.04f, -1.18f, 0.08f)
            }
            "Carrot" -> {
                p.leaf(-0.49f, -0.01f, -0.59f, -0.08f, 0.024f)
                p.leaf(-0.49f, 0.01f, -0.585f, 0.075f, 0.024f)
                p.leaf(-0.49f, 0f, -0.615f, -0.004f, 0.027f)
            }
            "Banana" -> {
                val u = item.unit
                val ax = (u[0].x + u[81].x) / 2; val ay = (u[0].y + u[81].y) / 2
                val bx = (u[1].x + u[80].x) / 2; val by = (u[1].y + u[80].y) / 2
                val dx = ax - bx; val dy = ay - by
                val len = max(0.0001f, sqrt(dx * dx + dy * dy))
                p.stem(ax, ay, ax + dx / len * 0.025f, ay + dy / len * 0.025f,
                    ax + dx / len * 0.05f, ay + dy / len * 0.05f, 0.034f)
            }
        }
        c.restore()
    }

    /** Turns a canvas that is in placed coordinates into the item's own coordinates. */
    private fun orient(c: Canvas, placed: Placed) {
        c.translate(-placed.offset.x, -placed.offset.y)
        c.rotate(placed.angle)
        if (placed.mirror) c.scale(-1f, 1f)
    }

    // ---------- painting helpers (item unit coordinates) ----------

    private class Pen(val c: Canvas, val item: Item) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rf = RectF()

        private var inRaw = false

        val outline: Path by lazy { ringsPath(item.rings) }

        /** Paints in the coordinates the shape was designed in (see [Item.mid] and [Item.span]). */
        fun raw(block: () -> Unit) {
            c.save()
            c.scale(1 / item.span, 1 / item.span)
            c.translate(-item.mid.x, -item.mid.y)
            inRaw = true
            block()
            inRaw = false
            c.restore()
        }

        private val fine = Matrix().apply { setScale(FINE, FINE) }
        private val scaled = Path()

        private fun reset(color: Int, blur: Float): Paint {
            p.reset(); p.isAntiAlias = true; p.color = color
            if (blur > 0f) p.maskFilter = BlurMaskFilter(blur * FINE, BlurMaskFilter.Blur.NORMAL)
            return p
        }

        /**
         * Runs [block] on a canvas where one item unit is [FINE] drawing units. BlurMaskFilter adds a
         * fixed 0.5 drawing units to its blur, which at item scale would smear shapes away entirely.
         */
        private inline fun fine(block: () -> Unit) {
            c.save(); c.scale(1 / FINE, 1 / FINE); block(); c.restore()
        }

        fun base(color: Int) = c.drawColor(color)

        fun radial(u: Float, v: Float, r: Float, vararg cols: Int) {
            reset(Color.BLACK, 0f).shader = RadialGradient(u, v, r, cols, null, Shader.TileMode.CLAMP)
            c.drawPaint(p)
        }

        fun linear(u0: Float, v0: Float, u1: Float, v1: Float, vararg cols: Int) {
            reset(Color.BLACK, 0f).shader = LinearGradient(u0, v0, u1, v1, cols, null, Shader.TileMode.CLAMP)
            c.drawPaint(p)
        }

        fun oval(u: Float, v: Float, rw: Float, rh: Float, color: Int, deg: Float = 0f, blur: Float = 0f) = fine {
            reset(color, blur)
            c.rotate(deg, u * FINE, v * FINE)
            rf.set((u - rw) * FINE, (v - rh) * FINE, (u + rw) * FINE, (v + rh) * FINE)
            c.drawOval(rf, p)
        }

        fun path(path: Path, color: Int, blur: Float = 0f) = fine {
            reset(color, blur)
            path.transform(fine, scaled)
            c.drawPath(scaled, p)
        }

        fun stroke(path: Path, w: Float, color: Int, blur: Float = 0f) = fine {
            reset(color, blur)
            p.style = Paint.Style.STROKE; p.strokeWidth = w * FINE
            p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            path.transform(fine, scaled)
            c.drawPath(scaled, p)
        }

        fun line(u0: Float, v0: Float, u1: Float, v1: Float, w: Float, color: Int, blur: Float = 0f) =
            stroke(Path().apply { moveTo(u0, v0); lineTo(u1, v1) }, w, color, blur)

        /** A band of the given width running just inside the outline (skin, peel, crust). */
        fun rim(w: Float, color: Int, blur: Float = 0f) = stroke(outline, w * 2, color, blur)

        fun ring(u: Float, v: Float, r: Float, w: Float, color: Int, blur: Float = 0f) = fine {
            reset(color, blur)
            p.style = Paint.Style.STROKE; p.strokeWidth = w * FINE
            c.drawCircle(u * FINE, v * FINE, r * FINE, p)
        }

        /** An almond-shaped seed, shaded, pointing along [deg] (0 = vertical). */
        fun seed(u: Float, v: Float, rw: Float, rh: Float, deg: Float, color: Int, shine: Int) {
            c.save(); c.rotate(deg, u, v)
            val path = Path().apply {
                moveTo(u, v - rh)
                cubicTo(u + rw * 1.3f, v - rh * 0.2f, u + rw, v + rh, u, v + rh)
                cubicTo(u - rw, v + rh, u - rw * 1.3f, v - rh * 0.2f, u, v - rh)
                close()
            }
            path(path, color)
            oval(u - rw * 0.3f, v + rh * 0.15f, rw * 0.25f, rh * 0.4f, shine)
            c.restore()
        }

        fun stem(u0: Float, v0: Float, mu: Float, mv: Float, u1: Float, v1: Float, w: Float) {
            val path = Path().apply { moveTo(u0, v0); quadTo(mu, mv, u1, v1) }
            stroke(path, w, k(0xFF4A3018))
            c.save(); c.translate(-w * 0.18f, 0f); stroke(path, w * 0.35f, k(0xFF8D6A3E)); c.restore()
        }

        fun leaf(u0: Float, v0: Float, u1: Float, v1: Float, w: Float) {
            val dx = u1 - u0; val dy = v1 - v0
            val len = max(0.0001f, sqrt(dx * dx + dy * dy))
            val nx = -dy / len * w; val ny = dx / len * w
            val mu = u0 + dx * 0.5f; val mv = v0 + dy * 0.5f
            val path = Path().apply {
                moveTo(u0, v0); quadTo(mu + nx, mv + ny, u1, v1); quadTo(mu - nx, mv - ny, u0, v0); close()
            }
            reset(Color.BLACK, 0f).shader =
                LinearGradient(mu + nx, mv + ny, mu - nx, mv - ny, k(0xFF7CB342), k(0xFF2E6B1F), Shader.TileMode.CLAMP)
            c.drawPath(path, p)
            line(u0, v0, u0 + dx * 0.85f, v0 + dy * 0.85f, w * 0.1f, al(150, k(0xFFC5E1A5)))
        }

        /** Line along the banana at [frac] between its outer and inner edge. */
        fun ridge(frac: Float): Path {
            val u = item.unit
            val path = Path()
            for (i in 0 until 41) {
                val o = u[i]; val inn = u[81 - i]
                val px = o.x + (inn.x - o.x) * frac; val py = o.y + (inn.y - o.y) * frac
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            return path
        }
    }

    // ---------- texture building ----------

    /** All rings as one path; even-odd filling leaves the holes open. */
    fun ringsPath(rings: List<List<P>>, ox: Float = 0f, oy: Float = 0f, s: Float = 1f): Path {
        val path = Path()
        path.fillType = Path.FillType.EVEN_ODD
        for (ring in rings) {
            ring.forEachIndexed { i, q ->
                if (i == 0) path.moveTo(ox + q.x * s, oy + q.y * s) else path.lineTo(ox + q.x * s, oy + q.y * s)
            }
            path.close()
        }
        return path
    }

    private fun texture(placed: Placed, interior: Boolean, res: Int): Tex {
        val item = placed.item
        val key = "${item.name}/$interior/$res/${placed.angle}/${placed.mirror}"
        cache.get(key)?.let { return it }

        val outer = placed.rings[0]
        val minX = outer.minOf { it.x }; val maxX = outer.maxOf { it.x }
        val minY = outer.minOf { it.y }; val maxY = outer.maxOf { it.y }
        val w = ceil((maxX - minX) * res).toInt() + PAD * 2
        val h = ceil((maxY - minY) * res).toInt() + PAD * 2

        fun canvasFor(b: Bitmap) = Canvas(b).apply {
            translate(PAD.toFloat(), PAD.toFloat())
            scale(res.toFloat(), res.toFloat())
            translate(-minX, -minY)
        }

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paintCanvas = canvasFor(bmp)
        orient(paintCanvas, placed)
        val pen = Pen(paintCanvas, item)
        if (interior) pen.paintInside() else pen.paintOutside()

        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        canvasFor(mask).drawPath(ringsPath(placed.rings), Paint(Paint.ANTI_ALIAS_FLAG))
        val maskPx = IntArray(w * h)
        mask.getPixels(maskPx, 0, w, 0, 0, w, h)
        mask.recycle()
        val inside = BooleanArray(w * h) { Color.alpha(maskPx[it]) > 127 }
        val dist = distanceToEdge(inside, w, h)

        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        if (interior) lightFace(px, dist, w, h, item, res)
        else lightBody(px, dist, inside, w, h, placed, look(item), minX, minY, res)
        bmp.setPixels(px, 0, w, 0, 0, w, h)
        bmp.setHasMipMap(true)           // keeps downscaled drawings smooth

        val tex = Tex(BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP), minX, minY, res, w * h * 4)
        cache.put(key, tex)
        return tex
    }

    /** Euclidean distance in pixels from each inside pixel to the nearest outside one. */
    private fun distanceToEdge(inside: BooleanArray, w: Int, h: Int): FloatArray {
        val far = 1e9f
        val g = FloatArray(w * h) { if (inside[it]) far else 0f }
        val n = max(w, h)
        val f = FloatArray(n); val out = FloatArray(n)
        val v = IntArray(n); val z = FloatArray(n + 1)
        fun pass(len: Int) {
            var q = 0; v[0] = 0; z[0] = -far; z[1] = far
            for (i in 1 until len) {
                var s: Float
                while (true) {
                    val j = v[q]
                    s = ((f[i] + i.toFloat() * i) - (f[j] + j.toFloat() * j)) / (2f * (i - j))
                    if (s <= z[q] && q > 0) q-- else break
                }
                q++; v[q] = i; z[q] = s; z[q + 1] = far
            }
            q = 0
            for (i in 0 until len) {
                while (z[q + 1] < i) q++
                val d = (i - v[q]).toFloat()
                out[i] = d * d + f[v[q]]
            }
        }
        for (x in 0 until w) {
            for (y in 0 until h) f[y] = g[y * w + x]
            pass(h)
            for (y in 0 until h) g[y * w + x] = out[y]
        }
        for (y in 0 until h) {
            for (x in 0 until w) f[x] = g[y * w + x]
            pass(w)
            for (x in 0 until w) g[y * w + x] = sqrt(out[x])
        }
        return g
    }

    /**
     * Height of a smooth balloon blown up inside the outline: solve laplacian(u) = -4 with u = 0 on the
     * edge and take sqrt(u). A circle gives an exact sphere, with no creases for any other shape.
     */
    private fun inflate(inside: BooleanArray, w: Int, h: Int): FloatArray {
        val step = 3
        val gw = w / step + 2; val gh = h / step + 2
        val open = BooleanArray(gw * gh) {
            val x = (it % gw) * step; val y = (it / gw) * step
            x < w && y < h && inside[y * w + x]
        }
        val u = FloatArray(gw * gh)
        val source = 4f * step * step
        repeat(260) {
            for (y in 1 until gh - 1) for (x in 1 until gw - 1) {
                val i = y * gw + x
                if (!open[i]) continue
                val next = (u[i - 1] + u[i + 1] + u[i - gw] + u[i + gw] + source) / 4f
                u[i] += 1.92f * (next - u[i])          // over-relaxation to converge quickly
            }
        }
        return FloatArray(w * h) {
            val fx = (it % w).toFloat() / step; val fy = (it / w).toFloat() / step
            val x = fx.toInt(); val y = fy.toInt(); val tx = fx - x; val ty = fy - y
            val i = y * gw + x
            val top = u[i] + (u[i + 1] - u[i]) * tx
            val low = u[i + gw] + (u[i + gw + 1] - u[i + gw]) * tx
            sqrt(max(0f, top + (low - top) * ty))
        }
    }

    private fun blur(a: FloatArray, w: Int, h: Int, r: Int) {
        val line = FloatArray(max(w, h))
        fun run(start: Int, step: Int, len: Int) {
            for (i in 0 until len) line[i] = a[start + i * step]
            var sum = 0f
            for (i in -r..r) sum += line[i.coerceIn(0, len - 1)]
            for (i in 0 until len) {
                a[start + i * step] = sum / (2 * r + 1)
                sum += line[min(len - 1, i + r + 1)] - line[max(0, i - r)]
            }
        }
        repeat(2) {
            for (y in 0 until h) run(y * w, 1, w)
            for (x in 0 until w) run(x, w, h)
        }
    }

    /** Extra surface relief on top of the basic shape, in item units. */
    private fun bump(name: String, u: Float, v: Float): Float = when (name) {
        // raised squares with grooves between them
        "Chocolate bar" -> {
            val fx = ((u + 0.3f) / 0.2f).let { it - kotlin.math.floor(it) }
            val fy = ((v + 0.5f) / 0.2f).let { it - kotlin.math.floor(it) }
            val edge = min(min(fx, 1 - fx), min(fy, 1 - fy)) * 0.2f
            0.022f * ((edge - 0.006f) / 0.024f).coerceIn(0f, 1f)
        }
        // hollow where the stem sits
        "Apple" -> -0.07f * kotlin.math.exp(-(u * u / 0.012f + (v + 0.36f) * (v + 0.36f) / 0.004f))
        // puffy crust
        "Pizza slice" -> {
            val t = ((u + 0.262f) / 0.524f).coerceIn(0f, 1f)
            val d = abs(v - (-0.385f - 0.082f * sin(Math.PI * t).toFloat()))
            if (d < 0.048f) 0.8f * sqrt(0.048f * 0.048f - d * d) else 0f
        }
        // square pockets
        "Waffle" -> {
            val fx = ((u + 0.4f) / 0.2f).let { it - kotlin.math.floor(it) }
            val fy = ((v + 0.4f) / 0.2f).let { it - kotlin.math.floor(it) }
            val edge = min(min(fx, 1 - fx), min(fy, 1 - fy)) * 0.2f
            if (abs(u) < 0.4f && abs(v) < 0.4f) -0.03f * ((edge - 0.02f) / 0.025f).coerceIn(0f, 1f) else 0f
        }
        // the domed yolk
        "Splattered egg" -> {
            val d = (u + 0.07f) * (u + 0.07f) + (v - 0.01f) * (v - 0.01f)
            if (d < 0.0144f) 0.8f * sqrt(0.0144f - d) else 0f
        }
        else -> 0f
    }

    /** Light the outside as a solid object: key light from the top-left plus a glossy highlight. */
    private fun lightBody(
        px: IntArray, dist: FloatArray, inside: BooleanArray, w: Int, h: Int,
        placed: Placed, look: Look, minX: Float, minY: Float, res: Int,
    ) {
        val radius = look.bevel * res
        val dome = if (look.round) inflate(inside, w, h) else null

        val z = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (!inside[i]) continue
            val d = min(dist[i], radius)
            val base = dome?.get(i) ?: sqrt(max(0f, d * (2 * radius - d)))
            val q = placed.toItem((x - PAD).toFloat() / res + minX, (y - PAD).toFloat() / res + minY)
            z[i] = base * look.relief + bump(placed.item.name, q.x, q.y) * res
        }
        blur(z, w, h, if (look.round) 3 else 2)

        var lx = -0.50f; var ly = -0.62f; var lz = 0.61f
        val ll = sqrt(lx * lx + ly * ly + lz * lz); lx /= ll; ly /= ll; lz /= ll
        // half-way vector between the light and the viewer
        var hx = lx; var hy = ly; var hz = lz + 1f
        val hl = sqrt(hx * hx + hy * hy + hz * hz); hx /= hl; hy /= hl; hz /= hl

        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val gx = (z[y * w + min(w - 1, x + 1)] - z[y * w + max(0, x - 1)]) / 2f
            val gy = (z[min(h - 1, y + 1) * w + x] - z[max(0, y - 1) * w + x]) / 2f
            val len = sqrt(gx * gx + gy * gy + 1f)
            val nx = -gx / len; val ny = -gy / len; val nz = 1f / len

            // a flat surface facing the viewer keeps its painted colour (light = 1)
            val diffuse = max(0f, nx * lx + ny * ly + nz * lz)
            var light = 0.46f + 0.54f * diffuse / lz
            // a little bounce light along the lower edge stops the shadow side going muddy
            light += 0.12f * max(0f, ny) * (1f - nz)
            if (!inside[i]) light = 0.6f          // avoids a bright fringe on the anti-aliased edge
            val spec = if (inside[i]) look.gloss * max(0f, nx * hx + ny * hy + nz * hz).pow(look.shine) else 0f

            px[i] = tone(px[i], light, spec)
        }
    }

    /** Cut faces are flat: keep true colours, with a slight directional falloff and a moist sheen. */
    private fun lightFace(px: IntArray, dist: FloatArray, w: Int, h: Int, item: Item, res: Int) {
        val sheen = when (item.name) {
            "Apple", "Orange", "Pear", "Watermelon slice", "Lemon", "Kiwi", "Strawberry", "Cucumber" -> 0.12f
            "Egg", "Sausage", "Carrot", "Banana", "Cheese wedge", "Pizza slice" -> 0.07f
            else -> 0.03f
        }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            val tx = x.toFloat() / w; val ty = y.toFloat() / h
            val edge = (dist[i] / (0.03f * res)).coerceIn(0f, 1f)
            val light = (1.07f - 0.13f * (tx + ty) / 2f) * (0.9f + 0.1f * edge)
            val dx = tx - 0.3f; val dy = ty - 0.27f
            val spec = sheen * max(0f, 1f - (dx * dx + dy * dy) / 0.07f)
            px[i] = tone(px[i], light, spec)
        }
    }

    private fun tone(color: Int, light: Float, spec: Float): Int {
        fun ch(c: Int): Int {
            var v = if (light <= 1f) c * light else c + (255 - c) * (light - 1f) * 0.35f
            v += (255 - v) * spec
            return v.toInt().coerceIn(0, 255)
        }
        return Color.rgb(ch((color shr 16) and 255), ch((color shr 8) and 255), ch(color and 255))
    }

    // ---------- items ----------

    private fun Pen.paintOutside() = when (item.name) {
        "Apple" -> appleOut()
        "Orange" -> orangeOut()
        "Egg" -> eggOut()
        "Chocolate bar" -> chocOut()
        "Pear" -> pearOut()
        "Pizza slice" -> pizza()
        "Cheese wedge" -> cheese()
        "Watermelon slice" -> melon()
        "Bread loaf" -> breadOut()
        "Banana" -> bananaOut()
        "Carrot" -> carrotOut()
        "Sausage" -> sausageOut()
        "Cookie" -> cookie()
        "Waffle" -> waffleOut()
        "Lemon" -> lemonOut()
        "Kiwi" -> kiwiOut()
        "Cucumber" -> cucumberOut()
        "Butter" -> butterOut()
        "Macaron" -> macaronOut()
        "Strawberry" -> strawberryOut()
        "Ginger root" -> raw { gingerOut() }
        "Octopus" -> raw { octopusOut() }
        "Lobster" -> raw { lobsterOut() }
        "Coil sausage" -> raw { coilOut() }
        "Broken pretzel" -> raw { pretzelOut() }
        "Swiss cheese" -> raw { swiss() }
        "Gingerbread" -> raw { gingerbreadOut() }
        "Splattered egg" -> raw { splat() }
        "Hooked chilli" -> raw { chilliOut() }
        "Forked carrot" -> raw { forkedOut() }
        "Donut" -> donutOut()
        "Bagel" -> bagelOut()
        "Pancake" -> pancakeOut()
        "Whole pizza" -> wholePizza()
        "Tomato" -> tomatoOut()
        "Lime" -> limeOut()
        "Sushi roll" -> sushi()
        "Baguette" -> baguetteOut()
        "Cheese slice" -> cheeseSlice()
        "Ravioli" -> ravioliOut()
        "Mushroom" -> raw { mushroomOut() }
        "Avocado" -> avocadoOut()
        "Bell pepper" -> pepperOut()
        "Onion" -> onionOut()
        "Pineapple" -> raw { pineappleOut() }
        "Cupcake" -> raw { cupcake(false) }
        "Ice lolly" -> raw { popsicle() }
        "Ice-cream cone" -> raw { coneOut() }
        "Drumstick" -> raw { drumstickOut() }
        "Croissant" -> raw { croissantOut() }
        "Heart cookie" -> heartCookie()
        "Taco" -> raw { taco() }
        "Fish" -> raw { fishOut() }
        "Eggplant" -> eggplantOut()
        "Garlic bulb" -> garlicOut()
        "Cherries" -> raw { cherries(false) }
        "Grape bunch" -> raw { grapes(false) }
        "Seahorse" -> raw { seahorseOut() }
        "Snail" -> raw { snail(false) }
        "Shrimp" -> raw { shrimpOut() }
        "Broccoli" -> raw { broccoli(false) }
        "Honeycomb" -> raw { honeycomb() }
        "Broken chocolate" -> raw { brokenChocOut() }
        "Wishbone" -> raw { wishbone(false) }
        "Banana bunch" -> raw { bananaBunchOut() }
        else -> base(item.skin)
    }

    private fun Pen.paintInside() = when (item.name) {
        "Apple" -> appleIn()
        "Orange" -> orangeIn()
        "Egg" -> eggIn()
        "Chocolate bar" -> chocIn()
        "Pear" -> pearIn()
        "Pizza slice" -> pizza()          // flat foods show the same face before and after the cut
        "Cheese wedge" -> cheese()
        "Watermelon slice" -> melon()
        "Bread loaf" -> breadIn()
        "Banana" -> bananaIn()
        "Carrot" -> carrotIn()
        "Sausage" -> sausageIn()
        "Cookie" -> cookieIn()
        "Waffle" -> waffleIn()
        "Lemon" -> lemonIn()
        "Kiwi" -> kiwiIn()
        "Cucumber" -> cucumberIn()
        "Butter" -> butterIn()
        "Macaron" -> macaronIn()
        "Strawberry" -> strawberryIn()
        "Ginger root" -> raw { gingerIn() }
        "Octopus" -> raw { octopusIn() }
        "Lobster" -> raw { lobsterIn() }
        "Coil sausage" -> raw { coilIn() }
        "Broken pretzel" -> raw { pretzelIn() }
        "Swiss cheese" -> raw { swiss() }
        "Gingerbread" -> raw { gingerbreadIn() }
        "Splattered egg" -> raw { splat() }       // flat: the same face before and after
        "Hooked chilli" -> raw { chilliIn() }
        "Forked carrot" -> raw { forkedIn() }
        "Donut" -> donutIn()
        "Bagel" -> bagelIn()
        "Pancake" -> pancakeIn()
        "Whole pizza" -> wholePizza()
        "Tomato" -> tomatoIn()
        "Lime" -> citrusIn(k(0xFF6F9F1C), k(0xFFEAF3C8), k(0xFFB6D95A), k(0xFFD9EC9A), 0.462f, 0.39f)
        "Sushi roll" -> sushi()
        "Baguette" -> baguetteIn()
        "Cheese slice" -> cheeseSlice()
        "Ravioli" -> ravioliIn()
        "Mushroom" -> raw { mushroomIn() }
        "Avocado" -> avocadoIn()
        "Bell pepper" -> pepperIn()
        "Onion" -> onionIn()
        "Pineapple" -> raw { pineappleIn() }
        "Cupcake" -> raw { cupcake(true) }
        "Ice lolly" -> raw { popsicle() }
        "Ice-cream cone" -> raw { coneIn() }
        "Drumstick" -> raw { drumstickIn() }
        "Croissant" -> raw { croissantIn() }
        "Heart cookie" -> heartCookie()
        "Taco" -> raw { taco() }
        "Fish" -> raw { fishIn() }
        "Eggplant" -> eggplantIn()
        "Garlic bulb" -> garlicIn()
        "Cherries" -> raw { cherries(true) }
        "Grape bunch" -> raw { grapes(true) }
        "Seahorse" -> raw { seahorseIn() }
        "Snail" -> raw { snail(true) }
        "Shrimp" -> raw { shrimpIn() }
        "Broccoli" -> raw { broccoli(true) }
        "Honeycomb" -> raw { honeycomb() }
        "Broken chocolate" -> raw { brokenChocIn() }
        "Wishbone" -> raw { wishbone(true) }
        "Banana bunch" -> raw { bananaBunchIn() }
        else -> base(item.flesh)
    }

    private fun Pen.appleOut() {
        base(k(0xFFC4151F))
        oval(0.22f, 0.12f, 0.24f, 0.32f, al(200, k(0xFF8E0C1C)), 15f, 0.1f)
        oval(-0.20f, 0.18f, 0.16f, 0.20f, al(150, k(0xFFE8542A)), -20f, 0.1f)
        oval(0.02f, -0.34f, 0.26f, 0.10f, al(190, k(0xFFD9A62E)), 0f, 0.07f)
        // faint streaks following the curve of the fruit
        for (i in -3..3) {
            val path = Path().apply {
                moveTo(i * 0.025f, -0.38f); cubicTo(i * 0.17f, -0.25f, i * 0.17f, 0.25f, i * 0.03f, 0.44f)
            }
            stroke(path, 0.024f, al(22, k(0xFFFFB347)), 0.018f)
        }
        oval(0f, -0.36f, 0.09f, 0.04f, al(170, k(0xFF6E3A10)), 0f, 0.03f)
    }

    private fun Pen.appleIn() {
        radial(0f, 0f, 0.5f, k(0xFFFFF6D8), k(0xFFFBEFC4), k(0xFFF3E2A8))
        // core: the two rounded lobes with a faint outline around the seed chambers
        for (side in intArrayOf(-1, 1)) {
            val core = Path().apply {
                moveTo(0f, -0.19f)
                cubicTo(side * 0.17f, -0.14f, side * 0.19f, 0.14f, 0f, 0.17f)
            }
            stroke(core, 0.014f, al(150, k(0xFFC8B261)), 0.004f)
            oval(side * 0.05f, 0f, 0.04f, 0.085f, k(0xFFE6D189), side * -14f, 0.006f)
            seed(side * 0.05f, 0.005f, 0.022f, 0.045f, side * -18f, k(0xFF4B220C), k(0xFF8A4A22))
        }
        line(0f, -0.38f, 0f, -0.19f, 0.012f, al(150, k(0xFF9C8238)), 0.004f)
        line(0f, 0.17f, 0f, 0.38f, 0.01f, al(110, k(0xFF9C8238)), 0.004f)
        oval(0f, 0.39f, 0.03f, 0.022f, al(180, k(0xFF7A5A25)), 0f, 0.008f)
        rim(0.032f, al(120, k(0xFFE8C87A)), 0.012f)
        rim(0.017f, k(0xFFB8141E))
    }

    private fun Pen.orangeOut() {
        base(k(0xFFFA8A0A))
        oval(0.2f, 0.18f, 0.3f, 0.3f, al(130, k(0xFFE56A00)), 0f, 0.12f)
        oval(-0.15f, -0.15f, 0.22f, 0.2f, al(150, k(0xFFFFA726)), 0f, 0.12f)
        // soft pores of the peel
        val r = Random(21)
        var gy = -0.5f
        var row = 0
        while (gy < 0.5f) {
            var gx = -0.5f + (row % 2) * 0.019f
            while (gx < 0.5f) {
                val u = gx + (r.nextFloat() - 0.5f) * 0.018f
                val v = gy + (r.nextFloat() - 0.5f) * 0.018f
                oval(u, v, 0.0065f, 0.0065f, al(40, k(0xFFA84300)), 0f, 0.003f)
                oval(u + 0.004f, v + 0.005f, 0.005f, 0.005f, al(38, k(0xFFFFD08A)), 0f, 0.003f)
                gx += 0.038f
            }
            gy += 0.033f; row++
        }
    }

    private fun Pen.orangeIn() {
        base(k(0xFFF57C00))
        oval(0f, 0f, 0.462f, 0.462f, k(0xFFFFF1D6))            // white pith
        val n = 10
        val inner = 0.045f; val outer = 0.425f
        for (i in 0 until n) {
            val a0 = i * 360f / n + 3.2f
            val a1 = (i + 1) * 360f / n - 3.2f
            val mid = Math.toRadians((a0 + a1) / 2.0)
            val seg = Path().apply {
                val s0 = Math.toRadians(a0.toDouble()); val s1 = Math.toRadians(a1.toDouble())
                moveTo((cos(mid) * inner).toFloat(), (sin(mid) * inner).toFloat())
                lineTo((cos(s0) * (outer - 0.05f)).toFloat(), (sin(s0) * (outer - 0.05f)).toFloat())
                val cr = outer + 0.035f
                cubicTo(
                    (cos(s0) * cr).toFloat(), (sin(s0) * cr).toFloat(),
                    (cos(s1) * cr).toFloat(), (sin(s1) * cr).toFloat(),
                    (cos(s1) * (outer - 0.05f)).toFloat(), (sin(s1) * (outer - 0.05f)).toFloat(),
                )
                close()
            }
            path(seg, k(0xFFFFA114))
            c.save(); c.clipPath(seg)
            oval((cos(mid) * 0.28f).toFloat(), (sin(mid) * 0.28f).toFloat(), 0.12f, 0.06f,
                al(210, k(0xFFFFC043)), Math.toDegrees(mid).toFloat(), 0.035f)
            // juice sacs fanning out from the centre
            for (j in -2..2) {
                val a = mid + j * 0.085
                val r0 = 0.13f + abs(j) * 0.04f
                line((cos(a) * r0).toFloat(), (sin(a) * r0).toFloat(),
                    (cos(a) * 0.37f).toFloat(), (sin(a) * 0.37f).toFloat(), 0.013f, al(90, k(0xFFFFD978)), 0.004f)
            }
            c.restore()
            stroke(seg, 0.007f, al(150, k(0xFFE87500)), 0.002f)
        }
        oval(0f, 0f, 0.05f, 0.05f, k(0xFFFFF1D6), 0f, 0.008f)
    }

    private fun Pen.eggOut() {
        base(k(0xFFDDA877))
        oval(-0.08f, -0.14f, 0.2f, 0.26f, al(170, k(0xFFECC096)), 0f, 0.12f)
        oval(0.12f, 0.24f, 0.24f, 0.2f, al(120, k(0xFFC58A5A)), 0f, 0.1f)
        val r = Random(31)
        for (i in 0 until 16) {
            oval(r.nextFloat() * 0.6f - 0.3f, r.nextFloat() * 0.9f - 0.45f, 0.004f, 0.004f, al(80, k(0xFF8A5530)))
        }
    }

    private fun Pen.eggIn() {
        // hard boiled: firm white around a golden yolk
        radial(0f, 0.07f, 0.55f, k(0xFFF1F0E4), k(0xFFFFFFFA), k(0xFFF2F1E8))
        oval(0f, 0.075f, 0.222f, 0.228f, al(120, k(0xFFB9B79A)), 0f, 0.012f)
        oval(0f, 0.07f, 0.208f, 0.214f, k(0xFFF8B81C))
        oval(0f, 0.07f, 0.165f, 0.17f, k(0xFFFFC72E), 0f, 0.025f)
        oval(-0.02f, 0.055f, 0.08f, 0.082f, k(0xFFFFD75A), 0f, 0.04f)
        rim(0.012f, k(0xFFC9915F))
    }

    private fun Pen.chocOut() {
        linear(-0.3f, -0.5f, 0.3f, 0.5f, k(0xFF7A4527), k(0xFF65381F), k(0xFF522C18))
    }

    private fun Pen.chocIn() {
        // the same bar, broken: darker matte cocoa with a smooth shell
        linear(0f, -0.5f, 0f, 0.5f, k(0xFF5A301B), k(0xFF47240F))
        val r = Random(41)
        for (i in 0 until 7) {
            oval(r.nextFloat() * 0.5f - 0.25f, r.nextFloat() * 0.9f - 0.45f, 0.03f, 0.012f,
                al(60, k(0xFFA06A45)), r.nextFloat() * 180f, 0.008f)
        }
        rim(0.03f, k(0xFF6E3D22))
        rim(0.008f, k(0xFF8A5433))
    }

    private fun Pen.pearOut() {
        base(k(0xFFBFC92E))
        oval(0.17f, 0.14f, 0.17f, 0.24f, al(170, k(0xFFE08A1E)), 15f, 0.1f)
        oval(-0.1f, 0.2f, 0.2f, 0.22f, al(150, k(0xFFE2DE4A)), 0f, 0.1f)
        oval(0f, -0.4f, 0.12f, 0.1f, al(130, k(0xFF8E9A1E)), 0f, 0.06f)
        val r = Random(51)
        for (i in 0 until 60) {
            oval(r.nextFloat() * 0.7f - 0.35f, r.nextFloat() - 0.5f, 0.0045f, 0.0045f, al(75, k(0xFF7A5A12)))
        }
        oval(0f, -0.47f, 0.05f, 0.035f, al(180, k(0xFF7A5418)), 0f, 0.02f)
    }

    private fun Pen.pearIn() {
        radial(0f, 0.12f, 0.5f, k(0xFFFFFAE0), k(0xFFFBF3C6), k(0xFFEFE6A4))
        line(0f, -0.46f, 0f, -0.06f, 0.012f, al(150, k(0xFFA99A45)), 0.004f)
        val core = Path().apply {
            moveTo(0f, -0.08f)
            cubicTo(0.07f, 0f, 0.17f, 0.12f, 0.08f, 0.22f)
            cubicTo(0.04f, 0.27f, -0.04f, 0.27f, -0.08f, 0.22f)
            cubicTo(-0.17f, 0.12f, -0.07f, 0f, 0f, -0.08f)
            close()
        }
        path(core, al(120, k(0xFFE3D684)), 0.012f)
        stroke(core, 0.008f, al(110, k(0xFFBBA94E)), 0.004f)
        for (side in intArrayOf(-1, 1)) {
            oval(side * 0.04f, 0.13f, 0.03f, 0.065f, k(0xFFDDCB72), side * -16f, 0.005f)
            seed(side * 0.04f, 0.135f, 0.018f, 0.038f, side * -20f, k(0xFF3F1F0C), k(0xFF86481F))
        }
        line(0f, 0.25f, 0f, 0.45f, 0.01f, al(100, k(0xFFA99A45)), 0.004f)
        rim(0.03f, al(110, k(0xFFD8D96A)), 0.012f)
        rim(0.015f, k(0xFFA3B120))
    }

    private fun Pen.pizza() {
        base(k(0xFFC63A1E))                                    // tomato showing at the edge
        // melted cheese
        val cheese = Path().apply {
            moveTo(-0.225f, -0.40f); lineTo(0.225f, -0.40f); lineTo(0.004f, 0.455f); lineTo(-0.004f, 0.455f); close()
        }
        path(cheese, k(0xFFFFC94A), 0.008f)
        oval(-0.08f, -0.2f, 0.09f, 0.07f, al(190, k(0xFFFFE08A)), 20f, 0.03f)
        oval(0.1f, -0.28f, 0.07f, 0.05f, al(170, k(0xFFE8962A)), -30f, 0.025f)
        oval(-0.01f, 0.16f, 0.05f, 0.08f, al(190, k(0xFFFFE08A)), 10f, 0.025f)
        oval(0.05f, 0.0f, 0.04f, 0.05f, al(150, k(0xFFE8962A)), 0f, 0.02f)
        // pepperoni
        val pep = arrayOf(
            floatArrayOf(-0.075f, -0.26f, 0.068f), floatArrayOf(0.085f, -0.13f, 0.062f),
            floatArrayOf(-0.03f, 0.04f, 0.055f), floatArrayOf(0.005f, 0.23f, 0.04f),
        )
        for (q in pep) {
            val (u, v, r) = Triple(q[0], q[1], q[2])
            oval(u + 0.006f, v + 0.01f, r, r, al(110, k(0xFF7A2A00)), 0f, 0.008f)
            oval(u, v, r, r, k(0xFF8F1A12))
            oval(u, v, r * 0.82f, r * 0.82f, k(0xFFC0331F), 0f, 0.006f)
            oval(u - r * 0.3f, v - r * 0.35f, r * 0.3f, r * 0.2f, al(150, k(0xFFF07A52)), -35f, 0.008f)
            oval(u + r * 0.3f, v + r * 0.2f, r * 0.14f, r * 0.14f, al(160, k(0xFF7A140C)), 0f, 0.003f)
        }
        // basil
        leaf(0.06f, -0.34f, 0.15f, -0.30f, 0.045f)
        leaf(-0.13f, -0.13f, -0.05f, -0.08f, 0.04f)
        // crust
        val crust = Path().apply {
            for (i in 0..24) {
                val t = i / 24f
                val u = -0.30f + 0.60f * t
                val tt = ((u + 0.262f) / 0.524f).coerceIn(0f, 1f)
                val v = -0.395f - 0.082f * sin(Math.PI * tt).toFloat()
                if (i == 0) moveTo(u, v) else lineTo(u, v)
            }
        }
        stroke(crust, 0.095f, k(0xFFD58F3C))
        c.save(); c.translate(0f, -0.012f)
        stroke(crust, 0.045f, k(0xFFE9AE57), 0.012f)
        c.restore()
        oval(-0.1f, -0.462f, 0.05f, 0.022f, al(150, k(0xFF9A521A)), -10f, 0.012f)
        oval(0.11f, -0.455f, 0.04f, 0.02f, al(130, k(0xFF9A521A)), 12f, 0.012f)
    }

    private fun Pen.cheese() {
        linear(-0.5f, 0.25f, 0.5f, -0.25f, k(0xFFFFD968), k(0xFFFFC93C), k(0xFFF9B824))
        val holes = arrayOf(
            floatArrayOf(0.34f, -0.03f, 0.062f), floatArrayOf(0.12f, 0.12f, 0.048f),
            floatArrayOf(-0.1f, 0.17f, 0.036f), floatArrayOf(0.40f, 0.15f, 0.042f),
            floatArrayOf(-0.27f, 0.205f, 0.022f), floatArrayOf(0.24f, 0.07f, 0.022f),
        )
        for (q in holes) {
            val (u, v, r) = Triple(q[0], q[1], q[2])
            oval(u, v, r, r * 0.88f, k(0xFFE39A0E))
            c.save()
            val clip = Path().apply { addOval(RectF(u - r, v - r * 0.88f, u + r, v + r * 0.88f), Path.Direction.CW) }
            c.clipPath(clip)
            // shaded upper wall, lit lower wall: reads as a hollow
            oval(u - r * 0.2f, v - r * 0.5f, r, r * 0.65f, al(220, k(0xFFB06F00)), 0f, r * 0.3f)
            oval(u + r * 0.2f, v + r * 0.55f, r * 0.9f, r * 0.5f, al(220, k(0xFFFFD04A)), 0f, r * 0.25f)
            c.restore()
            ring(u + 0.002f, v + 0.003f, r * 0.94f, 0.005f, al(80, k(0xFFFFF0B8)), 0.002f)
        }
        // rind along the base and back
        line(-0.6f, 0.25f, 0.5f, 0.25f, 0.04f, k(0xFFE59A12))
        line(0.5f, -0.3f, 0.5f, 0.25f, 0.032f, k(0xFFE59A12))
    }

    private fun Pen.melon() {
        val v = -0.25f
        base(k(0xFF1E6B2C))
        // dark stripes on the rind
        var a = 8.0
        while (a < 180) {
            val t = Math.toRadians(a)
            line((cos(t) * 0.455f).toFloat(), v + (sin(t) * 0.455f).toFloat(),
                (cos(t) * 0.52f).toFloat(), v + (sin(t) * 0.52f).toFloat(), 0.028f, k(0xFF0F4519), 0.004f)
            a += 18.0
        }
        oval(0f, v, 0.466f, 0.466f, k(0xFF9CCC65))
        oval(0f, v, 0.447f, 0.447f, k(0xFFF1F6D8), 0f, 0.006f)
        oval(0f, v, 0.412f, 0.412f, k(0xFFF58A8A), 0f, 0.012f)
        radial(0f, v, 0.385f, k(0xFFE81F3C), k(0xFFEC2E44), k(0x00F04B58))
        oval(-0.05f, v + 0.05f, 0.18f, 0.12f, al(120, k(0xFFFF5A68)), 0f, 0.06f)
        // seeds in a loose arc, pointing at the centre
        val seeds = arrayOf(
            floatArrayOf(0.29f, 25f), floatArrayOf(0.24f, 50f), floatArrayOf(0.31f, 70f),
            floatArrayOf(0.22f, 88f), floatArrayOf(0.31f, 108f), floatArrayOf(0.24f, 130f),
            floatArrayOf(0.29f, 154f),
        )
        for (q in seeds) {
            val t = Math.toRadians(q[1].toDouble())
            val su = (cos(t) * q[0]).toFloat(); val sv = v + (sin(t) * q[0]).toFloat()
            oval(su, sv, 0.024f, 0.036f, al(90, k(0xFF8E0A20)), q[1] - 90f, 0.006f)
            seed(su, sv, 0.017f, 0.029f, q[1] - 90f, k(0xFF2A1208), k(0xFF8A5A40))
        }
    }

    private fun Pen.breadOut() {
        linear(0f, -0.2f, 0f, 0.2f, k(0xFFD8903E), k(0xFFC4742A), k(0xFFA95F1E))
        oval(0f, -0.12f, 0.4f, 0.09f, al(150, k(0xFFA9591A)), 0f, 0.04f)
        // slashes that opened in the oven
        for (i in 0 until 3) {
            val u = -0.22f + 0.2f * i
            val cut = Path().apply { moveTo(u - 0.07f, -0.155f); quadTo(u + 0.01f, -0.135f, u + 0.065f, -0.045f) }
            stroke(cut, 0.052f, al(210, k(0xFF8A4412)), 0.006f)
            stroke(cut, 0.034f, k(0xFFF0C47A), 0.005f)
            c.save(); c.translate(0.004f, 0.006f); stroke(cut, 0.012f, al(170, k(0xFFFFE0A8)), 0.003f); c.restore()
        }
        line(-0.5f, 0.2f, 0.5f, 0.2f, 0.06f, al(170, k(0xFFE3B066)), 0.018f)
    }

    private fun Pen.breadIn() {
        radial(0f, 0.02f, 0.5f, k(0xFFFFF1D2), k(0xFFFAE6BC), k(0xFFF0D59E))
        // a few air holes in the crumb
        val r = Random(92)
        for (i in 0 until 22) {
            val u = r.nextFloat() * 0.84f - 0.42f
            val v = r.nextFloat() * 0.27f - 0.12f
            val s = 0.006f + r.nextFloat() * 0.009f
            val deg = r.nextFloat() * 60f - 30f
            oval(u, v, s * 1.5f, s, al(120, k(0xFFD2A862)), deg, 0.003f)
            oval(u + 0.002f, v + s * 0.55f, s * 1.2f, s * 0.4f, al(170, k(0xFFFFF8E4)), deg, 0.002f)
        }
        rim(0.045f, al(190, k(0xFFE0AC60)), 0.012f)
        rim(0.024f, k(0xFFA8601F))
    }

    private fun Pen.bananaOut() {
        base(k(0xFFFFD21F))
        stroke(ridge(0.12f), 0.05f, al(170, k(0xFFFFE45A)), 0.015f)
        stroke(ridge(0.88f), 0.06f, al(150, k(0xFFE8A90E)), 0.02f)
        stroke(ridge(0.34f), 0.008f, al(75, k(0xFFB98400)), 0.003f)
        stroke(ridge(0.70f), 0.008f, al(75, k(0xFFB98400)), 0.003f)
        val u = item.unit
        // greenish near the stem, brown at the tip
        oval((u[0].x + u[81].x) / 2, (u[0].y + u[81].y) / 2, 0.13f, 0.1f, al(190, k(0xFF9AAE1E)), 0f, 0.06f)
        oval((u[40].x + u[41].x) / 2, (u[40].y + u[41].y) / 2, 0.045f, 0.04f, k(0xFF4A2C0E), 0f, 0.016f)
        val r = Random(101)
        for (i in 0 until 9) {
            val j = 4 + r.nextInt(33)
            val t = 0.2f + r.nextFloat() * 0.6f
            oval(u[j].x + (u[81 - j].x - u[j].x) * t, u[j].y + (u[81 - j].y - u[j].y) * t,
                0.006f, 0.004f, al(120, k(0xFF6B4208)), 0f, 0.002f)
        }
    }

    private fun Pen.bananaIn() {
        base(k(0xFFFFF2BE))
        stroke(ridge(0.5f), 0.06f, al(150, k(0xFFF5DE8E)), 0.016f)
        stroke(ridge(0.5f), 0.008f, al(100, k(0xFFC9A648)), 0.003f)
        val u = item.unit
        var i = 5
        while (i < 37) {
            for (t in floatArrayOf(0.45f, 0.56f)) {
                val j = if (t < 0.5f) i else i + 1
                oval(u[j].x + (u[81 - j].x - u[j].x) * t, u[j].y + (u[81 - j].y - u[j].y) * t,
                    0.0065f, 0.0065f, al(190, k(0xFF6E4A14)))
            }
            i += 4
        }
        rim(0.032f, al(160, k(0xFFFFF8DC)), 0.008f)
        rim(0.017f, k(0xFFF6C61C))
    }

    private fun Pen.carrotOut() {
        linear(-0.5f, 0f, 0.5f, 0f, k(0xFFF06A10), k(0xFFFB7F14), k(0xFFFF9124))
        // shallow growth rings
        val r = Random(111)
        for (i in 0 until 10) {
            val u = -0.40f + 0.082f * i + r.nextFloat() * 0.02f
            val half = 0.1f * (0.5f - u).coerceAtLeast(0f).pow(0.8f)
            val from = if (i % 2 == 0) -half * 1.1f else half * 1.1f
            val ringLine = Path().apply { moveTo(u, from); quadTo(u + 0.012f, from * 0.45f, u + 0.004f, from * 0.05f) }
            stroke(ringLine, 0.007f, al(140, k(0xFFB44A05)), 0.002f)
            c.save(); c.translate(0.007f, 0f); stroke(ringLine, 0.004f, al(110, k(0xFFFFB45A)), 0.002f); c.restore()
        }
        oval(-0.5f, 0f, 0.05f, 0.09f, al(180, k(0xFF9A6A10)), 0f, 0.025f)
    }

    private fun Pen.carrotIn() {
        base(k(0xFFFF8A1E))
        val core = Path().apply { moveTo(-0.49f, -0.036f); lineTo(0.46f, 0f); lineTo(-0.49f, 0.036f); close() }
        path(core, k(0xFFFFB54A), 0.008f)
        line(-0.48f, 0f, 0.38f, 0f, 0.01f, al(150, k(0xFFFFD58A)), 0.004f)
        for (i in 0 until 6) {
            val u = -0.38f + i * 0.13f
            val half = 0.1f * (0.5f - u).coerceAtLeast(0f).pow(0.8f)
            line(u, -0.012f, u + 0.05f, -half * 0.7f, 0.006f, al(120, k(0xFFFFC166)), 0.003f)
            line(u + 0.04f, 0.012f, u + 0.09f, half * 0.7f, 0.006f, al(120, k(0xFFFFC166)), 0.003f)
        }
        rim(0.013f, k(0xFFDB5C05))
    }

    private fun Pen.sausageOut() {
        linear(-0.5f, 0f, 0.5f, 0f, k(0xFF8A3418), k(0xFFB04E24), k(0xFF8A3418))
        oval(0f, 0.04f, 0.34f, 0.07f, al(130, k(0xFFC4672E)), 0f, 0.045f)
        // grill marks
        for (i in 0 until 4) {
            val u = -0.27f + 0.17f * i
            line(u - 0.03f, -0.16f, u + 0.05f, 0.16f, 0.038f, al(180, k(0xFF4A1606)), 0.011f)
        }
        // twisted casing ends
        oval(-0.5f, 0f, 0.035f, 0.05f, al(200, k(0xFF5A200C)), 0f, 0.014f)
        oval(0.5f, 0f, 0.035f, 0.05f, al(200, k(0xFF5A200C)), 0f, 0.014f)
    }

    private fun Pen.sausageIn() {
        radial(0f, 0f, 0.5f, k(0xFFE9958A), k(0xFFE08478), k(0xFFD2705F))
        val r = Random(121)
        for (i in 0 until 22) {
            val u = -0.44f + 0.04f * i + (r.nextFloat() - 0.5f) * 0.02f
            val v = ((i * 7) % 5 - 2) * 0.036f + (r.nextFloat() - 0.5f) * 0.02f
            val s = 0.009f + r.nextFloat() * 0.01f
            oval(u, v, s * 1.3f, s, al(210, k(0xFFFBD9CC)), r.nextFloat() * 180f, 0.003f)
        }
        rim(0.032f, al(150, k(0xFFB9503A)), 0.01f)
        rim(0.015f, k(0xFF8C361C))
    }

    // ---------- more easy and medium items ----------

    /** Scatters [n] points inside a disc, evenly rather than at random. */
    private inline fun sunflower(n: Int, radius: Float, block: (Float, Float, Int) -> Unit) {
        for (i in 0 until n) {
            val a = i * 2.399963f
            val r = radius * sqrt((i + 0.5f) / n)
            block(r * cos(a), r * sin(a), i)
        }
    }

    private fun Pen.chips(dark: Int, light: Int) {
        sunflower(13, 0.4f) { u, v, i ->
            val s = 0.032f + (i % 3) * 0.008f
            oval(u + 0.006f, v + 0.009f, s * 1.15f, s, al(110, k(0xFF7A4A18)), i * 47f, 0.007f)
            oval(u, v, s * 1.1f, s * 0.9f, dark, i * 47f)
            oval(u - s * 0.25f, v - s * 0.3f, s * 0.4f, s * 0.22f, light, -30f, 0.005f)
        }
    }

    private fun Pen.cookie() {
        radial(0f, 0f, 0.55f, k(0xFFEDBE6C), k(0xFFD9A04C), k(0xFFB87A32))
        chips(k(0xFF4A2412), al(170, k(0xFF9A6240)))
    }

    private fun Pen.cookieIn() {
        radial(0f, 0f, 0.55f, k(0xFFF6D595), k(0xFFEDC276), k(0xFFDDA655))
        sunflower(11, 0.38f) { u, v, i -> oval(u, v, 0.04f, 0.028f, k(0xFF55301C), i * 63f, 0.002f) }
        rim(0.03f, al(200, k(0xFFB87A32)), 0.008f)
    }

    private fun Pen.waffleOut() {
        base(k(0xFFE8A93E))
        for (i in 0 until 4) for (j in 0 until 4) {
            val u = -0.3f + 0.2f * i; val v = -0.3f + 0.2f * j
            oval(u, v, 0.062f, 0.062f, al(120, k(0xFFC27F22)), 0f, 0.02f)
        }
        rim(0.06f, al(170, k(0xFFC8842A)), 0.025f)
    }

    private fun Pen.waffleIn() {
        base(k(0xFFF8D98C))
        sunflower(24, 0.42f) { u, v, i -> oval(u, v, 0.022f, 0.013f, al(140, k(0xFFDDAE56)), i * 71f, 0.003f) }
        rim(0.045f, al(220, k(0xFFD9953A)), 0.01f)
        rim(0.018f, k(0xFFB9772A))
    }

    private fun Pen.lemonOut() {
        base(k(0xFFFFD916))
        oval(-0.12f, -0.08f, 0.26f, 0.16f, al(150, k(0xFFFFEC55)), 0f, 0.1f)
        sunflower(150, 0.52f) { u, v, _ ->
            oval(u, v * 0.8f, 0.0055f, 0.0055f, al(55, k(0xFFB98A00)), 0f, 0.003f)
        }
        for (side in floatArrayOf(-0.5f, 0.5f)) oval(side, 0f, 0.07f, 0.06f, al(170, k(0xFF9AAE1E)), 0f, 0.03f)
    }

    private fun Pen.lemonIn() {
        base(k(0xFFF7D417))
        oval(0f, 0f, 0.462f, 0.315f, k(0xFFFFF8D8), 0f, 0.006f)
        c.save()
        val flesh = Path().apply { addOval(RectF(-0.43f, -0.285f, 0.43f, 0.285f), Path.Direction.CW) }
        c.clipPath(flesh)
        path(flesh, k(0xFFFFEA55))
        for (i in 0 until 9) {
            val a = i * 2 * Math.PI / 9 + 0.3
            val eu = (cos(a) * 0.6).toFloat(); val ev = (sin(a) * 0.45).toFloat()
            line(0f, 0f, eu, ev, 0.014f, k(0xFFFFF8D8), 0.002f)
            val mid = a + Math.PI / 9
            for (j in -1..1) {
                line((cos(mid) * 0.1 + j * 0.012).toFloat(), (sin(mid) * 0.07).toFloat(),
                    (cos(mid + j * 0.14) * 0.34).toFloat(), (sin(mid + j * 0.14) * 0.23).toFloat(),
                    0.014f, al(120, k(0xFFFFF7A8)), 0.004f)
            }
        }
        c.restore()
        oval(0f, 0f, 0.045f, 0.035f, k(0xFFFFF8D8), 0f, 0.008f)
    }

    private fun Pen.kiwiOut() {
        radial(-0.08f, -0.08f, 0.6f, k(0xFFB68A4C), k(0xFF94682F), k(0xFF73501F))
        sunflower(170, 0.52f) { u, v, i ->
            line(u, v * 0.8f, u + 0.012f, v * 0.8f + (i % 3 - 1) * 0.004f, 0.0045f, al(90, k(0xFFE3C58C)))
        }
    }

    private fun Pen.kiwiIn() {
        base(k(0xFF7BB32A))
        oval(0f, 0f, 0.43f, 0.325f, k(0xFFA6D43A), 0f, 0.03f)
        for (i in 0 until 40) {
            val a = i * 2 * Math.PI / 40
            line((cos(a) * 0.14).toFloat(), (sin(a) * 0.1).toFloat(), (cos(a) * 0.34).toFloat(), (sin(a) * 0.26).toFloat(),
                0.008f, al(120, k(0xFFD7EC86)), 0.004f)
        }
        for (i in 0 until 28) {
            val a = i * 2 * Math.PI / 28
            val r = if (i % 2 == 0) 1.0 else 1.16
            seed((cos(a) * 0.2 * r).toFloat(), (sin(a) * 0.148 * r).toFloat(), 0.01f, 0.019f,
                Math.toDegrees(a).toFloat() + 90f, k(0xFF1E1A0C), k(0xFF6A6030))
        }
        oval(0f, 0f, 0.13f, 0.092f, k(0xFFF2F3CE), 0f, 0.016f)
        rim(0.016f, k(0xFF8A6230))
    }

    private fun Pen.cucumberOut() {
        linear(0f, -0.12f, 0f, 0.12f, k(0xFF3F8A30), k(0xFF2E6E25), k(0xFF4E9433))
        for (i in -2..2) line(-0.5f, i * 0.04f, 0.5f, i * 0.045f, 0.012f, al(90, k(0xFF8FC25A)), 0.006f)
        sunflower(60, 0.5f) { u, v, _ -> oval(u, v * 0.26f, 0.006f, 0.006f, al(150, k(0xFFB9D880)), 0f, 0.002f) }
    }

    private fun Pen.cucumberIn() {
        base(k(0xFFD5EBA8))
        oval(0f, 0f, 0.47f, 0.058f, k(0xFFEAF5CC), 0f, 0.014f)
        for (i in 0 until 17) {
            val u = -0.4f + i * 0.05f
            for (side in intArrayOf(-1, 1)) {
                seed(u + side * 0.012f, side * 0.027f, 0.01f, 0.019f, side * 55f, k(0xFFF6F2CF), k(0xFFFFFFFF))
                stroke(Path().apply { addCircle(u + side * 0.012f, side * 0.027f, 0.017f, Path.Direction.CW) },
                    0.004f, al(90, k(0xFF8BAE4A)), 0.002f)
            }
        }
        rim(0.014f, al(200, k(0xFF9CCC65)), 0.004f)
        rim(0.008f, k(0xFF2F6B2A))
    }

    private fun Pen.butterOut() {
        linear(-0.5f, -0.28f, 0.5f, 0.28f, k(0xFFFFEA8A), k(0xFFFFDF5E), k(0xFFF8D043))
        // knife marks on top
        for (i in 0 until 3) {
            val v = -0.12f + i * 0.12f
            val mark = Path().apply { moveTo(-0.36f, v); quadTo(0f, v - 0.035f, 0.36f, v + 0.01f) }
            stroke(mark, 0.03f, al(110, k(0xFFFFF4B8)), 0.012f)
        }
    }

    private fun Pen.butterIn() {
        linear(0f, -0.28f, 0f, 0.28f, k(0xFFFFF2A8), k(0xFFFFE57A))
        rim(0.02f, al(190, k(0xFFF6CE45)), 0.008f)
    }

    private fun Pen.macaronOut() {
        linear(0f, -0.31f, 0f, 0.31f, k(0xFFF58BA6), k(0xFFEE7594), k(0xFFF58BA6))
        // two shells with ruffled feet around the filling
        for (v in floatArrayOf(-0.075f, 0.075f)) {
            var u = -0.5f
            while (u < 0.5f) { oval(u, v, 0.024f, 0.018f, al(210, k(0xFFD95C80)), 0f, 0.005f); u += 0.036f }
        }
        line(-0.6f, 0f, 0.6f, 0f, 0.115f, k(0xFFFFF0DA), 0.006f)
        line(-0.6f, 0.035f, 0.6f, 0.035f, 0.025f, al(150, k(0xFFE8CFA8)), 0.01f)
    }

    private fun Pen.macaronIn() {
        base(k(0xFFF9B4C4))
        sunflower(30, 0.45f) { u, v, i -> oval(u, v * 0.62f, 0.017f, 0.01f, al(130, k(0xFFE68CA2)), i * 57f, 0.003f) }
        line(-0.6f, 0f, 0.6f, 0f, 0.13f, k(0xFFFFF2DC), 0.01f)
        rim(0.018f, k(0xFFE8708F))
    }

    private fun Pen.strawberryOut() {
        radial(-0.1f, -0.14f, 0.7f, k(0xFFF2383A), k(0xFFDB1C28), k(0xFFB00E22))
        var v = -0.38f
        var row = 0
        while (v < 0.5f) {
            var u = -0.42f + (row % 2) * 0.05f
            while (u < 0.45f) {
                oval(u, v, 0.019f, 0.025f, al(150, k(0xFF8A0A18)), 0f, 0.006f)
                seed(u, v + 0.003f, 0.0085f, 0.015f, 0f, k(0xFFF4C24A), k(0xFFFFE79A))
                u += 0.1f
            }
            v += 0.088f; row++
        }
    }

    private fun Pen.strawberryIn() {
        base(k(0xFFF0555A))
        oval(0f, -0.06f, 0.27f, 0.36f, al(220, k(0xFFFF9A98)), 0f, 0.06f)
        oval(0f, -0.14f, 0.1f, 0.24f, k(0xFFFFE6DC), 0f, 0.035f)
        for (side in intArrayOf(-1, 1)) for (i in 0 until 5) {
            val v = -0.26f + i * 0.11f
            val vein = Path().apply { moveTo(side * 0.04f, v + 0.03f); quadTo(side * 0.18f, v, side * (0.3f - i * 0.02f), v - 0.05f) }
            stroke(vein, 0.012f, al(150, k(0xFFFFD3CC)), 0.005f)
        }
        rim(0.022f, k(0xFFD11824), 0.003f)
    }

    // ---------- extreme items (painted in the shapes' design coordinates) ----------

    private fun curve(k: List<K>) = Path().apply {
        k.forEachIndexed { i, q -> if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }
    }

    /** Short bands across a limb, used for rings, segments and grill marks. */
    private fun Pen.bands(k: List<K>, every: Int, w: Float, color: Int, blur: Float) {
        var i = every / 2
        while (i < k.size - 1) {
            val a = k[i]; val b = k[i + 1]
            val dx = b.x - a.x; val dy = b.y - a.y
            val len = max(0.0001f, sqrt(dx * dx + dy * dy))
            val nx = -dy / len * a.r * 1.15f; val ny = dx / len * a.r * 1.15f
            val band = Path().apply {
                moveTo(a.x + nx, a.y + ny); quadTo(a.x + dx / len * a.r * 0.4f, a.y + dy / len * a.r * 0.4f, a.x - nx, a.y - ny)
            }
            stroke(band, w, color, blur)
            i += every
        }
    }

    /** [rim] for design-coordinate painters: [w] stays a fraction of the item's size. */
    private fun Pen.wholeRim(w: Float, color: Int, blur: Float = 0f) {
        c.save()
        c.translate(item.mid.x, item.mid.y)
        c.scale(item.span, item.span)
        rim(w, color, blur)
        c.restore()
    }

    private fun Pen.gingerOut() {
        base(k(0xFFD9B574))
        oval(-0.3f, 0.0f, 0.4f, 0.22f, al(160, k(0xFFE8CA8C)), 0f, 0.15f)
        // papery growth rings
        val marks = arrayOf(
            floatArrayOf(-0.55f, 0.12f, 70f), floatArrayOf(-0.2f, 0.06f, 95f), floatArrayOf(0.18f, 0.1f, 80f),
            floatArrayOf(0.46f, 0.18f, 100f), floatArrayOf(-0.37f, -0.28f, 12f), floatArrayOf(0.24f, -0.18f, -30f),
            floatArrayOf(0.33f, -0.4f, -5f), floatArrayOf(0.7f, 0.12f, 60f), floatArrayOf(0.09f, 0.35f, -8f),
        )
        for (m in marks) {
            val t = Math.toRadians(m[2].toDouble())
            val dx = (cos(t) * 0.2).toFloat(); val dy = (sin(t) * 0.2).toFloat()
            val ring = Path().apply { moveTo(m[0] - dx, m[1] - dy); quadTo(m[0] + dy * 0.3f, m[1] - dx * 0.3f, m[0] + dx, m[1] + dy) }
            stroke(ring, 0.018f, al(130, k(0xFF8E6A34)), 0.006f)
        }
        for (b in arrayOf(P(-0.52f, -0.56f), P(0.35f, -0.66f), P(0.93f, -0.06f), P(0.02f, 0.62f))) {
            oval(b.x, b.y, 0.09f, 0.07f, al(180, k(0xFFB9884A)), 0f, 0.04f)
        }
    }

    private fun Pen.gingerIn() {
        base(k(0xFFF5E093))
        wholeRim(0.04f, al(190, k(0xFFE8C766)), 0.012f)
        // the ring inside the rhizome and its fibres
        val core = limb(listOf(K(-0.6f, 0.14f, 0f), K(-0.28f, 0.02f, 0f), K(0.08f, 0.07f, 0f), K(0.46f, 0.18f, 0f), K(0.82f, 0.04f, 0f)))
        stroke(curve(listOf(K(-0.6f, 0.14f, 0f), K(-0.28f, 0.02f, 0f), K(0.08f, 0.07f, 0f), K(0.46f, 0.18f, 0f), K(0.82f, 0.04f, 0f))),
            0.12f, al(150, k(0xFFE3BF5C)), 0.03f)
        sunflower(90, 1.0f) { u, v, i ->
            if (core.at(u, v) < 0.45f) oval(u, v, 0.008f, 0.008f, al(if (i % 3 == 0) 170 else 100, k(0xFFA88A30)))
        }
        wholeRim(0.016f, k(0xFFC29A5A))
    }

    private fun Pen.octopusOut() {
        radial(-0.15f, -0.5f, 1.4f, k(0xFFD0607F), k(0xFFB5476B), k(0xFF8E3257))
        for (arm in Skeleton.octopusArms) {
            val line = smooth(arm)
            var i = 5
            while (i < line.size) {
                val q = line[i]
                oval(q.x + q.r * 0.25f, q.y + q.r * 0.25f, q.r * 0.38f, q.r * 0.38f, k(0xFFF2B8BE), 0f, 0.003f)
                oval(q.x + q.r * 0.25f, q.y + q.r * 0.25f, q.r * 0.17f, q.r * 0.17f, k(0xFFB86878))
                i += 3
            }
        }
        sunflower(26, 0.28f) { u, v, i -> oval(u + 0.04f, v - 0.52f, 0.018f + i % 3 * 0.006f, 0.016f, al(80, k(0xFF7A2244)), 0f, 0.005f) }
        for (side in floatArrayOf(-0.14f, 0.14f)) {
            oval(side, -0.24f, 0.082f, 0.095f, k(0xFFFFF6EA))
            oval(side + 0.01f, -0.22f, 0.045f, 0.056f, k(0xFF22101A))
            oval(side - 0.008f, -0.245f, 0.016f, 0.018f, Color.WHITE)
        }
    }

    private fun Pen.octopusIn() {
        base(k(0xFFF6E0DC))
        for (arm in Skeleton.octopusArms) {
            stroke(curve(smooth(arm)), 0.04f, al(190, k(0xFFE6BFC0)), 0.012f)
            stroke(curve(smooth(arm)), 0.012f, al(170, k(0xFFC9929A)), 0.004f)
        }
        oval(0.04f, -0.5f, 0.19f, 0.22f, al(170, k(0xFFE9C3C2)), 15f, 0.03f)
        oval(0.06f, -0.52f, 0.09f, 0.12f, al(170, k(0xFFC9929A)), 15f, 0.025f)
        wholeRim(0.018f, k(0xFFB5476B), 0.004f)
    }

    private fun Pen.lobsterOut() {
        radial(-0.2f, -0.3f, 1.4f, k(0xFFE8482A), k(0xFFC62F1C), k(0xFF9A1C10))
        // shell segments down the body and tail
        for (i in 0 until 6) {
            val v = -0.02f + i * 0.11f
            val seg = Path().apply { moveTo(-0.22f, v - 0.03f); quadTo(0.02f + i * 0.012f, v + 0.07f, 0.28f, v - 0.03f) }
            stroke(seg, 0.022f, al(190, k(0xFF7A140A)), 0.006f)
            c.save(); c.translate(0f, 0.022f); stroke(seg, 0.012f, al(130, k(0xFFFF8A5A)), 0.005f); c.restore()
        }
        line(0.09f, 0.58f, -0.06f, 0.8f, 0.016f, al(160, k(0xFF7A140A)), 0.004f)
        line(0.09f, 0.58f, 0.17f, 0.82f, 0.016f, al(160, k(0xFF7A140A)), 0.004f)
        oval(-0.55f, -0.64f, 0.13f, 0.15f, al(150, k(0xFFF2663A)), -20f, 0.06f)
        for (side in floatArrayOf(-0.07f, 0.07f)) {
            oval(side, -0.31f, 0.034f, 0.034f, k(0xFF1A0A06))
            oval(side - 0.01f, -0.32f, 0.01f, 0.01f, Color.WHITE)
        }
    }

    private fun Pen.lobsterIn() {
        base(k(0xFFFBF0E6))
        for (i in 0 until 7) {
            val v = -0.06f + i * 0.105f
            val seg = Path().apply { moveTo(-0.2f, v - 0.03f); quadTo(0.02f + i * 0.012f, v + 0.07f, 0.24f, v - 0.03f) }
            stroke(seg, 0.03f, al(150, k(0xFFF28A70)), 0.012f)
        }
        oval(-0.53f, -0.65f, 0.13f, 0.16f, al(150, k(0xFFF6B09A)), -15f, 0.05f)
        line(0f, -0.2f, 0.07f, 0.52f, 0.014f, al(150, k(0xFF9A7060)), 0.004f)
        wholeRim(0.028f, al(220, k(0xFFEE6A48)), 0.006f)
        wholeRim(0.013f, k(0xFFB8261A))
    }

    private fun Pen.coilOut() {
        base(k(0xFFA84A24))
        stroke(curve(Skeleton.coil), 0.09f, al(150, k(0xFFC86A2E)), 0.03f)
        bands(Skeleton.coil, 9, 0.035f, al(190, k(0xFF4A1606)), 0.01f)
    }

    private fun Pen.coilIn() {
        base(k(0xFFDF8578))
        sunflower(170, 1.0f) { u, v, i ->
            oval(u, v, 0.016f + i % 4 * 0.004f, 0.013f, al(200, k(0xFFFBD9CC)), i * 41f, 0.004f)
        }
        wholeRim(0.022f, al(180, k(0xFFB9503A)), 0.008f)
        wholeRim(0.011f, k(0xFF8C361C))
    }

    private fun Pen.pretzelOut() {
        radial(-0.3f, -0.3f, 1.4f, k(0xFFB56A1E), k(0xFF9A5418), k(0xFF7C3E0E))
        // where the arms cross
        stroke(curve(Skeleton.pretzel.take(41)), 0.026f, al(120, k(0xFF4A2204)), 0.012f)
        for (i in 3 until Skeleton.pretzel.size step 6) {
            val q = Skeleton.pretzel[i]
            val side = (i / 6) % 3 - 1
            val u = q.x + side * q.r * 0.45f; val v = q.y - side * q.r * 0.2f
            oval(u + 0.008f, v + 0.01f, 0.026f, 0.021f, al(110, k(0xFF4A2204)), i * 29f, 0.006f)
            oval(u, v, 0.024f, 0.019f, k(0xFFFFFDF4), i * 29f)
        }
    }

    private fun Pen.pretzelIn() {
        base(k(0xFFF6E2B8))
        sunflower(110, 1.0f) { u, v, i -> oval(u, v, 0.014f, 0.009f, al(130, k(0xFFD2A862)), i * 53f, 0.003f) }
        wholeRim(0.034f, al(220, k(0xFFD9A050)), 0.008f)
        wholeRim(0.018f, k(0xFF8A4A14))
    }

    private fun Pen.swiss() {
        linear(-0.8f, -0.6f, 0.8f, 0.6f, k(0xFFFBEBA6), k(0xFFF5DA7A), k(0xFFEBC85A))
        // shallow dimples, and a shaded lip around each real hole
        for (d in arrayOf(K(-0.62f, -0.12f, 0.07f), K(-0.04f, -0.34f, 0.055f), K(0.58f, 0.02f, 0.08f), K(-0.06f, 0.36f, 0.06f), K(0.6f, -0.36f, 0.04f))) {
            oval(d.x, d.y, d.r, d.r * 0.9f, k(0xFFE2BC48))
            oval(d.x + d.r * 0.2f, d.y + d.r * 0.3f, d.r * 0.7f, d.r * 0.5f, al(220, k(0xFFFFF0B0)), 0f, d.r * 0.25f)
        }
        for (h in Skeleton.swissHoles) {
            ring(h.x, h.y, h.r + 0.02f, 0.04f, al(190, k(0xFFD9AE3C)), 0.008f)
        }
        wholeRim(0.02f, al(200, k(0xFFD9AE3C)), 0.006f)
    }

    private fun Pen.gingerbreadOut() {
        radial(-0.1f, -0.2f, 1.2f, k(0xFFC27A34), k(0xFFAD6626), k(0xFF94521C))
        val icing = k(0xFFFFF8EC)
        for (side in floatArrayOf(-0.09f, 0.09f)) oval(side, -0.65f, 0.032f, 0.038f, icing)
        stroke(Path().apply { moveTo(-0.11f, -0.54f); quadTo(0f, -0.44f, 0.11f, -0.54f) }, 0.028f, icing)
        for ((i, v) in floatArrayOf(-0.2f, -0.02f, 0.16f).withIndex()) {
            oval(0f, v, 0.052f, 0.052f, if (i == 1) k(0xFF2E9A54) else k(0xFFD8282F))
            oval(-0.016f, v - 0.018f, 0.016f, 0.012f, al(200, Color.WHITE), -30f, 0.004f)
        }
        // wavy icing at the wrist and ankles
        fun wave(u: Float, v: Float, du: Float, dv: Float) {
            val path = Path().apply {
                moveTo(u - du, v - dv)
                quadTo(u - du * 0.5f + dv * 0.5f, v - dv * 0.5f - du * 0.5f, u, v)
                quadTo(u + du * 0.5f - dv * 0.5f, v + dv * 0.5f + du * 0.5f, u + du, v + dv)
            }
            stroke(path, 0.032f, icing)
        }
        wave(-0.58f, -0.31f, 0.02f, -0.14f)
        wave(-0.39f, 0.64f, 0.13f, 0.08f)
        wave(0.34f, 0.67f, 0.13f, -0.075f)
    }

    private fun Pen.gingerbreadIn() {
        base(k(0xFFD99A50))
        sunflower(110, 1.0f) { u, v, i -> oval(u, v, 0.015f, 0.01f, al(150, k(0xFFA86A2A)), i * 53f, 0.003f) }
        wholeRim(0.022f, al(220, k(0xFFA65F24)), 0.007f)
    }

    private fun Pen.splat() {
        base(k(0xFFFFFDF6))
        oval(0.2f, 0.18f, 0.34f, 0.26f, al(130, k(0xFFE9E8DC)), 20f, 0.08f)
        // browned, crispy edge
        wholeRim(0.03f, al(170, k(0xFFD9A35A)), 0.012f)
        wholeRim(0.01f, al(210, k(0xFFAE7030)), 0.004f)
        // the yolk, placed off centre (these are item.unit coordinates converted to design coordinates)
        val u = item.mid.x - 0.07f * item.span; val v = item.mid.y + 0.01f * item.span
        val r = 0.12f * item.span
        oval(u + 0.025f, v + 0.04f, r, r, al(110, k(0xFF9A8A50)), 0f, 0.03f)
        oval(u, v, r, r, k(0xFFF8A91C))
        oval(u - r * 0.08f, v - r * 0.1f, r * 0.8f, r * 0.8f, k(0xFFFFC22E), 0f, r * 0.2f)
        oval(u - r * 0.35f, v - r * 0.4f, r * 0.24f, r * 0.15f, al(210, k(0xFFFFF6D0)), -35f, 0.012f)
    }

    private fun Pen.chilliOut() {
        radial(-0.3f, -0.5f, 1.5f, k(0xFFE5232A), k(0xFFC4151C), k(0xFF970C18))
        stroke(curve(Skeleton.chilli), 0.035f, al(90, k(0xFFFF6A3A)), 0.025f)
        oval(-0.6f, -0.64f, 0.12f, 0.17f, k(0xFF4E8A24), 20f, 0.012f)
    }

    private fun Pen.chilliIn() {
        base(k(0xFFD8261E))
        stroke(curve(Skeleton.chilli.dropLast(18)), 0.2f, al(230, k(0xFFF3764A)), 0.025f)
        stroke(curve(Skeleton.chilli.dropLast(24)), 0.07f, al(220, k(0xFFFFC48A)), 0.02f)
        for (i in 3 until Skeleton.chilli.size - 24 step 2) {
            val q = Skeleton.chilli[i]
            val side = ((i / 2) % 3 - 1) * q.r * 0.34f
            oval(q.x + side, q.y - side * 0.5f, 0.027f, 0.024f, k(0xFFFFE9A8))
            oval(q.x + side, q.y - side * 0.5f, 0.01f, 0.009f, al(170, k(0xFFD9A84A)))
        }
        wholeRim(0.012f, k(0xFFB01018))
    }

    private fun Pen.forkedOut() {
        linear(0f, -0.9f, 0f, 0.9f, k(0xFFE8650E), k(0xFFFA7C14), k(0xFFFF9426))
        for (leg in Skeleton.forkedLegs) bands(leg, 5, 0.016f, al(150, k(0xFFAE4404)), 0.005f)
        for (i in 0 until 3) {
            val v = -0.7f + i * 0.14f
            val mark = Path().apply { moveTo(-0.22f + i * 0.05f, v); quadTo(0f, v + 0.04f, 0.12f + i * 0.03f, v + 0.01f) }
            stroke(mark, 0.018f, al(150, k(0xFFAE4404)), 0.005f)
        }
        oval(0f, -0.9f, 0.2f, 0.07f, al(200, k(0xFF8A7A1A)), 0f, 0.04f)
    }

    private fun Pen.forkedIn() {
        base(k(0xFFFF8A1E))
        for (leg in Skeleton.forkedLegs) {
            stroke(curve(leg), 0.075f, al(230, k(0xFFFFB54A)), 0.022f)
            stroke(curve(leg), 0.022f, al(190, k(0xFFFFD58A)), 0.008f)
        }
        line(0f, -0.82f, 0.01f, -0.36f, 0.14f, al(220, k(0xFFFFB54A)), 0.04f)
        wholeRim(0.012f, k(0xFFDB5C05))
    }

    // ---------- more easy items (unit coordinates) ----------

    private fun Pen.wavyDisc(r: Float, wave: Float, n: Int, color: Int, blur: Float = 0f) {
        val path = Path()
        for (i in 0..96) {
            val a = i * 2 * PI / 96
            val rr = r + wave * sin(n * a).toFloat()
            val x = (rr * cos(a)).toFloat(); val y = (rr * sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close(); path(path, color, blur)
    }

    private fun Pen.donutOut() {
        radial(0f, 0f, 0.55f, k(0xFFE3AE68), k(0xFFD9A05B), k(0xFFB97E3A))
        wavyDisc(0.405f, 0.028f, 9, k(0xFFF29CBC), 0.006f)
        oval(-0.13f, -0.17f, 0.2f, 0.1f, al(150, k(0xFFFFC6DA)), -35f, 0.06f)
        val cols = intArrayOf(k(0xFFFFFFFF), k(0xFF4FC3F7), k(0xFFFFEB3B), k(0xFF81C784), k(0xFFFF7043))
        sunflower(30, 0.37f) { u, v, i ->
            if (sqrt(u * u + v * v) > 0.25f) oval(u, v, 0.028f, 0.009f, cols[i % 5], i * 47f, 0.001f)
        }
    }

    private fun Pen.donutIn() {
        radial(0f, 0f, 0.5f, k(0xFFF6DDA8), k(0xFFEBC37E), k(0xFFD9A05B))
        sunflower(60, 0.42f) { u, v, i -> oval(u, v, 0.012f + (i % 3) * 0.005f, 0.008f, al(120, k(0xFFC98E45)), i * 31f, 0.003f) }
        rim(0.045f, al(220, k(0xFFD9A05B)), 0.012f)
        rim(0.02f, k(0xFFB97E3A))
    }

    private fun Pen.bagelOut() {
        radial(0f, 0f, 0.55f, k(0xFFE3B36E), k(0xFFD8A25A), k(0xFFB57A38))
        oval(0.12f, 0.12f, 0.2f, 0.12f, al(110, k(0xFFA86A28)), 30f, 0.06f)
        sunflower(90, 0.47f) { u, v, i ->
            if (sqrt(u * u + v * v) > 0.17f) {
                oval(u + 0.003f, v + 0.004f, 0.016f, 0.0085f, al(90, k(0xFF7A4A18)), i * 53f, 0.002f)
                oval(u, v, 0.015f, 0.0075f, k(0xFFFBF1D8), i * 53f)
            }
        }
    }

    private fun Pen.bagelIn() {
        radial(0f, 0f, 0.5f, k(0xFFFFF3DC), k(0xFFFBEBCB), k(0xFFEBD0A0))
        sunflower(50, 0.42f) { u, v, i -> oval(u, v, 0.012f + (i % 3) * 0.004f, 0.008f, al(110, k(0xFFD9B880)), i * 41f, 0.003f) }
        rim(0.05f, al(220, k(0xFFD8A25A)), 0.012f)
        rim(0.022f, k(0xFFB57A38))
    }

    private fun Pen.pancakeOut() {
        radial(0f, 0f, 0.52f, k(0xFFE9B568), k(0xFFD9953A), k(0xFFB87420))
        oval(0.05f, 0.05f, 0.3f, 0.26f, al(120, k(0xFFF2CF86)), 0f, 0.1f)
        oval(-0.2f, 0.14f, 0.12f, 0.08f, al(110, k(0xFFA86A1C)), 25f, 0.05f)
        ring(0f, 0f, 0.44f, 0.03f, al(110, k(0xFFF4D79A)), 0.01f)
        oval(0.01f, 0.03f, 0.21f, 0.17f, al(130, k(0xFF9E5A12)), 0f, 0.05f)       // syrup around the butter
        c.save(); c.rotate(-12f)
        path(Path().apply { addRoundRect(RectF(-0.115f, -0.085f, 0.115f, 0.085f), 0.02f, 0.02f, Path.Direction.CW) }, k(0xFFFFE680))
        path(Path().apply { addRoundRect(RectF(-0.115f, -0.085f, 0.115f, -0.03f), 0.02f, 0.02f, Path.Direction.CW) }, k(0xFFFFF3B0))
        c.restore()
    }

    private fun Pen.pancakeIn() {
        radial(0f, 0f, 0.5f, k(0xFFF9E6B0), k(0xFFF7E0A6), k(0xFFEBC27A))
        sunflower(70, 0.42f) { u, v, i -> oval(u, v * 0.3f, 0.01f + (i % 4) * 0.004f, 0.006f, al(110, k(0xFFD9B070)), i * 29f, 0.002f) }
        line(-0.5f, -0.07f, 0.5f, -0.07f, 0.01f, al(60, k(0xFFC99A50)), 0.005f)
        rim(0.06f, al(230, k(0xFFD9953A)), 0.015f)
        rim(0.025f, k(0xFFB87420))
    }

    private fun Pen.wholePizza() {
        base(k(0xFFC63A1E))
        oval(0f, 0f, 0.43f, 0.43f, k(0xFFFFC94A), 0f, 0.006f)
        oval(-0.1f, -0.15f, 0.2f, 0.12f, al(190, k(0xFFFFE08A)), 20f, 0.04f)
        oval(0.14f, 0.1f, 0.16f, 0.1f, al(160, k(0xFFE8962A)), -20f, 0.03f)
        oval(-0.14f, 0.22f, 0.14f, 0.09f, al(190, k(0xFFFFE08A)), 10f, 0.03f)
        val pep = arrayOf(
            floatArrayOf(-0.2f, -0.22f, 0.07f), floatArrayOf(0.12f, -0.28f, 0.065f), floatArrayOf(0.28f, -0.04f, 0.07f),
            floatArrayOf(-0.3f, 0.06f, 0.065f), floatArrayOf(-0.02f, 0.0f, 0.075f), floatArrayOf(0.16f, 0.26f, 0.065f),
            floatArrayOf(-0.16f, 0.29f, 0.06f), floatArrayOf(0.3f, 0.2f, 0.05f),
        )
        for (q in pep) {
            val (u, v, r) = Triple(q[0], q[1], q[2])
            oval(u + 0.006f, v + 0.01f, r, r, al(110, k(0xFF7A2A00)), 0f, 0.008f)
            oval(u, v, r, r, k(0xFF8F1A12))
            oval(u, v, r * 0.82f, r * 0.82f, k(0xFFC0331F), 0f, 0.006f)
            oval(u - r * 0.3f, v - r * 0.35f, r * 0.3f, r * 0.2f, al(150, k(0xFFF07A52)), -35f, 0.008f)
        }
        leaf(0.0f, -0.1f, 0.1f, -0.05f, 0.04f); leaf(0.2f, 0.12f, 0.28f, 0.17f, 0.035f)
        leaf(-0.28f, -0.1f, -0.2f, -0.06f, 0.035f); leaf(0.05f, 0.2f, 0.0f, 0.28f, 0.035f)
        ring(0f, 0f, 0.465f, 0.075f, k(0xFFD58F3C))
        ring(0f, 0f, 0.448f, 0.035f, k(0xFFE9AE57), 0.01f)
        ring(0f, 0f, 0.425f, 0.01f, al(140, k(0xFF7A3E0A)), 0.004f)
    }

    private fun Pen.tomatoOut() {
        radial(-0.15f, -0.2f, 0.7f, k(0xFFF0553E), k(0xFFD9301E), k(0xFF9E1710))
        oval(0.2f, 0.12f, 0.22f, 0.16f, al(110, k(0xFF8A1008)), 20f, 0.08f)
        oval(-0.2f, -0.16f, 0.1f, 0.055f, al(150, k(0xFFFFB4A0)), -35f, 0.04f)
    }

    private fun Pen.tomatoIn() {
        base(k(0xFFD2301E))
        oval(0f, 0f, 0.46f, 0.395f, k(0xFFE5483B), 0f, 0.004f)
        for (i in 0 until 4) {
            val a = Math.toRadians(i * 90.0 + 45.0)
            val u = (cos(a) * 0.19).toFloat(); val v = (sin(a) * 0.16).toFloat()
            oval(u, v, 0.13f, 0.1f, k(0xFFF58A5C), Math.toDegrees(a).toFloat(), 0.01f)
            for (j in 0 until 6) {
                oval(u + (j % 3 - 1) * 0.05f * cos(a).toFloat() + 0.03f * sin(a).toFloat() * (j / 3 - 0.5f),
                    v + (j % 3 - 1) * 0.04f * sin(a).toFloat(), 0.016f, 0.011f, k(0xFFFFF0B0), j * 40f)
            }
        }
        for (i in 0 until 4) {
            val a = Math.toRadians(i * 90.0)
            line(0f, 0f, (cos(a) * 0.43).toFloat(), (sin(a) * 0.37).toFloat(), 0.03f, k(0xFFF4A08E), 0.006f)
        }
        oval(0f, 0f, 0.07f, 0.06f, k(0xFFF8C8B8), 0f, 0.01f)
        rim(0.02f, al(220, k(0xFFD2301E)), 0.005f)
    }

    private fun Pen.limeOut() {
        radial(-0.12f, -0.1f, 0.7f, k(0xFFB4D84A), k(0xFF8DBB2A), k(0xFF5F8F12))
        sunflower(130, 0.5f) { u, v, _ -> oval(u, v * 0.8f, 0.005f, 0.005f, al(55, k(0xFF3E6208)), 0f, 0.003f) }
        oval(0.5f, 0f, 0.05f, 0.04f, al(190, k(0xFF4F7A10)), 0f, 0.02f)
    }

    private fun Pen.citrusIn(rind: Int, pith: Int, flesh: Int, sac: Int, rx: Float, ry: Float) {
        base(rind)
        oval(0f, 0f, rx, ry, pith, 0f, 0.006f)
        val fl = Path().apply { addOval(RectF(-rx + 0.03f, -ry + 0.03f, rx - 0.03f, ry - 0.03f), Path.Direction.CW) }
        c.save(); c.clipPath(fl)
        path(fl, flesh)
        for (i in 0 until 9) {
            val a = i * 2 * Math.PI / 9 + 0.3
            line(0f, 0f, (cos(a) * rx * 1.3).toFloat(), (sin(a) * ry * 1.3).toFloat(), 0.014f, pith, 0.002f)
            val mid = a + Math.PI / 9
            for (j in -1..1) {
                line((cos(mid) * rx * 0.2).toFloat(), (sin(mid) * ry * 0.2).toFloat(),
                    (cos(mid + j * 0.14) * rx * 0.74).toFloat(), (sin(mid + j * 0.14) * ry * 0.74).toFloat(), 0.014f, al(130, sac), 0.004f)
            }
        }
        c.restore()
        oval(0f, 0f, 0.045f, 0.04f, pith, 0f, 0.008f)
    }

    private fun Pen.sushi() {
        base(k(0xFF1E2A22))
        oval(0f, 0f, 0.43f, 0.43f, k(0xFFFAF7EF), 0f, 0.004f)
        sunflower(110, 0.41f) { u, v, i -> oval(u, v, 0.017f, 0.009f, al(80, k(0xFFD2CCB8)), i * 37f, 0.002f) }
        oval(0f, 0f, 0.2f, 0.2f, k(0xFFF2765A), 0f, 0.004f)
        oval(-0.05f, -0.04f, 0.1f, 0.07f, al(170, k(0xFFFFB09A)), 20f, 0.015f)
        line(-0.13f, -0.05f, 0.1f, 0.06f, 0.012f, al(190, k(0xFFFDEBE3)), 0.004f)
        line(-0.1f, 0.06f, 0.12f, -0.07f, 0.01f, al(170, k(0xFFFDEBE3)), 0.004f)
        oval(0.1f, 0.09f, 0.06f, 0.06f, k(0xFF7FAE4A), 0f, 0.003f)
        oval(0.1f, 0.09f, 0.035f, 0.035f, k(0xFFD9ECB0), 0f, 0.004f)
        ring(0f, 0f, 0.2f, 0.012f, al(120, k(0xFFBA4A38)), 0.004f)
    }

    private fun Pen.baguetteOut() {
        linear(0f, -0.1f, 0f, 0.1f, k(0xFFE9AC55), k(0xFFD9923E), k(0xFFB8701F))
        for (i in 0 until 5) {
            val u = -0.34f + 0.17f * i
            val slit = Path().apply { moveTo(u - 0.05f, 0.04f); quadTo(u, 0.0f, u + 0.05f, -0.045f) }
            stroke(slit, 0.03f, al(220, k(0xFF6E3E0E)), 0.004f)
            stroke(slit, 0.017f, k(0xFFF2D49A), 0.003f)
        }
        oval(-0.1f, -0.05f, 0.32f, 0.02f, al(120, k(0xFFF7D9A4)), 0f, 0.01f)
        sunflower(60, 0.5f) { u, v, _ -> oval(u, v * 0.18f, 0.004f, 0.003f, al(110, k(0xFFFFF2D0)), 0f, 0.001f) }
    }

    private fun Pen.baguetteIn() {
        base(k(0xFFFBEBC9))
        sunflower(28, 0.44f) { u, v, i -> oval(u, v * 0.17f, 0.016f + (i % 3) * 0.009f, 0.007f + (i % 2) * 0.004f, al(120, k(0xFFD2A862)), 0f, 0.002f) }
        rim(0.022f, al(220, k(0xFFE0A854)), 0.006f)
        rim(0.011f, k(0xFFB8701F))
    }

    private fun Pen.cheeseSlice() {
        linear(-0.5f, -0.5f, 0.5f, 0.5f, k(0xFFFFC94A), k(0xFFFFB92E), k(0xFFF59E0B))
        oval(-0.2f, -0.26f, 0.5f, 0.07f, al(110, k(0xFFFFF0B8)), -35f, 0.04f)
        line(-0.4f, 0.2f, 0.1f, 0.1f, 0.01f, al(45, k(0xFFB87000)), 0.006f)
        line(-0.1f, -0.3f, 0.35f, -0.12f, 0.01f, al(40, k(0xFFB87000)), 0.006f)
        line(0.1f, 0.38f, 0.42f, 0.3f, 0.01f, al(40, k(0xFFB87000)), 0.006f)
        rim(0.025f, al(200, k(0xFFFFD86A)), 0.01f)
    }

    private fun Pen.ravioliOut() {
        base(k(0xFFF1D58F))
        val bump = Path().apply { addRoundRect(RectF(-0.34f, -0.34f, 0.34f, 0.34f), 0.12f, 0.12f, Path.Direction.CW) }
        path(bump, k(0xFFF8E3AA), 0.03f)
        stroke(Path().apply { addRoundRect(RectF(-0.4f, -0.4f, 0.4f, 0.4f), 0.05f, 0.05f, Path.Direction.CW) }, 0.016f, al(110, k(0xFFC9A55A)), 0.003f)
        for (j in 0 until 10) {
            val t = -0.36f + 0.08f * j
            line(t, -0.455f, t, -0.415f, 0.012f, al(100, k(0xFFB8924A)))
            line(t, 0.455f, t, 0.415f, 0.012f, al(100, k(0xFFB8924A)))
            line(-0.455f, t, -0.415f, t, 0.012f, al(100, k(0xFFB8924A)))
            line(0.455f, t, 0.415f, t, 0.012f, al(100, k(0xFFB8924A)))
        }
    }

    private fun Pen.ravioliIn() {
        base(k(0xFFF1D58F))
        val fillPath = Path().apply { addRoundRect(RectF(-0.34f, -0.34f, 0.34f, 0.34f), 0.1f, 0.1f, Path.Direction.CW) }
        path(fillPath, k(0xFFB6CB82), 0.012f)
        sunflower(26, 0.28f) { u, v, i -> oval(u, v, 0.03f, 0.022f, al(150, k(if (i % 2 == 0) 0xFFF7F4DC else 0xFF8FAE5A)), i * 51f, 0.01f) }
        rim(0.035f, al(220, k(0xFFE3C070)), 0.01f)
    }

    // ---------- more medium items ----------

    private fun Pen.avocadoOut() {
        radial(-0.1f, 0.1f, 0.6f, k(0xFF5A7A2C), k(0xFF3E5A1E), k(0xFF1F2E10))
        sunflower(110, 0.4f) { u, v, i -> oval(u, v + 0.08f, 0.012f, 0.009f, al(if (i % 2 == 0) 70 else 50, k(if (i % 2 == 0) 0xFF8AAA50 else 0xFF121C08)), i * 37f, 0.006f) }
        oval(-0.14f, 0.1f, 0.05f, 0.15f, al(80, k(0xFFB8D880)), 12f, 0.04f)
    }

    private fun Pen.avocadoIn() {
        radial(0f, 0.12f, 0.4f, k(0xFFF8F4B0), k(0xFFF2EE9A), k(0xFFD8DC70))
        oval(0f, 0.18f, 0.145f, 0.14f, al(70, k(0xFF6A5A18)), 0f, 0.03f)
        oval(0f, 0.17f, 0.135f, 0.13f, k(0xFF8A5A2E))
        oval(-0.025f, 0.145f, 0.095f, 0.09f, k(0xFFA9763F), 0f, 0.015f)
        oval(-0.05f, 0.12f, 0.03f, 0.02f, al(170, k(0xFFF0C890)), -30f, 0.008f)
        rim(0.06f, al(230, k(0xFF9CBF48)), 0.02f)
        rim(0.028f, k(0xFF3E5A1E))
    }

    private fun Pen.pepperOut() {
        radial(-0.15f, -0.1f, 0.8f, k(0xFFF04A3E), k(0xFFD8261F), k(0xFFA81714))
        for (x in floatArrayOf(-0.2f, 0.2f)) {
            val groove = Path().apply { moveTo(x, -0.4f); quadTo(x * 1.6f, 0f, x * 0.9f, 0.42f) }
            stroke(groove, 0.016f, al(120, k(0xFF7A0E0A)), 0.01f)
        }
        oval(-0.2f, -0.08f, 0.055f, 0.2f, al(130, Color.WHITE), 10f, 0.04f)
        oval(0.18f, 0.2f, 0.1f, 0.14f, al(80, k(0xFF6A0A08)), 0f, 0.08f)
    }

    private fun Pen.pepperIn() {
        radial(0f, 0.05f, 0.5f, k(0xFFFFF8E0), k(0xFFF8F1D8), k(0xFFE8DDB8))
        line(0f, -0.34f, 0f, 0.3f, 0.035f, al(220, k(0xFFFFFFF4)), 0.012f)
        line(-0.15f, -0.2f, -0.12f, 0.3f, 0.025f, al(180, k(0xFFFFFFF4)), 0.01f)
        line(0.16f, -0.18f, 0.12f, 0.3f, 0.025f, al(180, k(0xFFFFFFF4)), 0.01f)
        sunflower(22, 0.17f) { u, v, i -> seed(u, v - 0.17f, 0.016f, 0.026f, i * 40f, k(0xFFF7E8AA), k(0xFFFFFFFF)) }
        rim(0.075f, al(230, k(0xFFE8503A)), 0.014f)
        rim(0.045f, k(0xFFD8261F))
        oval(0f, -0.44f, 0.06f, 0.04f, k(0xFF6B8A2E), 0f, 0.008f)
    }

    private fun Pen.onionOut() {
        linear(0f, -0.5f, 0f, 0.5f, k(0xFFEAC070), k(0xFFD9993F), k(0xFFB87420))
        for (i in -4..4) {
            val strip = Path().apply { moveTo(i * 0.02f, -0.42f); cubicTo(i * 0.15f, -0.12f, i * 0.17f, 0.2f, i * 0.04f, 0.46f) }
            stroke(strip, 0.007f, al(85, k(0xFF8A5A1A)), 0.004f)
        }
        oval(-0.12f, 0.06f, 0.05f, 0.2f, al(90, k(0xFFFFE0A0)), 8f, 0.05f)
        oval(0f, -0.47f, 0.045f, 0.06f, al(210, k(0xFF8A6A2A)), 0f, 0.015f)
    }

    private fun Pen.onionIn() {
        base(k(0xFFFBF4E1))
        for (n in 1..7) {
            val f = 1f - 0.12f * n
            c.save(); c.scale(f, f)
            stroke(outline, 0.016f / f, al(if (n % 2 == 0) 150 else 110, k(0xFFD9BE86)), 0.004f)
            c.restore()
        }
        oval(0f, 0.1f, 0.035f, 0.1f, al(210, k(0xFFD6DD9A)), 0f, 0.01f)
        rim(0.05f, al(220, k(0xFFF0DFA8)), 0.012f)
        rim(0.022f, k(0xFFD9993F))
    }

    private fun Pen.pineappleOut() {
        base(k(0xFF4F8F2A))
        linear(0f, -1.0f, 0f, -0.2f, k(0xFF7CC043), k(0xFF4F8F2A), k(0xFF2E6B1C))
        for (t in listOf(-0.38f to -0.72f, -0.2f to -0.92f, 0f to -1.0f, 0.2f to -0.92f, 0.38f to -0.72f)) {
            line(0f, -0.2f, t.first, t.second, 0.012f, al(150, k(0xFFB8E080)), 0.004f)
        }
        val body = Path().apply { addOval(RectF(-0.42f, -0.26f, 0.42f, 0.86f), Path.Direction.CW) }
        c.save(); c.clipPath(body)
        radial(-0.15f, 0.1f, 0.9f, k(0xFFF0C040), k(0xFFE0A526), k(0xFFA9680C))
        for (i in -8..8) {
            line(-0.6f + 0.13f * i, -0.3f, 0.3f + 0.13f * i, 0.95f, 0.014f, al(140, k(0xFF7A4A0A)), 0.004f)
            line(0.6f - 0.13f * i, -0.3f, -0.3f - 0.13f * i, 0.95f, 0.014f, al(140, k(0xFF7A4A0A)), 0.004f)
        }
        sunflower(70, 0.4f) { u, v, _ -> oval(u, v * 1.3f + 0.3f, 0.006f, 0.008f, al(110, k(0xFF5A3406)), 0f, 0.002f) }
        c.restore()
    }

    private fun Pen.pineappleIn() {
        base(k(0xFF4F8F2A))
        linear(0f, -1.0f, 0f, -0.2f, k(0xFF9ED45A), k(0xFF5A9A30), k(0xFF2E6B1C))
        for (t in listOf(-0.38f to -0.72f, 0f to -1.0f, 0.38f to -0.72f)) line(0f, -0.2f, t.first, t.second, 0.02f, al(150, k(0xFFD2F0A0)), 0.006f)
        val body = Path().apply { addOval(RectF(-0.42f, -0.26f, 0.42f, 0.86f), Path.Direction.CW) }
        c.save(); c.clipPath(body)
        radial(0f, 0.3f, 0.6f, k(0xFFFFF0A0), k(0xFFFFE066), k(0xFFF2C73A))
        oval(0f, 0.3f, 0.1f, 0.5f, al(230, k(0xFFFFF6C0)), 0f, 0.03f)
        for (i in 0 until 16) {
            val y = -0.15f + 0.07f * i
            line(0.08f, y, 0.3f, y - 0.07f, 0.008f, al(110, k(0xFFE0B430)), 0.003f)
            line(-0.08f, y, -0.3f, y - 0.07f, 0.008f, al(110, k(0xFFE0B430)), 0.003f)
        }
        c.restore()
        stroke(body, 0.04f, k(0xFFB8791B), 0.004f)
    }

    private fun Pen.cupFrosting() {
        val layers = arrayOf(
            floatArrayOf(-0.02f, 0.52f, 0.2f), floatArrayOf(-0.2f, 0.42f, 0.2f),
            floatArrayOf(-0.4f, 0.31f, 0.18f), floatArrayOf(-0.57f, 0.18f, 0.15f),
        )
        for ((i, q) in layers.withIndex()) {
            oval(0f, q[0] + 0.02f, q[1], q[2], al(120, k(0xFFB86A88)), 0f, 0.02f)
            oval(0f, q[0], q[1], q[2], k(if (i == 0) 0xFFF2D49A else 0xFFF8B6CC), 0f, 0.003f)
            if (i > 0) oval(-0.06f, q[0] - 0.04f, q[1] * 0.7f, q[2] * 0.5f, al(190, k(0xFFFFE4EE)), -4f, 0.02f)
        }
        sunflower(14, 0.3f) { u, v, i -> oval(u, v * 0.9f - 0.3f, 0.022f, 0.008f, (intArrayOf(0xFFFFFFFF.toInt(), 0xFF4FC3F7.toInt(), 0xFFFFEB3B.toInt(), 0xFF81C784.toInt())[i % 4]), i * 53f) }
        oval(0.01f, -0.75f, 0.1f, 0.1f, k(0xFFC4151C))
        oval(-0.02f, -0.78f, 0.03f, 0.025f, al(200, k(0xFFFFB4B0)), -30f, 0.008f)
        stem(0.01f, -0.84f, 0.04f, -0.9f, 0.08f, -0.92f, 0.012f)
    }

    private fun Pen.cupcake(inside: Boolean) {
        base(k(0xFFFFFFFF))
        val wrapper = Path().apply { moveTo(-0.46f, 0f); lineTo(0.46f, 0f); lineTo(0.34f, 0.58f); lineTo(-0.34f, 0.58f); close() }
        oval(0f, -0.02f, 0.52f, 0.2f, k(0xFFF2D49A))
        c.save(); c.clipPath(wrapper)
        if (inside) {
            base(k(0xFFF2D49A))
            sunflower(36, 0.3f) { u, v, i -> oval(u, v * 0.9f + 0.28f, 0.014f, 0.01f, al(130, k(0xFFD2A862)), i * 41f, 0.003f) }
            stroke(wrapper, 0.07f, k(0xFFE8648A), 0.004f)
        } else {
            linear(-0.4f, 0f, 0.4f, 0f, k(0xFFD9648A), k(0xFFF48FB1), k(0xFFD9648A))
            for (i in -5..5) line(i * 0.085f, 0f, i * 0.065f, 0.58f, 0.012f, al(110, k(0xFFA83C60)), 0.004f)
        }
        c.restore()
        line(-0.46f, 0f, 0.46f, 0f, 0.025f, al(150, k(0xFF7A2A44)), 0.01f)
        cupFrosting()
    }

    private fun Pen.popsicle() {
        base(k(0xFFE6C592))
        c.save(); c.clipRect(-2f, -2f, 2f, 0.32f)
        linear(0f, -0.82f, 0f, 0.32f, k(0xFFE8442A), k(0xFFFF8A3C), k(0xFFFFD04A))
        oval(-0.17f, -0.3f, 0.05f, 0.34f, al(130, Color.WHITE), 0f, 0.03f)
        oval(0.18f, -0.1f, 0.04f, 0.3f, al(60, k(0xFF8A1008)), 0f, 0.03f)
        c.restore()
        line(0f, 0.4f, 0f, 0.9f, 0.006f, al(90, k(0xFFA8824A)), 0.003f)
        line(-0.04f, 0.45f, -0.04f, 0.85f, 0.004f, al(60, k(0xFFA8824A)), 0.003f)
    }

    private fun Pen.waferGrid() {
        for (i in -8..8) {
            line(-0.6f + 0.14f * i, -0.1f, 0.2f + 0.14f * i, 1.0f, 0.012f, al(150, k(0xFF8A5A1A)), 0.003f)
            line(0.6f - 0.14f * i, -0.1f, -0.2f - 0.14f * i, 1.0f, 0.012f, al(150, k(0xFF8A5A1A)), 0.003f)
        }
    }

    private fun Pen.scoopPath() = Path().apply {
        addCircle(0f, -0.26f, 0.34f, Path.Direction.CW); addCircle(0f, -0.56f, 0.14f, Path.Direction.CW)
        for (x in floatArrayOf(-0.3f, -0.1f, 0.1f, 0.3f)) addCircle(x, if (abs(x) > 0.2f) -0.03f else 0f, 0.11f, Path.Direction.CW)
    }

    private fun Pen.coneOut() {
        base(k(0xFFE0A855))
        linear(-0.3f, 0f, 0.3f, 0f, k(0xFFE8B868), k(0xFFE0A855), k(0xFFC48A34))
        waferGrid()
        val scoop = scoopPath()
        c.save(); c.clipPath(scoop)
        radial(-0.1f, -0.4f, 0.6f, k(0xFFFFC2D2), k(0xFFF5A3B8), k(0xFFD9708C))
        oval(-0.14f, -0.38f, 0.08f, 0.14f, al(150, Color.WHITE), 20f, 0.04f)
        sunflower(14, 0.3f) { u, v, i -> oval(u, v - 0.28f, 0.022f, 0.008f, (intArrayOf(0xFFFFFFFF.toInt(), 0xFF4FC3F7.toInt(), 0xFFFFEB3B.toInt(), 0xFF81C784.toInt())[i % 4]), i * 53f) }
        c.restore()
        stroke(scoop, 0.012f, al(90, k(0xFF9A3A58)), 0.005f)
    }

    private fun Pen.coneIn() {
        base(k(0xFFE0A855))
        val cone = Path().apply { moveTo(-0.32f, -0.05f); lineTo(0.32f, -0.05f); lineTo(0f, 0.95f); close() }
        c.save(); c.clipPath(cone)
        val inner = Path().apply { moveTo(-0.25f, -0.05f); lineTo(0.25f, -0.05f); lineTo(0f, 0.8f); close() }
        path(inner, k(0xFFFAD0DC), 0.005f)
        sunflower(20, 0.16f) { u, v, i -> oval(u, v + 0.22f, 0.014f, 0.01f, al(110, k(0xFFE8A0B8)), i * 31f, 0.003f) }
        c.restore()
        stroke(cone, 0.03f, k(0xFFC48A34), 0.004f)
        val scoop = scoopPath()
        path(scoop, k(0xFFF8B8C8), 0.004f)
        sunflower(26, 0.3f) { u, v, i -> oval(u, v - 0.26f, 0.016f + (i % 3) * 0.006f, 0.011f, al(110, k(0xFFFFE4EE)), i * 47f, 0.004f) }
        stroke(scoop, 0.014f, al(150, k(0xFFD9708C)), 0.004f)
    }

    private fun Pen.drumstickOut() {
        radial(-0.35f, -0.45f, 0.9f, k(0xFFE0903E), k(0xFFC9782E), k(0xFF8F4A14))
        oval(-0.3f, -0.1f, 0.15f, 0.1f, al(110, k(0xFF6A3208)), 20f, 0.05f)
        oval(-0.1f, -0.52f, 0.12f, 0.08f, al(100, k(0xFF6A3208)), -10f, 0.05f)
        oval(0.02f, 0.06f, 0.1f, 0.07f, al(100, k(0xFF6A3208)), 30f, 0.04f)
        oval(-0.42f, -0.44f, 0.1f, 0.07f, al(90, k(0xFF6A3208)), 0f, 0.04f)
        oval(-0.38f, -0.46f, 0.18f, 0.07f, al(150, k(0xFFFFE8C0)), -35f, 0.05f)
        // the bone
        stroke(curve(listOf(K(0.4f, 0.42f, 0f), K(0.66f, 0.68f, 0f))), 0.1f, k(0xFFF3EBDD), 0.002f)
        oval(0.72f, 0.64f, 0.08f, 0.08f, k(0xFFF3EBDD)); oval(0.64f, 0.76f, 0.08f, 0.08f, k(0xFFF3EBDD))
        oval(0.7f, 0.61f, 0.03f, 0.02f, al(200, Color.WHITE), 0f, 0.01f)
        oval(0.5f, 0.55f, 0.03f, 0.1f, al(70, k(0xFFA8987A)), -45f, 0.02f)
    }

    private fun Pen.drumstickIn() {
        base(k(0xFFF5E1C4))
        sunflower(50, 0.4f) { u, v, i ->
            line(u - 0.4f * 0.0f - 0.18f, v - 0.35f - 0.0f, u - 0.1f, v - 0.28f + 0.0f, 0.007f, al(80, k(0xFFD2B084)), 0.003f)
        }
        stroke(curve(listOf(K(-0.2f, -0.3f, 0f), K(0.4f, 0.42f, 0f), K(0.66f, 0.68f, 0f))), 0.1f, k(0xFFF3EBDD), 0.002f)
        stroke(curve(listOf(K(-0.2f, -0.3f, 0f), K(0.4f, 0.42f, 0f), K(0.66f, 0.68f, 0f))), 0.03f, al(200, k(0xFFE0B8A0)), 0.01f)
        oval(0.72f, 0.64f, 0.08f, 0.08f, k(0xFFF3EBDD)); oval(0.64f, 0.76f, 0.08f, 0.08f, k(0xFFF3EBDD))
        wholeRim(0.03f, al(230, k(0xFFD9893C)), 0.01f)
        wholeRim(0.012f, k(0xFF9A5A1C))
    }

    private fun Pen.croissantOut() {
        radial(0f, -0.3f, 0.9f, k(0xFFEDB458), k(0xFFD8903A), k(0xFFB06A1E))
        stroke(curve(Skeleton2.croissant.map { K(it.x, it.y - it.r * 0.4f, it.r) }), 0.04f, al(150, k(0xFFFFE6A0)), 0.02f)
        bands(Skeleton2.croissant, 3, 0.022f, al(190, k(0xFF8A4A10)), 0.005f)
        bands(Skeleton2.croissant.drop(1), 3, 0.01f, al(140, k(0xFFFFE6A0)), 0.004f)
    }

    private fun Pen.croissantIn() {
        base(k(0xFFF3DDA8))
        var f = 0.5f
        while (f < 1.1f) {
            stroke(curve(Skeleton2.croissant.map { K(it.x * f, 0.2f + (it.y - 0.2f) * f, it.r) }), 0.012f, al(150, k(0xFFD8A850)), 0.003f)
            f += 0.075f
        }
        sunflower(24, 0.5f) { u, v, i -> oval(u, v * 0.5f - 0.2f, 0.012f, 0.008f, al(100, k(0xFFE8C870)), i * 37f, 0.003f) }
        wholeRim(0.03f, al(230, k(0xFFE0A050)), 0.01f)
        wholeRim(0.014f, k(0xFFB06A1E))
    }

    private fun Pen.heartCookie() {
        base(k(0xFFD9A25E))
        oval(0f, 0f, 0.5f, 0.45f, al(60, k(0xFF8A5A1A)), 0f, 0.08f)
        c.save(); c.scale(0.84f, 0.84f)
        path(outline, k(0xFFF8A9C2), 0.008f)
        oval(-0.16f, -0.2f, 0.12f, 0.06f, al(150, Color.WHITE), -30f, 0.04f)
        stroke(outline, 0.016f, k(0xFFFFFFFF), 0.002f)
        c.restore()
        sunflower(26, 0.3f) { u, v, i ->
            oval(u, v - 0.04f, 0.025f, 0.008f, (intArrayOf(0xFFFFFFFF.toInt(), 0xFFB3E5FC.toInt(), 0xFFFFF59D.toInt(), 0xFFC5E1A5.toInt())[i % 4]), i * 59f, 0.001f)
        }
    }

    private fun Pen.taco() {
        base(k(0xFF8BC34A))
        // the shell below, the fillings piled over its lip
        c.save(); c.clipRect(-2f, 0.05f, 2f, 2f)
        radial(0f, 0.1f, 0.7f, k(0xFFF3C968), k(0xFFE7B24A), k(0xFFB88022))
        c.restore()
        line(-0.6f, 0.06f, 0.6f, 0.06f, 0.045f, k(0xFFC98A2C), 0.01f)
        sunflower(12, 0.5f) { u, v, i -> oval(u * 1.1f, 0.0f + v * 0.1f, 0.05f + (i % 3) * 0.01f, 0.03f, al(200, k(if (i % 2 == 0) 0xFFB5DD6E else 0xFF74A83C)), i * 23f, 0.01f) }
        for (q in arrayOf(floatArrayOf(-0.35f, 0.0f), floatArrayOf(-0.1f, -0.04f), floatArrayOf(0.2f, -0.02f), floatArrayOf(0.4f, 0.01f), floatArrayOf(0.05f, 0.03f), floatArrayOf(-0.5f, 0.02f))) {
            c.save(); c.rotate(q[0] * 60f, q[0], q[1])
            path(Path().apply { addRect(q[0] - 0.035f, q[1] - 0.03f, q[0] + 0.035f, q[1] + 0.03f, Path.Direction.CW) }, k(0xFFD9301E))
            c.restore()
        }
        for (i in 0 until 14) {
            val u = -0.5f + i * 0.075f
            line(u, -0.05f + (i % 3) * 0.03f, u + 0.05f, -0.03f + (i % 3) * 0.03f, 0.012f, k(0xFFFFC94A), 0.002f)
        }
        oval(-0.2f, 0.05f, 0.14f, 0.04f, al(190, k(0xFF7A4A2A)), 0f, 0.015f)
        oval(0.3f, 0.06f, 0.12f, 0.035f, al(190, k(0xFF7A4A2A)), 0f, 0.015f)
    }

    private fun Pen.fishOut() {
        linear(0f, -0.3f, 0f, 0.3f, k(0xFF3E6A8C), k(0xFF7FA6C4), k(0xFFDCE6EE), k(0xFFF3F6F9))
        var row = 0
        var y = -0.26f
        while (y < 0.28f) {
            var x = -0.62f + (row % 2) * 0.04f
            while (x < 0.4f) {
                stroke(Path().apply { moveTo(x, y - 0.03f); quadTo(x + 0.035f, y, x, y + 0.03f) }, 0.006f, al(70, Color.WHITE), 0.002f)
                x += 0.08f
            }
            y += 0.055f; row++
        }
        // tail and fins
        for (poly in listOf(
            floatArrayOf(0.36f, 0f, 0.74f, -0.3f, 0.62f, 0f, 0.74f, 0.3f),
            floatArrayOf(-0.2f, -0.24f, 0.0f, -0.46f, 0.22f, -0.22f),
            floatArrayOf(-0.1f, 0.24f, 0.06f, 0.4f, 0.18f, 0.22f),
        )) {
            val path = Path().apply {
                moveTo(poly[0], poly[1]); var i = 2; while (i < poly.size) { lineTo(poly[i], poly[i + 1]); i += 2 }; close()
            }
            c.save(); c.clipPath(path)
            linear(0f, -0.45f, 0f, 0.4f, k(0xFF4F7BA0), k(0xFF8EB4D0))
            for (j in 0 until 7) line(0.3f, 0f, 0.8f, -0.32f + j * 0.1f, 0.006f, al(120, k(0xFF2A4A66)), 0.002f)
            c.restore()
        }
        stroke(Path().apply { moveTo(-0.3f, -0.2f); quadTo(-0.22f, 0f, -0.3f, 0.2f) }, 0.022f, al(140, k(0xFF2A4A66)), 0.006f)
        line(-0.28f, 0.005f, 0.38f, 0.005f, 0.008f, al(90, k(0xFF2A4A66)), 0.004f)
        oval(-0.46f, -0.04f, 0.05f, 0.05f, k(0xFFF8FAFC)); oval(-0.455f, -0.04f, 0.03f, 0.03f, k(0xFF14202C))
        oval(-0.465f, -0.052f, 0.01f, 0.01f, Color.WHITE)
        stroke(Path().apply { moveTo(-0.6f, 0.07f); quadTo(-0.56f, 0.09f, -0.52f, 0.07f) }, 0.01f, al(180, k(0xFF2A4A66)))
    }

    private fun Pen.fishIn() {
        base(k(0xFFF29A7A))
        oval(-0.1f, -0.02f, 0.45f, 0.12f, al(120, k(0xFFFFC0A4)), 0f, 0.05f)
        for (i in 0 until 10) {
            val u = -0.4f + i * 0.08f
            stroke(Path().apply { moveTo(u, 0f); quadTo(u + 0.04f, -0.09f, u + 0.1f, -0.2f) }, 0.014f, al(110, k(0xFFD96A4E)), 0.004f)
            stroke(Path().apply { moveTo(u, 0f); quadTo(u + 0.04f, 0.09f, u + 0.1f, 0.2f) }, 0.014f, al(110, k(0xFFD96A4E)), 0.004f)
            line(u, 0f, u + 0.09f, -0.17f, 0.007f, al(220, k(0xFFFAEBDC)))
            line(u, 0f, u + 0.09f, 0.17f, 0.007f, al(220, k(0xFFFAEBDC)))
        }
        line(-0.45f, 0f, 0.4f, 0f, 0.022f, k(0xFFFAEBDC), 0.003f)
        wholeRim(0.022f, al(230, k(0xFFB8C8D6)), 0.006f)
        wholeRim(0.01f, k(0xFF6C8AA6))
    }

    private fun Pen.eggplantOut() {
        radial(-0.12f, 0.1f, 0.6f, k(0xFF6E3A80), k(0xFF4B1D59), k(0xFF2A0F35))
        oval(-0.14f, 0.06f, 0.055f, 0.22f, al(160, Color.WHITE), 8f, 0.04f)
        oval(-0.1f, -0.2f, 0.025f, 0.08f, al(130, Color.WHITE), 8f, 0.02f)
        oval(0.16f, 0.2f, 0.1f, 0.16f, al(70, k(0xFF14061A)), 0f, 0.07f)
    }

    private fun Pen.eggplantIn() {
        radial(0f, 0.15f, 0.45f, k(0xFFF5F0CC), k(0xFFEFEAC8), k(0xFFDDD6A0))
        sunflower(50, 0.1f) { u, v, i -> oval(u, v * 1.5f + 0.2f, 0.008f, 0.0065f, al(230, k(0xFF6B4A1E)), i * 40f) }
        for (i in 0 until 7) {
            val x = -0.18f + i * 0.06f
            stroke(Path().apply { moveTo(x * 0.3f, 0.12f); quadTo(x * 1.2f, -0.05f, x * 1.5f, -0.3f) }, 0.008f, al(70, k(0xFFB8B070)), 0.004f)
        }
        rim(0.045f, al(220, k(0xFFE6DE9A)), 0.012f)
        rim(0.02f, k(0xFF2A0F35))
    }

    private fun Pen.garlicOut() {
        radial(-0.1f, 0.05f, 0.6f, k(0xFFFFFCF4), k(0xFFF4EFE6), k(0xFFD8CCBA))
        for (i in -5..5) {
            val streak = Path().apply { moveTo(i * 0.015f, -0.28f); cubicTo(i * 0.12f, -0.1f, i * 0.14f, 0.15f, i * 0.05f, 0.45f) }
            stroke(streak, 0.01f, al(130, k(0xFFB58AA8)), 0.005f)
        }
        for (x in floatArrayOf(-0.13f, 0.13f)) {
            stroke(Path().apply { moveTo(x * 0.3f, -0.2f); cubicTo(x * 1.5f, 0f, x * 1.3f, 0.25f, x * 0.4f, 0.46f) }, 0.014f, al(70, k(0xFF8A7A6A)), 0.008f)
        }
        oval(0f, -0.44f, 0.03f, 0.08f, al(220, k(0xFFC9A878)), 0f, 0.008f)
        oval(0f, 0.475f, 0.11f, 0.03f, al(230, k(0xFFA88A60)), 0f, 0.01f)
    }

    private fun Pen.garlicIn() {
        base(k(0xFFF4EFE6))
        for ((i, q) in arrayOf(floatArrayOf(-0.2f, -14f), floatArrayOf(0f, 0f), floatArrayOf(0.2f, 14f)).withIndex()) {
            oval(q[0], 0.12f, 0.15f, 0.27f - (i % 2) * 0.02f, al(80, k(0xFF8A7A6A)), q[1], 0.015f)
            oval(q[0], 0.11f, 0.14f, 0.26f - (i % 2) * 0.02f, k(0xFFFFF8E8), q[1], 0.004f)
            oval(q[0] - 0.04f, 0.0f, 0.04f, 0.14f, al(160, Color.WHITE), q[1], 0.02f)
        }
        line(0f, -0.42f, 0f, -0.12f, 0.02f, al(150, k(0xFFD8CCB8)), 0.008f)
        wholeRim(0.02f, al(230, k(0xFFD8CCB8)), 0.006f)
    }

    private fun Pen.mushroomOut() {
        linear(-0.2f, 0f, 0.2f, 0f, k(0xFFE6D6BC), k(0xFFF7EEDC), k(0xFFE0CFB2))
        for (x in floatArrayOf(-0.08f, 0.04f, 0.1f)) line(x, 0.1f, x * 1.1f, 0.58f, 0.01f, al(80, k(0xFFBBA37C)), 0.004f)
        c.save(); c.clipRect(-2f, -2f, 2f, 0.04f)
        radial(-0.15f, -0.35f, 0.9f, k(0xFFD7B083), k(0xFFC49A6C), k(0xFF8E6238))
        oval(-0.2f, -0.32f, 0.3f, 0.1f, al(130, k(0xFFEBD2B0)), -15f, 0.06f)
        sunflower(14, 0.5f) { u, v, i -> oval(u, v * 0.4f - 0.2f, 0.03f, 0.018f, al(70, k(0xFFF3E2C4)), i * 31f, 0.012f) }
        c.restore()
        for (i in -11..11) line(i * 0.05f, 0.015f, i * 0.05f, 0.05f, 0.012f, al(190, k(0xFF5A3A1E)), 0.002f)
        oval(0f, 0.08f, 0.2f, 0.035f, al(120, k(0xFF5A3A1E)), 0f, 0.03f)
    }

    private fun Pen.mushroomIn() {
        base(k(0xFFF8F1E3))
        oval(0f, 0.0f, 0.5f, 0.07f, al(100, k(0xFFD7C4A2)), 0f, 0.03f)
        for (i in -6..6) line(i * 0.015f + 0.0f, 0.12f, i * 0.012f, 0.6f, 0.008f, al(70, k(0xFFD2BF9A)), 0.004f)
        for (i in -10..10) line(i * 0.055f, 0.02f, i * 0.055f, 0.055f, 0.012f, al(150, k(0xFF7A5A3C)), 0.002f)
        c.save(); c.clipRect(-2f, -2f, 2f, 0.04f)
        wholeRim(0.03f, al(230, k(0xFFD7B083)), 0.008f)
        wholeRim(0.014f, k(0xFFA9794A))
        c.restore()
        wholeRim(0.01f, al(220, k(0xFFE0D2B8)), 0.004f)
    }

    // ---------- the second batch of extreme items (design coordinates) ----------

    private fun offsetKnots(k: List<K>, f: Float): List<K> = k.mapIndexed { i, q ->
        val a = k[max(0, i - 1)]; val b = k[min(k.size - 1, i + 1)]
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = max(0.0001f, sqrt(dx * dx + dy * dy))
        K(q.x - dy / len * q.r * f, q.y + dx / len * q.r * f, q.r)
    }

    private fun hexPath(cx: Float, cy: Float, r: Float) = Path().apply {
        for (i in 0 until 6) {
            val a = Math.toRadians(90.0 + 60.0 * i)
            val x = (cx + r * cos(a)).toFloat(); val y = (cy + r * sin(a)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    private fun Pen.inCircle(cx: Float, cy: Float, r: Float, block: () -> Unit) {
        c.save(); c.clipPath(Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }); block(); c.restore()
    }

    private fun Pen.cherries(inside: Boolean) {
        base(k(0xFF6B8A2E))
        for (st in Skeleton3.cherryStems) {
            stroke(curve(st), 0.036f, k(if (inside) 0xFF8A6A3A else 0xFF5A7A26))
            stroke(curve(offsetKnots(st, -0.4f)), 0.012f, al(150, k(0xFFC8E08A)), 0.003f)
        }
        stroke(curve(Skeleton3.cherryTop), 0.04f, k(0xFF5A7A26))
        leaf(0.1f, -0.78f, 0.62f, -0.8f, 0.1f)
        for (ch in Skeleton3.cherries) {
            inCircle(ch.x, ch.y, ch.r) {
                if (inside) {
                    radial(ch.x, ch.y, ch.r, k(0xFFF07080), k(0xFFD0283C), k(0xFFA01428))
                    oval(ch.x, ch.y, ch.r * 0.36f, ch.r * 0.44f, al(110, k(0xFF5A0A12)), 0f, 0.02f)
                    oval(ch.x, ch.y, ch.r * 0.32f, ch.r * 0.4f, k(0xFFE3C79A), 0f, 0.004f)
                    oval(ch.x - ch.r * 0.08f, ch.y - ch.r * 0.1f, ch.r * 0.16f, ch.r * 0.22f, al(170, k(0xFFF7E6C2)), 0f, 0.012f)
                } else {
                    radial(ch.x - ch.r * 0.3f, ch.y - ch.r * 0.35f, ch.r * 1.5f, k(0xFFF0505C), k(0xFFC0182A), k(0xFF7A0A18))
                    oval(ch.x - ch.r * 0.35f, ch.y - ch.r * 0.4f, ch.r * 0.26f, ch.r * 0.15f, al(220, Color.WHITE), -30f, 0.02f)
                    oval(ch.x, ch.y - ch.r * 0.9f, 0.05f, 0.03f, al(190, k(0xFF4A0810)), 0f, 0.015f)
                }
            }
            ring(ch.x, ch.y, ch.r - 0.01f, 0.026f, al(if (inside) 220 else 90, k(if (inside) 0xFF7A0A18 else 0xFF3A0408)), 0.006f)
        }
    }

    private fun Pen.grapes(inside: Boolean) {
        base(k(0xFF6B5A2E))
        stroke(curve(Skeleton3.grapeStem), 0.045f, k(0xFF6A5A2A))
        for (g in Skeleton3.grapes.sortedBy { it.y }) {
            inCircle(g.x, g.y, g.r) {
                if (inside) {
                    radial(g.x, g.y, g.r, k(0xFFF0F2B8), k(0xFFD2DC8C), k(0xFFA8B864))
                    for (sd in intArrayOf(-1, 1)) seed(g.x + sd * g.r * 0.2f, g.y, g.r * 0.1f, g.r * 0.2f, sd * 20f, k(0xFF5A3A14), k(0xFFA8783C))
                } else {
                    radial(g.x - g.r * 0.3f, g.y - g.r * 0.35f, g.r * 1.5f, k(0xFF8A4FA8), k(0xFF5A2A6E), k(0xFF2E1240))
                    oval(g.x, g.y + g.r * 0.1f, g.r * 0.9f, g.r * 0.8f, al(40, k(0xFFE6D8F0)), 0f, 0.03f)
                    oval(g.x - g.r * 0.35f, g.y - g.r * 0.4f, g.r * 0.22f, g.r * 0.13f, al(210, Color.WHITE), -30f, 0.012f)
                }
            }
            ring(g.x, g.y, g.r - 0.008f, 0.022f, al(if (inside) 230 else 120, k(0xFF2E1240)), 0.005f)
        }
    }

    private fun Pen.seahorseOut() {
        radial(-0.05f, -0.2f, 1.0f, k(0xFFF3C060), k(0xFFE8A53A), k(0xFFB87420))
        for (i in 0 until Skeleton3.seahorse.size step 3) {
            val q = Skeleton3.seahorse[i]
            oval(q.x + q.r * 0.25f, q.y, q.r * 0.12f, q.r * 0.12f, al(130, k(0xFF8A4A10)), 0f, 0.004f)
        }
        bands(Skeleton3.seahorse, 3, 0.022f, al(180, k(0xFF8A4A10)), 0.005f)
        stroke(curve(offsetKnots(Skeleton3.seahorse, -0.45f)), 0.025f, al(150, k(0xFFFFE6A0)), 0.012f)
        for (j in 0 until 7) line(0.28f, -0.34f + 0.08f * j, 0.4f + 0.02f * (j % 2), -0.3f + 0.08f * j, 0.008f, al(160, k(0xFF8A4A10)), 0.002f)
        oval(-0.2f, -0.82f, 0.04f, 0.04f, k(0xFF14100C)); oval(-0.212f, -0.835f, 0.012f, 0.012f, Color.WHITE)
        oval(-0.56f, -0.77f, 0.012f, 0.012f, al(200, k(0xFF5A2A08)))
        for (a in intArrayOf(-30, 10, 50)) line(-0.1f, -0.98f, -0.1f + a * 0.002f, -1.06f, 0.012f, k(0xFFD98A2A), 0.002f)
    }

    private fun Pen.seahorseIn() {
        base(k(0xFFF7E7C4))
        bands(Skeleton3.seahorse, 3, 0.018f, al(170, k(0xFFD9A84A)), 0.004f)
        stroke(curve(Skeleton3.seahorse), 0.024f, k(0xFFE8C48A), 0.006f)
        stroke(curve(Skeleton3.seahorse), 0.008f, al(200, k(0xFFB8843A)), 0.002f)
        wholeRim(0.03f, al(230, k(0xFFE8A53A)), 0.008f)
    }

    private fun spiral(n: Float, r: Float, steps: Int = 140): Path {
        val sh = Skeleton3.snailShell
        return Path().apply {
            for (i in 0..steps) {
                val th = i / steps.toFloat() * n * 2 * PI.toFloat()
                val rr = r * i / steps.toFloat()
                val x = sh.x + rr * cos(th); val y = sh.y + rr * sin(th)
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
    }

    private fun Pen.snail(inside: Boolean) {
        val sh = Skeleton3.snailShell
        linear(0f, 0.4f, 0f, 0.8f, k(if (inside) 0xFFF1E6C8 else 0xFFD8C4A0), k(if (inside) 0xFFE8D9B4 else 0xFFC4A87C), k(0xFFB09468))
        if (!inside) sunflower(60, 0.6f) { u, v, i -> oval(-0.25f + u * 1.4f, 0.6f + v * 0.1f, 0.01f, 0.007f, al(80, k(0xFF8A7048)), i * 40f, 0.002f) }
        for (e in listOf(P(-0.9f, -0.23f), P(-0.66f, -0.21f))) { oval(e.x, e.y, 0.04f, 0.04f, k(0xFF14100C)); oval(e.x - 0.01f, e.y - 0.012f, 0.012f, 0.012f, Color.WHITE) }
        inCircle(sh.x, sh.y, sh.r) {
            if (inside) {
                base(k(0xFFF8EED6))
                stroke(spiral(2.6f, sh.r * 0.92f), 0.05f, al(240, k(0xFFC9752A)), 0.004f)
                stroke(spiral(2.6f, sh.r * 0.92f), 0.018f, al(220, k(0xFFE8A858)), 0.003f)
                oval(sh.x, sh.y, 0.05f, 0.05f, k(0xFF8A4A12), 0f, 0.008f)
            } else {
                radial(sh.x - 0.1f, sh.y - 0.2f, 0.8f, k(0xFFE8A04E), k(0xFFC9752A), k(0xFF8A4A12))
                stroke(spiral(2.6f, sh.r * 0.92f), 0.05f, al(200, k(0xFF7A3E0C)), 0.006f)
                stroke(spiral(2.6f, sh.r * 0.92f).also { it.offset(-0.012f, -0.012f) }, 0.014f, al(170, k(0xFFF6C27A)), 0.004f)
                oval(sh.x - 0.2f, sh.y - 0.3f, 0.13f, 0.06f, al(130, k(0xFFFFE8B8)), -35f, 0.04f)
            }
        }
        ring(sh.x, sh.y, sh.r - 0.01f, 0.03f, al(if (inside) 240 else 140, k(0xFF8A4A12)), 0.006f)
    }

    private fun Pen.shrimpOut() {
        linear(-0.5f, -0.5f, 0.5f, 0.6f, k(0xFFFFB09A), k(0xFFF08A6A), k(0xFFE0603C))
        bands(Skeleton3.shrimp, 2, 0.022f, al(190, k(0xFFB8321C)), 0.005f)
        stroke(curve(offsetKnots(Skeleton3.shrimp, -0.5f)), 0.025f, al(140, k(0xFFFFD0C0)), 0.012f)
        for (t in Skeleton3.shrimpTail) for (j in -2..2) line(t[0].x, t[0].y, t[1].x + j * 0.04f, t[1].y, 0.008f, al(150, k(0xFFB8321C)), 0.002f)
        val head = Skeleton3.shrimp[0]
        oval(head.x - 0.04f, head.y - 0.06f, 0.04f, 0.04f, k(0xFF14100C)); oval(head.x - 0.052f, head.y - 0.075f, 0.012f, 0.012f, Color.WHITE)
        stroke(curve(listOf(K(head.x, head.y, 0f), K(-0.72f, -0.34f, 0f))), 0.02f, k(0xFFE0603C))
    }

    private fun Pen.shrimpIn() {
        base(k(0xFFFBE9E0))
        bands(Skeleton3.shrimp, 2, 0.026f, al(170, k(0xFFF07A5A)), 0.006f)
        stroke(curve(Skeleton3.shrimp), 0.02f, al(150, k(0xFFE8B8A4)), 0.008f)
        wholeRim(0.025f, al(230, k(0xFFF08A6A)), 0.007f)
    }

    private fun Pen.broccoli(inside: Boolean) {
        base(k(if (inside) 0xFFE3F0C4 else 0xFF9CCB6A))
        for (i in -3..3) line(-0.05f + i * 0.04f, 0.9f, -0.05f + i * 0.045f, 0.12f, 0.008f, al(100, k(0xFF5A8A32)), 0.004f)
        c.save(); c.clipRect(-2f, -2f, 2f, 0.14f)
        if (inside) base(k(0xFFEEF6D2)) else radial(0f, -0.4f, 0.9f, k(0xFF5FAE45), k(0xFF3E8A2E), k(0xFF245A1A))
        val greens = intArrayOf(0xFF6BBE50.toInt(), 0xFF3E8A2E.toInt(), 0xFF2E6B22.toInt(), 0xFF8AD060.toInt())
        sunflower(240, 0.82f) { u, v, i ->
            val x = u * 1.05f; val y = v * 0.75f - 0.35f
            if (inside) oval(x, y, 0.016f + (i % 3) * 0.006f, 0.014f, al(150, k(0xFFB8D88A)), 0f, 0.004f)
            else {
                oval(x + 0.004f, y + 0.006f, 0.032f, 0.03f, al(90, k(0xFF14400E)), 0f, 0.006f)
                oval(x, y, 0.03f + (i % 3) * 0.006f, 0.028f, greens[i % 4], 0f, 0.003f)
            }
        }
        c.restore()
        if (inside) {
            c.save(); c.clipRect(-2f, -2f, 2f, 0.14f); wholeRim(0.03f, al(240, k(0xFF4F9A3A)), 0.008f); c.restore()
            wholeRim(0.012f, al(220, k(0xFFB8D88A)), 0.004f)
        }
    }

    private fun Pen.honeycomb() {
        linear(-0.9f, -0.6f, 0.9f, 0.7f, k(0xFFFBD24A), k(0xFFF2B824), k(0xFFD98A00))
        oval(-0.3f, -0.4f, 0.45f, 0.07f, al(160, k(0xFFFFEFB0)), -15f, 0.05f)
        for (h in Skeleton3.honeyHoles) {
            stroke(hexPath(h.x, h.y, h.r * 1.32f), 0.034f, al(230, k(0xFFE09A00)), 0.008f)
            stroke(hexPath(h.x, h.y, h.r * 1.3f), 0.016f, al(240, k(0xFFFFE680)), 0.004f)
        }
        sunflower(30, 0.7f) { u, v, i -> oval(u * 1.2f, v * 0.8f, 0.01f + (i % 3) * 0.004f, 0.01f, al(120, k(0xFFFFF0C0)), 0f, 0.004f) }
        wholeRim(0.03f, al(220, k(0xFFE09A00)), 0.01f)
    }

    private fun Pen.brokenChocOut() {
        linear(-0.6f, -0.9f, 0.6f, 0.9f, k(0xFF7A4527), k(0xFF65381F), k(0xFF522C18))
        for (i in -3..3) {
            val x = 0.0f + i * 0.3f
            line(x, -1.0f, x, 1.0f, 0.014f, al(170, k(0xFF20100A)), 0.003f)
            line(x + 0.007f, -1.0f, x + 0.007f, 1.0f, 0.006f, al(70, k(0xFFFFDCC8)), 0.002f)
        }
        for (j in -4..4) {
            val y = j * 0.3f + 0.15f
            line(-1.0f, y, 1.0f, y, 0.014f, al(170, k(0xFF20100A)), 0.003f)
            line(-1.0f, y + 0.007f, 1.0f, y + 0.007f, 0.006f, al(70, k(0xFFFFDCC8)), 0.002f)
        }
        wholeRim(0.02f, al(190, k(0xFFA9774F)), 0.006f)
    }

    private fun Pen.brokenChocIn() {
        linear(0f, -0.9f, 0f, 0.9f, k(0xFF5D4037), k(0xFF47281C))
        sunflower(28, 0.6f) { u, v, i -> oval(u * 0.9f, v * 1.3f, 0.03f, 0.011f, al(60, k(0xFFA06A45)), i * 41f, 0.01f) }
        wholeRim(0.025f, k(0xFF6E3D22), 0.004f)
    }

    private fun Pen.wishbone(inside: Boolean) {
        radial(-0.2f, -0.2f, 1.2f, k(0xFFFFFAF0), k(0xFFF3EADA), k(0xFFD2C4A6))
        if (inside) {
            stroke(curve(Skeleton3.wishLeft), 0.022f, al(220, k(0xFFD9B79A)), 0.006f)
            stroke(curve(Skeleton3.wishRight), 0.022f, al(220, k(0xFFD9B79A)), 0.006f)
            wholeRim(0.018f, al(230, k(0xFFD8C8A8)), 0.005f)
        } else {
            stroke(curve(offsetKnots(Skeleton3.wishLeft, -0.4f)), 0.016f, al(200, Color.WHITE), 0.006f)
            stroke(curve(offsetKnots(Skeleton3.wishRight, -0.4f)), 0.016f, al(200, Color.WHITE), 0.006f)
            for (i in 0 until 5) line(0.36f + i * 0.012f, -0.08f - i * 0.025f, 0.42f + i * 0.01f, -0.16f - i * 0.02f, 0.008f, al(150, k(0xFF8A6A3A)), 0.002f)
            oval(0f, 0.85f, 0.07f, 0.04f, al(80, k(0xFF8A6A3A)), 0f, 0.02f)
        }
    }

    private fun Pen.bananaBunchOut() {
        base(k(0xFFFFD21F))
        for (b in Skeleton3.bananas) {
            stroke(curve(offsetKnots(b, -0.5f)), 0.05f, al(150, k(0xFFFFE45A)), 0.015f)
            stroke(curve(offsetKnots(b, 0.55f)), 0.06f, al(130, k(0xFFD99A0A)), 0.02f)
            stroke(curve(b), 0.008f, al(110, k(0xFFB98400)), 0.003f)
            stroke(curve(offsetKnots(b, 0.3f)), 0.006f, al(90, k(0xFFB98400)), 0.003f)
            val tip = b.last()
            oval(tip.x, tip.y, 0.05f, 0.045f, k(0xFF4A2C0E), 0f, 0.015f)
            oval(b[2].x, b[2].y, 0.1f, 0.1f, al(120, k(0xFF9AAE1E)), 0f, 0.05f)
        }
        oval(0f, -0.74f, 0.13f, 0.12f, k(0xFF7A8A2E), 0f, 0.02f)
        stroke(curve(listOf(K(0f, -0.72f, 0f), K(0.05f, -0.95f, 0f))), 0.09f, k(0xFF6A5A2A), 0.006f)
        oval(0.05f, -0.97f, 0.05f, 0.03f, k(0xFF3A2C10))
    }

    private fun Pen.bananaBunchIn() {
        base(k(0xFFF8E6B8))
        for (b in Skeleton3.bananas) {
            stroke(curve(b), 0.05f, al(150, k(0xFFFFF4D2)), 0.015f)
            stroke(curve(b), 0.008f, al(110, k(0xFFC9A648)), 0.003f)
            for (i in 3 until b.size - 2 step 4) oval(b[i].x, b[i].y, 0.007f, 0.007f, al(190, k(0xFF6E4A14)))
        }
        wholeRim(0.03f, al(220, k(0xFFFFF8DC)), 0.008f)
        wholeRim(0.016f, k(0xFFF6C61C))
    }
}
