package org.moflo.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private val NOON = object : Clock { override fun hour(at: Long) = 12.0; override fun weekend(at: Long) = false }
private const val T = 20_000 * DAY

class BondTest {
    private fun born(seed: String = "abcdefghjk") = Brain(Life(Sheet.of(seed), T), NOON)

    @Test
    fun `un geste est une tape ou un glisse franc, pas une caresse`() {
        assertEquals(Stroke.TAP, Stroke.of(.02, .03, .05, .1))
        assertNull(Stroke.of(.0, .0, .05, .6))
        assertEquals(Stroke.RIGHT, Stroke.of(1.0, .2, 1.1, .25)); assertEquals(Stroke.UP, Stroke.of(.1, -.8, .9, .25))
        // Va-et-vient : beaucoup de chemin, peu de déplacement.
        assertNull(Stroke.of(.6, .0, 3.0, .7))
    }

    @Test
    fun `le salut se reconnait au milieu d'autres gestes, pas a moitie`() {
        val s = listOf(Stroke.TAP, Stroke.TAP, Stroke.RIGHT, Stroke.TAP); val g = Greeting(s); var t = .0
        fun go(vararg k: Stroke) = k.map { t += .4; g.hear(it, t) }
        assertEquals(listOf(1, 2, 2, 3, 4), go(Stroke.TAP, Stroke.TAP, Stroke.TAP, Stroke.RIGHT, Stroke.TAP))
        assertFalse(go(Stroke.TAP, Stroke.RIGHT, Stroke.TAP).contains(4))
        // Trop lent : ce n'est plus un salut.
        go(Stroke.TAP, Stroke.TAP); t += 5; assertFalse(go(Stroke.RIGHT, Stroke.TAP).contains(4))
        assertEquals(0, Greeting(emptyList()).hear(Stroke.TAP, .0))
    }

    @Test
    fun `une lecon s'apprend en deux fois`() {
        val l = Lesson()
        l.hear(Stroke.TAP); assertEquals(Lesson.Result.SHORT, l.pause())
        repeat(3) { l.hear(Stroke.TAP) }; assertEquals(Lesson.Result.SAME, l.pause())
        for (s in listOf(Stroke.TAP, Stroke.UP, Stroke.TAP)) l.hear(s); assertEquals(Lesson.Result.LEARN, l.pause())
        l.hear(Stroke.TAP); assertEquals(Lesson.Result.AGAIN, l.hear(Stroke.TAP))
        l.hear(Stroke.TAP); l.hear(Stroke.UP); assertEquals(Lesson.Result.DONE, l.hear(Stroke.TAP))
        assertEquals(listOf(Stroke.TAP, Stroke.UP, Stroke.TAP), l.salute)
    }

    /** Joue un mouvement du téléphone ; rend le bercement et l'inclinaison les plus forts, et les secousses. */
    private fun move(seconds: Double, hz: Double = 25.0, noise: Double = .12, f: (Double) -> Triple<Double, Double, Double>): Triple<Double, Double, Int> {
        val t = Tilt(); val r = java.util.Random(4); var rock = .0; var lean = .0; var shakes = 0
        for (i in 0 until (seconds * hz).toInt()) { val (x, y, z) = f(i / hz); val n = { r.nextGaussian() * noise }; if (t.feel(x + n(), y + n(), z + n(), 1 / hz)) shakes++; rock = maxOf(rock, t.rock); lean = maxOf(lean, abs(t.lean)) }
        return Triple(rock, lean, shakes)
    }
    private fun held(side: Double, back: Double = .7) = Triple(-9.8 * sin(side), 9.8 * cos(side) * cos(back), 9.8 * cos(side) * sin(back))

    @Test
    fun `berce, penche, secoue - chacun son geste`() {
        val (still, l0, s0) = move(20.0) { held(.0) }
        assertTrue("$still $l0", still < .3 && l0 < .1 && s0 == 0)
        for (period in listOf(1.6, 2.4, 3.6)) { val (rock, lean, s) = move(20.0) { held(.2 * sin(2 * PI * it / period)) }; assertTrue("$period : $rock $lean", rock > .95 && lean < .36 && s == 0) }
        val (r1, lean, s1) = move(3.0) { held(if (it > 1) .7 else .0) }
        assertTrue("$r1 $lean", lean > .5 && r1 < .4 && s1 == 0)
        val (_, _, s2) = move(2.0) { val (x, y, z) = held(.0); Triple(x + 18 * sin(2 * PI * 4 * it), y, z) }
        assertEquals(1, s2)
        // La marche : vive, petite. Ni bercement ni secousse.
        val (walk, _, s3) = move(20.0) { val (x, y, z) = held(.03 * sin(2 * PI * 1.9 * it)); Triple(x, y + 2.5 * sin(2 * PI * 1.9 * it), z) }
        assertTrue("$walk", walk < .5 && s3 == 0)
    }

    @Test
    fun `couche sur le cote, on ne penche plus`() {
        val t = Tilt(); for (i in 0..750) { val (x, y, z) = held(if (i > 25) 1.4 else .0); t.feel(x, y, z, .04) }
        assertTrue(abs(t.lean) < .1)
    }

    @Test
    fun `la confiance grandit, ne redescend jamais, et l'apaise`() {
        val b = born(); val f0 = b.fidget; var last = b.life.trust
        for (d in 0 until 20) { val now = T + d * DAY; b.visit(now); b.pet(Zone.HEAD, now); b.held(now); b.accept(b.gift(), now); assertTrue(b.life.trust > last); last = b.life.trust }
        b.advance(T + 90 * DAY); assertEquals(last, b.life.trust, .0)
        assertTrue("$last", last in .5..1.0); assertTrue(f0 > 3.5 && b.fidget < 2.5)
        assertEquals(1, b.life.journal.count { it.event == Event.FIRST })
    }

    @Test
    fun `ses cadeaux sont tous differents, puis recommencent`() {
        val b = born(); val seen = List(10) { val g = b.gift(); b.accept(g, T + it * HOUR); g }
        assertEquals(10, seen.toSet().size); b.accept(b.gift(), T); assertEquals(11.0, b.life.treasures.sum(), .0)
        assertFalse(b.found(T + HOUR)); b.keep(T); assertFalse(b.found(T + 30 * MINUTE)); assertTrue(b.found(T + HOUR))
    }

    @Test
    fun `ses idees suivent ses besoins, et rien quand il dort`() {
        val b = born(); b.life.activity = Activity.WANDER; b.life.gaveAt = T
        fun draw(): Map<Idea?, Int> = List(1000) { b.idea(T, it / 1000.0) }.groupingBy { it }.eachCount()
        b.life.hunger = .1; b.life.boredom = .1; assertEquals(setOf<Idea?>(Idea.DRAW, Idea.FIVE, Idea.GLASS), draw().keys)
        b.life.hunger = .8; b.life.boredom = .8; assertTrue(draw().keys.containsAll(listOf(Idea.BOWL, Idea.BALL)))
        assertTrue(b.idea(T + 4 * HOUR, .1) == Idea.GIFT)
        b.life.salute = listOf(Stroke.TAP); assertTrue(b.idea(T, .0) != null && draw().containsKey(Idea.SALUTE))
        b.life.activity = Activity.SLEEP; assertNull(b.idea(T, .5))
    }

    @Test
    fun `le lien s'enregistre, et une vie d'avant garde ce qu'elle a vecu`() {
        val b = born(); b.accept(Gift.KEY, T); b.invent(listOf(Stroke.TAP, Stroke.UP, Stroke.LEFT), T); b.held(T)
        val text = b.life.toJson(); assertEquals(text, Life.fromJson(text).toJson())
        val old = org.json.JSONObject(text).apply { listOf("trust", "treasures", "gave", "salute", "saluted", "firsts").forEach(::remove); put("moments", 100) }
        val l = Life.fromJson(old.toString()); assertTrue(l.trust > .6 && l.salute.isEmpty() && l.found.isEmpty())
    }

    @Test
    fun `portee, reposee, glissee - sans a-coup, et ne traverse pas le sol`() {
        for (k in 0 until 8) for (fps in listOf(15, 30, 60)) {
            val a = Actor(Sheet.of("graine$k"), java.util.Random(k.toLong())); a.place(.0, .3); val dt = 1.0 / fps
            var lands = 0; a.noise = { if (it == Noise.LAND) lands++ }
            repeat(fps) { a.update(dt) }
            a.grab(); a.fuss = 1.0; var roll = a.pose.roll
            for (i in 0 until 3 * fps) { a.hand(sin(i * dt * 4), 1.5); a.fuss = maxOf(.0, a.fuss - dt / 2); a.update(dt); assertTrue("roulis ${a.pose.roll - roll}", abs(a.pose.roll - roll) < 12 * dt); roll = a.pose.roll; assertTrue(a.pose.squash in .6..1.35) }
            assertTrue(a.air > 1.2)
            a.release(); repeat(2 * fps) { a.update(dt); assertTrue(a.air >= 0) }
            assertEquals(.0, a.air, .0); assertEquals(1, lands); assertTrue(a.pose.lift < .1)
            repeat(fps) { a.slip = 1.2; a.update(dt) }; assertTrue(abs(a.pose.x) <= 1.3)
            a.slip = .0; a.goTo(.0, .1, 2.0); repeat(4 * fps) { a.update(dt) }; assertTrue("${a.pose.x}", abs(a.pose.x) < .1)
        }
    }

    // ---- Sons ----

    private fun check(name: String, a: FloatArray, least: Double) {
        val peak = a.maxOf { abs(it) }.toDouble()
        assertTrue("$name crête $peak", peak >= least && peak <= 1.0); assertTrue("$name", a.none { it.isNaN() })
        assertTrue("$name claque : ${a.first()} ${a.last()}", abs(a.first()) < .08 * peak && abs(a.last()) < .08 * peak)
        assertTrue("$name dure ${a.size}", a.size < Studio.RATE * 4)
    }

    @Test
    fun `chaque son s'entend, sans claquer ni saturer`() {
        for (k in 0 until 6) {
            val s = Studio(Sheet.of("graine$k"), k / 5.0)
            for (n in Noise.entries) check(n.name, s.noise(n, k), n.gain * .99)
            for (f in Feeling.entries) check(f.name, s.feel(f)!!, .29)
            for (t in listOf("Oh ! Ta tête m’avait manqué.", "¿Merienda?", "Zzz…", "Hmm", "Tu peux me caresser, me lancer la balle, me nourrir ou me raconter ta journée. Si je fais un truc drôle, caresse-moi juste après.")) check(t, s.speak(t), .54)
            check("ronron", s.purr(), .23); for (d in listOf(true, false)) check("dehors", s.outside(d, k), .013)
            for (i in 0..4) check("ton", s.tone(i), .45)
        }
    }

    @Test
    fun `a chacun sa voix et son refrain`() {
        val all = List(40) { Studio(Sheet.of("graine$it"), .5) }
        assertTrue(all.map { it.tune }.toSet().size > 36)
        assertTrue(all.all { it.tune.sumOf { n -> n.second } == 4.0 })
        fun rms(a: FloatArray) = sqrt(a.sumOf { (it * it).toDouble() } / a.size)
        // L'ancienne voix tournait autour de .06.
        for (s in all.take(8)) assertTrue("${rms(s.speak("Bonjour toi"))}", rms(s.speak("Bonjour toi")) > .1)
    }

    /** Écrit les sons à écouter ou à regarder : seulement si on le demande. */
    /** Une oreille se fatigue au-dessus de 2 kHz : presque rien ne doit y passer. */
    @Test
    fun `la voix reste ronde`() {
        fun harsh(a: FloatArray): Double {
            // Un filtre simple suffit : on compare l'énergie d'une différence lissée à celle du son.
            var low = .0; var up = .0; var all = .0; val k = 1 - kotlin.math.exp(-2 * PI * 2000 / Studio.RATE)
            var low2 = .0
            for (x in a) { low += (x - low) * k; low2 += (low - low2) * k; up += (x - low2) * (x - low2); all += x * x }
            return up / all
        }
        for (i in 0 until 20) for (t in Timbre.entries) {
            val s = Studio(Sheet.of("graine$i"), i / 20.0, t)
            for (a in listOf(s.speak("Oh ! Ta tête m’avait manqué."), s.feel(Feeling.DELIGHT)!!, s.noise(Noise.LAUGH), s.noise(Noise.SQUEAK))) assertTrue("graine$i $t ${harsh(a)}", harsh(a) < .5)
        }
    }

    @Test
    fun `sons a ecouter`() {
        val dir = System.getenv("MOFLO_SONS") ?: return
        for (seed in listOf("graine1", "graine2")) for (kind in Timbre.entries) { val s = Studio(Sheet.of(seed), .4, kind)
            fun wav(name: String, a: FloatArray) { val b = java.nio.ByteBuffer.allocate(44 + a.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.put("RIFF".toByteArray()).putInt(36 + a.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(Studio.RATE).putInt(Studio.RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(a.size * 2); for (v in a) b.putShort((v * 32000).toInt().toShort()); java.io.File(dir, "$seed-$kind-$name.wav").writeBytes(b.array()) }
            for (n in Noise.entries) wav(n.name, s.noise(n)); wav("parole", s.speak("Tiens, c’est pour toi. Je l’ai trouvé en chemin.")); wav("ronron", s.purr()); wav("nuit", s.outside(true, 1)); wav("jour", s.outside(false, 1)); wav("joie", s.feel(Feeling.DELIGHT)!!)
        }
    }
}
