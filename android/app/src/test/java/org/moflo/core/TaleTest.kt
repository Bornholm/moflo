package org.moflo.core

import org.junit.Assert.*
import org.junit.Test

class TaleTest {
    /** Cinq heures de décalage : la journée ne commence pas à minuit UTC. */
    private val local = object : Clock { override fun hour(at: Long) = Math.floorMod(at - 5 * HOUR, DAY) / HOUR.toDouble(); override fun weekend(at: Long) = false }
    private val noon = 20_000 * DAY + 17 * HOUR
    private fun born(seed: String = "histoire", moments: Int = Tale.FIRST) = Brain(Life(Sheet.of(seed), noon), local).also { it.life.moments = moments }

    @Test
    fun `un chapitre par jour, jamais deux`() {
        val b = born(moments = 7); assertNull(b.due(noon)); b.life.moments = 8
        assertEquals(Chapter(Tale.COCOON, 1), b.due(noon)); assertEquals(Chapter(Tale.COCOON, 1), b.turn(noon))
        for (h in 0..15) assertNull("$h h", b.turn(noon + h * HOUR))
        // À quatre heures du matin, c'est demain, même si l'on a joué tard la veille.
        assertEquals(2, b.due(noon + 16 * HOUR)?.number); assertEquals(2, b.turn(noon + 34 * HOUR)?.number); assertEquals(3, b.due(noon + 41 * HOUR)?.number)
    }

    @Test
    fun `l'histoire attend, aussi longtemps qu'il faut`() {
        val b = born(); b.turn(noon); b.advance(noon + 90 * DAY)
        assertEquals(Chapter(Tale.COCOON, 2), b.due(noon + 90 * DAY))
        // Une horloge reculée ne bloque pas la suite.
        b.turn(noon + 90 * DAY); assertEquals(3, b.due(noon + 5 * DAY)?.number)
    }

    @Test
    fun `trois histoires, avec des pauses, puis plus rien`() {
        val orders = HashSet<List<Tale>>()
        for (k in 0 until 20) {
            val b = born("h$k"); val when_ = ArrayList<Int>(); for (d in 0..60) b.turn(noon + d * DAY)?.let { when_ += d }
            assertEquals(listOf(0, 1, 2, 3, 6, 7, 8, 9, 12, 13, 14, 15), when_)
            assertEquals(Tale.entries.toSet(), b.life.saga.done.toSet()); assertEquals(Tale.COCOON, b.life.saga.done.first()); orders += b.life.saga.done.toList()
            assertEquals(3, b.life.box.count { it.event == Event.ENDING })
        }
        assertEquals(2, orders.size)
    }

    @Test
    fun `il en parle en arrivant, sans insister`() {
        val b = born(); b.life.activity = Activity.WINDOW
        assertEquals(Idea.TALE, b.idea(noon, .5)); for (m in 1..10) assertNotEquals(Idea.TALE, b.idea(noon + m * MINUTE, m / 11.0))
        assertEquals(Idea.TALE, b.idea(noon + 11 * MINUTE, .5)); b.turn(noon + 11 * MINUTE); assertNotEquals(Idea.TALE, b.idea(noon + HOUR, .5))
    }

    @Test
    fun `les visiteurs viennent a leurs heures, espaces, et tous finissent par passer`() {
        val all = DoubleArray(Caller.entries.size)
        for (k in 0 until 10) {
            val b = born("v$k"); val r = Rng("$k"); var last = 0L; var count = 0
            for (d in 0..120) for (h in listOf(-4, 1, 6, 9)) {
                val t = noon + d * DAY + h * HOUR; val c = b.expected(t, r.next()) ?: continue
                assertTrue("$c à ${local.hour(t)}", c.out(local.hour(t))); assertTrue(t - last >= 10 * HOUR)
                assertEquals(!b.life.saga.met(c), b.hosted(c, t, r.next())); last = t; count++
            }
            assertTrue(b.life.saga.seen.toList().toString(), b.life.saga.seen.all { it > 0 })
            assertTrue("$count", count in 60..200); assertEquals(6, b.life.box.count { it.event == Event.CALL })
            for (i in all.indices) all[i] += b.life.saga.seen[i]
        }
        assertTrue(all.toList().toString(), all[Caller.STAR.ordinal] * 2 < all[Caller.FIREFLY.ordinal])
        assertNull(born(moments = 2).expected(noon, .5))
    }

    @Test
    fun `il y a toujours quelqu'un a voir, quelle que soit l'heure`() { for (h in 0..47) assertTrue("$h", Caller.entries.any { it.out(h / 2.0) } ) }

    @Test
    fun `une vie d'avant commence ses histoires, une vie enregistree les garde`() {
        val b = born(); b.turn(noon); b.hosted(Caller.BIRD, noon, .5)
        val l = Life.fromJson(b.life.toJson()); assertEquals(b.life.toJson(), l.toJson()); assertEquals(1, l.saga.reached(Tale.COCOON)); assertTrue(l.saga.met(Caller.BIRD))
        val o = org.json.JSONObject(b.life.toJson()); for (k in listOf("tale", "chapter", "taleAt", "tales", "callers", "callAt")) o.remove(k)
        val old = Brain(Life.fromJson(o.toString()), local); assertEquals(Chapter(Tale.COCOON, 1), old.due(noon + DAY)); assertNotNull(old.expected(noon, .5))
    }

    @Test
    fun `tout se raconte, a chaque age et dans chaque langue`() {
        fun ok(t: String) = assertTrue("« $t »", t.isNotBlank() && t.length < 130 && '|' !in t && '/' !in t && t == t.trim())
        for (l in Lang.entries) for (stage in Stage.entries) {
            val s = Speech(l); val life = Life(Sheet.of("mots"), 0).apply { if (stage != Stage.BABY) at = 30 * DAY; moments = when (stage) { Stage.BABY -> 0; Stage.KID -> 10; Stage.GROWN -> 200 } }
            assertEquals(stage, life.stage)
            for (t in Tale.entries) { ok(s.name(t)); for (n in 1..Tale.CHAPTERS) { val c = Chapter(t, n); ok(s.opens(c, life).text); ok(s.prompt(c)); ok(s.outcome(c)); ok(s.after(c, life).text); ok(s.note(Memory(0, Event.TALE, "$t:$n"))) }; ok(s.note(Memory(0, Event.ENDING, t.name))) }
            for (c in Caller.entries) { ok(s.name(c)); ok(s.about(c, life).text); ok(s.note(Memory(0, Event.CALL, c.name))) }
        }
    }
}
