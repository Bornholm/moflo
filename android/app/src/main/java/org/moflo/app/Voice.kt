package org.moflo.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import org.moflo.core.Feeling
import org.moflo.core.Sheet
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * La voix, fabriquée note par note : hauteur, timbre et débit viennent de la
 * graine. Aucun fichier son. Elle se tait quand le téléphone est en silencieux.
 */
class Voice(private val context: Context, sheet: Sheet, young: Double) {
    private val r = sheet.trait("voix")
    /** Les bébés parlent plus haut. */
    private val pitch = (300 + r.next() * 330) * (1.28 - .28 * young)
    private val rough = r.next() * .5
    private val vibrato = 5 + r.next() * 9
    private val pace = .085 + r.next() * .05
    private val glide = r.next() * .5 - .15
    private val thread = HandlerThread("moflo-voix").apply { start() }
    private val handler = Handler(thread.looper)
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var track: AudioTrack? = null

    private fun allowed() = Home.of(context).sound && audio.ringerMode == AudioManager.RINGER_MODE_NORMAL

    /** Une syllabe par groupe de lettres : la phrase entière tient en deux secondes. */
    fun speak(text: String, excited: Double = .5) {
        val n = (text.count { it.isLetter() } / 3).coerceIn(1, 14)
        val rng = org.moflo.core.Rng(text)
        val scale = doubleArrayOf(.0, 2.0, 4.0, 7.0, 9.0, 12.0)
        play(List(n) { i ->
            val up = if (text.endsWith("?") && i >= n - 2) 5.0 else .0
            Note(pitch * 2.0.pow((scale[rng.int(3 + (3 * excited).toInt())] + up - 2) / 12), pace * (.8 + .5 * rng.next()), glide + if (up > 0) .3 else .0)
        })
    }

    fun feel(f: Feeling) {
        fun n(semi: Double, d: Double, g: Double) = Note(pitch * 2.0.pow(semi / 12), d, g)
        when (f) {
            Feeling.DELIGHT -> play(listOf(n(5.0, .08, .3), n(9.0, .08, .3), n(14.0, .16, .5)))
            Feeling.PROUD -> play(listOf(n(4.0, .09, .0), n(7.0, .09, .0), n(11.0, .09, .0), n(16.0, .22, .2)))
            Feeling.PLEASED -> play(listOf(n(2.0, .1, .35)))
            Feeling.SURPRISED -> play(listOf(n(3.0, .14, 1.0)))
            Feeling.CURIOUS -> play(listOf(n(.0, .09, .1), n(4.0, .15, .6)))
            Feeling.MEH -> play(listOf(n(-2.0, .13, -.3), n(-5.0, .2, -.4)))
            Feeling.CALM -> play(listOf(n(-1.0, .2, -.1)))
            Feeling.SLEEPY -> {}
        }
    }

    /** Quatre notes pour le jeu des gestes. */
    fun tone(i: Int) = play(listOf(Note(pitch * 2.0.pow(doubleArrayOf(.0, 4.0, 7.0, 12.0)[i % 4] / 12), .26, .05)))
    fun tick(high: Boolean) = play(listOf(Note(pitch * if (high) 1.5 else .9, .06, .5)))

    private class Note(val hz: Double, val seconds: Double, val glide: Double)

    private fun play(notes: List<Note>) {
        if (!allowed()) return
        handler.post {
            val gap = (RATE * .018).toInt()
            val out = ShortArray(notes.sumOf { (it.seconds * RATE).toInt() + gap })
            var at = 0
            for (note in notes) {
                val len = (note.seconds * RATE).toInt()
                var phase = .0
                for (i in 0 until len) {
                    val t = i / len.toDouble()
                    val f = note.hz * (1 + note.glide * t * .5) * (1 + .012 * sin(2 * PI * vibrato * i / RATE))
                    phase += 2 * PI * f / RATE
                    val v = sin(phase) + (.22 + rough * .4) * sin(2 * phase) + rough * .25 * sin(3 * phase)
                    val env = min(1.0, t * 14) * min(1.0, (1 - t) * 5) * exp(-t * .8)
                    out[at++] = (v * env * 5200).toInt().toShort()
                }
                at += gap
            }
            write(out)
        }
    }

    private fun write(pcm: ShortArray) {
        track?.release()
        track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(pcm.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                .apply { write(pcm, 0, pcm.size); play() }
        } catch (e: RuntimeException) { null }
    }

    fun close() { handler.post { track?.release(); track = null; thread.quitSafely() } }

    private companion object { const val RATE = 22050 }
}
