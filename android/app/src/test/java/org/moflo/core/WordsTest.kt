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
