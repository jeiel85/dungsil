package com.jeiel85.dungsil.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** What the game asks to hear. The screen knows only this, so that it can be drawn where nothing can sound (the previews). */
interface Sounds {
    /** The flame is lit or put out: a soft rush of air for as long as it burns. */
    fun flame(on: Boolean)
    /** A star was gathered: higher the longer the run of stars. */
    fun star(run: Int)
    fun bump()
    /** The flight has come to its end. */
    fun landed()
}

/** A flame, stars, a bump and a few notes, made here instead of shipped as files. */
class Sound(context: Context) : Sounds {
    var on = true
        set(value) { field = value; if (!value) flame(false) }
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val dir = context.cacheDir
    @Volatile private var rush: Int? = null
    @Volatile private var ping: Int? = null
    @Volatile private var thud: Int? = null
    @Volatile private var tune: Int? = null
    /** The rush of the flame while it plays, to stop it by. */
    private var burning = 0

    init {
        // Making the waves takes seconds on a slow phone, so the game starts without waiting for them.
        thread(name = "sound", priority = Thread.MIN_PRIORITY) {
            // Air through a flame: many faint tones between 150 and 1900 Hz, each a whole number of turns in a second and a half, so that played round and round
            // its end meets its beginning without a click. The lower ones are louder.
            rush = Random(4).let { random ->
                val tones = List(110) { val turns = random.nextInt(225, 2850); Triple(turns / 1.5, random.nextDouble(0.0, 2 * PI), 300.0 / turns) }
                load("rush-v2", 1.5, whole = true) { t -> tones.sumOf { (pitch, shift, share) -> share * sin(2 * PI * pitch * t + shift) } * .09 }
            }
            // A small bell. It is played faster for a higher note.
            ping = load("ping-v1", .5) { t -> (sin(2 * PI * 880 * t) + .4 * sin(2 * PI * 1760 * t) + .15 * sin(2 * PI * 2640 * t)) * exp(-9 * t) * (t / .003).coerceAtMost(1.0) * .45 }
            thud = load("thud-v1", .3) { t -> (sin(2 * PI * (150 - 120 * t) * t) * exp(-16 * t) + .3 * sin(2 * PI * 310 * t) * exp(-40 * t)) * (t / .002).coerceAtMost(1.0) * .7 }
            /** A soft struck note. */
            fun note(t: Double, at: Double, pitch: Double) = if (t < at) 0.0 else (t - at).let { d -> (sin(2 * PI * pitch * d) + .3 * sin(4 * PI * pitch * d)) * exp(-3.5 * d) * (d / .004).coerceAtMost(1.0) }
            tune = load("tune-v1", 2.4) { t -> (note(t, 0.0, 587.3) + note(t, .22, 740.0) + note(t, .44, 880.0) + note(t, .8, 1174.7)) * .24 }
        }
    }

    override fun flame(on: Boolean) {
        if (burning != 0) { pool.stop(burning); burning = 0 }
        val id = rush
        if (on && this.on && id != null) burning = pool.play(id, .22f, .22f, 1, -1, 1f)
    }
    override fun star(run: Int) { val id = ping; if (on && id != null) pool.play(id, .4f, .4f, 1, 0, RATES[(run - 1).coerceIn(0, RATES.size - 1)]) }
    override fun bump() = play(thud, .5f)
    override fun landed() = play(tune, .55f)
    fun release() = pool.release()

    private fun play(id: Int?, volume: Float) { if (on && id != null) pool.play(id, volume, volume, 1, 0, 1f) }

    /** `whole`: the wave is kept to its very end, for a sound that is played round and round; otherwise the last tenth of a second is faded out. */
    private fun load(name: String, seconds: Double, whole: Boolean = false, wave: (Double) -> Double): Int? = try {
        val file = File(dir, "$name.wav"); val n = (RATE * seconds).toInt()
        // Written once and kept; a half-written file from a killed app never gets the final name.
        if (!file.exists()) {
            val part = File.createTempFile(name, ".part", dir)
            DataOutputStream(part.outputStream().buffered()).use { o ->
                fun le(v: Int, bytes: Int) = repeat(bytes) { o.write(v shr (8 * it)) }
                o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
                for (i in 0 until n) le((wave(i / RATE.toDouble()).coerceIn(-1.0, 1.0) * (if (whole) 1.0 else ((n - i) / 2000.0).coerceAtMost(1.0)) * 32000).toInt(), 2)
            }
            if (!part.renameTo(file)) throw IOException("cannot rename $part")
        }
        pool.load(file.path, 1)
    } catch (e: IOException) { Log.w("Dungsil", "no sound: $name could not be written", e); null }

    private companion object {
        const val RATE = 22050
        /** How much faster the bell is played for each star of a run: up a five-note scale, an octave at most. */
        val RATES = listOf(1f, 1.122f, 1.26f, 1.498f, 1.682f, 2f)
    }
}
