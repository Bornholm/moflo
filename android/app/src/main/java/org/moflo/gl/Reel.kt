package org.moflo.gl

import org.moflo.app.Home
import org.moflo.core.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Pendant le dessin à deux : il regarde le crayon, puis tient le sien. */
class Easel(private val home: Home, cue: (Cue) -> Unit) : Scene(cue) {
    private class Self(val sheet: Sheet, val growth: Growth, val worn: Set<Accessory>, val emblem: Topic?, val bloom: Int, val calling: Talent?, val mood: Double)

    private val self = home.ask { begin(System.currentTimeMillis()); Self(life.sheet, life.growth, life.worn.toSet(), life.interests.firstOrNull().takeIf { life.stage == Stage.GROWN }, life.path.bloom, life.path.calling, mood) }!!
    private val actor = Actor(self.sheet)
    private var body: Gl.Body? = null
    override val rate = 30

    /** Où est le crayon, de -1 à 1 sur la largeur de la feuille. Nul : il te regarde. */
    @Volatile var pencil: Double? = null
    /** C'est lui qui dessine. */
    @Volatile var busy = false
    private var nodAt = 4.0

    override fun start(gl: Gl) {
        val b = gl.Body(self.sheet, self.growth, self.worn, self.emblem, self.bloom, self.calling); body = b
        actor.place(.0, .32); actor.facing = -.12; actor.mood = self.mood.coerceAtLeast(.3)
        actor.emit = { p -> val (x, y) = over(actor, b); puff(p, x, y) }
        repeat(20) { actor.update(.033) }
        actor.noise = { tell(Cue.Heard(it)) }
    }
    override fun stop() { body = null }
    override fun resize(gl: Gl, w: Int, h: Int) { frame = Frame(w, h); zoom = if (h < w * 1.95f) .6f else .82f; gl.background(Decor.corner(frame, Clock.LOCAL.hour(System.currentTimeMillis()))) }

    override fun frame(gl: Gl, dt: Double) {
        time += dt
        val a = actor; val b = body ?: return
        val p = pencil
        a.watch = if (p != null) p.coerceIn(-1.0, 1.0) to -1.0 else .0 to .1
        if (busy) { if (a.clip != Clip.SCRIBBLE) a.now(Clip.SCRIBBLE) } else if (a.clip == Clip.SCRIBBLE) a.hush()
        if (!busy && p == null && a.idle && time > nodAt) { nodAt = time + 5 + random.nextDouble() * 4; a.play(if (random.nextBoolean()) Clip.TILT else Clip.PEEK) }
        gl.begin(); actor(gl, a, b, dt, 0f); bits(gl, dt)
    }

    /** À poster sur le fil du rendu. */
    fun cheer(big: Boolean) { val b = body ?: return; val (x, y) = over(actor, b); repeat(if (big) 8 else 2) { puff(if (big) Puff.STAR else Puff.HEART, x, y) }; actor.play(if (big) Clip.JUMP else Clip.NOD) }
}

/** Une photo qui bouge : un souvenir rejoué, avec sa taille et ses habits d'alors. */
class Reel(private val home: Home, cue: (Cue) -> Unit) : Scene(cue) {
    private class Self(val sheet: Sheet, val topics: List<Topic>, val salute: List<Stroke>, val calling: Talent?)
    private val self = home.ask { Self(life.sheet, life.interests, life.salute, life.path.calling) }!!
    private var actors: List<Actor> = emptyList()
    private var bodies: List<Gl.Body> = emptyList()
    private var plot = ArrayDeque<Pair<Double, () -> Unit>>()
    private var clock = .0
    private var now: Souvenir? = null
    private var friend: Card? = null
    /** Un objet posé près de lui. */
    private var gift: Int? = null
    private var night = 0f
    /** Il vient de grandir : le corps d'après, prêt à prendre la place. */
    private var grown: Gl.Body? = null

    @Volatile private var next: Pair<Souvenir, Card?>? = null
    override val rate = 30

    fun show(s: Souvenir, with: Card?) { next = s to with }
    /** À poster sur le fil du rendu. */
    fun again() { now?.let { next = it to friend } }

    override fun start(gl: Gl) {}
    override fun stop() { bodies = emptyList(); actors = emptyList(); plot.clear(); grown = null; now?.let { if (next == null) next = it to friend } }

    override fun resize(gl: Gl, w: Int, h: Int) { frame = Frame(w, h, min(w / 3.9f, h / 3.7f), w / 2f, .86f, .115f); now?.let { paint(gl, it) } }

    private fun paint(gl: Gl, s: Souvenir) = gl.background(
        when (s.event) {
            Event.BORN -> Decor.nest(frame)
            Event.MET -> Decor.yard(frame)
            else -> Decor.room(frame, Clock.LOCAL.hour(s.at), self.topics, lamp = Decor.dusk(Clock.LOCAL.hour(s.at)), bed = false, outside = Outside.at(s.at))
        },
    )

    private fun begin(gl: Gl, s: Souvenir, with: Card?) {
        bodies.forEach { it.free() }; grown?.free(); grown = null; gift = null
        now = s; friend = with; clock = .0; zoom = 1f
        val stage = s.event == Event.STAGE; val season = if (s.event == Event.BLOOM) s.arg.toInt() else 0
        val two = s.event == Event.MET && with != null
        zoom = if (two) .8f else 1f
        val me = gl.Body(self.sheet, Life.grown(if (stage) max(.0, s.age - .16) else s.age), s.worn, null, max(0, season - 1), self.calling)
        if (stage) grown = gl.Body(self.sheet, Life.grown(s.age + .06), s.worn, null)
        if (season > 0) grown = gl.Body(self.sheet, Life.grown(s.age), s.worn, null, season, self.calling)
        bodies = if (two) listOf(me, gl.Body(with!!.sheet, Growth(with.age / 100.0), with.worn, null)) else listOf(me)
        actors = bodies.mapIndexed { i, _ ->
            Actor(if (i == 0) self.sheet else with!!.sheet).also { a ->
                a.emit = { p -> val (x, y) = over(a, bodies[i]); puff(p, x, y) }
                a.mood = .8; a.watch = .0 to .1
                a.place(if (two) (i * 2 - 1) * .85 else .0, .3); a.facing = if (two) (if (i == 0) .7 else -.7) else -.25
            }
        }
        paint(gl, s)
        val a = actors[0]; val plot = ArrayList<Pair<Double, () -> Unit>>()
        fun at(t: Double, run: () -> Unit) { plot += t to run }
        fun many(p: Puff, n: Int) { val (x, y) = over(actors[0], bodies[0]); repeat(n) { puff(p, x, y) } }
        when (s.event) {
            Event.BORN -> { at(.1) { many(Puff.STAR, 10); tell(Cue.Heard(Noise.CHIME)); a.play(Clip.STARTLE); a.play(Clip.YAWN); a.play(Clip.JUMP); a.play(Clip.TILT) } }
            Event.FIRST -> if (s.arg == First.SALUTE.name) {
                self.salute.forEachIndexed { i, g -> at(.6 + i * .95) { a.brief(Clip.of(g)); tell(Cue.Stroked(g, i)) } }
                at(1.0 + self.salute.size * .95) { a.play(Clip.JUMP); many(Puff.HEART, 4) }
            } else {
                val nap = s.arg == First.NAP.name
                at(.5) { a.grab(); a.hand(.0, .55); a.fuss = if (nap) .3 else 1.0; tell(Cue.Heard(Noise.SQUEAK)) }
                at(2.4) { a.fuss = .0; many(Puff.HEART, 3); tell(Cue.Heard(Noise.COO)) }
                if (nap) at(3.6) { a.asleep = true } else at(5.6) { a.fuss = .0; a.release(); a.play(Clip.LAUGH) }
            }
            Event.TRICK -> { val t = Trick.valueOf(s.arg); at(.6) { a.play(Clip.of(t)) }; at(1.0 + Clip.of(t).seconds) { many(Puff.STAR, 8); a.play(Clip.of(t)); a.play(Clip.JUMP) } }
            Event.GIFT -> {
                a.reach = 2.6; a.place(-2.6, .2); a.goTo(-.15, .1, 1.7); a.facing = .4
                at(2.6) { gift = Decor.cell(Gift.valueOf(s.arg)); a.play(Clip.NOD); tell(Cue.Heard(Noise.POP)) }
                at(4.4) { many(Puff.STAR, 6); a.play(Clip.JUMP) }
            }
            Event.STAGE, Event.BLOOM -> { at(.8) { a.play(Clip.SPIN) }; at(1.5) { grown?.let { g -> bodies[0].free(); bodies = listOf(g); grown = null }; many(Puff.STAR, 10); tell(Cue.Heard(Noise.CHIME)) }; at(3.0) { a.play(Clip.JUMP); a.play(Clip.LAUGH) } }
            Event.TALENT -> { val c = when (Talent.valueOf(s.arg.substringBefore(':'))) { Talent.DRAW -> Clip.SCRIBBLE; Talent.SONG -> Clip.SING; Talent.BALL -> Clip.HEADER; Talent.TALK -> Clip.LAUGH; Talent.FRIENDS -> Clip.WAVE }; at(.5) { a.play(c); a.play(Clip.JUMP) }; at(.9 + c.seconds) { many(Puff.STAR, 8) } }
            Event.RECORD -> { at(.5) { many(Puff.STAR, 10); a.play(Clip.JUMP); a.play(Clip.SPIN); a.play(Clip.JUMP) } }
            Event.MET -> {
                at(.5) { a.play(Clip.WAVE) }; at(1.4) { actors.getOrNull(1)?.play(Clip.WAVE) }
                at(3.4) { for (o in actors) { o.play(Clip.JUMP); o.play(Clip.LAUGH) }; many(Puff.HEART, 3) }
            }
            Event.ENDING -> { at(.4) { gift = Decor.cell(Tale.valueOf(s.arg)); many(Puff.STAR, 10); a.play(Clip.JUMP); a.play(Clip.LAUGH) } }
            Event.CALL -> { at(.4) { gift = Decor.cell(Caller.valueOf(s.arg)); a.play(Clip.STARTLE); a.play(Clip.TILT); a.play(Clip.WAVE) } }
            Event.SEASON -> { at(.4) { a.play(Clip.STARTLE); a.play(Clip.TILT); a.play(Clip.JUMP); many(Puff.STAR, 5) } }
            Event.PARTY -> { gift = Cake.SMALL; at(.6) { a.play(Clip.JUMP); a.play(Clip.LAUGH); many(Puff.HEART, 4) }; at(3.2) { many(Puff.STAR, 8); a.play(Clip.SPIN) } }
            Event.CROP -> { gift = Flora.cell(Plant.valueOf(s.arg)); at(.5) { a.play(Clip.SNIFF); a.play(Clip.JUMP); many(Puff.STAR, 6) } }
            Event.DRAWING -> { at(.3) { a.play(Clip.SCRIBBLE) }; at(3.6) { a.play(Clip.JUMP); many(Puff.STAR, 5) } }
            Event.DEAR -> { at(.5) { a.play(Clip.CUDDLE); many(Puff.HEART, 5) } }
            else -> { at(.5) { a.play(Clip.TILT); a.play(Clip.JUMP); many(Puff.HEART, 3) } }
        }
        this.plot = ArrayDeque(plot)
        repeat(2) { actors.forEach { it.update(.033) } }
        actors.forEachIndexed { i, o -> o.noise = { n -> tell(Cue.Heard(n, i == 0)) } }
    }

    override fun frame(gl: Gl, dt: Double) {
        time += dt; clock += dt
        next?.let { next = null; begin(gl, it.first, it.second) }
        while (plot.isNotEmpty() && plot.first().first <= clock) plot.removeFirst().second()
        gl.begin()
        for (i in actors.indices) {
            val a = actors[i]; val b = bodies.getOrNull(i) ?: continue
            // Une fois la scène jouée, il vit sa vie sur la photo.
            if (plot.isEmpty() && a.idle && !a.asleep && !a.held && random.nextDouble() < dt * .25) a.play(if (random.nextBoolean()) Clip.TILT else Clip.NOD)
            actor(gl, a, b, dt, night)
        }
        gift?.let {
            val x = frame.x(actors[0].pose.x + .72); val y = frame.ground(.0)
            gl.shadow(x, y, frame.unit * .6f, .35f)
            gl.sprite(it, x, y - frame.unit * (.28f + .05f * kotlin.math.abs(sin(time * 3)).toFloat()), frame.unit * .62f)
        }
        if (actors.firstOrNull()?.asleep == true && (time % 2.4) < dt) { val (x, y) = over(actors[0], bodies[0]); puff(Puff.SLEEP, x + frame.unit * .4f, y) }
        bits(gl, dt)
    }
}
