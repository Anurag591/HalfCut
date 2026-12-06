package com.wraxius.halfcut

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Sound effects, all synthesised in code (no audio files). Each effect is generated once on a background
 * thread, saved as a tiny WAV in the cache and loaded into a [SoundPool] for low-latency playback.
 */
object Sfx {
    enum class Fx { TICK, TAP, WHOOSH, THUD, CHIME1, CHIME2, CHIME3, DING, SAD, BONK }

    private const val RATE = 22050
    private val ids = HashMap<Fx, Int>()
    private val loaded = HashSet<Int>()
    private var pool: SoundPool? = null
    private val main = Handler(Looper.getMainLooper())

    @Volatile var enabled = true

    fun init(ctx: Context) {
        if (pool != null) return
        val sp = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .build()
        sp.setOnLoadCompleteListener { _, id, status -> if (status == 0) synchronized(loaded) { loaded.add(id) } }
        pool = sp
        val dir = ctx.cacheDir
        Thread {
            for (fx in Fx.values()) {
                try {
                    val samples = synth(fx)
                    val file = File(dir, "sfx_${fx.name.lowercase()}.wav")
                    file.writeBytes(wav(samples))
                    ids[fx] = sp.load(file.path, 1)
                    val peak = samples.maxOf { abs(it.toInt()) } / 32767f
                    Log.i("Sfx", "%-7s %4d ms peak %.2f".format(fx.name, samples.size * 1000 / RATE, peak))
                } catch (e: Exception) {
                    Log.w("Sfx", "could not build ${fx.name}", e)
                }
            }
        }.start()
    }

    fun release() { pool?.release(); pool = null; ids.clear(); synchronized(loaded) { loaded.clear() } }

    fun play(fx: Fx, volume: Float = 1f, rate: Float = 1f) {
        if (!enabled) return
        val id = ids[fx] ?: return
        if (synchronized(loaded) { id !in loaded }) return
        pool?.play(id, volume, volume, 1, 0, rate)
    }

    /** The result jingle: one chime per star, rising; a sad two-note wobble for none. */
    fun verdict(stars: Int) {
        if (!enabled) return
        when (stars) {
            0 -> play(Fx.SAD)
            1 -> play(Fx.DING)
            else -> for (k in 0 until stars) main.postDelayed({ play(listOf(Fx.CHIME1, Fx.CHIME2, Fx.CHIME3)[k]) }, k * 170L)
        }
    }

    // ---------- synthesis ----------

    private fun env(t: Float, attack: Float, decay: Float): Float = (if (t < attack) t / attack else 1f) * exp(-t * decay)

    private fun tone(ms: Int, attack: Float, decay: Float, freq: (Float) -> Float, partials: List<Pair<Float, Float>>): FloatArray {
        val n = RATE * ms / 1000
        val out = FloatArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i / RATE.toFloat()
            phase += 2 * PI * freq(t) / RATE
            var v = 0f
            for ((mult, amp) in partials) v += amp * sin(phase * mult).toFloat()
            out[i] = v * env(t, attack, decay)
        }
        return out
    }

    /** Noise through a swept band-pass filter. */
    private fun noise(ms: Int, from: Float, to: Float, q: Float, shape: (Float) -> Float): FloatArray {
        val n = RATE * ms / 1000
        val rnd = Random(7)
        val out = FloatArray(n)
        var low = 0f; var band = 0f
        for (i in 0 until n) {
            val p = i / n.toFloat()
            val fc = from * (to / from).pow(p)
            val f = 2f * sin(PI.toFloat() * fc / RATE)
            val inp = rnd.nextFloat() * 2 - 1
            low += f * band
            val high = inp - low - band / q
            band += f * high
            out[i] = band * shape(p)
        }
        return out
    }

    private fun mix(a: FloatArray, b: FloatArray, at: Int = 0): FloatArray {
        val out = FloatArray(max(a.size, at + b.size))
        a.copyInto(out)
        for (i in b.indices) out[at + i] += b[i]
        return out
    }

    private fun synth(fx: Fx): ShortArray {
        val raw: FloatArray = when (fx) {
            Fx.TICK -> tone(35, 0.002f, 90f, { 1500f }, listOf(1f to 1f, 2f to 0.25f))
            Fx.TAP -> tone(70, 0.003f, 45f, { t -> 820f - 500f * t }, listOf(1f to 1f, 2f to 0.3f))
            Fx.WHOOSH -> noise(380, 450f, 4200f, 1.4f) { p -> sin(PI.toFloat() * p).pow(1.6f) }
            Fx.THUD -> mix(
                tone(260, 0.002f, 16f, { t -> 55f + 110f * exp(-t * 26f) }, listOf(1f to 1f, 2f to 0.2f)),
                noise(60, 3000f, 500f, 0.9f) { p -> (1 - p).pow(2f) * 0.8f },
            )
            Fx.CHIME1 -> chime(784f)
            Fx.CHIME2 -> chime(988f)
            Fx.CHIME3 -> chime(1319f)
            Fx.DING -> chime(659f)
            Fx.SAD -> mix(
                tone(260, 0.01f, 7f, { t -> 300f - 70f * t }, listOf(1f to 1f, 2f to 0.35f, 3f to 0.2f)),
                tone(420, 0.01f, 5f, { t -> 235f - 120f * t }, listOf(1f to 1f, 2f to 0.35f, 3f to 0.2f)),
                RATE * 230 / 1000,
            )
            Fx.BONK -> tone(130, 0.003f, 28f, { t -> 190f - 260f * t }, listOf(1f to 1f, 2f to 0.5f, 3f to 0.3f))
        }
        var peak = 0.0001f
        for (v in raw) peak = max(peak, abs(v))
        val gain = 0.8f / peak
        return ShortArray(raw.size) { (raw[it] * gain * 32767f).toInt().coerceIn(-32767, 32767).toShort() }
    }

    private fun chime(freq: Float) = tone(520, 0.004f, 7f, { freq }, listOf(1f to 1f, 2f to 0.32f, 3f to 0.12f, 4.2f to 0.05f))

    private fun wav(samples: ShortArray): ByteArray {
        val data = samples.size * 2
        val out = ByteArrayOutputStream(44 + data)
        fun int(v: Int) { out.write(v and 255); out.write((v shr 8) and 255); out.write((v shr 16) and 255); out.write((v shr 24) and 255) }
        fun short(v: Int) { out.write(v and 255); out.write((v shr 8) and 255) }
        out.write("RIFF".toByteArray()); int(36 + data); out.write("WAVE".toByteArray())
        out.write("fmt ".toByteArray()); int(16); short(1); short(1); int(RATE); int(RATE * 2); short(2); short(16)
        out.write("data".toByteArray()); int(data)
        for (s in samples) short(s.toInt())
        return out.toByteArray()
    }
}
