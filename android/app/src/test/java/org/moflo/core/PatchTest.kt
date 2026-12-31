package org.moflo.core

import org.junit.Assert.*
import org.junit.Test

class PatchTest {
    private val clock = object : Clock { override fun hour(at: Long) = Math.floorMod(at, DAY) / HOUR.toDouble(); override fun date(at: Long) = Day(2027, 7, 1); override fun weekend(at: Long) = false }
    private val noon = 21_000 * DAY + 12 * HOUR
    private fun brain() = Brain(Life(Sheet.of("jardin"), noon), clock).also { Almanac.climate = Climate.NORTH; it.life.garden.advance(noon, clock) }
    /** Un long moment sans pluie, pour mesurer la soif. */
    private val dry = generateSequence(noon) { it + HOUR }.first { t -> (0..60).all { Almanac.weather(t + it * HOUR, clock, Climate.NORTH) == Weather.CLEAR } }

    @Test
    fun `sans eau une plante attend, sans jamais mourir`() {
        val b = brain(); val g = b.life.garden; g.advance(dry, clock)
        assertTrue(b.sow(0, Plant.CARROT, dry)); assertFalse(b.sow(0, Plant.TULIP, dry)); assertFalse(b.sow(1, Plant.PUMPKIN, dry))
        g.advance(dry + 20 * HOUR, clock); assertEquals(0, g.beds[0].stage); assertTrue(g.beds[0].thirsty)
        assertTrue(b.sprinkle(0, dry + 20 * HOUR)); assertFalse("déjà arrosée", b.sprinkle(0, dry + 21 * HOUR))
        g.advance(dry + 26 * HOUR, clock); assertEquals(1, g.beds[0].stage); g.advance(dry + 41 * HOUR, clock); assertTrue(g.beds[0].ripe)
        // Mûre, elle attend elle aussi.
        g.advance(dry + 200 * DAY, clock); assertTrue(g.beds[0].ripe); assertEquals(Crop(Plant.CARROT, true, Plant.BERRY), b.harvest(0, dry + 200 * DAY)); assertNull(b.harvest(0, dry + 200 * DAY))
    }

    @Test
    fun `peu importe quand on regarde, le temps passe pareil`() {
        val a = brain(); val b = brain()
        for (x in listOf(a, b)) { x.sow(0, Plant.TULIP, noon); x.sprinkle(0, noon) }
        a.life.garden.advance(noon + 30 * HOUR, clock); var t = noon; while (t < noon + 30 * HOUR) { t += 7 * MINUTE; b.life.garden.advance(minOf(t, noon + 30 * HOUR), clock) }
        assertEquals(a.life.garden.beds[0].grown, b.life.garden.beds[0].grown, .6)
        // Une horloge reculée ne casse rien.
        a.life.garden.advance(noon - 5 * DAY, clock); assertEquals(noon - 5 * DAY, a.life.garden.at)
    }

    @Test
    fun `un enfant qui passe une fois par jour recolte tout en quelques semaines`() {
        val b = brain(); var days = 0
        while (b.life.garden.picked.any { it == .0 } && days < 80) {
            val now = noon + days++ * DAY; val g = b.life.garden; g.advance(now, clock)
            for (i in 0 until 3) { b.harvest(i, now); g.seeds.minByOrNull { g.picked[it.ordinal] }?.let { b.sow(i, it, now) }; b.sprinkle(i, now) }
        }
        assertTrue("$days jours", days in 10..40)
        val l = Life.fromJson(b.life.toJson()); assertEquals(b.life.garden.picked.toList(), l.garden.picked.toList()); assertEquals(b.life.garden.beds.map { it.plant to it.grown }, l.garden.beds.map { it.plant to it.grown }); assertEquals(8, l.box.count { it.event == Event.CROP })
        assertNotNull(l.garden.dried)
    }

    @Test
    fun `il arrose le plus assoiffe`() { val b = brain(); b.sow(2, Plant.CARROT, dry); b.lend(dry); assertEquals(Garden.SOAK, b.life.garden.beds[2].wet, .01) }
}
