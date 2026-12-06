package com.wraxius.halfcut

import android.content.Context
import android.graphics.*
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import java.util.Random
import kotlin.math.*

class GameView(ctx: Context) : View(ctx) {

    private enum class S { SELECT, CUT, SLICE, WEIGH, SUMMARY }

    private class Res(val item: Item, val total: Float, val wL: Float, val wR: Float, val stars: Int)

    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = v * d
    private val rnd = Random()

    private var state = S.SELECT
    private val selected = LinkedHashSet<Int>()
    private var tab = Difficulty.EASY
    private var scrollY = 0f                 // how far the item grid is scrolled
    private var maxScroll = 0f
    private var downY = 0f; private var lastY = 0f; private var dragged = false
    private var tabs = listOf<Pair<Difficulty, RectF>>()
    private var queue = listOf<Int>()
    private var current = 0
    private val results = mutableListOf<Res>()

    // cut state
    private var rings = listOf<List<P>>()   // the item on screen: outer edge, then holes
    private var placed: Placed? = null
    private var artCx = 0f; private var artCy = 0f; private var artSize = 1f
    private var actualGrams = 0f
    private var dragStart: P? = null
    private var dragNow: P? = null
    private var msg: String? = null
    private var msgUntil = 0L

    // knife slice animation
    private var sliceStart = 0L
    private var sliceUx = 0f; private var sliceUy = 1f      // direction of the cut line (swipe direction)
    private var sliceOx = 0f; private var sliceOy = 0f      // a point on the cut line
    private var chordLo = 0f; private var chordHi = 0f      // where the line is inside the item, px along it
    private var sliceHit = false
    private val sliceMs = 650L
    private val hitAt = 0.36f                               // fraction of the animation when the blade lands

    // weigh state
    private var pieceL = listOf<List<P>>()
    private var pieceR = listOf<List<P>>()
    private var shapeL = Path()
    private var shapeR = Path()
    private var nrm = P(0f, 1f)          // unit normal of the cut; pieceA sits on +nrm
    private var leftIsA = true
    private var weighStart = 0L
    private var res: Res? = null

    // hit rects
    private var cells = listOf<Pair<Int, RectF>>()
    private val btnRandom = RectF(); private val btnStart = RectF(); private val btnAgain = RectF()
    private val btnAd = RectF(); private val btnBuy = RectF()
    private val btnSingle = RectF(); private val btnMulti = RectF()

    // monetisation (test stand-ins; replace with AdMob / Play Billing)
    private val prefs = ctx.getSharedPreferences("halfcut", Context.MODE_PRIVATE)
    private var soundOn = prefs.getBoolean("sound", true).also { Sfx.enabled = it }
    private val btnSound = RectF()
    private var verdictPlayed = false
    private var single = prefs.getBoolean("single", false)      // single pick: tapping an item starts it
    private var premium = prefs.getBoolean("premium", false)
    private var hardPass = prefs.getBoolean("hardPass", false)   // one-round unlock from a rewarded ad
    private val ads: AdProvider = StubAds(ctx)
    private val billing: BillingProvider = StubBilling(ctx)
    private val hardOpen get() = premium || hardPass
    private fun isHard(i: Int) = ITEMS[i].difficulty == Difficulty.HARD
    private fun isLocked(i: Int) = isHard(i) && !hardOpen
    private val upright by lazy { HashMap<Int, Placed>() }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
    }

    // ---------- helpers ----------

    private fun now() = System.currentTimeMillis()

    private fun label(c: Canvas, s: String, x: Float, y: Float, sizeSp: Float, color: Int) {
        text.color = color; text.textSize = dp(sizeSp); c.drawText(s, x, y, text)
    }

    private fun button(c: Canvas, r: RectF, s: String, color: Int) {
        fill.color = color; c.drawRoundRect(r, dp(14f), dp(14f), fill)
        label(c, s, r.centerX(), r.centerY() + dp(7f), 18f, Color.WHITE)
    }

    /** Area of the outer ring minus the holes. */
    private fun area(parts: List<List<P>>): Float {
        var a = 0f
        parts.forEachIndexed { i, ring -> if (ring.size >= 3) a += if (i == 0) ringArea(ring) else -ringArea(ring) }
        return a
    }

    /** Keep the part of [pts] where sign * cross(dir, p - a) >= 0 (Sutherland–Hodgman against one half-plane). */
    private fun clip(pts: List<P>, a: P, dx: Float, dy: Float, sign: Float): List<P> {
        fun side(p: P) = sign * (dx * (p.y - a.y) - dy * (p.x - a.x))
        val out = ArrayList<P>()
        for (i in pts.indices) {
            val cur = pts[i]; val nxt = pts[(i + 1) % pts.size]
            val sc = side(cur); val sn = side(nxt)
            if (sc >= 0) out.add(cur)
            if ((sc >= 0) != (sn >= 0)) {
                val t = sc / (sc - sn)
                out.add(P(cur.x + (nxt.x - cur.x) * t, cur.y + (nxt.y - cur.y) * t))
            }
        }
        return out
    }

    private fun bbox(parts: List<List<P>>): RectF {
        val pts = parts[0]           // holes never reach outside the outer ring
        return RectF(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
    }

    /** The part of [whole] on one side of the cut line through [a] with direction (ux, uy). */
    private fun half(whole: Path, a: P, ux: Float, uy: Float, sign: Float): Path {
        val far = 4f * (width + height)
        val nx = -uy * sign * far; val ny = ux * sign * far
        val plane = Path().apply {
            moveTo(a.x - ux * far, a.y - uy * far); lineTo(a.x + ux * far, a.y + uy * far)
            lineTo(a.x + ux * far + nx, a.y + uy * far + ny); lineTo(a.x - ux * far + nx, a.y - uy * far + ny)
            close()
        }
        return Path().apply { op(whole, plane, Path.Op.INTERSECT) }
    }

    private fun ease(t: Float): Float { val x = t.coerceIn(0f, 1f); return x * x * (3 - 2 * x) }
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun fmt(g: Float) = if (g >= 100f) "%.0f g".format(g) else "%.1f g".format(g)

    private fun drawStar(c: Canvas, cx: Float, cy: Float, r: Float, on: Boolean) {
        val p = Path()
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) r else r * 0.45f
            val a = -PI / 2 + i * PI / 5
            val x = cx + (rad * cos(a)).toFloat(); val y = cy + (rad * sin(a)).toFloat()
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        fill.color = if (on) Color.rgb(255, 202, 40) else Color.argb(70, 255, 255, 255)
        c.drawPath(p, fill)
    }

    // ---------- game flow ----------

    /** Starts the round with whatever is selected. An ad unlock is good for one round only. */
    private fun begin() {
        if (!premium && selected.any { isHard(it) }) {
            hardPass = false; prefs.edit().putBoolean("hardPass", false).apply()
        }
        startRound()
    }

    private fun startRound() {
        results.clear()
        queue = selected.toList().shuffled(rnd)
        current = 0
        startCut()
    }

    private fun startCut() {
        val item = ITEMS[queue[current]]
        // medium and hard items turn up at a random angle, sometimes mirrored, so a winning cut can't be memorised
        val turned = item.difficulty != Difficulty.EASY
        val pl = if (turned) item.place(rnd.nextInt(360).toFloat(), rnd.nextBoolean()) else item.place()
        val room = if (turned) 0.9f else 1f     // stems, leaves and feelers stick out
        val size = room * min(width * 0.74f, height * 0.42f) / max(pl.width, pl.height)
        val cx = width / 2f; val cy = height * 0.48f
        placed = pl
        rings = pl.rings.map { ring -> ring.map { P(cx + it.x * size, cy + it.y * size) } }
        artCx = cx; artCy = cy; artSize = size
        actualGrams = item.baseGrams * (0.9f + rnd.nextFloat() * 0.2f)
        dragStart = null; dragNow = null; msg = null
        state = S.CUT
    }

    private fun tryCut(a: P, b: P) {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < dp(60f)) { toast("Swipe a longer line across the item"); return }
        val pa = rings.map { clip(it, a, dx, dy, 1f) }
        val pb = rings.map { clip(it, a, dx, dy, -1f) }
        val total = area(rings)
        val aa = if (pa[0].size >= 3) area(pa) else 0f
        val ab = if (pb[0].size >= 3) area(pb) else 0f
        if (aa < total * 0.01f || ab < total * 0.01f) { toast("Missed! Draw the line across the item"); return }

        val wa = actualGrams * aa / total
        val wb = actualGrams * ab / total
        val ba = bbox(pa); val bb = bbox(pb)
        leftIsA = if (abs(ba.centerX() - bb.centerX()) > 1f) ba.centerX() < bb.centerX()
                  else ba.centerY() < bb.centerY()
        pieceL = if (leftIsA) pa else pb
        pieceR = if (leftIsA) pb else pa
        val whole = Art.ringsPath(rings)
        val sa = half(whole, a, dx / len, dy / len, 1f)
        val sb = half(whole, a, dx / len, dy / len, -1f)
        shapeL = if (leftIsA) sa else sb
        shapeR = if (leftIsA) sb else sa
        val wL = if (leftIsA) wa else wb
        val wR = if (leftIsA) wb else wa
        nrm = P(-dy / len, dx / len)

        val diffPct = abs(wL - wR) / actualGrams * 100f
        val stars = when { diffPct <= 2f -> 3; diffPct <= 5f -> 2; diffPct <= 10f -> 1; else -> 0 }
        res = Res(ITEMS[queue[current]], actualGrams, wL, wR, stars).also { results.add(it) }
        // the knife comes down along the swipe line, with the hand behind it where the swipe began
        sliceUx = dx / len; sliceUy = dy / len; sliceOx = a.x; sliceOy = a.y
        val chord = chordRange(a, sliceUx, sliceUy)
        chordLo = chord?.first ?: -dp(60f); chordHi = chord?.second ?: dp(60f)
        sliceHit = false
        verdictPlayed = false
        sliceStart = now()
        Sfx.play(Sfx.Fx.WHOOSH)
        state = S.SLICE
        invalidate()
    }

    private fun toast(s: String) { msg = s; msgUntil = now() + 1800; Sfx.play(Sfx.Fx.BONK, 0.8f) }

    // ---------- input ----------

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        when (state) {
            S.SELECT -> {
                // dragging up and down scrolls the item grid; a tap that didn't drag picks an item
                if (e.action == MotionEvent.ACTION_DOWN) { downY = y; lastY = y; dragged = false }
                else if (e.action == MotionEvent.ACTION_MOVE) {
                    if (!dragged && abs(y - downY) > dp(8f)) dragged = true
                    if (dragged) { scrollY = (scrollY - (y - lastY)).coerceIn(0f, maxScroll); invalidate() }
                    lastY = y
                }
                if (e.action == MotionEvent.ACTION_UP && !dragged) {
                if (btnSound.contains(x, y)) {
                    soundOn = !soundOn; Sfx.enabled = soundOn
                    prefs.edit().putBoolean("sound", soundOn).apply()
                    Sfx.play(Sfx.Fx.TICK)
                } else if (btnSingle.contains(x, y) || btnMulti.contains(x, y)) {
                    Sfx.play(Sfx.Fx.TICK)
                    val wantSingle = btnSingle.contains(x, y)
                    if (wantSingle != single) {
                        single = wantSingle; selected.clear()
                        prefs.edit().putBoolean("single", single).apply()
                    }
                } else if (!hardOpen && btnAd.contains(x, y)) {
                    ads.showRewarded {
                        hardPass = true; prefs.edit().putBoolean("hardPass", true).apply(); invalidate()
                    }
                } else if (!hardOpen && btnBuy.contains(x, y)) {
                    billing.buyPremium {
                        premium = true; prefs.edit().putBoolean("premium", true).apply(); invalidate()
                    }
                } else if (btnRandom.contains(x, y)) {
                    selected.clear()
                    var hard = 0
                    val want = if (single) 1 else 3
                    ITEMS.indices.filter { !isLocked(it) }.shuffled(rnd).forEach {
                        if (selected.size < want && (premium || !isHard(it) || hard++ == 0)) selected.add(it)
                    }
                    Sfx.play(Sfx.Fx.TAP)
                    if (single) begin()
                } else if (!single && btnStart.contains(x, y)) {
                    if (selected.isEmpty()) toast("Pick at least one item") else { Sfx.play(Sfx.Fx.TAP); begin() }
                } else {
                    tabs.forEach { (t, r) -> if (r.contains(x, y) && t != tab) { tab = t; scrollY = 0f; Sfx.play(Sfx.Fx.TICK) } }
                    cells.forEach { (i, r) ->
                        if (r.contains(x, y)) {
                            if (isLocked(i)) toast("Hard items are locked")
                            else if (single) { Sfx.play(Sfx.Fx.TAP); selected.clear(); selected.add(i); begin() }   // single pick: go straight to the cut
                            else if (selected.remove(i)) Sfx.play(Sfx.Fx.TICK)      // un-picked
                            else {
                                if (selected.size >= 6) toast("Max 6 items")
                                else if (!premium && isHard(i) && selected.any { isHard(it) }) toast("An ad unlocks just 1 Hard item")
                                else { selected.add(i); Sfx.play(Sfx.Fx.TAP) }
                            }
                        }
                    }
                }
                invalidate()
                }
            }
            S.CUT -> {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { dragStart = P(x, y); dragNow = P(x, y) }
                    MotionEvent.ACTION_MOVE -> dragNow = P(x, y)
                    MotionEvent.ACTION_UP -> {
                        val a = dragStart; val b = P(x, y)
                        dragStart = null; dragNow = null
                        if (a != null) tryCut(a, b)
                    }
                    MotionEvent.ACTION_CANCEL -> { dragStart = null; dragNow = null }
                }
                invalidate()
            }
            S.SLICE -> {}      // the knife is busy
            S.WEIGH -> if (e.action == MotionEvent.ACTION_UP) {
                val t = (now() - weighStart) / 1000f
                if (t < 2.0f) weighStart = now() - 2100   // skip the animation
                else {
                    current++
                    if (current >= queue.size) state = S.SUMMARY else startCut()
                }
                invalidate()
            }
            S.SUMMARY -> if (e.action == MotionEvent.ACTION_UP && btnAgain.contains(x, y)) {
                selected.clear(); state = S.SELECT; invalidate()
            }
        }
        return true
    }

    // ---------- drawing ----------

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(Color.rgb(30, 42, 58))
        when (state) {
            S.SELECT -> drawSelect(c, w, h)
            S.CUT -> drawCut(c, w, h)
            S.SLICE -> drawSlice(c, w, h)
            S.WEIGH -> drawWeigh(c, w, h)
            S.SUMMARY -> drawSummary(c, w, h)
        }
        if (state == S.WEIGH && (now() - weighStart) < 2200) postInvalidateOnAnimation()
        val m = msg
        if (m != null) {
            if (now() < msgUntil) {
                if (state == S.SELECT) {
                    // on the select screen the message replaces the hint line under the tabs
                    fill.color = Color.rgb(30, 42, 58)
                    c.drawRect(dp(12f), dp(138f), w - dp(12f), dp(160f), fill)
                    labelFit(c, m, w / 2, dp(154f), w - dp(24f), 14f, Color.rgb(255, 213, 79))
                } else label(c, m, w / 2, h - dp(110f), 17f, Color.rgb(255, 213, 79))
                postInvalidateOnAnimation()
            } else msg = null
        }
    }

    private fun labelFit(c: Canvas, s: String, x: Float, y: Float, maxW: Float, sizeSp: Float, color: Int) {
        text.color = color; text.textSize = dp(sizeSp)
        val tw = text.measureText(s)
        if (tw > maxW) text.textSize = dp(sizeSp) * maxW / tw
        c.drawText(s, x, y, text)
    }

    private fun button2(c: Canvas, r: RectF, l1: String, l2: String, color: Int) {
        fill.color = color; c.drawRoundRect(r, dp(12f), dp(12f), fill)
        labelFit(c, l1, r.centerX(), r.centerY() - dp(2f), r.width() - dp(12f), 15f, Color.WHITE)
        labelFit(c, l2, r.centerX(), r.centerY() + dp(16f), r.width() - dp(12f), 12f, Color.argb(220, 255, 255, 255))
    }

    private fun drawBoard(c: Canvas, r: RectF) {
        fill.color = Color.BLACK
        fill.shader = LinearGradient(r.left, r.top, r.left, r.bottom, Color.rgb(218, 180, 136), Color.rgb(188, 148, 102), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, dp(20f), dp(20f), fill); fill.shader = null
        val g = Random(7)
        stroke.strokeWidth = dp(1.2f)
        for (i in 0 until 26) {
            stroke.color = Color.argb(30 + g.nextInt(30), 110, 70, 30)
            val y = r.top + g.nextFloat() * r.height()
            val x0 = r.left + g.nextFloat() * r.width() * 0.3f
            c.drawLine(x0, y, x0 + r.width() * (0.4f + g.nextFloat() * 0.5f), y + dp(g.nextFloat() * 6 - 3), stroke)
        }
        stroke.color = Color.rgb(150, 110, 70); stroke.strokeWidth = dp(3f)
        c.drawRoundRect(r, dp(20f), dp(20f), stroke)
    }

    private fun tabColor(d: Difficulty) = when (d) {
        Difficulty.EASY -> Color.rgb(102, 187, 106)
        Difficulty.MEDIUM -> Color.rgb(255, 167, 38)
        Difficulty.HARD -> Color.rgb(239, 83, 80)
    }

    /** A small speaker icon in the top-right corner: tap to mute or unmute. */
    private fun drawSpeaker(c: Canvas, w: Float) {
        val cx = w - dp(30f); val cy = dp(34f)
        btnSound.set(cx - dp(24f), cy - dp(24f), cx + dp(24f), cy + dp(24f))
        val col = if (soundOn) Color.rgb(160, 180, 200) else Color.rgb(110, 124, 140)
        fill.color = col
        val body = Path().apply {
            moveTo(cx - dp(11f), cy - dp(4f)); lineTo(cx - dp(6f), cy - dp(4f)); lineTo(cx, cy - dp(9f))
            lineTo(cx, cy + dp(9f)); lineTo(cx - dp(6f), cy + dp(4f)); lineTo(cx - dp(11f), cy + dp(4f)); close()
        }
        c.drawPath(body, fill)
        stroke.color = col; stroke.strokeWidth = dp(2f)
        if (soundOn) {
            c.drawArc(RectF(cx - dp(5f), cy - dp(5f), cx + dp(7f), cy + dp(5f)), -50f, 100f, false, stroke)
            c.drawArc(RectF(cx - dp(5f), cy - dp(10f), cx + dp(12f), cy + dp(10f)), -50f, 100f, false, stroke)
        } else {
            c.drawLine(cx + dp(4f), cy - dp(5f), cx + dp(11f), cy + dp(5f), stroke)
            c.drawLine(cx + dp(11f), cy - dp(5f), cx + dp(4f), cy + dp(5f), stroke)
        }
    }

    /** The app mark: an orange cut in half, the halves just apart, with a blade glint down the gap. r = radius. */
    private fun drawLogo(c: Canvas, cx: Float, cy: Float, r: Float) {
        val gap = r * 0.09f
        // soft shadow on the board
        fill.color = Color.argb(70, 0, 0, 0)
        c.drawOval(RectF(cx - r * 0.95f, cy + r * 0.98f, cx + r * 0.95f, cy + r * 1.16f), fill)
        for (side in intArrayOf(-1, 1)) {
            val x0 = cx + side * gap
            val oval = { k: Float -> RectF(x0 - r * k, cy - r * k, x0 + r * k, cy + r * k) }
            val start = if (side < 0) 90f else -90f; val sweep = 180f
            fun half(k: Float, col: Int, c2: Int? = null) {
                fill.color = col; fill.shader = null
                if (c2 != null) fill.shader = LinearGradient(x0 - r * k, cy - r * k, x0 + r * k, cy + r * k, col, c2, Shader.TileMode.CLAMP)
                if (c2 != null) fill.color = Color.WHITE
                c.drawArc(oval(k), start, sweep, true, fill); fill.shader = null
            }
            half(1f, Color.rgb(255, 154, 31), Color.rgb(214, 90, 0))
            half(0.90f, Color.rgb(255, 241, 214))
            half(0.81f, Color.rgb(255, 194, 71), Color.rgb(255, 142, 18))
            stroke.color = Color.rgb(255, 241, 214); stroke.strokeWidth = r * 0.055f
            stroke.strokeCap = Paint.Cap.ROUND
            for (a in intArrayOf(-72, -36, 0, 36, 72)) {
                val rad = Math.toRadians(a.toDouble())
                c.drawLine(x0, cy, x0 + side * r * 0.78f * cos(rad).toFloat(), cy - r * 0.78f * sin(rad).toFloat(), stroke)
            }
            stroke.strokeCap = Paint.Cap.BUTT
        }
        // glint
        stroke.color = Color.WHITE; stroke.strokeWidth = r * 0.07f; stroke.strokeCap = Paint.Cap.ROUND
        c.drawLine(cx, cy - r * 1.12f, cx, cy + r * 1.12f, stroke)
        stroke.strokeCap = Paint.Cap.BUTT
        fill.color = Color.WHITE
        val sp = Path().apply {
            val sx = cx; val sy = cy - r * 1.15f; val a = r * 0.3f; val b = r * 0.07f
            moveTo(sx, sy - a); quadTo(sx + b, sy - b, sx + a, sy); quadTo(sx + b, sy + b, sx, sy + a)
            quadTo(sx - b, sy + b, sx - a, sy); quadTo(sx - b, sy - b, sx, sy - a); close()
        }
        c.drawPath(sp, fill)
    }

    /** Logo and name side by side, centred together: HALF in white, CUT in orange. */
    private fun drawLockup(c: Canvas, cx: Float, cy: Float) {
        val r = dp(16f)
        text.textSize = dp(28f); text.textAlign = Paint.Align.LEFT
        val wHalf = text.measureText("HALF "); val wCut = text.measureText("CUT")
        val gapLogo = dp(12f)
        val total = r * 2 + gapLogo + wHalf + wCut
        var x = cx - total / 2
        drawLogo(c, x + r, cy, r)
        x += r * 2 + gapLogo
        val base = cy + dp(10f)
        text.color = Color.WHITE; c.drawText("HALF ", x, base, text)
        text.color = Color.rgb(255, 154, 31); c.drawText("CUT", x + wHalf, base, text)
        // a thin underline stroke echoing the cut
        fill.color = Color.argb(90, 255, 154, 31)
        c.drawRect(x, base + dp(5f), x + wHalf + wCut, base + dp(6f), fill)
        text.textAlign = Paint.Align.CENTER
    }

    private fun drawSelect(c: Canvas, w: Float, h: Float) {
        drawLockup(c, w / 2, dp(31f))
        drawSpeaker(c, w)
        val cols = 4; val m = dp(12f)

        // single pick (tap an item to cut it now) or multiple pick (choose up to 6, then Start)
        val half = (w - 2 * m) / 2
        btnSingle.set(m + dp(3f), dp(54f), m + half - dp(3f), dp(88f))
        btnMulti.set(m + half + dp(3f), dp(54f), w - m - dp(3f), dp(88f))
        for ((r, label, on) in listOf(Triple(btnSingle, "Single pick", single), Triple(btnMulti, "Multiple pick", !single))) {
            fill.color = if (on) Color.rgb(77, 208, 225) else Color.rgb(44, 60, 80)
            c.drawRoundRect(r, dp(17f), dp(17f), fill)
            labelFit(c, label, r.centerX(), r.centerY() + dp(5f), r.width() - dp(12f), 14f, if (on) Color.rgb(12, 30, 38) else Color.rgb(160, 180, 200))
        }

        // difficulty tabs, each showing how many of its items are picked
        val tw = (w - 2 * m) / Difficulty.values().size
        tabs = Difficulty.values().mapIndexed { i, t ->
            val r = RectF(m + i * tw + dp(3f), dp(96f), m + (i + 1) * tw - dp(3f), dp(134f))
            val on = t == tab
            fill.color = if (on) tabColor(t) else Color.rgb(44, 60, 80)
            c.drawRoundRect(r, dp(12f), dp(12f), fill)
            val n = selected.count { ITEMS[it].difficulty == t }
            labelFit(c, if (n > 0) "${t.name} ($n)" else t.name, r.centerX(), r.centerY() + dp(5f), r.width() - dp(8f), 14f,
                if (on) Color.rgb(20, 28, 40) else tabColor(t))
            t to r
        }

        val locked = tab == Difficulty.HARD && !hardOpen
        val note = when {
            tab == Difficulty.EASY -> "Even shapes with an obvious middle"
            tab == Difficulty.MEDIUM -> "One mirror line or none, turned a new way every time"
            premium -> "Extreme shapes, turned a new way every time"
            hardPass -> "Unlocked: pick 1 Hard item for this round"
            else -> "Extreme shapes. LOCKED"
        }
        labelFit(c, if (single) "Tap an item to cut it now" else note, w / 2, dp(154f), w - dp(24f), 13f, Color.rgb(160, 180, 200))

        val top = dp(164f); val bottom = h - dp(if (locked) 168f else 96f)
        val idx = ITEMS.indices.filter { ITEMS[it].difficulty == tab }
        val rows = (idx.size + cols - 1) / cols
        // with more than three rows the grid scrolls; the fourth row peeks out to show there is more
        val rowH = if (rows <= 3) min(dp(150f), (bottom - top) / rows) else min(dp(150f), (bottom - top) / 3.4f)
        maxScroll = max(0f, rows * rowH - (bottom - top))
        scrollY = scrollY.coerceIn(0f, maxScroll)
        val cw = (w - 2 * m) / cols
        val hit = ArrayList<Pair<Int, RectF>>()
        c.save(); c.clipRect(0f, top, w, bottom)
        idx.forEachIndexed { k, i ->
            val item = ITEMS[i]
            // centre a short last row
            val inRow = min(cols, idx.size - (k / cols) * cols)
            val left = m + (cols - inRow) * cw / 2 + (k % cols) * cw
            val r = RectF(left + dp(3f), top + (k / cols) * rowH + dp(3f) - scrollY, left + cw - dp(3f), top + (k / cols + 1) * rowH - dp(3f) - scrollY)
            if (r.bottom < top || r.top > bottom) return@forEachIndexed
            val sel = i in selected
            fill.color = if (sel) Color.rgb(38, 110, 120) else Color.rgb(44, 60, 80)
            c.drawRoundRect(r, dp(12f), dp(12f), fill)
            if (sel) {
                stroke.color = Color.rgb(77, 208, 225); stroke.strokeWidth = dp(3f)
                c.drawRoundRect(r, dp(12f), dp(12f), stroke)
            }
            val size = min(r.width() * 0.76f, r.height() * 0.55f)
            val iy = r.centerY() - dp(7f)
            Art.draw(c, upright.getOrPut(i) { item.place() }, false, Art.ringsPath(item.rings, r.centerX(), iy, size), r.centerX(), iy, size, d, false)
            labelFit(c, item.name, r.centerX(), r.bottom - dp(8f), r.width() - dp(6f), 11f, Color.WHITE)
            if (locked) {
                fill.color = Color.argb(150, 30, 42, 58); c.drawRoundRect(r, dp(12f), dp(12f), fill)
            }
            val visible = RectF(r)
            if (visible.intersect(0f, top, w, bottom)) hit.add(i to visible)
        }
        c.restore()
        cells = hit
        if (maxScroll > 0f) {
            val view = bottom - top
            val barH = max(dp(24f), view * view / (rows * rowH))
            val barY = top + (view - barH) * scrollY / maxScroll
            fill.color = Color.argb(120, 160, 180, 200)
            c.drawRoundRect(RectF(w - dp(6f), barY, w - dp(3f), barY + barH), dp(2f), dp(2f), fill)
        }

        if (locked) {
            val halfW = (w - 2 * m) / 2
            btnAd.set(m, h - dp(156f), m + halfW - dp(6f), h - dp(100f))
            btnBuy.set(m + halfW + dp(6f), h - dp(156f), w - m, h - dp(100f))
            button2(c, btnAd, "Watch an ad", "unlock 1 item, 1 round", Color.rgb(94, 96, 206))
            button2(c, btnBuy, "Unlock forever", billing.priceLabel, Color.rgb(230, 126, 34))
        } else { btnAd.setEmpty(); btnBuy.setEmpty() }

        if (single) {
            btnRandom.set(m, h - dp(84f), w - m, h - dp(28f)); btnStart.setEmpty()
            button(c, btnRandom, "Random item", Color.rgb(94, 96, 206))
        } else {
            btnRandom.set(m, h - dp(84f), w / 2 - m / 2, h - dp(28f))
            btnStart.set(w / 2 + m / 2, h - dp(84f), w - m, h - dp(28f))
            button(c, btnRandom, "Random 3", Color.rgb(94, 96, 206))
            button(c, btnStart, "Start (${selected.size})", if (selected.isEmpty()) Color.rgb(90, 100, 110) else Color.rgb(46, 160, 90))
        }
    }

    private fun insideItem(x: Float, y: Float): Boolean {
        var odd = false
        for (r in rings) {
            var j = r.size - 1
            for (i in r.indices) {
                if ((r[i].y > y) != (r[j].y > y) && x < r[i].x + (y - r[i].y) / (r[j].y - r[i].y) * (r[j].x - r[i].x)) odd = !odd
                j = i
            }
        }
        return odd
    }

    /** Where the line through [a] along (ux, uy) is inside the item, as distances along the line. */
    private fun chordRange(a: P, ux: Float, uy: Float): Pair<Float, Float>? {
        if (rings.isEmpty()) return null
        val ts = rings[0].map { (it.x - a.x) * ux + (it.y - a.y) * uy }
        val t0 = ts.min(); val t1 = ts.max()
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (i in 0..160) {
            val t = t0 + (t1 - t0) * i / 160f
            if (insideItem(a.x + ux * t, a.y + uy * t)) { lo = min(lo, t); hi = max(hi, t) }
        }
        return if (hi >= lo) lo to hi else null
    }

    private fun drawSlice(c: Canvas, w: Float, h: Float) {
        val item = ITEMS[queue[current]]
        val t = (now() - sliceStart).toFloat() / sliceMs
        val ux = sliceUx; val uy = sliceUy
        val since = max(0f, t - hitAt)

        // the thud: board and item shake across the line and settle
        val shake = if (t > hitAt) dp(3.4f) * exp(-9f * since) * sin(70f * since) else 0f
        c.save(); c.translate(-uy * shake, ux * shake)
        label(c, "Item ${current + 1} of ${queue.size}", w / 2, dp(50f), 16f, Color.rgb(160, 180, 200))
        label(c, item.name, w / 2, dp(86f), 30f, Color.WHITE)
        drawBoard(c, RectF(w * 0.04f, max(h * 0.2f, dp(124f)), w * 0.96f, h * 0.76f))
        val pl = placed ?: return
        val whole = Art.ringsPath(rings)
        Art.draw(c, pl, false, whole, artCx, artCy, artSize, d, true)

        val x0 = sliceOx + ux * chordLo; val y0 = sliceOy + uy * chordLo
        val x1 = sliceOx + ux * chordHi; val y1 = sliceOy + uy * chordHi
        if (t >= hitAt) {
            // the cut opens along the line the blade landed on
            val gap = dp(2.2f) + dp(4.5f) * ease(since / 0.5f)
            c.save(); c.clipPath(whole)
            stroke.color = Color.argb(190, 38, 18, 8); stroke.strokeWidth = gap; c.drawLine(x0, y0, x1, y1, stroke)
            stroke.color = Color.argb(150, 255, 248, 232); stroke.strokeWidth = dp(1.1f)
            c.drawLine(x0 - uy * (gap / 2 + dp(0.6f)), y0 + ux * (gap / 2 + dp(0.6f)),
                x1 - uy * (gap / 2 + dp(0.6f)), y1 + ux * (gap / 2 + dp(0.6f)), stroke)
            c.restore()
            // crumbs thrown out to both sides of the cut
            val g = Random(42)
            for (i in 0 until 18) {
                val f = g.nextFloat(); val side = if (i % 2 == 0) 1f else -1f
                val speed = dp(26f + 52f * g.nextFloat()); val drift = (g.nextFloat() - 0.5f) * dp(30f)
                val travel = speed * (1f - exp(-7f * since)); val life = (1f - since / 0.5f).coerceIn(0f, 1f)
                val px = lerp(x0, x1, f) - uy * side * (dp(4f) + travel) + ux * drift * (1f - life)
                val py = lerp(y0, y1, f) + ux * side * (dp(4f) + travel) + uy * drift * (1f - life)
                val col = if (i % 3 == 0) item.skin else item.flesh
                fill.color = Color.argb((230 * life).toInt(), Color.red(col), Color.green(col), Color.blue(col))
                c.drawCircle(px, py, dp(1.6f + 2.2f * g.nextFloat()) * (0.5f + 0.5f * life), fill)
            }
        }
        c.restore()

        // a bright streak sweeps along the swipe line, through the item
        if (t < hitAt + 0.12f) {
            val run = ease((t / hitAt).coerceIn(0f, 1f))
            val head = lerp(chordLo - dp(50f), chordHi + dp(30f), run)
            val tail = head - dp(170f)
            val fade = if (t < hitAt) 1f else (1f - (t - hitAt) / 0.12f).coerceIn(0f, 1f)
            val hx = sliceOx + ux * head; val hy = sliceOy + uy * head
            val tx = sliceOx + ux * tail; val ty = sliceOy + uy * tail
            stroke.color = Color.argb(255, 0, 0, 0)
            for ((sw, a) in listOf(dp(16f) to 0.16f, dp(9f) to 0.35f, dp(4f) to 1f)) {
                stroke.strokeWidth = sw
                stroke.shader = LinearGradient(tx, ty, hx, hy,
                    Color.argb(0, 255, 255, 255), Color.argb((255 * a * fade).toInt(), 255, 255, 255), Shader.TileMode.CLAMP)
                c.drawLine(tx, ty, hx, hy, stroke)
            }
            stroke.shader = null
            fill.color = Color.argb((255 * fade).toInt(), 255, 255, 255); c.drawCircle(hx, hy, dp(9f), fill)
        }

        if (t >= hitAt && !sliceHit) {
            sliceHit = true
            Sfx.play(Sfx.Fx.THUD)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        if (t >= 1f) { weighStart = now(); state = S.WEIGH }
        postInvalidateOnAnimation()
    }

    private fun drawCut(c: Canvas, w: Float, h: Float) {
        val item = ITEMS[queue[current]]
        label(c, "Item ${current + 1} of ${queue.size}", w / 2, dp(50f), 16f, Color.rgb(160, 180, 200))
        label(c, item.name, w / 2, dp(86f), 30f, Color.WHITE)
        label(c, "Swipe a line across it to cut it in half", w / 2, dp(112f), 14f, Color.rgb(160, 180, 200))
        drawBoard(c, RectF(w * 0.04f, max(h * 0.2f, dp(124f)), w * 0.96f, h * 0.76f))
        Art.draw(c, placed ?: return, false, Art.ringsPath(rings), artCx, artCy, artSize, d, true)

        val a = dragStart; val b = dragNow
        if (a != null && b != null) {
            val dx = b.x - a.x; val dy = b.y - a.y; val len = hypot(dx, dy)
            if (len > 1f) {
                val ux = dx / len; val uy = dy / len
                stroke.color = Color.argb(70, 255, 255, 255); stroke.strokeWidth = dp(2f)
                c.drawLine(a.x - ux * 3000, a.y - uy * 3000, a.x + ux * 3000, a.y + uy * 3000, stroke)
            }
            stroke.color = Color.WHITE; stroke.strokeWidth = dp(5f)
            c.drawLine(a.x, a.y, b.x, b.y, stroke)
            fill.color = Color.WHITE; c.drawCircle(b.x, b.y, dp(9f), fill)
        }
    }

    private fun drawWeigh(c: Canvas, w: Float, h: Float) {
        val r = res ?: return
        val t = (now() - weighStart) / 1000f
        val sep = ease(t / 0.35f)
        val mv = ease((t - 0.35f) / 0.85f)
        val count = ((t - 1.2f) / 0.8f).coerceIn(0f, 1f)
        val verdict = t >= 2.0f
        if (verdict && !verdictPlayed) { verdictPlayed = true; Sfx.verdict(r.stars) }

        val heading = if (verdict) "${r.item.name} — whole weight ${fmt(r.total)}" else r.item.name
        labelFit(c, heading, w / 2, dp(60f), w - dp(32f), 22f, Color.WHITE)

        // the readout, bar, verdict and stars need about 300dp below the platform
        val platY = min(h * 0.58f, h - dp(300f))
        val xs = floatArrayOf(w * 0.26f, w * 0.74f)
        val pieces = listOf(pieceL, pieceR)
        val shapes = listOf(shapeL, shapeR)
        val pl = placed ?: return
        val ws = floatArrayOf(r.wL, r.wR)
        for (k in 0..1) {
            // scale platform + display
            val pr = RectF(xs[k] - w * 0.21f, platY, xs[k] + w * 0.21f, platY + dp(14f))
            fill.color = Color.BLACK
            fill.shader = LinearGradient(0f, pr.top, 0f, pr.bottom, Color.rgb(205, 214, 224), Color.rgb(112, 125, 140), Shader.TileMode.CLAMP)
            c.drawRoundRect(pr, dp(7f), dp(7f), fill); fill.shader = null
            val dr = RectF(xs[k] - w * 0.19f, platY + dp(22f), xs[k] + w * 0.19f, platY + dp(70f))
            fill.color = Color.rgb(15, 22, 30); c.drawRoundRect(dr, dp(8f), dp(8f), fill)
            label(c, fmt(ws[k] * count), dr.centerX(), dr.centerY() + dp(9f), 24f, Color.rgb(105, 240, 174))

            // piece
            val bb = bbox(pieces[k])
            val depth = Art.depth(r.item, true) * artSize
            val s = min(1f, min(w * 0.36f / bb.width(), min(h * 0.26f, platY - dp(90f)) / (bb.height() + depth)))
            val isA = (k == 0) == leftIsA
            val off = dp(14f) * sep * (if (isA) 1f else -1f)
            val sx = bb.centerX() + nrm.x * off; val sy = bb.centerY() + nrm.y * off
            val tx = xs[k]; val ty = platY - (bb.height() / 2 + depth) * s - dp(2f)
            val px = lerp(sx, tx, mv); val py = lerp(sy, ty, mv); val sc = lerp(1f, s, mv)
            c.save()
            c.translate(px, py); c.scale(sc, sc); c.translate(-bb.centerX(), -bb.centerY())
            Art.draw(c, pl, true, shapes[k], artCx, artCy, artSize, d, true)
            c.restore()
        }
        if (!verdict) return

        // split bar
        val bx = w * 0.08f; val bw = w * 0.84f; val by = platY + dp(98f)
        val frac = r.wL / (r.wL + r.wR)
        fill.color = Color.rgb(66, 165, 245); c.drawRect(bx, by, bx + bw * frac, by + dp(16f), fill)
        fill.color = Color.rgb(255, 167, 38); c.drawRect(bx + bw * frac, by, bx + bw, by + dp(16f), fill)
        fill.color = Color.WHITE; c.drawRect(bx + bw / 2 - dp(1.5f), by - dp(5f), bx + bw / 2 + dp(1.5f), by + dp(21f), fill)
        label(c, "%.1f%%".format(frac * 100), bx + dp(26f), by + dp(38f), 13f, Color.rgb(160, 200, 240))
        label(c, "%.1f%%".format((1 - frac) * 100), bx + bw - dp(26f), by + dp(38f), 13f, Color.rgb(255, 200, 130))

        val diff = abs(r.wL - r.wR)
        val (title, col) = when (r.stars) {
            3 -> "PERFECT HALF!" to Color.rgb(105, 240, 174)
            2 -> "Great cut — basically half" to Color.rgb(174, 234, 0)
            1 -> "Close, but not quite half" to Color.rgb(255, 213, 79)
            else -> "Not a half!" to Color.rgb(255, 112, 112)
        }
        label(c, title, w / 2, platY + dp(160f), 26f, col)
        label(c, "Whole ${fmt(r.total)}  •  difference ${fmt(diff)} (%.1f%%)".format(diff / r.total * 100), w / 2, platY + dp(186f), 14f, Color.rgb(190, 205, 220))
        for (i in 0 until 3) drawStar(c, w / 2 + (i - 1) * dp(46f), platY + dp(224f), dp(19f), i < r.stars)
        label(c, if (current + 1 >= queue.size) "Tap to see results" else "Tap for next item", w / 2, h - dp(30f), 16f, Color.rgb(160, 180, 200))
    }

    private fun drawSummary(c: Canvas, w: Float, h: Float) {
        val total = results.sumOf { it.stars }; val max = results.size * 3
        label(c, "RESULTS", w / 2, dp(64f), 32f, Color.WHITE)
        label(c, "$total / $max stars", w / 2, dp(104f), 24f, Color.rgb(255, 202, 40))
        val verdict = when {
            total == max -> "Surgeon-level precision!"
            total >= max * 0.7 -> "Sharp knife skills"
            total >= max * 0.4 -> "Decent — keep practising"
            else -> "Mostly eyeballing it, huh?"
        }
        label(c, verdict, w / 2, dp(132f), 15f, Color.rgb(160, 180, 200))
        var y = dp(176f)
        val step = min(dp(68f), (h - dp(96f) - dp(8f) - dp(150f)) / results.size)
        for (r in results) {
            val row = RectF(w * 0.06f, y - dp(26f), w * 0.94f, y - dp(38f) + step)
            fill.color = Color.rgb(44, 60, 80); c.drawRoundRect(row, dp(12f), dp(12f), fill)
            val tp = Art.ringsPath(r.item.rings, row.left + dp(36f), row.centerY(), dp(34f))
            Art.draw(c, r.item.place(), false, tp, row.left + dp(36f), row.centerY(), dp(34f), d, false)
            text.textAlign = Paint.Align.LEFT
            label(c, r.item.name, row.left + dp(70f), row.centerY() - dp(2f), 16f, Color.WHITE)
            label(c, "%.0f%% / %.0f%%".format(r.wL / (r.wL + r.wR) * 100, r.wR / (r.wL + r.wR) * 100), row.left + dp(70f), row.centerY() + dp(18f), 12f, Color.rgb(160, 180, 200))
            text.textAlign = Paint.Align.CENTER
            for (i in 0 until 3) drawStar(c, row.right - dp(78f) + i * dp(30f), row.centerY(), dp(11f), i < r.stars)
            y += step
        }
        btnAgain.set(w * 0.2f, h - dp(96f), w * 0.8f, h - dp(36f))
        button(c, btnAgain, "Play again", Color.rgb(46, 160, 90))
    }
}
