package org.moflo.core

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FuzzyTest {
    @Test
    fun `les envies sont celles que calcule go-fuzzy`() {
        for (line in javaClass.getResource("/fuzzy.jsonl")!!.readText().trim().lines()) {
            val o = JSONObject(line)
            fun map(k: String) = o.getJSONObject(k).let { m -> m.keys().asSequence().toList().associateWith { m.getDouble(it) } }
            val out = Fuzzy.brain.infer(map("in"))
            val want = map("out")
            assertEquals(want.keys, out.keys)
            for ((k, v) in want) assertEquals(k, v, out.getValue(k), 1e-9)
        }
    }
}

class UnderstandingTest {
    private fun check(lang: Lang, vararg cases: Pair<String, Any>) {
        val wrong = cases.filter { (text, want) ->
            val u = Understanding.read(text, lang)
            when (want) { is Intent -> u.intent != want; is Topic -> want !in u.topics; is Trick -> u.trick != want; else -> !u.distress }
        }.map { (t, w) -> "« $t » : $w attendu, ${Understanding.read(t, lang)}" }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun francais() = check(
        Lang.FR, "Coucou toi !" to Intent.HELLO, "bonne nuit Mibo" to Intent.NIGHT, "On joue ?" to Intent.PLAY, "pas ce soir" to Intent.LATER, "t'as faim ?" to Intent.FEED,
        "Demain j'ai un match de foot" to Topic.SPORT, "j'adore dessiner des mangas" to Topic.ART, "tourne !" to Trick.SPIN, "J'ai dansé hier avec mes copines" to Topic.DANCE, "je suis crevé" to Intent.SAD,
        "J’ai plus envie de vivre" to "détresse", "ça va ?" to Intent.HOW, "ça va pas" to Intent.SAD, "T'es trop mignon" to Intent.PRAISE, "blablabla" to Intent.UNKNOWN, "je t'aime" to Intent.LOVE,
    )

    @Test
    fun anglais() = check(
        Lang.EN, "hey!" to Intent.HELLO, "Good night Mibo" to Intent.NIGHT, "wanna play?" to Intent.PLAY, "not tonight" to Intent.LATER, "I had a horrible day" to Intent.SAD,
        "my cat is so funny" to Topic.ANIMALS, "we have a math test tomorrow" to Topic.SCHOOL, "jump" to Trick.JUMP, "I want to die" to "détresse", "what's your name?" to Intent.NAME, "i love you" to Intent.LOVE,
    )

    @Test
    fun espagnol() = check(
        Lang.ES, "¡Hola!" to Intent.HELLO, "Buenas noches" to Intent.NIGHT, "¿Jugamos?" to Intent.PLAY, "ahorita no" to Intent.LATER, "Hoy no" to Intent.LATER, "Estoy cansada" to Intent.SAD,
        "mañana voy a la playa" to Topic.SEA, "me gusta el fútbol" to Topic.SPORT, "baila" to Trick.DANCE, "quiero morirme" to "détresse", "¿cómo te llamas?" to Intent.NAME, "te quiero mucho" to Intent.LOVE,
    )

    @Test
    fun `la detresse se reconnait dans les trois langues, quelle que soit celle du jeu`() {
        for (l in Lang.entries) for (t in listOf("je veux mourir", "I want to kill myself", "no quiero vivir más")) assertTrue(t, Understanding.read(t, l).distress)
        for (t in listOf("je suis mort de rire", "ce contrôle m'a tué", "trop fort", "je meurs de faim", "I'm dying of laughter", "me muero de risa")) assertFalse(t, Lang.entries.any { Understanding.read(t, it).distress })
    }
}

class SpeechTest {
    private fun life(seed: String, stage: Stage) = Life(Sheet.of(seed), 0).apply { at = 30 * DAY; moments = when (stage) { Stage.BABY -> 0; Stage.KID -> 10; Stage.GROWN -> 200 }; if (stage == Stage.BABY) at = 0 }

    @Test
    fun `chaque situation a des mots, dans chaque langue et a chaque age`() {
        for (l in Lang.entries) for (stage in Stage.entries) for (s in Say.entries) for (k in 0 until 30) {
            val life = life("graine$k", stage); assertEquals(stage, life.stage)
            val t = Speech(l).line(s, life, Topic.entries[k % 16], k / 30.0).text
            assertTrue("$l $stage $s : « $t »", t.isNotBlank() && '{' !in t && '|' !in t && '/' !in t && t.length < 220)
        }
    }

    @Test
    fun `le reconfort reste sobre`() {
        for (l in Lang.entries) for (k in 0 until 400) {
            val t = Speech(l).line(Say.COMFORT, life("graine$k", Stage.GROWN), null, k / 400.0).text
            for (tic in listOf("Hihi", "Hehe", "Jiji", "Miam", "Yum", "Ñam", "Pff", "Bah")) assertFalse(t, tic in t)
        }
    }

    @Test
    fun `toute vie se raconte dans le carnet`() {
        val b = Brain(Life(Sheet.of("carnet"), 0)); b.life.interests; b.hear(listOf(Topic.SEA), 0); b.praise(Trick.SPIN); b.feed(Food.SOUP, 0); b.advance(12 * DAY)
        for (l in Lang.entries) for (a in Activity.entries) for (m in b.life.journal + Memory(0, Event.DID, a.name) + Memory(7 * MINUTE, Event.WAITED, "")) assertTrue(Speech(l).note(m).isNotBlank())
    }
}

class MotionTest {
    @Test
    fun `le corps reste stable, meme a dix images par seconde`() {
        for (fps in listOf(8.0, 10.0, 15.0, 30.0, 60.0)) for (c in Clip.entries) {
            val a = Actor(Sheet.of("graine${c.ordinal}"), java.util.Random(3))
            a.place(.0, .3)
            for (i in 0 until (fps * 8).toInt()) {
                if (i == 5) a.now(c)
                if (i == (fps * 5).toInt()) a.goTo(-.9, .8)
                a.petted = i % 40 in 20..30
                a.watch = if (i % 50 < 25) 1.0 to -1.0 else null
                a.update(1 / fps)
                val p = a.pose
                assertTrue("$c à $fps : tête ${p.headYaw} ${p.headPitch} ${p.headRoll}", listOf(p.headYaw, p.headPitch, p.headRoll).all { kotlin.math.abs(it) < 1.6 })
                assertTrue("$c à $fps : lacet ${p.yaw}", kotlin.math.abs(p.yaw) < 9 && p.squash in .59..1.36 && p.lid in .0..1.01 && kotlin.math.abs(p.x) < 1.3)
            }
        }
    }
}

class CodeTest {
    /** Le code affiché, photographié de travers, sombre et bruité, comme dans une cour. */
    @Test
    fun `un code photographie se relit`() {
        val size = 480; var read = 0
        for (k in 0 until 40) {
            val card = Card(Sheet.freshSeed(java.util.Random(k.toLong())), k, setOf(Trick.WAVE), listOf(Topic.SEA), emptySet())
            val m = com.google.zxing.qrcode.QRCodeWriter().encode(card.encode(), com.google.zxing.BarcodeFormat.QR_CODE, 0, 0)
            val r = java.util.Random(k.toLong()); val a = k * .37; val scale = 230.0 / m.width
            val y = ByteArray(size * size) { i ->
                val dx = i % size - 240.0; val dy = i / size - 240.0
                val u = (dx * Math.cos(a) + dy * Math.sin(a)) / scale + m.width / 2.0; val v = (-dx * Math.sin(a) + dy * Math.cos(a)) / scale + m.height / 2.0
                val dark = u >= 0 && v >= 0 && u < m.width && v < m.height && m[u.toInt(), v.toInt()]
                ((if (dark) 40 else 130) + r.nextGaussian() * 12).toInt().coerceIn(0, 255).toByte()
            }
            val source = com.google.zxing.PlanarYUVLuminanceSource(y, size, size, 0, 0, size, size, false)
            try { if (Card.decode(com.google.zxing.qrcode.QRCodeReader().decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source)), mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true)).text) == card) read++ } catch (_: com.google.zxing.ReaderException) {}
        }
        assertTrue("$read sur 40", read >= 36)
    }
}
