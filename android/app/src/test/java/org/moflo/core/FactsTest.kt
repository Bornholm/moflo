package org.moflo.core

import org.junit.Assert.*
import org.junit.Test

class FactsTest {
    private fun kid(seed: String) = Life(Sheet.of(seed), 0).apply { at = 30 * DAY; moments = 60; until = at }

    @Test
    fun `chaque anecdote est complete, courte, et dans les trois langues`() {
        assertEquals(Facts.all.size, Facts.all.map { it.id }.toSet().size)
        for ((t, f) in Facts.all.groupBy { it.topic }) assertEquals("$t", 15, f.size)
        for (f in Facts.all) for (l in Lang.entries) {
            val t = f.text(l); assertTrue("${f.id} $l ${t.length}", t.length in 20..125); assertTrue(f.id, t.last() in ".!?")
            assertTrue(f.id, f.title(l).isNotBlank()); assertTrue(java.net.URI(f.source(l)).host.endsWith("wikipedia.org"))
        }
    }

    @Test
    fun `il apprend en lisant, surtout ce dont vous parlez`() {
        var sea = 0; var all = 0
        for (k in 0 until 12) {
            val b = Brain(kid("lecteur$k")) { at -> (at / HOUR % 24).toDouble() }; val l = b.life
            for (d in 1..20) {
                l.topics[Topic.SEA.ordinal] = 6.0; b.advance(30 * DAY + d * DAY); l.hunger = .1; l.longing = .2; l.fatigue = .2
                assertTrue(l.untold.size <= 3)
                while (b.recount(null, l.at) != null) Unit
            }
            println("lecteur$k ${l.learnt.size}")
            assertTrue("${l.learnt}", l.learnt.size >= 2); assertEquals(l.learnt, l.told)
            all += l.learnt.size; sea += l.learnt.count { Facts.of(it)!!.topic == Topic.SEA }
        }
        assertTrue("$sea / $all", sea > all * .4)
    }

    @Test
    fun `chacune ne se raconte qu'une fois, et sur le bon sujet`() {
        val l = kid("conteur"); val b = Brain(l); l.learnt += listOf("octopus", "venus")
        assertNull(b.recount(Topic.MUSIC, l.at)); assertEquals("venus", b.recount(Topic.SPACE, l.at)?.id)
        assertNull(b.recount(Topic.SPACE, l.at)); assertEquals("octopus", b.recount(null, l.at)?.id); assertNull(b.recount(null, l.at))
        val again = Life.fromJson(l.toJson()); assertEquals(l.told, again.told); assertEquals(l.learnt, again.learnt)
        for (g in Lang.entries) for (f in Facts.all) assertTrue(Speech(g).fact(f, l, .5).text.length < 150)
    }

    @Test
    fun `un bebe ne raconte rien, une vie d'avant s'ouvre, une anecdote retiree ne gene pas`() {
        val baby = Life(Sheet.of("bebe"), 0); baby.learnt += "octopus"; assertNull(Brain(baby).recount(null, 0))
        val old = org.json.JSONObject(kid("ancien").toJson()).apply { remove("learnt"); remove("told"); remove("learntAt") }
        assertTrue(Life.fromJson(old.toString()).learnt.isEmpty())
        val l = kid("retire"); l.learnt += "disparue"; assertTrue(l.untold.isEmpty()); Brain(l).advance(l.at + 3 * DAY)
    }
}
