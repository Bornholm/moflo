package org.moflo.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ArtTest {
    private val now = 20_000 * DAY
    private val noon = object : Clock { override fun hour(at: Long) = 12.0; override fun weekend(at: Long) = false }
    private fun trace(vararg p: Int) = Trace(0x222A5C, 14, p)
    private fun circle(cx: Int, cy: Int, r: Int, turns: Double = 1.0) = trace(*(0..30).flatMap { val a = it * 2 * PI * turns / 30; listOf((cx + r * cos(a)).toInt(), (cy + r * sin(a)).toInt()) }.toIntArray())
    private fun line(x0: Int, y0: Int, x1: Int, y1: Int) = trace(*(0..12).flatMap { listOf(x0 + (x1 - x0) * it / 12, y0 + (y1 - y0) * it / 12) }.toIntArray())
    private fun artist(seed: String = "abcdefghjk", age: Double = 1.0) = Artist(Sheet.of(seed), age, listOf(Topic.SPACE))
    private fun Artist.kind(vararg t: Trace) = reply(t.toList(), t.toList()).kind

    @Test
    fun `il repond a ce qu'on trace`() {
        assertEquals(Artist.Kind.FACE, artist().kind(circle(500, 400, 150)))
        assertEquals(Artist.Kind.JOIN, artist().kind(trace(100, 100), trace(300, 120), trace(200, 400)))
        assertEquals(Artist.Kind.WALKER, artist().kind(line(100, 500, 800, 520)))
        assertEquals(Artist.Kind.FLOWER, artist().kind(line(500, 700, 520, 300)))
        assertEquals(Artist.Kind.MOTIF, artist().kind(line(100, 100, 180, 160)))
        // Pas deux fois de suite la même idée sur une simple ligne.
        val a = artist(); assertNotEquals(a.kind(line(100, 500, 800, 520)), a.kind(line(100, 600, 800, 620)))
    }

    @Test
    fun `ses lignes passent par les points poses`() {
        val dots = listOf(trace(100, 100), trace(300, 120), trace(200, 400)); val t = artist().reply(dots, dots).traces[0]
        for (d in dots) assertTrue((0 until t.size).any { t.x(it) == d.x(0) && t.y(it) == d.y(0) })
    }

    @Test
    fun `un gribouillage n'est pas un visage`() {
        assertTrue(circle(500, 400, 150).closed)
        assertFalse(line(100, 100, 800, 100).closed)
        assertFalse(circle(500, 400, 30).closed)
        // Des allers et retours serrés, revenus au départ.
        assertFalse(trace(*(0..40).flatMap { listOf(if (it % 2 == 0) 200 else 500, 300 + (if (it <= 20) it else 40 - it) * 6) }.toIntArray()).closed)
    }

    @Test
    fun `ses traits restent sur la feuille, quoi qu'on dessine`() {
        val r = java.util.Random(4)
        for (k in 0 until 400) {
            val a = Artist(Sheet.of("graine$k".filter { it in Sheet.SEED_ALPHABET }.padEnd(Sheet.SEED_LENGTH, 'a').take(Sheet.SEED_LENGTH)), r.nextDouble(), listOf(Topic.entries[k % 16]))
            val all = ArrayList<Trace>()
            repeat(4) {
                val fresh = List(1 + r.nextInt(3)) { when (r.nextInt(4)) { 0 -> circle(r.nextInt(1000), r.nextInt(750), 10 + r.nextInt(300)); 1 -> trace(r.nextInt(1000), r.nextInt(750)); 2 -> line(r.nextInt(1000), r.nextInt(750), r.nextInt(1000), r.nextInt(750)); else -> trace(*IntArray(2 * (1 + r.nextInt(30))) { r.nextInt(750) }) } }
                all += fresh
                val back = a.reply(all, fresh).traces
                assertTrue(back.isNotEmpty())
                for (t in back + a.sign()) { assertTrue(t.his); for (i in 0 until t.size) assertTrue(t.x(i) in 0..Drawing.W && t.y(i) in 0..Drawing.H) }
                all += back
            }
        }
    }

    @Test
    fun `un dessin se relit tel quel`() {
        val d = Drawing(listOf(circle(500, 300, 100)) + artist().sign())
        val e = Drawing.fromJson(d.toJson())
        assertEquals(d.toJson(), e.toJson()); assertEquals(d.traces.size, e.traces.size); assertTrue(e.traces.last().his); assertFalse(e.traces[0].his)
    }

    @Test
    fun `la boite garde les premieres fois et le dernier record`() {
        val b = Brain(Life(Sheet.of("abcdefghjk"), now), noon); val l = b.life
        l.remember(Event.BORN); l.worn += Accessory.HAT
        b.accept(Gift.KEY, now + 5); b.accept(Gift.KEY, now + 9); b.played(Game.PASS, 4, now + 10); b.played(Game.PASS, 9, now + 20); l.remember(Event.DID, Activity.SING.name)
        assertEquals(listOf("BORN:", "GIFT:KEY", "RECORD:PASS"), l.box.map { it.key })
        assertEquals("PASS:9", l.box.last().arg); assertEquals(now + 5, l.box[1].at); assertEquals(setOf(Accessory.HAT), l.box[1].worn)
        // Le carnet oublie, pas la boîte.
        repeat(200) { l.remember(Event.TOPIC, Topic.SEA.name) }
        val again = Life.fromJson(l.toJson())
        assertEquals(l.box, again.box)
    }

    @Test
    fun `une vie d'avant retrouve ses souvenirs`() {
        val l = Life(Sheet.of("abcdefghjk"), now); l.at = now + 10 * DAY; l.moments = 100
        l.journal += Memory(now + 5 * DAY, Event.TRICK, Trick.SPIN.name)
        val o = org.json.JSONObject(l.toJson()); for (k in listOf("box", "nick", "dear", "hung")) o.remove(k)
        val e = Life.fromJson(o.toString())
        assertEquals(listOf(Event.BORN, Event.TRICK), e.box.map { it.event })
        assertEquals(e.age / 2, e.box[1].age, 1e-9); assertEquals(-1, e.dear); assertEquals(e.sheet.name, e.called)
    }

    @Test
    fun `les surnoms`() {
        val b = Brain(Life(Sheet.of("abcdefghjk"), now), noon); val l = b.life
        assertTrue(b.nickname("  Pépou\n{x}🙂 le très grand ", now)); assertEquals("Pépoux le tr", l.nick); assertEquals(l.nick, l.called)
        assertFalse(b.nickname("Pépoux le tr", now)); assertTrue(b.nickname("", now)); assertEquals(l.sheet.name, l.called)
        assertFalse(b.nickname(l.sheet.name.lowercase(), now))
        l.topics[Topic.SPACE.ordinal] = 5.0; b.baptize(now); assertEquals(2, l.dear)
        val seen = (0 until Brain.DEARS).map { b.baptize(now, true); l.dear }; assertEquals(Brain.DEARS, seen.toSet().size)
        assertEquals(1, l.box.count { it.event == Event.DEAR })
        l.moments = 400; l.at = now + 40 * DAY; b.nickname("Zou", now)
        for (g in Lang.entries) { assertTrue("Zou" in Speech(g).line(Say.NICKED, l, null, .1).text); assertTrue(Speech(g).dear(l.dear) in Speech(g).line(Say.DEAR, l, null, .1).text) }
        assertEquals("Zou", Life.fromJson(l.toJson()).called)
    }

    @Test
    fun `deux dessins au mur, les derniers`() {
        val b = Brain(Life(Sheet.of("abcdefghjk"), now), noon)
        for (i in 1L..3) b.drew(i, now + i)
        assertEquals(listOf(2L, 3L), b.life.hung); b.life.hang(1); assertEquals(listOf(3L, 1L), b.life.hung)
        assertEquals(3, b.life.box.count { it.event == Event.DRAWING }); assertEquals(b.life.hung, Life.fromJson(b.life.toJson()).hung)
    }
}
