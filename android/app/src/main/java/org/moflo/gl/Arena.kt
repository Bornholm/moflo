package org.moflo.gl

import org.moflo.app.Home
import org.moflo.core.*
import kotlin.math.abs
import kotlin.math.min

/** Un mini-jeu, dans la même chambre. Une partie par scène : rejouer appelle [restart]. */
class Arena(private val home: Home, private val game: Game, cue: (Cue) -> Unit) : Scene(cue) {
    private class Self(val sheet: Sheet, val growth: Growth, val worn: Set<Accessory>, val emblem: Topic?, val mood: Double, val skill: Double, val known: List<Trick>, val topics: List<Topic>)

    private val self = home.ask { begin(System.currentTimeMillis()); Self(life.sheet, life.growth, life.worn.toSet(), life.interests.firstOrNull().takeIf { life.stage == Stage.GROWN }, mood, skill(game), life.known, life.interests) }!!
    private var actor = Actor(self.sheet)
    private var body: Gl.Body? = null
    private var toy: Gl.Solid? = null
    private var crates: List<Gl.Solid> = emptyList()
    private val ball = Ball()
    private var pass: PassGame? = null
    private var boxes: BoxGame? = null
    private var echo: EchoGame? = null

    /** Largeur et hauteur d'un carton : assez pour la cacher, même grande. */
    private var wide = 1.4; private var tall = 1.6

    override val rate = 30
    /** Les gestes du jeu, dans l'ordre des boutons. */
    val moves get() = (known + listOf(Trick.JUMP, Trick.SPIN, Trick.WAVE, Trick.ROLL)).distinct().take(4).sorted()
    private val known = self.known

    override fun start(gl: Gl) {
        val b = gl.Body(self.sheet, self.growth, self.worn, self.emblem); body = b
        toy = gl.Solid(Mesh.ball(intArrayOf(0xFF7D6B, 0xFFFAF0, 0xFF7D6B, 0xFFD166), Ball.RADIUS))
        wide = 1.05 + .5 * self.growth.size; tall = b.height * .98
        // Trois teintes proches : on les distingue à l'arrêt, le jeu est de suivre le mouvement.
        if (game == Game.BOXES) crates = List(3) { gl.Solid(Mesh.box(wide, tall, wide * .7, 0xD9A66B, 0xFFE3B0)) }
        if (pass == null && boxes == null && echo == null) restart()
    }

    override fun resize(gl: Gl, w: Int, h: Int) {
        frame = if (game == Game.BOXES) Frame(w, h, min(w / (3 * wide + .75).toFloat(), h / 6.2f)) else Frame(w, h)
        gl.background(Decor.room(frame, Clock.LOCAL.hour(System.currentTimeMillis()), self.topics))
    }

    override fun stop() { body = null; toy = null; crates = emptyList() }

    /** À appeler sur le fil du rendu. */
    fun restart() {
        val b = body ?: return
        val a = Actor(self.sheet, random); actor = a
        a.mood = self.mood.coerceAtLeast(.4)
        a.emit = { p -> val (x, y) = over(a, b); puff(p, x, y) }
        fun won(n: Int) { tell(Cue.Score(n)); if (n % 5 == 0) many(Puff.STAR, 8) else many(Puff.HEART, 1) }
        when (game) {
            Game.PASS -> pass = PassGame(a, ball, b.height.toDouble(), b.growth.size, self.skill, random).also { g ->
                g.rally.onHit = { tell(Cue.Kick(it == Clip.HEADER)) }; g.rally.onMiss = { tell(Cue.Missed); many(Puff.DROP, 1) }
                g.onScore = { tell(Cue.Kick(true)); tell(Cue.Score(it)); if (it % 5 == 0) many(Puff.STAR, 8) }; g.onOver = { tell(Cue.Over) }
            }
            Game.BOXES -> boxes = BoxGame(a, wide + .12, random).also { g -> g.onScore = ::won; g.onOver = { tell(Cue.Over) }; g.onTurn = { tell(Cue.Turn(it)) }; g.onMove = { tell(Cue.Knock) } }
            Game.ECHO -> echo = EchoGame(a, known, random).also { g -> g.onScore = ::won; g.onOver = { tell(Cue.Over) }; g.onTurn = { tell(Cue.Turn(it)) }; g.onMove = { tell(Cue.Move(it)) } }
        }
        repeat(20) { a.update(.033) }
    }

    /** La fin : fière d'un record, sinon juste contente d'avoir joué. */
    fun cheer(record: Boolean) { if (record) { many(Puff.STAR, 10); actor.play(Clip.JUMP); actor.play(Clip.SPIN) } else actor.play(Clip.NOD) }

    fun press(i: Int) { echo?.press(i) }

    private fun many(p: Puff, n: Int) { val (x, y) = over(actor, body ?: return); repeat(n) { puff(p, x, y) } }

    override fun frame(gl: Gl, dt: Double) {
        time += dt
        gl.begin()
        val a = actor; val b = body ?: return
        when (game) {
            Game.PASS -> {
                pass?.step(dt)
                if (ball.depth > a.pose.depth) { ball(gl, toy!!, ball); actor(gl, a, b, dt, 0f) } else { actor(gl, a, b, dt, 0f); ball(gl, toy!!, ball) }
            }
            Game.ECHO -> { echo?.step(dt); actor(gl, a, b, dt, 0f) }
            Game.BOXES -> boxes?.let { g ->
                g.step(dt)
                val order = g.boxes.indices.sortedByDescending { g.boxes[it].depth }
                // Dessous d'abord : la créature n'existe à l'écran que si son carton se soulève.
                if (g.covered) { a.update(dt); follow(a, b, dt) } else actor(gl, a, b, dt, 0f)
                for (i in order) {
                    val c = g.boxes[i]; if (c.lift >= BoxGame.HIGH) continue
                    val x = frame.x(c.x); val y = frame.ground(c.depth); val s = frame.unit * frame.scale(c.depth)
                    val far = min(1f, c.lift.toFloat() / 3)
                    gl.shadow(x, y, s * wide.toFloat() * 1.35f * (1 - .4f * far), .4f - .3f * far)
                    crates[i].draw(x, y - s * c.lift.toFloat(), s, 0f, Math.toDegrees(c.tilt).toFloat(), 0f, pitch = 7.4f)
                }
            }
        }
        bits(gl, dt)
    }

    fun touch(what: Touch, fx: Double, fy: Double) {
        if (what != Touch.DOWN) return
        val x = fx * frame.w; val y = fy * frame.h
        pass?.let { g ->
            val u = frame.unit * frame.scale(ball.depth)
            g.tap((x - frame.x(ball.x)) / u, (y - frame.ground(ball.depth)) / u + Ball.RADIUS + ball.y)
        }
        boxes?.let { g ->
            g.boxes.indices.firstOrNull { i -> val c = g.boxes[i]; val u = frame.unit * frame.scale(c.depth); abs(x - frame.x(c.x)) < u * wide * .54 && (frame.ground(c.depth) - y) / u in -.3..tall + .3 }?.let(g::pick)
        }
    }
}
