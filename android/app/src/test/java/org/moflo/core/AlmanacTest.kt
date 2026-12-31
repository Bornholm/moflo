package org.moflo.core

import org.junit.Assert.*
import org.junit.Test

class AlmanacTest {
    private val utc = object : Clock {
        override fun hour(at: Long) = Math.floorMod(at, DAY) / HOUR.toDouble()
        override fun date(at: Long) = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneOffset.UTC).let { Day(it.year, it.monthValue, it.dayOfMonth) }
    }
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = java.time.LocalDateTime.of(y, m, d, h, 0).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
    private fun born(y: Int, m: Int, d: Int) = Brain(Life(Sheet.of("almanach"), at(y, m, d)), utc)

    @Test
    fun `les saisons s'inversent au sud, et manquent sous les tropiques`() {
        assertEquals(Climate.NORTH, Climate.of("FR")); assertEquals(Climate.NORTH, Climate.of("mx")); assertEquals(Climate.SOUTH, Climate.of("AR")); assertEquals(Climate.TROPIC, Climate.of("CO"))
        for ((m, d, s) in listOf(Triple(1, 10, Season.WINTER), Triple(3, 19, Season.WINTER), Triple(3, 20, Season.SPRING), Triple(7, 14, Season.SUMMER), Triple(10, 31, Season.AUTUMN), Triple(12, 25, Season.WINTER))) {
            assertEquals(s, Climate.NORTH.season(Day(2027, m, d))); assertEquals(Season.entries[(s.ordinal + 2) % 4], Climate.SOUTH.season(Day(2027, m, d))); assertNull(Climate.TROPIC.season(Day(2027, m, d)))
        }
    }

    @Test
    fun `il ne neige qu'en hiver, et il fait souvent beau`() {
        for (c in Climate.entries) {
            val seen = (0 until 365 * 8).map { at(2027, 1, 1) + it * 3 * HOUR }.map { Almanac.season(it, utc, c) to Almanac.weather(it, utc, c) }
            assertTrue(seen.all { (s, w) -> (w == Weather.SNOW) <= (s == Season.WINTER) })
            assertTrue("$c", seen.count { it.second == Weather.CLEAR } / seen.size.toDouble() in .65..0.85)
        }
    }

    @Test
    fun `une fete par mois, un grand gateau par an`() {
        val b = born(2027, 1, 31)
        assertNull(b.party(at(2027, 2, 27))); assertEquals(1, b.party(at(2027, 2, 28))?.months)
        b.celebrated(Party(1), at(2027, 2, 28)); assertNull(b.party(at(2027, 3, 30))); assertEquals(Party(2) to Day(2027, 3, 31), b.nextParty(at(2027, 3, 1)))
        // Manquées, elles attendent ; on ne fête que la dernière.
        val p = b.party(at(2028, 2, 3))!!; assertEquals(12, p.months); assertEquals(1, p.years); assertEquals(1, p.candles)
        b.celebrated(p, at(2028, 2, 3)); assertNull(b.party(at(2028, 2, 3))); assertEquals(1, b.party(at(2028, 3, 1))!!.candles)
        assertEquals(0, b.party(at(2028, 3, 1))!!.years); assertNull(b.party(at(2026, 1, 1)))
        assertEquals(2, Life.fromJson(b.life.toJson()).box.count { it.event == Event.PARTY }); assertEquals(12, Life.fromJson(b.life.toJson()).partied)
    }

    @Test
    fun `chaque saison et chaque nouvel an ne se saluent qu'une fois`() {
        val b = born(2027, 11, 2); Almanac.climate = Climate.NORTH
        assertNull(b.turned(at(2027, 11, 2, 13))); assertNull(b.turned(at(2027, 12, 1))); assertEquals(Season.WINTER, b.turned(at(2027, 12, 22))); assertNull(b.turned(at(2028, 1, 3)))
        assertFalse(b.newYear(at(2027, 12, 31))); assertTrue(b.newYear(at(2028, 1, 2))); assertFalse(b.newYear(at(2028, 1, 3)))
        assertFalse(born(2028, 1, 1).newYear(at(2028, 1, 2))); assertFalse(born(2027, 1, 1).newYear(at(2028, 2, 1)))
        assertTrue(Almanac.fireworks(at(2027, 12, 31, 22), utc)); assertTrue(Almanac.fireworks(at(2028, 1, 1, 0), utc)); assertFalse(Almanac.fireworks(at(2028, 1, 1, 9), utc))
    }
}
