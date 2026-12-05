package com.example.halfcut

import android.content.Context
import android.graphics.*
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import java.util.Random
import kotlin.math.*

class GameView(ctx: Context) : View(ctx) {

    private enum class S { SELECT, CUT, WEIGH, SUMMARY }

    private class Res(val item: Item, val total: Float, val wL: Float, val wR: Float, val stars: Int)

    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = v * d
    private val rnd = Random()

    private var state = S.SELECT
    private val selected = LinkedHashSet<Int>()
    private var queue = listOf<Int>()
    private var current = 0
    private val results = mutableListOf<Res>()

    // cut state
    private var poly = listOf<P>()
    private var artCx = 0f; private var artCy = 0f; private var artSize = 1f
    private var actualGrams = 0f
    private var dragStart: P? = null
    private var dragNow: P? = null
    private var msg: String? = null
    private var msgUntil = 0L

    // weigh state
    private var pieceL = listOf<P>()
    private var pieceR = listOf<P>()
    private var nrm = P(0f, 1f)          // unit normal of the cut; pieceA sits on +nrm
    private var leftIsA = true
    private var weighStart = 0L
    private var res: Res? = null

    // hit rects
    private var cells = listOf<Pair<Int, RectF>>()
    private val btnRandom = RectF(); private val btnStart = RectF(); private val btnAgain = RectF()
    private val btnAd = RectF(); private val btnBuy = RectF()

    // monetisation (test stand-ins; replace with AdMob / Play Billing)
    private val prefs = ctx.getSharedPreferences("halfcut", Context.MODE_PRIVATE)
    private var premium = prefs.getBoolean("premium", false)
    private var hardPass = prefs.getBoolean("hardPass", false)   // one-round unlock from a rewarded ad
    private val ads: AdProvider = StubAds(ctx)
    private val billing: BillingProvider = StubBilling(ctx)
    private val hardOpen get() = premium || hardPass
    private fun isLocked(i: Int) = ITEMS[i].difficulty == Difficulty.HARD && !hardOpen

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
    }

    // ---------- helpers ----------

    private fun now() = System.currentTimeMillis()

    private fun path(pts: List<P>, ox: Float = 0f, oy: Float = 0f, s: Float = 1f): Path {
        val p = Path()
        pts.forEachIndexed { i, q ->
            val x = ox + q.x * s; val y = oy + q.y * s
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
        return p
    }

    private fun drawShape(c: Canvas, p: Path, item: Item) {
        fill.color = item.flesh; c.drawPath(p, fill)
        stroke.color = item.skin; stroke.strokeWidth = dp(4f); c.drawPath(p, stroke)
    }

    private fun label(c: Canvas, s: String, x: Float, y: Float, sizeSp: Float, color: Int) {
        text.color = color; text.textSize = dp(sizeSp); c.drawText(s, x, y, text)
    }

    private fun button(c: Canvas, r: RectF, s: String, color: Int) {
        fill.color = color; c.drawRoundRect(r, dp(14f), dp(14f), fill)
        label(c, s, r.centerX(), r.centerY() + dp(7f), 18f, Color.WHITE)
    }

    private fun area(pts: List<P>): Float {
        var a = 0f
        for (i in pts.indices) {
            val p = pts[i]; val q = pts[(i + 1) % pts.size]
            a += p.x * q.y - q.x * p.y
        }
        return abs(a) / 2f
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

    private fun bbox(pts: List<P>) =
        RectF(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })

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

    private fun startRound() {
        results.clear()
        queue = selected.toList().shuffled(rnd)
        current = 0
        startCut()
    }

    private fun startCut() {
        val item = ITEMS[queue[current]]
        val size = min(width * 0.74f, height * 0.42f)
        val cx = width / 2f; val cy = height * 0.48f
        poly = item.unit.map { P(cx + it.x * size, cy + it.y * size) }
        artCx = cx; artCy = cy; artSize = size
        actualGrams = item.baseGrams * (0.9f + rnd.nextFloat() * 0.2f)
        dragStart = null; dragNow = null; msg = null
        state = S.CUT
    }

    private fun tryCut(a: P, b: P) {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < dp(60f)) { toast("Swipe a longer line across the item"); return }
        val pa = clip(poly, a, dx, dy, 1f)
        val pb = clip(poly, a, dx, dy, -1f)
        val total = area(poly)
        val aa = if (pa.size >= 3) area(pa) else 0f
        val ab = if (pb.size >= 3) area(pb) else 0f
        if (aa < total * 0.01f || ab < total * 0.01f) { toast("Missed! Draw the line across the item"); return }

        val wa = actualGrams * aa / total
        val wb = actualGrams * ab / total
        val ba = bbox(pa); val bb = bbox(pb)
        leftIsA = if (abs(ba.centerX() - bb.centerX()) > 1f) ba.centerX() < bb.centerX()
                  else ba.centerY() < bb.centerY()
        pieceL = if (leftIsA) pa else pb
        pieceR = if (leftIsA) pb else pa
        val wL = if (leftIsA) wa else wb
        val wR = if (leftIsA) wb else wa
        nrm = P(-dy / len, dx / len)

        val diffPct = abs(wL - wR) / actualGrams * 100f
        val stars = when { diffPct <= 2f -> 3; diffPct <= 5f -> 2; diffPct <= 10f -> 1; else -> 0 }
        res = Res(ITEMS[queue[current]], actualGrams, wL, wR, stars).also { results.add(it) }
        weighStart = now()
        state = S.WEIGH
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        invalidate()
    }

    private fun toast(s: String) { msg = s; msgUntil = now() + 1800 }

    // ---------- input ----------

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        when (state) {
            S.SELECT -> if (e.action == MotionEvent.ACTION_UP) {
                if (!hardOpen && btnAd.contains(x, y)) {
                    ads.showRewarded {
                        hardPass = true; prefs.edit().putBoolean("hardPass", true).apply(); invalidate()
                    }
                } else if (!hardOpen && btnBuy.contains(x, y)) {
                    billing.buyPremium {
                        premium = true; prefs.edit().putBoolean("premium", true).apply(); invalidate()
                    }
                } else if (btnRandom.contains(x, y)) {
                    selected.clear()
                    ITEMS.indices.filter { !isLocked(it) }.shuffled(rnd).take(3).forEach { selected.add(it) }
                } else if (btnStart.contains(x, y)) {
                    if (selected.isEmpty()) toast("Pick at least one item") else {
                        // an ad unlock is good for one round only
                        if (!premium && selected.any { ITEMS[it].difficulty == Difficulty.HARD }) {
                            hardPass = false; prefs.edit().putBoolean("hardPass", false).apply()
                        }
                        startRound()
                    }
                } else {
                    cells.forEach { (i, r) ->
                        if (r.contains(x, y)) {
                            if (isLocked(i)) toast("Hard items are locked")
                            else if (!selected.remove(i)) {
                                if (selected.size >= 6) toast("Max 6 items") else selected.add(i)
                            }
                        }
                    }
                }
                invalidate()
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
                selected.removeAll { isLocked(it) }; state = S.SELECT; invalidate()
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
            S.WEIGH -> drawWeigh(c, w, h)
            S.SUMMARY -> drawSummary(c, w, h)
        }
        if (state == S.WEIGH && (now() - weighStart) < 2200) postInvalidateOnAnimation()
        val m = msg
        if (m != null) {
            if (now() < msgUntil) {
                label(c, m, w / 2, h - dp(110f), 17f, Color.rgb(255, 213, 79))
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

    private fun drawSelect(c: Canvas, w: Float, h: Float) {
        label(c, "HALF CUT", w / 2, dp(52f), 32f, Color.WHITE)
        label(c, "Pick up to 6 items to slice in half  (${selected.size} chosen)", w / 2, dp(78f), 13f, Color.rgb(160, 180, 200))
        val cols = 4; val m = dp(12f); val top = dp(92f); val bottom = h - dp(100f)
        val sections = listOf(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD)
        val headerH = dp(30f)
        val rowsPer = sections.map { sec -> (ITEMS.count { it.difficulty == sec } + cols - 1) / cols }
        val rowH = min(dp(150f), (bottom - top - headerH * sections.size) / rowsPer.sum())
        val cw = (w - 2 * m) / cols
        val list = ArrayList<Pair<Int, RectF>>()
        var y = top
        sections.forEachIndexed { si, diff ->
            val color = when (diff) {
                Difficulty.EASY -> Color.rgb(102, 187, 106)
                Difficulty.MEDIUM -> Color.rgb(255, 167, 38)
                Difficulty.HARD -> Color.rgb(239, 83, 80)
            }
            val locked = diff == Difficulty.HARD && !hardOpen
            val note = when {
                diff != Difficulty.HARD -> ""
                premium -> "  -  unlocked"
                hardPass -> "  -  unlocked for 1 round"
                else -> "  -  LOCKED"
            }
            text.textAlign = Paint.Align.LEFT
            label(c, diff.name + note, m + dp(4f), y + dp(21f), 14f, color)
            text.textAlign = Paint.Align.CENTER
            y += headerH
            val rowTop = y
            val idx = ITEMS.indices.filter { ITEMS[it].difficulty == diff }
            idx.forEachIndexed { k, i ->
                val item = ITEMS[i]
                val r = RectF(m + (k % cols) * cw + dp(3f), rowTop + (k / cols) * rowH + dp(3f),
                    m + (k % cols + 1) * cw - dp(3f), rowTop + (k / cols + 1) * rowH - dp(3f))
                list.add(i to r)
                val sel = i in selected
                fill.color = if (sel) Color.rgb(38, 110, 120) else Color.rgb(44, 60, 80)
                c.drawRoundRect(r, dp(12f), dp(12f), fill)
                if (sel) {
                    stroke.color = Color.rgb(77, 208, 225); stroke.strokeWidth = dp(3f)
                    c.drawRoundRect(r, dp(12f), dp(12f), stroke)
                }
                val size = min(r.width() * 0.8f, r.height() * 0.5f)
                val pth = path(item.unit, r.centerX(), r.centerY() - dp(8f), size)
                Art.draw(c, item, false, pth, r.centerX(), r.centerY() - dp(8f), size, d, false)
                labelFit(c, item.name, r.centerX(), r.bottom - dp(9f), r.width() - dp(6f), 11f, Color.WHITE)
                if (locked) {
                    fill.color = Color.argb(170, 30, 42, 58); c.drawRoundRect(r, dp(12f), dp(12f), fill)
                }
            }
            if (locked) {
                val cy = rowTop + rowsPer[si] * rowH / 2
                val half = (w - 2 * m) / 2
                val bh = min(dp(30f), rowH / 2 - dp(22f))      // leave the item names visible on short screens
                btnAd.set(m + dp(4f), cy - bh, m + half - dp(4f), cy + bh)
                btnBuy.set(m + half + dp(4f), cy - bh, w - m - dp(4f), cy + bh)
                button2(c, btnAd, "Watch an ad", "unlock for 1 round", Color.rgb(94, 96, 206))
                button2(c, btnBuy, "Unlock forever", billing.priceLabel, Color.rgb(230, 126, 34))
            } else if (diff == Difficulty.HARD) { btnAd.setEmpty(); btnBuy.setEmpty() }
            y += rowsPer[si] * rowH
        }
        cells = list
        btnRandom.set(m, h - dp(84f), w / 2 - m / 2, h - dp(28f))
        btnStart.set(w / 2 + m / 2, h - dp(84f), w - m, h - dp(28f))
        button(c, btnRandom, "Random 3", Color.rgb(94, 96, 206))
        button(c, btnStart, "Start (${selected.size})", if (selected.isEmpty()) Color.rgb(90, 100, 110) else Color.rgb(46, 160, 90))
    }

    private fun drawCut(c: Canvas, w: Float, h: Float) {
        val item = ITEMS[queue[current]]
        label(c, "Item ${current + 1} of ${queue.size}", w / 2, dp(50f), 16f, Color.rgb(160, 180, 200))
        label(c, item.name, w / 2, dp(86f), 30f, Color.WHITE)
        label(c, "Swipe a line across it to cut it in half", w / 2, dp(112f), 14f, Color.rgb(160, 180, 200))
        drawBoard(c, RectF(w * 0.04f, max(h * 0.2f, dp(124f)), w * 0.96f, h * 0.76f))
        val whole = path(poly)
        Art.draw(c, item, false, whole, artCx, artCy, artSize, d, true)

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

        val heading = if (verdict) "${r.item.name} — whole weight ${fmt(r.total)}" else r.item.name
        labelFit(c, heading, w / 2, dp(60f), w - dp(32f), 22f, Color.WHITE)

        // the readout, bar, verdict and stars need about 300dp below the platform
        val platY = min(h * 0.58f, h - dp(300f))
        val xs = floatArrayOf(w * 0.26f, w * 0.74f)
        val pieces = listOf(pieceL, pieceR)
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
            val pts = pieces[k]
            val bb = bbox(pts)
            val depth = Art.depth(r.item, true) * artSize
            val s = min(1f, min(w * 0.36f / bb.width(), min(h * 0.26f, platY - dp(90f)) / (bb.height() + depth)))
            val isA = (k == 0) == leftIsA
            val off = dp(14f) * sep * (if (isA) 1f else -1f)
            val sx = bb.centerX() + nrm.x * off; val sy = bb.centerY() + nrm.y * off
            val tx = xs[k]; val ty = platY - (bb.height() / 2 + depth) * s - dp(2f)
            val px = lerp(sx, tx, mv); val py = lerp(sy, ty, mv); val sc = lerp(1f, s, mv)
            c.save()
            c.translate(px, py); c.scale(sc, sc); c.translate(-bb.centerX(), -bb.centerY())
            Art.draw(c, r.item, true, path(pts), artCx, artCy, artSize, d, true)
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
            val tp = path(r.item.unit, row.left + dp(36f), row.centerY(), dp(34f))
            Art.draw(c, r.item, false, tp, row.left + dp(36f), row.centerY(), dp(34f), d, false)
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
