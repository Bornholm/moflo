package org.moflo.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import org.moflo.core.Clock
import org.moflo.core.Feeling
import org.moflo.core.Noise
import org.moflo.core.Sheet
import org.moflo.core.Studio
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max

/**
 * Le mélangeur : tout ce qui s'entend passe par une seule piste, où les sons se
 * superposent sans se couper. Quand plus rien ne joue, le fil s'endort.
 */
private object Mixer {
    /** `mouth` : à qui est la bouche ; un nouveau son de la même bouche remplace l'ancien en douceur. */
    class Part(val pcm: FloatArray, val gain: Float, val mouth: Any?, val loop: Boolean) { var at = 0; var fade = 1f; @Volatile var ending = false }

    private val lock = Object()
    private val parts = ArrayList<Part>()
    private var thread: Thread? = null

    fun play(pcm: FloatArray, gain: Float = 1f, mouth: Any? = null, loop: Boolean = false): Part {
        val p = Part(pcm, gain, mouth, loop)
        synchronized(lock) {
            if (mouth != null) parts.forEach { if (it.mouth === mouth) it.ending = true }
            // Au-delà, on n'entendrait qu'une bouillie, et les vieux téléphones peineraient.
            if (open && parts.size < 10) parts += p
            if (thread == null) thread = Thread(::run, "moflo-son").apply { priority = Thread.MAX_PRIORITY; isDaemon = true; start() }
            lock.notifyAll()
        }
        return p
    }

    /** Tout finit en douceur, et plus rien ne commence, tant que le jeu n'est pas à l'écran. */
    @Volatile var open = false
        set(v) = synchronized(lock) { field = v; if (!v) parts.forEach { it.ending = true } }

    fun end(owner: Any) = synchronized(lock) { parts.forEach { if (it.mouth === owner) it.ending = true } }

    private fun output(): AudioTrack? = try {
        val least = AudioTrack.getMinBufferSize(Studio.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(Studio.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(max(least, BLOCK * 4)).setTransferMode(AudioTrack.MODE_STREAM).build()
            .takeIf { it.state == AudioTrack.STATE_INITIALIZED }
    } catch (e: RuntimeException) { Log.w("moflo", "pas de son", e); null }

    private fun run() {
        var track: AudioTrack? = null
        val sum = FloatArray(BLOCK); val out = ShortArray(BLOCK); var quiet = 0
        while (true) {
            synchronized(lock) {
                if (parts.isEmpty() && quiet > TAIL) {
                    track?.release(); track = null
                    while (parts.isEmpty()) lock.wait()
                }
                sum.fill(0f)
                if (parts.isEmpty()) quiet++ else quiet = 0
                val i = parts.iterator()
                while (i.hasNext()) {
                    val p = i.next()
                    for (k in 0 until BLOCK) {
                        if (p.at >= p.pcm.size) { if (p.loop) p.at = 0 else break }
                        if (p.ending) p.fade -= 1f / 700
                        if (p.fade <= 0f) break
                        sum[k] += p.pcm[p.at++] * p.gain * p.fade
                    }
                    if (p.fade <= 0f || (!p.loop && p.at >= p.pcm.size)) i.remove()
                }
            }
            // Doux près du plafond : deux sons forts ensemble ne grésillent pas.
            for (k in 0 until BLOCK) { val v = sum[k]; val a = abs(v); out[k] = ((if (a < .6f) v else (if (v < 0) -1 else 1) * (.6f + .4f * (1 - 1 / (1 + (a - .6f) / .4f)))) * 32000).toInt().toShort() }
            val t = track ?: output()?.also { track = it; it.play() }
            if (t == null || t.write(out, 0, BLOCK) < 0) {
                // Sortie audio perdue (casque débranché, service relancé) : on rouvrira au prochain son.
                synchronized(lock) { parts.clear() }
                track?.release(); track = null; quiet = TAIL + 1
            }
        }
    }

    private const val BLOCK = 512
    /** Blocs de silence avant de rendre la sortie audio : une seconde. */
    private const val TAIL = 45
}

/** La voix et les bruits d'une créature. Aucun fichier son : tout vient du [Studio]. */
class Voice(private val context: Context, sheet: Sheet, young: Double) {
    private val studio = Studio(sheet, young)
    private val thread = HandlerThread("moflo-voix").apply { start() }
    private val handler = Handler(thread.looper)
    private val kept = ConcurrentHashMap<String, FloatArray>()
    private val mouth = Any()
    private val throat = Any()
    private var take = 0
    private var singing = 0L
    @Volatile private var closed = false

    init {
        // Les bruits les plus fréquents sont prêts avant d'être utiles.
        handler.post { for (n in listOf(Noise.STEP, Noise.HOP, Noise.LAND, Noise.POP, Noise.SQUEAK)) if (!closed) make(n, 0) }
    }

    private fun out(mouthed: Boolean, delayFor: Long = 0, pcm: () -> FloatArray?) {
        if (closed || !Mixer.open || muted(context)) return
        handler.postDelayed({ if (!closed) pcm()?.let { Mixer.play(it, mouth = if (mouthed) mouth else null) } }, delayFor)
    }

    private fun make(n: Noise, k: Int) = kept.getOrPut("$n/$k") { studio.noise(n, k) }

    /** Combien de chansons il connaît, et celle qu'il veut faire entendre tout de suite. */
    @Volatile var songs = 1
    @Volatile var next: Int? = null

    private fun busy() = android.os.SystemClock.uptimeMillis() < singing

    fun speak(text: String, excited: Double = .5) { if (!busy()) out(true) { studio.speak(text, excited) } }
    fun feel(f: Feeling) { if (!busy()) out(true) { kept.getOrPut("$f") { studio.feel(f) } } }

    fun noise(n: Noise) {
        // Sa chanson va jusqu'au bout ; une émotion ou un mot ne la coupe pas.
        if (n.mouth && busy()) return
        if (n == Noise.SING || n == Noise.DANCE || n == Noise.HUM) singing = android.os.SystemClock.uptimeMillis() + 2600
        val k = when (n) { Noise.STEP -> take++ % 4; Noise.MUTTER -> take++ % 8; Noise.COO, Noise.SQUEAK, Noise.SNIFF, Noise.LAND -> take++ % 3; Noise.SING -> next ?: (Math.random() * songs).toInt(); else -> 0 }
        if (n == Noise.SING) next = null
        out(n.mouth) { make(n, k) }
    }

    /** Cinq notes, pour les jeux et le salut. */
    fun tone(i: Int) = out(true) { kept.getOrPut("ton$i") { studio.tone(i) } }

    /** Une pièce qui éclate, à son rang dans la chaîne. */
    fun chain(i: Int, rich: Boolean) = out(false) { kept.getOrPut("chaîne$i$rich") { studio.chain(i, rich) } }

    /** Le ronron, tant qu'on la caresse ou qu'elle est blottie. */
    fun purr(on: Boolean) {
        if (!on) { handler.post { Mixer.end(throat) }; return }
        if (closed || muted(context)) return
        handler.post { if (!closed) Mixer.play(kept.getOrPut("ronron") { studio.purr() }, mouth = throat, loop = true) }
    }

    /** Un oiseau ou un grillon, dehors. Rien si la personne écoute sa musique. */
    fun outside() {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audio.isMusicActive) return
        val hour = Clock.LOCAL.hour(System.currentTimeMillis())
        out(false) { studio.outside(hour < 6.5 || hour > 20.5, take++ % 40) }
    }

    /** L'écran se cache : on se tait tout de suite. */
    fun hush() { singing = 0; handler.removeCallbacksAndMessages(null); Mixer.end(mouth); Mixer.end(throat) }

    fun close() { closed = true; hush(); thread.quitSafely() }

    companion object {
        /** Le son a été demandé malgré le mode silencieux, jusqu'à la fermeture de l'application. */
        @Volatile var anyway = false

        /** Le jeu est à l'écran. Ailleurs (fond d'écran, veille, autre application), il est toujours muet. */
        var onScreen: Boolean by Mixer::open

        private fun audio(c: Context) = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        /** Téléphone en silencieux ou en vibreur : par politesse, on se tait. */
        fun quiet(c: Context) = !anyway && audio(c).ringerMode != AudioManager.RINGER_MODE_NORMAL
        fun muted(c: Context) = !Home.of(c).sound || quiet(c)
        fun down(c: Context) = audio(c).getStreamVolume(AudioManager.STREAM_MUSIC) == 0

        /** Le bouton haut-parleur : coupe si on entend, sinon lève tout ce qui empêche d'entendre. */
        fun toggle(c: Context) {
            val home = Home.of(c)
            if (!muted(c) && !down(c)) { home.sound = false; return }
            home.sound = true
            if (audio(c).ringerMode != AudioManager.RINGER_MODE_NORMAL) anyway = true
            if (down(c)) audio(c).adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
        }
    }
}
