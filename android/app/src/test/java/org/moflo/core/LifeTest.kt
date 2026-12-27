package org.moflo.core

import org.junit.Assert.*
import org.junit.Test

private val UTC = object : Clock {
    override fun hour(at: Long) = (at % DAY) / HOUR.toDouble()
    override fun weekend(at: Long) = (at / DAY + 4) % 7 in setOf(0L, 6L)
}
private const val T0 = 20_000 * DAY + 10 * HOUR

class LifeTest {
    private fun born(seed: String = "abcdefghjk") = Brain(Life(Sheet.of(seed), T0), UTC)

    @Test
    fun `la meme vie se calcule pareil d'un coup ou par petits bouts`() {
        val x = born(); val y = born()
        x.advance(T0 + 3 * DAY)
        for (i in 1..(3 * 24 * 60)) y.advance(T0 + i * MINUTE)
        assertEquals(x.life.toJson(), y.life.toJson())
    }

    @Test
    fun `elle dort la nuit et vit le jour`() {
        for (s in 0 until 40) {
            val b = born("s$s"); var night = 0; var asleep = 0; var day = 0; var awake = 0; val seen = HashSet<Activity>()
            for (i in 1..(5 * 288)) {
                b.advance(T0 + i * Brain.STEP); val h = UTC.hour(b.life.at)
                if (h > 23.5 || h < 6) { night++; if (b.asleep()) asleep++ } else if (h in 9.0..20.0) { day++; if (!b.asleep()) awake++ }
                seen += b.life.activity
            }
            assertTrue("s$s dort ${asleep * 100 / night} %", asleep > night * .85)
            assertTrue("s$s veille ${awake * 100 / day} %", awake > day * .6)
            assertTrue("s$s : $seen", seen.size >= 9)
        }
    }

    @Test
    fun `une longue absence n'est jamais un drame`() {
        val b = born(); b.advance(T0 + 60 * DAY)
        assertTrue(b.life.hunger < .8); assertTrue(b.life.longing <= .8); assertTrue(b.mood > -1)
        assertTrue(b.life.journal.size <= 60)
    }

    @Test
    fun `elle attend a l'heure habituelle`() {
        fun waiting(b: Brain): Int { var n = 0; for (d in 14..27) for (m in 0..50 step 5) { b.advance(T0 + d * DAY + 6 * HOUR + m * MINUTE + 10 * MINUTE); if (b.life.activity == Activity.WAIT) n++ }; return n }
        val used = born(); val alone = born()
        for (d in 0..13) used.visit(T0 + d * DAY + 7 * HOUR)
        assertEquals(17, used.usualHour())
        assertNull(alone.usualHour())
        val u = waiting(used); val a = waiting(alone)
        assertTrue("$u contre $a", u > 30 && a == 0)
    }

    @Test
    fun `un comportement caresse devient un tour et revient plus souvent`() {
        val b = born(); val now = T0
        b.life.activity = Activity.WANDER; b.life.until = T0 + DAY
        assertFalse(b.ask(Trick.SPIN, now))
        repeat(2) { b.did(Trick.SPIN, now); b.pet(Zone.HEAD, now + 1000) }
        assertFalse(b.life.knows(Trick.SPIN))
        b.did(Trick.SPIN, now); assertEquals(Feeling.PROUD to Trick.SPIN, b.pet(Zone.HEAD, now + 1000))
        assertTrue(b.ask(Trick.SPIN, now))
        // Trop tard : la caresse n'est plus une récompense.
        b.did(Trick.ROLL, now); b.pet(Zone.HEAD, now + 60_000); assertEquals(.0, b.life.tricks[Trick.ROLL.ordinal], .0)
        val r = Rng("essai"); val n = HashMap<Trick, Int>()
        repeat(5000) { b.whim(now, r.next(), r.next())?.let { t -> n[t] = (n[t] ?: 0) + 1 } }
        assertTrue("$n", n[Trick.SPIN]!! > 3 * n[Trick.ROLL]!!)
    }

    @Test
    fun `on finit par aimer ce qu'on mange souvent`() {
        val b = born(); val f = Food.entries.minByOrNull(b::taste)!!; val before = b.taste(f)
        repeat(10) { b.feed(f, T0) }
        assertTrue(b.taste(f) > before + 1)
    }

    @Test
    fun `elle grandit avec les jours et les moments, pas avec un seul des deux`() {
        val idle = born(); idle.advance(T0 + 40 * DAY); assertNotEquals(Stage.GROWN, idle.life.stage)
        val rushed = born(); rushed.life.moments = 1000; rushed.advance(T0 + 2 * HOUR); assertEquals(Stage.BABY, rushed.life.stage)
        val cared = born(); for (d in 0..20) { cared.life.moments += 10; cared.visit(T0 + d * DAY) }; assertEquals(Stage.GROWN, cared.life.stage)
        assertEquals(2, cared.life.journal.count { it.event == Event.STAGE })
    }

    @Test
    fun `deux soins differents donnent deux vies differentes`() {
        val x = born(); val y = born()
        for (d in 0..6) {
            val t = T0 + d * DAY + 6 * HOUR
            x.visit(t); x.hear(listOf(Topic.MUSIC), t); x.praise(Trick.DANCE)
            y.visit(t - 8 * HOUR); y.hear(listOf(Topic.SPORT), t); y.praise(Trick.JUMP)
        }
        val nx = HashMap<Activity, Int>(); val ny = HashMap<Activity, Int>()
        for (i in 1..2000) { val t = T0 + 8 * DAY + i * Brain.STEP; x.advance(t); y.advance(t); nx.merge(x.life.activity, 1, Int::plus); ny.merge(y.life.activity, 1, Int::plus) }
        assertTrue("$nx / $ny", nx[Activity.DANCE]!! > 1.4 * (ny[Activity.DANCE] ?: 0) && ny[Activity.BALL]!! > 1.15 * (nx[Activity.BALL] ?: 0))
    }

    @Test
    fun `la vie s'enregistre et se relit`() {
        val b = born(); b.visit(T0 + DAY); b.hear(listOf(Topic.SEA), T0 + DAY); b.feed(Food.SOUP, T0 + DAY); b.life.worn += Accessory.HAT
        val c = Card("zyxwvutsrq", 50, setOf(Trick.WAVE), listOf(Topic.SPACE), emptySet())
        b.met(c, Encounter(Card.of(b.life), c, 3), T0 + DAY)
        assertEquals(b.life.toJson(), Life.fromJson(b.life.toJson()).toJson())
        assertEquals(1, b.life.friends.size)
    }
}

class EncounterTest {
    private fun card(i: Int) = Card(Sheet.freshSeed(java.util.Random(i.toLong())), i % 101, Trick.entries.filter { (i shr it.ordinal) and 1 == 1 }.toSet(), Topic.entries.filter { it.ordinal % 5 == i % 5 }.take(3), if (i % 2 == 0) setOf(Accessory.HAT) else emptySet())

    @Test
    fun `une carte fait l'aller-retour et refuse ce qui est abime`() {
        for (i in 0 until 300) {
            val c = card(i); val t = c.encode()
            assertEquals(c, Card.decode(t)); assertTrue(t.length <= 50)
            assertTrue(t.all { it in "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:" })
            for (p in Card.PREFIX.length until t.length) assertNull(Card.decode(t.replaceRange(p, p + 1, if (t[p] == '0') "1" else "0")).takeIf { it == c })
        }
        for (t in listOf("", "MOFLO:", "https://exemple.fr", "MOFLO:ZZ", "MOFLO:" + "F".repeat(38))) assertNull(Card.decode(t))
    }

    @Test
    fun `les deux telephones jouent la meme scene`() {
        for (i in 0 until 200) {
            val x = Encounter(card(i), card(i + 7), 5); val y = Encounter(card(i + 7), card(i), 5)
            assertEquals(x.beats, y.beats); assertEquals(x.lessonFor(card(i)), y.lessonFor(card(i))); assertEquals(x.affinity, y.affinity, .0)
            assertTrue("${x.length}", x.length in 10.0..45.0)
        }
    }

    @Test
    fun `un tour passe d'une creature a l'autre, une fois par jour`() {
        val b = Brain(Life(Sheet.of(card(1).seed), T0), UTC); val c = card(2).copy(tricks = setOf(Trick.WAVE))
        fun meet(t: Long) = b.met(c, Encounter(Card.of(b.life), c, t / DAY), t)
        assertTrue(meet(T0)); assertTrue(b.life.knows(Trick.WAVE)); assertFalse(meet(T0 + HOUR)); assertTrue(meet(T0 + DAY)); assertEquals(2, b.life.friends.single().times)
    }

    @Test
    fun `le melange est le meme des deux cotes et ne ressemble pas a un clone`() {
        var clones = 0
        for (i in 0 until 300) {
            val x = card(i).sheet; val y = card(i + 9).sheet; val m = Encounter.blend(x, y)
            assertEquals(m, Encounter.blend(y, x)); Mesh.of(m)
            if (listOf(x, y).any { it.body == m.body && it.ears == m.ears && it.tail == m.tail && it.palette == m.palette }) clones++
        }
        assertTrue("$clones", clones < 60)
    }
}
