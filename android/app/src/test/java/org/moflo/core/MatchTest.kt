package org.moflo.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class MatchTest {
    /** Une grille écrite à la main, sans aucune ligne ; [set] y pose des pièces. */
    private fun board(vararg set: Pair<Int, Int>) = Board(6, IntArray(Board.N) { piece((it % 7 + 2 * (it / 7)) % 6) }).also { b -> set.forEach { (i, p) -> b.cells[i] = p } }
    private fun at(r: Int, c: Int) = r * Board.SIDE + c
    private fun game(r: Rules, x: Double, y: Double, seed: Long): Duel {
        val rnd = Random(seed); val d = Duel(r, rnd); val m = listOf(Mind(x, rnd), Mind(y, rnd)); var n = 0
        while (!d.over) { assertTrue(n++ < 300); val c = m[d.turn].choose(d); if (c.power != null) d.use(c.power, c.a) else assertNotNull(d.play(c.a, c.b)) }
        return d
    }

    @Test
    fun `une grille neuve n'a pas de ligne et laisse le choix`() {
        for (s in 0L..40) { val b = Board.deal(6, Random(s)); assertTrue(b.moves().size >= 4); assertTrue(b.hitless()) }
    }
    private fun Board.hitless() = (0 until Board.N).none { i -> val k = kindOf(cells[i]); i % 7 < 5 && kindOf(cells[i + 1]) == k && kindOf(cells[i + 2]) == k || i < 35 && kindOf(cells[i + 7]) == k && kindOf(cells[i + 14]) == k }

    @Test
    fun `apres chaque coup la grille est pleine, calme et jouable, et chaque chute s'explique`() {
        val rules = Rules(Goal.POINTS, twice = .05, thorn = .05, ice = .05)
        for (seed in 0L..15) {
            val r = Random(seed); val b = Board.deal(6, r, rules::spice)
            repeat(25) {
                val m = b.moves(); val (x, y) = m[r.nextInt(m.size)]; val was = b.cells.copyOf()
                val steps = b.play(x, y, r)!!
                assertTrue(b.cells.all { it >= 0 }); assertTrue(b.hitless()); assertTrue(b.moves().isNotEmpty())
                // On rejoue les étapes à partir de l'ancienne grille : elles doivent mener à la nouvelle.
                val t = was[x]; was[x] = was[y]; was[y] = t; var g = was
                for (s in steps) {
                    if (!s.mixed) { s.cleared.forEachIndexed { n, i -> if (extraOf(g[i]) != Extra.RAINBOW) assertEquals(g[i], s.before[n]) }; for (i in s.cleared) g[i] = HOLE; for ((i, p) in s.born) g[i] = p
                        g = IntArray(Board.N) { i -> if (s.from[i] >= 0) g[s.from[i]].also { v -> assertEquals(s.after[i], v) } else s.after[i] } } else g = s.after.copyOf()
                }
                assertArrayEquals(b.cells, g)
            }
        }
    }

    @Test
    fun `quatre font une ligne, un T une bombe, cinq un arc-en-ciel`() {
        fun born(vararg set: Pair<Int, Int>, a: Int, b: Int) = board(*set).play(a, b, null)!!.first().born.values.map(::extraOf)
        val k = piece(5)
        fun row(vararg c: Int) = c.map { at(3, it) to k }.toTypedArray()
        val p = { c: Int -> at(2, c) to k }
        // Le reste de la rangée ne doit pas prolonger la ligne.
        val stop = at(3, 0) to piece(4)
        assertEquals(listOf(Extra.ROW), born(stop, *row(1, 2, 4), at(3, 3) to piece(4), at(3, 5) to piece(4), p(3), a = at(2, 3), b = at(3, 3)))
        assertEquals(listOf(Extra.RAINBOW), born(stop, *row(1, 2, 4, 5), at(3, 3) to piece(4), at(3, 6) to piece(4), p(3), a = at(2, 3), b = at(3, 3)))
        assertEquals(listOf(Extra.BOMB), born(stop, *row(1, 2), at(3, 3) to piece(4), at(3, 4) to piece(4), at(4, 3) to k, at(5, 3) to k, at(6, 3) to piece(4), p(3), a = at(2, 3), b = at(3, 3)))
    }

    @Test
    fun `les explosions s'entrainent, l'arc-en-ciel vide sa couleur, la glace tient`() {
        val k = piece(5)
        val b = board(at(3, 0) to piece(4), at(3, 1) to piece(5, Extra.ROW), at(3, 2) to k, at(3, 3) to piece(4), at(3, 4) to piece(4), at(3, 6) to piece(1, Extra.COLUMN), at(2, 3) to k)
        val gone = b.play(at(2, 3), at(3, 3), null)!!.first().cleared.toSet()
        assertTrue((0..6).all { at(3, it) in gone }); assertTrue((0..6).all { at(it, 6) in gone })
        val r = board(at(3, 3) to piece(7, Extra.RAINBOW)); val kind = kindOf(r.cells[at(3, 4)]); val many = r.cells.count { kindOf(it) == kind }
        assertEquals(many + 1, r.play(at(3, 3), at(3, 4), null)!!.first().cleared.size)
        val ice = board(at(3, 1) to k, at(3, 2) to k, at(3, 3) to piece(4), at(2, 3) to piece(5, Extra.ICE)); assertNull(ice.play(at(2, 3), at(3, 3), null))
        assertNull(Board(6, IntArray(Board.N) { piece(it % 6) }).play(6, 7, null))
    }

    @Test
    fun `un coup nul ne coute pas le tour, et chacun joue autant`() {
        val d = Duel(Rules(Goal.POINTS), Random(4)); val bad = (0 until 48).first { it % 7 < 6 && !d.board.works(it, it + 1) }
        assertNull(d.play(bad, bad + 1)); assertEquals(0, d.turn)
        for (g in Goal.entries) { val r = Rules(g, twice = .04, ice = .03, thorn = .03, powers = Power.entries); for (s in 0L..12) { val e = game(r, .5, .5, s); assertTrue(e.score.all { it >= 0 }); if (g == Goal.PAINT) assertTrue(e.score.sum() <= Board.N); assertEquals(r.first, e.turn) } }
    }

    @Test
    fun `bonus et malus comptent`() {
        fun step(vararg p: Int) = Step(IntArray(p.size) { it }, p, emptyList(), emptyMap(), IntArray(0), IntArray(0))
        val o = IntArray(Board.N) { -1 }; val h = piece(0)
        assertEquals(3, Duel.gain(Goal.POINTS, step(h, h, h), 0, 0, o, false)); assertEquals(6, Duel.gain(Goal.POINTS, step(h, h, h), 1, 0, o, false))
        assertEquals(6, Duel.gain(Goal.POINTS, step(h, h, piece(0, Extra.TWICE)), 0, 0, o, false)); assertEquals(0, Duel.gain(Goal.POINTS, step(h, h, piece(0, Extra.THORN)), 0, 0, o, false))
        assertEquals(2, Duel.gain(Goal.POINTS, step(h, h, h), 0, 0, o, true)); assertEquals(0, Duel.gain(Goal.COLLECT, step(h, h, h), 0, 1, o, false))
        assertEquals(3, Duel.gain(Goal.PAINT, step(h, h, h), 0, 0, o, false)); assertEquals(0, o[0])
        Duel.gain(Goal.PAINT, step(h, h, piece(0, Extra.THORN)), 0, 0, o, false); assertEquals(1, o[2]); assertEquals(1, o[9])
    }

    @Test
    fun `plus fort, il gagne plus souvent`() {
        for (g in Goal.entries) { val r = Rules(g, twice = .035); var w = .0; for (s in 0L until 160) w += if (s % 2 == 0L) game(r, .8, .1, s).result else 1 - game(r, .1, .8, s).result; assertTrue("$g $w", w > 160 * .68) }
    }

    /** Un enfant de force constante joue quarante parties. Rend sa part de victoires des vingt dernières. */
    private fun career(age: Double, strength: Double, seed: Long): Pair<Double, Duels> {
        val l = Duels(); var w = .0
        for (i in 0 until 40) { val f = l.foe(age); val d = game(l.rules(age), strength, Duels.strength(f), seed * 1000 + i); l.record(d.result, f); if (i >= 20) w += d.result / 20 }
        return w to l
    }

    @Test
    fun `il s'adapte au niveau du joueur`() {
        for ((age, s) in listOf(.1 to -.1, .1 to .7, .6 to .2, 1.0 to .5, 1.0 to .8)) {
            val all = (0L until 20).map { career(age, s, it) }; val w = all.map { it.first }.average()
            println("âge $age, joueur $s : gagne %.2f, niveau %.0f, rang %.1f".format(w, all.map { it.second.rating }.average(), all.map { it.second.rank.ordinal }.average()))
            assertTrue("âge $age joueur $s : $w", w in .45..(if (age < .2) .85 else .75))
        }
    }

    @Test
    fun `sa force suit l'age et les victoires, et le rang ne redescend pas`() {
        val l = Duels(); l.rating = 900.0; assertTrue(l.foe(.1) < l.foe(.5) && l.foe(.5) < l.foe(1.0)); l.rating = 1400.0; val before = l.foe(.3); l.wins = 10; assertTrue(l.foe(.3) > before)
        val d = Duels(); repeat(12) { d.record(1.0, 700.0) }; val top = d.rank; assertTrue(top > Rank.SEED); repeat(20) { d.record(.0, 500.0) }; assertEquals(top, d.rank); assertTrue(d.rating < d.peak)
        // Les nouveautés arrivent une à une.
        assertEquals(Goal.POINTS, Duels().rules(.5).goal); assertEquals(1, Duels().rules(.5).powers.size); assertEquals(3, Duels().also { it.wins = 9 }.rules(.5).powers.size)
    }

    @Test
    fun `le palmares se garde, et un rang devient un souvenir`() {
        val b = Brain(Life(Sheet.of("duel22"), 0)); var up: Rank? = null; repeat(4) { b.duelled(1.0, 650.0, HOUR)?.let { up = it } }
        assertNotNull(up); assertTrue(b.life.box.any { it.event == Event.RECORD && it.arg == "MATCH:$up" })
        val back = Life.fromJson(b.life.toJson()); assertEquals(4, back.duels.wins); assertEquals(b.life.duels.rating, back.duels.rating, 1e-9); assertEquals(4.0, back.played[Game.MATCH.ordinal], .0)
        for (g in Lang.entries) { assertTrue(Speech(g).note(b.life.journal.last { it.event == Event.RECORD }).contains(Speech(g).name(up!!))); for (r in Retort.entries) assertTrue(Speech(g).retort(r, b.life, .99).text.isNotBlank()) }
    }
}
