package org.moflo.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class PlayTest {
    private fun rnd(k: Int) = java.util.Random(k.toLong())

    @Test
    fun `une cloche arrive ou elle vise`() {
        for (g in listOf(6.0, 7.5, 14.0)) {
            val b = Ball().apply { gravity = g; x = -.5; depth = .3; y = 1.8 }
            val t = b.lob(.7, .0, 3.0, .6); b.update(t)
            assertEquals(.7, b.x, .02); assertEquals(.0, b.depth, .02); assertEquals(.6, b.y, .05)
        }
    }

    /** À chaque frappe, la balle est au contact : jamais poussée à distance. */
    @Test
    fun `elle touche vraiment la balle, a toute cadence`() {
        for (fps in listOf(14.0, 24.0, 30.0, 60.0)) for (k in 0 until 12) {
            val a = Actor(Sheet.of("graine$k"), rnd(k)); val ball = Ball(); a.place(.0, .3)
            val head = 1.3 + k * .07; val r = Rally(a, ball, head, .6 + k * .03, rnd(k)); r.solo = true
            var heads = 0; var kicks = 0; var turn = 0
            var before = .0 to .0
            r.target = { if (++turn % 4 == 0) Aim(.9, .1, 1.2) else Aim((turn % 3 - 1) * .5, .3, head + 1.3, head + Actor.HEADER_LIFT) }
            r.onHit = { c ->
                if (c == Clip.HEADER) { heads++; assertTrue("tête à $fps : ${before.first - a.pose.x}, ${before.second - head}", abs(before.first - a.pose.x) < .3 && abs(before.second - head - Actor.HEADER_LIFT) < .45) }
                else { kicks++; assertTrue("patte à $fps", abs(abs(before.first - a.pose.x) - r.foot) < .36 && before.second < .6) }
            }
            ball.x = 1.2; ball.depth = .1; ball.toss(-.8, 2.0, .1)
            for (i in 0 until (40 * fps).toInt()) { ball.update(1 / fps); before = ball.x to ball.y; r.step(1 / fps); a.update(1 / fps) }
            assertTrue("$fps/$k : $heads têtes, $kicks pattes", heads >= 6 && kicks >= 3)
        }
    }

    /** Aucun saut d'une image à l'autre, quels que soient les enchaînements. */
    @Test
    fun `les mouvements s'enchainent sans a-coup`() {
        for (k in 0 until 6) for (c in Clip.entries) {
            val a = Actor(Sheet.of("graine$k"), rnd(k)); a.place(.0, .3)
            repeat(20) { a.update(1 / 60.0) }
            fun shot() = a.pose.let { doubleArrayOf(it.lift, it.roll, it.x, *it.legs) }
            var last = shot()
            for (i in 0 until 400) {
                if (i == 5) a.now(c); if (i == 45) a.now(Clip.entries[(c.ordinal + k) % Clip.entries.size]); if (i == 300) a.goTo(.8, .8, 2.0)
                a.update(1 / 60.0)
                val s = shot()
                // Un tour complet ramène au même point.
                s.indices.forEach { j -> var d = abs(s[j] - last[j]); if (j == 1) d = minOf(d, abs(d - 2 * Math.PI)); assertTrue("$c image $i, valeur $j : $d", d < .34) }
                last = s
            }
        }
    }

    @Test
    fun `les passes s'enchainent puis la balle tombe`() {
        for (k in 0 until 20) {
            val a = Actor(Sheet.of("graine$k"), rnd(k)); val ball = Ball()
            val g = PassGame(a, ball, 1.5, .8, .75, rnd(k)); var ended = 0; g.onOver = { ended++ }
            var t = .0; var quiet = .0; var seen = 0
            while (g.score < 25 && t < 200) {
                g.step(1 / 30.0); a.update(1 / 30.0); t += 1 / 30.0; quiet += 1 / 30.0
                if (g.yours && ball.vy < 0 && ball.y < 1.2) assertTrue(g.tap(.1, .0))
                if (g.score != seen) { seen = g.score; quiet = .0 }
                assertTrue("partie $k bloquée à ${g.score}", quiet < 12)
            }
            assertEquals(25, g.score); assertFalse(g.over)
            repeat(600) { g.step(1 / 30.0); a.update(1 / 30.0) }
            assertTrue(g.over); assertEquals(1, ended)
            // Sans une seule passe, la partie attend.
            val lazy = PassGame(Actor(Sheet.of("graine$k"), rnd(k)).also { me -> repeat(5) { me.update(.03) } }, Ball(), 1.5, .8, 1.0, rnd(k))
            repeat(900) { lazy.step(1 / 30.0) }; assertFalse(lazy.over)
        }
    }

    @Test
    fun `un carton la cache toujours, et un seul`() {
        for (k in 0 until 20) {
            val a = Actor(Sheet.of("graine$k"), rnd(k)); val g = BoxGame(a, 1.4, rnd(k)); var over = 0; g.onOver = { over++ }
            fun until(s: BoxGame.Step) { var n = 0; while (g.step != s) { g.step(1 / 30.0); a.update(1 / 30.0); assertTrue("bloqué avant $s", n++ < 1500) } }
            repeat(5) {
                until(BoxGame.Step.PICK)
                assertEquals(listOf(-1.4, .0, 1.4), g.boxes.map { it.x }.sorted().map { Math.round(it * 1000) / 1000.0 })
                g.pick(g.hidden); assertEquals(it + 1, g.score)
                assertEquals(g.boxes[g.hidden].x, a.pose.x, .01)
            }
            until(BoxGame.Step.PICK); g.pick((g.hidden + 1) % 3); until(BoxGame.Step.OVER)
            assertEquals(5, g.score); assertEquals(1, over)
        }
    }

    @Test
    fun `la suite s'allonge d'un geste par tour`() {
        val a = Actor(Sheet.of("graine1"), rnd(1)); val g = EchoGame(a, listOf(Trick.DANCE), rnd(1))
        assertTrue(Trick.DANCE in g.moves && g.moves.size == 4)
        fun turn() { var n = 0; while (!g.yours) { g.step(1 / 30.0); a.update(1 / 30.0); assertTrue(n++ < 3000) } }
        for (n in 1..8) { turn(); g.press(-1 + 1 + g.expected[0]).also { _ -> }; g.expected.toList().drop(1).take(n - 1).forEach(g::press); assertEquals(n, g.score) }
        turn(); g.press((g.expected[0] + 1) % 4); assertTrue(g.over); assertEquals(8, g.score)
    }

    @Test
    fun `les records se gardent et il progresse`() {
        val life = Life(Sheet.of("graine1"), 0); val b = Brain(life)
        val before = b.skill(Game.PASS)
        assertTrue(b.played(Game.PASS, 7, HOUR)); assertFalse(b.played(Game.PASS, 5, HOUR))
        assertTrue(b.skill(Game.PASS) > before)
        val back = Life.fromJson(life.toJson())
        assertEquals(7.0, back.best[Game.PASS.ordinal], .0); assertEquals(2.0, back.played[Game.PASS.ordinal], .0)
        for (l in Lang.entries) assertTrue(Speech(l).note(life.journal.last()).contains("7"))
    }
}
