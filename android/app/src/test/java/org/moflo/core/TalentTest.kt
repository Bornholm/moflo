package org.moflo.core

import org.junit.Assert.*
import org.junit.Test

class TalentTest {
    private val utc = object : Clock { override fun hour(at: Long) = (at % DAY) / HOUR.toDouble(); override fun weekend(at: Long) = false }
    private val noon = 20_000 * DAY + 12 * HOUR
    private fun born(seed: String = "talents") = Brain(Life(Sheet.of(seed), noon), utc)

    @Test
    fun `une capacite vient avec les jours, pas en insistant`() {
        val b = born(); repeat(200) { b.played(Game.PASS, 1, noon) }
        assertEquals(1, b.life.rank(Talent.BALL)); assertEquals(0, b.life.rank(Talent.DRAW))
        for (d in 1..11) repeat(3) { b.played(Game.PASS, 1, noon + d * DAY) }
        assertEquals(3, b.life.rank(Talent.BALL))
        // Elle se montre palier par palier, une seule fois.
        val seen = ArrayList<Int>(); while (b.life.path.fresh() == Talent.BALL) seen += b.showed(Talent.BALL, noon)
        assertEquals(listOf(1, 2, 3), seen); assertNull(b.life.path.fresh())
        assertEquals(3, b.life.box.count { it.event == Event.TALENT })
    }

    @Test
    fun `rien ne regresse pendant une absence`() {
        val b = born(); for (d in 0..5) repeat(3) { b.hear(listOf(Topic.SEA), noon + d * DAY) }
        val before = b.life.path.practice.toList(); b.advance(noon + 90 * DAY)
        assertEquals(before, b.life.path.practice.toList())
    }

    @Test
    fun `deux vies differentes donnent deux vocations`() {
        fun raise(seed: String, care: Brain.(Long) -> Unit): Brain { val b = born(seed); for (d in 0..50) { b.life.moments += 9; b.visit(noon + d * DAY); b.care(noon + d * DAY) }; return b }
        val x = raise("un") { drew(it, it) }; val y = raise("deux") { played(Game.PASS, 2, it) }
        assertEquals(Talent.DRAW, x.life.path.calling); assertEquals(Talent.BALL, y.life.path.calling)
        assertEquals(2, x.life.bloom); assertEquals(listOf("KID", "GROWN", "1", "2"), x.life.path.feasts.map { it.arg })
        assertEquals(4, Path.BLOOMS.size)
    }

    @Test
    fun `mis au lit le soir, il dort jusqu'au matin et raconte le reve qu'on a vu`() {
        for (k in 0 until 40) {
            val b = born("dodo$k"); b.feed(Food.SOUP, noon); b.hear(listOf(Topic.SEA), noon)
            val bed = noon - 12 * HOUR + ((b.temper.bed - 1.2) * HOUR).toLong()
            b.advance(bed); assertTrue(b.tuck(bed)); val dream = b.life.dream; assertTrue(dream, dream.count { it == '+' } == 1)
            val rise = noon + 12 * HOUR + (b.temper.rise * HOUR).toLong()
            var t = bed; while (t < rise - 10 * MINUTE) { t += 10 * MINUTE; b.advance(t); assertEquals("graine $k à ${utc.hour(t)}", Activity.SLEEP, b.life.activity) }
            assertFalse(b.tell(t))
            while (b.asleep()) { t += 10 * MINUTE; b.advance(t); assertTrue(t < rise + 4 * HOUR) }
            assertEquals(dream, b.life.dream); assertTrue(b.tell(t)); assertFalse(b.tell(t)); assertEquals(dream, b.life.journal.last { it.event == Event.DREAM }.arg)
            for (l in Lang.entries) { val s = Speech(l); assertTrue(s.dreamt(dream).toList().all { it.isNotBlank() }) }
        }
    }

    @Test
    fun `en pleine forme, il ressort du lit, et sans toi il se couche seul`() {
        val b = born(); b.life.fatigue = .1; assertFalse(b.tuck(noon + HOUR))
        b.life.fatigue = .8; assertTrue(b.tuck(noon + HOUR)); assertEquals(Activity.DOZE, b.life.activity)
        b.advance(noon + 14 * HOUR); assertEquals(Activity.SLEEP, b.life.activity); assertTrue(b.life.dream.isNotEmpty())
        // Un rituel par soir, pas un moyen de gagner sa confiance.
        val at = noon + 10 * HOUR + 30 * MINUTE; val c = born(); c.advance(at); repeat(50) { c.tuck(at + it) }
        assertEquals(1, c.life.journal.count { it.event == Event.TUCKED })
    }

    @Test
    fun `il ne reclame son lit qu'une fois par soir`() {
        val b = born(); val at = noon - 12 * HOUR + ((b.temper.bed - .8) * HOUR).toLong(); b.advance(at); b.life.activity = Activity.WINDOW
        assertEquals(Idea.BED, b.idea(at, .5)); repeat(50) { assertNotEquals(Idea.BED, b.idea(at + it * MINUTE, it / 50.0)) }
    }

    @Test
    fun `il ne dessine seul que s'il sait, et une fois par jour`() {
        val b = born(); val t = noon + 2 * DAY; b.life.activity = Activity.WINDOW
        assertFalse(b.solo(t, DAY)); b.life.path.shown[Talent.DRAW.ordinal] = 2.0; assertTrue(b.solo(t, DAY)); assertFalse(b.solo(t, HOUR))
        b.drewAlone(5, t); assertFalse(b.solo(t + 5 * HOUR, 5 * HOUR)); assertEquals(listOf(5L), b.life.hung)
        for (k in 0L until 60) for (rank in 0..3) for (f in listOf(null, Sheet.of("ami$k"))) {
            val d = Artist(Sheet.of("peintre$k"), .8, listOf(Topic.entries[(k % 16).toInt()]), rank).alone(k, f)
            assertTrue(d.traces.all { it.his && it.size > 0 && it.left >= 0 && it.right <= Drawing.W && it.top >= 0 && it.bottom <= Drawing.H })
            assertEquals(d.toJson(), Drawing.fromJson(d.toJson()).toJson())
        }
    }

    @Test
    fun `une vie d'avant garde ce qu'elle a deja fait`() {
        val b = born(); repeat(9) { b.life.played[0] += 1.0 }; b.life.nick = "Zou"
        val o = org.json.JSONObject(b.life.toJson()); for (k in listOf("practice", "today", "shown", "calling", "bloom", "feasts", "solo", "tucked", "dream", "dreamNight", "dreamTold")) o.remove(k)
        val l = Life.fromJson(o.toString()); assertEquals(1, l.rank(Talent.BALL)); assertEquals("Zou", l.nick); assertTrue(l.path.feasts.isEmpty()); assertEquals("", l.dream)
        val full = born(); for (d in 0..50) { full.life.moments += 9; full.visit(noon + d * DAY); full.drew(d.toLong(), noon + d * DAY) }; full.showed(Talent.DRAW, noon)
        assertEquals(full.life.toJson(), Life.fromJson(full.life.toJson()).toJson())
    }

    @Test
    fun `le chemin a ses mots dans les trois langues`() {
        for (l in Lang.entries) { val s = Speech(l)
            for (t in Talent.entries) { assertTrue(s.name(t).isNotBlank() && s.how(t).isNotBlank()); for (r in 1..Path.RANKS) assertTrue(s.able(t, r).length > 5) }
            for (i in 1..Path.BLOOMS.size) assertTrue(s.season(i).isNotBlank())
            for (e in listOf(Memory(0, Event.TALENT, "SONG:2"), Memory(0, Event.BLOOM, "4"), Memory(0, Event.SOLO, "1"), Memory(0, Event.TUCKED, ""), Memory(0, Event.DREAM, "FOOD:SOUP+YOU:"))) assertTrue(s.note(e).isNotBlank())
        }
    }

    @Test
    fun `un reve se raconte avec ses majuscules`() {
        val l = Life(Sheet.of("reveur"), 0).apply { at = 30 * DAY; moments = 10; dream = "FOOD:MELON+TOPIC:SPACE" }
        for (g in Lang.entries) for (k in 0..20) { val t = Speech(g).line(Say.DREAM, l, null, k / 20.0).text; assertFalse(t, Regex("[.!?] \\p{Ll}").containsMatchIn(t)); assertFalse(t, '{' in t) }
    }

    // ---- La pyramide ----

    /** Ce qu'il fait quand ses besoins restent figés, sur mille choix. */
    private fun habits(set: Life.() -> Unit): Map<Activity, Int> {
        val n = HashMap<Activity, Int>()
        for (k in 0 until 1000) { val b = born("p$k"); b.life.moments = 40; b.life.set(); b.life.until = noon; b.advance(noon + Brain.STEP); n.merge(b.life.activity, 1, Int::plus) }
        return n
    }
    private val making = setOf(Activity.STUDY, Activity.DRAW, Activity.READ, Activity.BLOCKS, Activity.GARDEN)

    @Test
    fun `il ne cree que lorsque le reste va bien`() {
        fun share(set: Life.() -> Unit) = habits(set).filterKeys { it in making }.values.sum()
        val well = share { hunger = .1; fatigue = .1; longing = .1; pride = .9; trust = .8 }
        val alone = share { hunger = .1; fatigue = .1; longing = .8; pride = .5; trust = .8 }
        val starving = share { hunger = .78; fatigue = .1; longing = .1; pride = .9; trust = .8 }
        assertTrue("$well / $alone / $starving", well > 1.3 * alone && alone > 1.2 * starving && starving > 30)
        val missing = habits { longing = .8; hunger = .1 }; val loved = habits { longing = .1; hunger = .1 }
        assertTrue("$missing", (missing[Activity.CHERISH] ?: 0) > 40 && (loved[Activity.CHERISH] ?: 0) == 0)
    }

    @Test
    fun `ses besoins se nomment dans l'ordre de la pyramide`() {
        val b = born(); val l = b.life
        l.hunger = .7; l.fatigue = .7; l.longing = .7; l.pride = .2; l.trust = .1; val seen = arrayListOf(b.need)
        l.hunger = .1; seen += b.need; l.fatigue = .1; seen += b.need; l.trust = .5; seen += b.need; l.longing = .1; seen += b.need; l.pride = .8; seen += b.need
        assertEquals(Need.entries, seen); for (g in Lang.entries) for (n in Need.entries) assertTrue(Speech(g).need(n).isNotBlank())
    }

    @Test
    fun `sa journee est variee, meme seul`() {
        for (k in 0 until 12) { val b = born("varie$k"); b.life.moments = 40; val seen = HashSet<Activity>(); var t = noon
            repeat(5 * 288) { t += Brain.STEP; b.advance(t); seen += b.life.activity }
            assertTrue("$k $seen", seen.size >= 11); assertTrue(b.life.plant <= 6) }
        val b = born(); assertTrue(b.water(noon)); assertFalse(b.water(noon + HOUR)); for (d in 1..18) b.water(noon + d * DAY); assertEquals(4, b.life.leaves)
        for (g in Lang.entries) for (i in 1..4) assertTrue(Speech(g).note(Memory(0, Event.PLANT, "$i")).isNotBlank())
    }
}
