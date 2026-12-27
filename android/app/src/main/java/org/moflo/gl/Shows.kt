package org.moflo.gl

import android.os.Handler
import android.os.Looper
import org.moflo.app.Home
import org.moflo.core.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Ce que la scène raconte à l'interface. */
sealed interface Cue {
    /** Un petit comportement spontané : l'instant où une caresse l'encourage. */
    data class Whim(val trick: Trick) : Cue
    data class Petted(val feeling: Feeling, val trick: Trick?) : Cue
    data class Ate(val food: Food, val feeling: Feeling) : Cue
    data object Caught : Cue
    data class Purr(val on: Boolean) : Cue
    data class Warm(val part: Float) : Cue
    data object Hatched : Cue
    data class Beat(val first: Boolean, val act: Act) : Cue
    data object Over : Cue
    data class Score(val points: Int) : Cue
    /** Jeu des gestes : lequel vient d'être joué. */
    data class Move(val index: Int) : Cue
    /** À toi, ou à elle. */
    data class Turn(val yours: Boolean) : Cue
    data class Kick(val hard: Boolean) : Cue
    data object Missed : Cue
    data object Knock : Cue
    /** Un bruit du corps. `first` : laquelle, quand elles sont deux. */
    data class Heard(val noise: Noise, val first: Boolean = true) : Cue
    /** Elle vient proposer ou demander quelque chose. */
    data class Wants(val idea: Idea) : Cue
    data class Taken(val gift: Gift) : Cue
    data object Kept : Cue
    /** On touche sa gamelle : il faut choisir un goûter. */
    data object Feed : Cue
    /** On prend le crayon qu'il apporte. */
    data object Draw : Cue
    data object Lifted : Cue
    /** Il montre une capacité toute neuve. */
    data class Shown(val talent: Talent, val rank: Int) : Cue
    /** Tu l'as mis au lit : pour la nuit, ou pour une sieste. */
    data class Tucked(val night: Boolean) : Cue
    data object NotTired : Cue
    data class Lamp(val on: Boolean) : Cue
    /** Lumière éteinte, il s'endort. */
    data object Dark : Cue
    data object Toppled : Cue
    data object Watered : Cue
    data class Snug(val first: Boolean) : Cue
    data class Dozed(val first: Boolean) : Cue
    data object Dizzy : Cue
    data object Slipping : Cue
    data object Clap : Cue
    data object Boop : Cue
    /** Un geste reconnu : pendant la leçon, ou quand il avance dans le salut. */
    data class Stroked(val stroke: Stroke, val part: Int) : Cue
    data object Saluted : Cue
}

/** Où est la tête à l'écran, en fractions. Écrit par le rendu, lu par l'interface. */
class Spot { @Volatile var x = .5f; @Volatile var y = .4f; @Volatile var known = false }

enum class Touch { DOWN, MOVE, UP }

/** Ce que partagent toutes les scènes : bouffées, créatures, horloge. */
abstract class Scene(private val cue: (Cue) -> Unit) : Show {
    protected class Bit(val puff: Puff, var x: Float, var y: Float, val vx: Float, val vy: Float, val size: Float, val life: Float) { var age = 0f }

    private val main = Handler(Looper.getMainLooper())
    protected val random = java.util.Random()
    protected var frame = Frame(1, 1)
    protected var time = .0
    private val bits = ArrayList<Bit>()

    val head = Spot()
    /** Taille de la créature par rapport au décor. */
    protected var zoom = 1f
    /** En gros plan, le sol descend sous l'écran : la tête vient au milieu. En pixels. */
    protected var sink = 0f
    protected fun foot(a: Actor) = frame.ground(a.pose.depth) + sink

    /** Suit la créature sans trembler à chaque petit bond : on doit pouvoir lire. */
    protected fun follow(a: Actor, b: Gl.Body, dt: Double) {
        val s = frame.unit * frame.scale(a.pose.depth) * zoom
        val x = frame.x(a.pose.x) / frame.w; val y = (foot(a) - s * (b.crown * (if (a.asleep) .84f else 1f) + a.air.toFloat())) / frame.h
        val k = if (head.known) (1 - kotlin.math.exp(-dt * 7)).toFloat() else 1f
        head.x += (x - head.x) * k; head.y += (y - head.y) * k; head.known = true
    }

    /** La balle et son ombre, qui se resserre quand elle monte. */
    protected fun ball(gl: Gl, toy: Gl.Solid, ball: Ball, night: Float = 0f) {
        val y = frame.ground(ball.depth); val s = frame.unit * frame.scale(ball.depth); val up = min(1f, ball.y.toFloat() / 3)
        gl.shadow(frame.x(ball.x), y, s * (.52f - .22f * up), .38f - .2f * up)
        toy.draw(frame.x(ball.x), y - s * (.19f * ball.squash.toFloat() + ball.y.toFloat()), s, night, Math.toDegrees(ball.turn).toFloat(), 20f, ball.squash.toFloat())
    }

    protected fun tell(c: Cue) { main.post { cue(c) } }

    protected fun puff(p: Puff, x: Float, y: Float) {
        if (bits.size > 24) return
        val u = frame.unit
        fun r(a: Float) = (random.nextFloat() - .5f) * a * u
        bits += when (p) {
            Puff.CRUMB -> Bit(p, x + r(.5f), y + u * .3f, r(1.4f), -.5f * u, .1f * u, .5f)
            Puff.STAR -> Bit(p, x + r(1.2f), y + r(.6f), r(1.6f), -.8f * u, .24f * u, 1f)
            else -> Bit(p, x + r(.7f), y + r(.2f), r(.35f), -.5f * u, (.26f + .1f * random.nextFloat()) * u, if (p == Puff.SLEEP) 2.6f else 1.7f)
        }
    }

    protected fun bits(gl: Gl, dt: Double) {
        val d = dt.toFloat()
        val i = bits.iterator()
        while (i.hasNext()) {
            val b = i.next()
            b.age += d
            if (b.age > b.life) { i.remove(); continue }
            b.x += b.vx * d + sin(b.age * 4f + b.size) * d * frame.unit * .12f; b.y += b.vy * d
            val t = b.age / b.life
            gl.sprite(Decor.cell(b.puff), b.x, b.y, b.size * min(1f, t * 6 + .2f), min(1f, (1 - t) * 2.2f), sin(b.age * 3f) * .2f)
        }
    }

    protected fun actor(gl: Gl, a: Actor, b: Gl.Body, dt: Double, night: Float) {
        a.update(dt)
        val p = a.pose
        val x = frame.x(p.x); val y = foot(a); val s = frame.unit * frame.scale(p.depth) * zoom
        gl.shadow(x, y, s * 2f * b.growth.size.toFloat() * (1 - .35f * min(1f, p.lift.toFloat())), .42f - .2f * min(1f, p.lift.toFloat()))
        b.draw(p, x, y, s, night)
        follow(a, b, dt)
    }

    /** Au-dessus de la tête. */
    protected fun over(a: Actor, b: Gl.Body) = frame.x(a.pose.x) to foot(a) - (b.height * 1.02f + a.air.toFloat()) * zoom * frame.unit * frame.scale(a.pose.depth)

    override fun stop() {}
}

/** La chambre : l'application et le fond d'écran. */
class Room(private val home: Home, private val inApp: Boolean, cue: (Cue) -> Unit = {}, private val onCard: Boolean = false) : Scene(cue) {
    private var actor: Actor? = null
    private var body: Gl.Body? = null
    private var key: List<Any?> = emptyList()
    private var decor: List<Any?> = emptyList()
    private val ball = Ball()
    private var toy: Gl.Solid? = null
    private var rally: Rally? = null
    /** Échanges depuis la dernière pause : après quelques-uns, elle souffle. */
    private var volley = 0
    private var breather = .0
    private var sync = .0
    private var activity = Activity.WINDOW
    private var night = .0
    private var pauseUntil = .0
    private var whimAt = 5.0
    private var sleepPuff = .0
    /** Quelqu'un vient d'arriver ou de parler : elle reste près de la vitre jusque-là. */
    private var attention = .0

    /** Téléphone peu puissant (fond d'écran). */
    @Volatile var slow = false
    /** Économiseur de batterie : le fond d'écran bouge au strict minimum. */
    @Volatile var saver = false

    private class Meal(val food: Food, val x: Double) { var left = 1.0; var y = 1.6; var eating = false }
    private var meal: Meal? = null

    // Gestes en cours.
    private var held = false
    private var petting = false
    private var pettedSince = .0
    private var travel = .0
    private var stroke = .0
    private var downAt = .0
    private var lastX = .0; private var lastY = .0
    private var speedX = .0; private var speedY = .0
    private var touchUntil = .0

    override val rate: Int
        get() {
            val a = actor ?: return 30
            val quiet = a.asleep && time > touchUntil && !ball.live
            return if (inApp) (if (quiet) 20 else 30) else if (saver) 8 else if (quiet) 10 else if (slow) 14 else if (a.idle && time > touchUntil && ball.still) 15 else 24
        }

    override fun start(gl: Gl) { toy = gl.Solid(Mesh.ball(intArrayOf(0xFF7D6B, 0xFFFAF0, 0xFF7D6B, 0xFFD166), .19)) }

    override fun resize(gl: Gl, w: Int, h: Int) { frame = if (onCard) Frame.card(w, h) else Frame(w, h); decor = emptyList(); sync = .0; refresh(gl) }

    override fun stop() { body = null; actor = null }

    private fun refresh(gl: Gl) {
        val now = System.currentTimeMillis()
        data class View(val sheet: Sheet, val activity: Activity, val mood: Double, val fatigue: Double, val growth: Growth, val stage: Stage, val worn: Set<Accessory>, val topics: List<Topic>, val night: Boolean, val trust: Double, val salute: List<Stroke>, val found: List<Gift>, val hung: List<Long>, val leaves: Int, val bloom: Int, val calling: Talent?, val stunts: Int, val dream: String)
        val v = home.ask { advance(now); View(life.sheet, life.activity, mood, life.fatigue, life.growth, life.stage, life.worn.toSet(), life.interests, night(now), life.trust, life.salute, life.found, life.hung.toList(), life.leaves, life.path.bloom, life.path.calling, life.path.shown[Talent.BALL.ordinal].toInt(), life.dream) } ?: return
        val emblem = v.topics.firstOrNull().takeIf { v.stage == Stage.GROWN }
        val want = listOf(v.sheet.seed, (v.growth.age * 40).toInt(), v.worn, emblem, v.bloom, v.calling)
        if (want != key) { body?.free(); body = gl.Body(v.sheet, v.growth, v.worn, emblem, v.bloom, v.calling); key = want; rally = null }
        val a = actor ?: Actor(v.sheet).also { actor = it; it.emit = { p -> val (x, y) = over(it, body!!); puff(p, x, y) }; it.place(.0, .32); pose(it, v.activity); if (inApp) it.noise = { n -> tell(Cue.Heard(n)) } }
        a.mood = v.mood; a.tired = v.fatigue; trust = v.trust; stunts = v.stunts; dream = v.dream.split('+').filter { it.isNotEmpty() }
        if (quilt == null && !onCard) quilt = v.sheet.colors.let { gl.Solid(Mesh.quilt(intArrayOf(it.accent, 0xFFFAF0, 0x8ECDF2, 0xFFD166, it.belly), v.sheet.seed)) }
        if (v.salute != salute) { salute = v.salute; greeting = Greeting(salute) }
        // Seul un grognon boude, et c'est son charme : une absence n'est jamais reprochée.
        if (v.mood < .1 && v.sheet.temper == "grognon") a.rest = Look.SULKY else if (!onCard) a.rest = Look.NEUTRAL
        if (v.activity != activity) { activity = v.activity; pauseUntil = .0; if (!resting) { bedded = false; settling = -1.0; lampHeld = null } }
        val hour = Clock.LOCAL.hour(now)
        lit = lampHeld ?: (Decor.dusk(hour) && !resting && !a.asleep)
        night = if (Decor.dusk(hour)) (if (lit) .3 else 1.0) else if (hour > 18) .2 else .0
        // Le décor ne se repeint que lorsqu'il change vraiment.
        val scene = listOf((hour * 6).toInt(), v.topics.take(6), v.found, v.hung, lit, v.leaves, v.bloom, frame.w, frame.h)
        if (scene != decor) { gl.background(if (onCard) Decor.card(frame.w, frame.h, hour) else Decor.room(frame, hour, v.topics, v.found, v.hung.mapNotNull(home::drawing), lit, v.leaves, v.bloom)); decor = scene }
    }

    /** Le widget : une photo prise sur le vif, avec ce qu'il tient. Deux photos de suite se ressemblent rarement. */
    private fun snapshot(a: Actor, act: Activity) {
        fun one(vararg c: Clip?) = c[random.nextInt(c.size)]
        a.asleep = act == Activity.SLEEP || act == Activity.DOZE
        a.facing = listOf(-.55, -.3, .0, .35, .6)[random.nextInt(5)]
        a.rest = if (random.nextDouble() < .4) Look.HAPPY else Look.NEUTRAL
        val clip = when (act) {
            Activity.SLEEP, Activity.DOZE -> null
            Activity.DANCE, Activity.SING -> Clip.valueOf(act.name)
            Activity.READ -> { a.facing = between(-.4, .3); Clip.READ }
            Activity.BLOCKS -> { a.facing = .5; blocks = 2 + random.nextInt(3); Clip.BUILD }
            Activity.GARDEN -> { a.facing = .5; Clip.BUILD }
            Activity.DRAW -> Clip.SCRIBBLE
            Activity.CHERISH -> Clip.CUDDLE
            Activity.STRETCH -> one(Clip.STRETCH, Clip.YAWN)
            Activity.BALL -> { a.facing = .5; ball.live = true; ball.x = .95; ball.y = between(.19, .7); ball.depth = -.05; one(null, Clip.LAUGH) }
            Activity.BEG -> { a.watch = .0 to .3; one(Clip.WAVE, Clip.TILT) }
            Activity.WINDOW, Activity.STUDY -> { a.facing = between(.5, 1.0); a.watch = .6 to .5; a.rest = Look.CURIOUS; one(null, Clip.TILT) }
            Activity.WAIT, Activity.WANDER -> { a.watch = between(-.8, .8) to between(-.2, .6); one(null, Clip.WAVE, Clip.TILT, Clip.SNIFF, Clip.LAUGH) }
        }
        repeat(35) { a.update(.033) }
        if (clip != null) { a.now(clip); repeat((clip.seconds * between(.35, .65) / .033).toInt()) { a.update(.033) } }
    }

    /** Première image : déjà à sa place, comme si elle vivait là avant qu'on regarde. */
    private fun pose(a: Actor, act: Activity) {
        activity = act
        if (onCard) {
            snapshot(a, act)
            return
        }
        when (act) {
            Activity.WINDOW -> { a.place(.78, .95); a.facing = 1.25 }
            Activity.STUDY -> { a.place(-.75, .95); a.facing = -1.25 }
            Activity.WAIT, Activity.BEG -> a.place(.0, .05)
            Activity.SLEEP -> { a.place(Decor.BED_X, Decor.BED_DEPTH); a.facing = .3; a.asleep = true }
            Activity.DOZE -> a.asleep = true
            Activity.READ -> { a.place(.5, .35); a.facing = -.3 }
            Activity.BLOCKS -> { a.place(-.1, .3); a.facing = .5; blocks = 2 }
            Activity.GARDEN -> { a.place(.72, .85); a.facing = 1.0 }
            Activity.CHERISH -> a.place(-.3, .7)
            else -> {}
        }
        repeat(30) { a.update(.033) }
    }

    override fun frame(gl: Gl, dt: Double) {
        time += dt; sync -= dt
        if (sync <= 0) { sync = 1.0; refresh(gl) }
        gl.begin()
        val a = actor ?: return
        val b = body ?: return
        arrival?.let { arrival = null; greet(a, it) }
        if (glanced) { glanced = false; glance(a) }
        if (!onCard) { feel(a, dt); plan(a, dt) }
        val n = night.toFloat()
        val m = meal
        if (ball.live) {
            if (!held && stunt == 0) ball.update(dt)
            val draw = { ball(gl, toy!!, ball, n) }
            if (ball.depth > a.pose.depth) { draw(); actor(gl, a, b, dt, n) } else { actor(gl, a, b, dt, n); draw() }
        } else actor(gl, a, b, dt, n)
        if (m != null) {
            m.y = max(.0, m.y - dt * 3.2)
            val y = frame.ground(.1); val s = frame.unit * .62f * (.45f + .55f * m.left.toFloat())
            gl.shadow(frame.x(m.x), y, frame.unit * .6f, .35f * (1 - m.y.toFloat() * .4f))
            gl.sprite(Decor.cell(m.food), frame.x(m.x), y - s * .42f - m.y.toFloat() * frame.unit, s)
        }
        mist(gl, a, b, dt)
        cover(gl, a, b, dt)
        prop(gl, a, b, dt); tools(gl, a, b, dt)
        if (a.asleep) { sleepPuff -= dt; if (sleepPuff < 0) { sleepPuff = 2.4; if (inApp && !a.held) { snore = !snore; if (snore) tell(Cue.Heard(Noise.BREATH)) }; val (x, y) = over(a, b); puff(Puff.SLEEP, x + frame.unit * .4f, y) } }
        bits(gl, if (onCard) .5 else dt)
        dreams(gl, a, b, dt)
    }

    private fun between(a: Double, b: Double) = a + random.nextDouble() * (b - a)
    private fun near(a: Actor, x: Double, d: Double) = hypot(a.pose.x - x, a.pose.depth - d) < .12

    /** Que faire maintenant ? La priorité va à la personne, puis à l'activité du moment. */
    private fun plan(a: Actor, dt: Double) {
        if (petting) { pettedSince += dt }
        a.petted = petting && pettedSince > .12
        if (time > touchUntil && !petting) a.watch = if (time < attention) .0 to .15 else null
        if (a.held) { hold(a, dt); return }
        if (a.air > 0) return
        if (abs(a.slip) > .05) { a.facing = -.2; return }
        if (dizzy > time) return

        val m = meal
        if (m != null) {
            a.asleep = false
            val from = if (a.pose.x < m.x) m.x - .62 else m.x + .62
            if (!m.eating) {
                a.watch = (m.x - a.pose.x).coerceIn(-1.0, 1.0) to -.6
                a.goTo(from, .12, 1.7)
                a.facing = if (m.x > a.pose.x) .9 else -.9
                if (m.y == .0 && !a.moving && a.clip == null) { m.eating = true; a.now(Clip.EAT) }
            } else {
                m.left -= dt / Clip.EAT.seconds
                if (m.left <= 0) {
                    meal = null
                    val f = home.tell { feed(m.food, System.currentTimeMillis()) } ?: Feeling.PLEASED
                    react(a, f); tell(Cue.Ate(m.food, f)); attention = time + 5; a.facing = -.35
                }
            }
            return
        }

        val sleepy = activity == Activity.SLEEP || activity == Activity.DOZE
        if (settling >= 0) { settle(a, dt); return }
        if (time < nap) { a.asleep = true; return }
        // La nuit dans son lit, la sieste sur le tapis, sauf si tu l'as couché.
        val inBed = activity == Activity.SLEEP || bedded
        val sx = if (inBed) Decor.BED_X else .0; val sd = if (inBed) Decor.BED_DEPTH else .32
        if (sleepy && time > attention) {
            a.asleep = near(a, sx, sd); if (inBed) a.facing = .3
            if (!a.asleep) a.goTo(sx, sd, .6)
            return
        }
        a.asleep = false
        if (stunt > 0) { perform(a, dt); return }

        if (teaching) { a.strafe = false; a.goTo(.0, .1, 1.5); a.facing = -.15; if (time > touchUntil) a.watch = .0 to .1; return }
        if (reply(a)) return
        if (pursue(a)) return

        // La balle lancée passe avant le reste.
        if (ball.live && (activity == Activity.BALL || !ball.still || held || time < attention)) {
            val r = rally ?: rally(a, body!!)
            if (held) { a.strafe = true; a.watch = ((ball.x - a.pose.x) / 1.1).coerceIn(-1.0, 1.0) to ((ball.y - 1) / 1.5).coerceIn(-1.0, 1.0); a.facing = ((ball.x - a.pose.x) * .8).coerceIn(-.8, .8); if (a.idle && time > pauseUntil) { pauseUntil = time + 1.6; a.play(Clip.JUMP) }; return }
            // Personne ne l'a rattrapée : au rebond, elle va la chercher.
            if (!r.mine && ball.bounces > landed) r.mine = true
            if (time < breather) {
                // Entre deux échanges, il montre une de ses figures.
                if (volley == 0 && stunts > 0 && time > showedAt + 9) { showedAt = time; if (random.nextDouble() < .7) { start(1 + random.nextInt(min(3, stunts))); return } }
                a.strafe = true; a.facing = -.2; a.watch = if (sin(time * 1.3) > 0) .0 to .15 else (ball.x - a.pose.x).coerceIn(-1.0, 1.0) to -.5
                return
            }
            r.step(dt)
            return
        }
        a.strafe = false

        if (time < attention) {
            // Tant qu'elle te connaît mal, elle garde un peu ses distances.
            a.goTo(a.pose.x.coerceIn(-.35, .35), .08 + .3 * max(.0, 1 - trust * 2.5), 1.5)
            a.facing = -.25
            if (a.idle && time > pauseUntil) { pauseUntil = time + between(2.0, 4.5); if (random.nextDouble() < .5) a.play(if (random.nextBoolean()) Clip.TILT else Clip.NOD) }
            whims(a)
            return
        }
        if (!a.idle || time < pauseUntil) return
        whims(a)
        pauseUntil = time + between(1.2, 4.0)
        when (activity) {
            Activity.WANDER -> { a.goTo(between(-1.1, 1.1), between(.05, .85)); a.facing = between(-.9, .9); if (random.nextDouble() < .35) a.play(if (random.nextBoolean()) Clip.SNIFF else Clip.TILT) }
            Activity.WINDOW -> { a.goTo(.78, .95); a.facing = away(1); if (random.nextDouble() < .3) a.play(Clip.PEEK) }
            Activity.STUDY -> { a.goTo(-.75, .95); a.facing = away(-1); a.play(if (random.nextBoolean()) Clip.SNIFF else Clip.TILT) }
            Activity.SING, Activity.DANCE -> { a.goTo(.0, .32); a.facing = -.4; a.play(Clip.valueOf(activity.name)) }
            Activity.BALL -> { if (!ball.live) { ball.x = 1.4; ball.depth = .3; ball.toss(-1.4, 1.0, .0) } }
            Activity.STRETCH -> { a.play(Clip.STRETCH); a.play(Clip.YAWN) }
            Activity.WAIT -> { a.goTo(between(-.2, .2), .02); a.facing = between(-.4, .4); if (random.nextDouble() < .5) a.play(if (random.nextDouble() < .6) Clip.TILT else Clip.JUMP); a.watch = .0 to .2 }
            Activity.BEG -> { a.goTo(.0, .05); a.facing = -.2; a.play(if (random.nextBoolean()) Clip.JUMP else Clip.WAVE) }
            Activity.DRAW -> { a.goTo(.1, .2); a.play(Clip.SCRIBBLE) }
            Activity.READ -> { a.goTo(.5, .35); a.facing = -.3; a.play(Clip.READ); if (random.nextDouble() < .2) a.play(Clip.LAUGH); pauseUntil = time + .3 }
            Activity.BLOCKS -> { a.goTo(-.1, .3); a.facing = .5; if (near(a, -.1, .3)) { a.play(Clip.BUILD); stacking = time + .8 } }
            Activity.GARDEN -> { a.goTo(.72, .85); a.facing = 1.0; a.play(if (random.nextDouble() < .6) Clip.BUILD else Clip.SNIFF) }
            Activity.CHERISH -> { a.goTo(-.3, .7); a.facing = away(-1); a.play(if (random.nextBoolean()) Clip.CUDDLE else Clip.TILT); pauseUntil = time + between(3.0, 6.0) }
            Activity.SLEEP, Activity.DOZE -> {}
        }
    }

    /** Occupé par le fond de la chambre : de profil, ou un œil vers toi. De dos, rarement, et jamais en fond d'écran. */
    private fun away(side: Int) = random.nextDouble().let { if (it < .45) 1.25 * side else if (it < .8 || !inApp) -.25 else 2.5 * side }

    /** L'écran vient de se rallumer sur le fond d'écran. */
    @Volatile var glanced = false

    /** Il t'a vu : dès la première image, son visage est tourné vers toi. */
    private fun glance(a: Actor) {
        if (a.asleep || resting || held || ball.live || meal != null) return
        val busy = activity == Activity.READ || activity == Activity.BLOCKS || activity == Activity.GARDEN || activity == Activity.DRAW
        if (busy && kotlin.math.cos(a.pose.yaw) > .5) return
        a.hush(); a.halt(); a.facing = -.25
        repeat(30) { a.update(.033) }
        attention = time + between(6.0, 9.0); pauseUntil = time + 2.5
        a.play(listOf(Clip.WAVE, Clip.TILT, Clip.LAUGH, Clip.NOD)[random.nextInt(4)])
    }

    // ---- Le lit, la lampe, les rêves ----

    private val resting get() = activity == Activity.SLEEP || activity == Activity.DOZE
    private var quilt: Gl.Solid? = null
    private var covered = 0f
    private var lit = false
    /** Ta main sur l'interrupteur ; nulle, la lampe suit le jour et le sommeil. */
    private var lampHeld: Boolean? = null
    /** Tu l'as couché toi-même. */
    private var bedded = false
    /** Bordé, les yeux mi-clos, il attend qu'on éteigne ; négatif, rien de tout ça. */
    private var settling = -1.0
    private var drowsy = false
    private var dream: List<String> = emptyList()
    private var dreaming = .0

    private fun slideIntoBed(a: Actor, dt: Double) {
        val k = 1 - kotlin.math.exp(-dt * 6)
        a.place(a.pose.x + (Decor.BED_X - a.pose.x) * k, a.pose.depth + (Decor.BED_DEPTH - a.pose.depth) * k)
    }

    private fun settle(a: Actor, dt: Double) {
        settling += dt; slideIntoBed(a, dt)
        a.asleep = false; a.rest = Look.SLEEPY; a.facing = .1; a.tired = .9
        if (time > touchUntil) a.watch = .0 to .2
        // Personne n'éteint ? Il finit par le faire lui-même.
        if (!lit || settling > 24) { settling = -1.0; lampHeld = false; sync = .0; attention = .0; a.asleep = true; dreaming = .0; tell(Cue.Dark) }
    }

    /** Lâché au-dessus de son lit. */
    private fun bed(a: Actor) {
        val dozing = a.asleep
        if (home.tell { tuck(System.currentTimeMillis()) } != true) { a.play(Clip.LAUGH); a.play(Clip.JUMP); tell(Cue.Heard(Noise.BOING)); tell(Cue.NotTired); return }
        val evening = home.ask { life.activity == Activity.SLEEP } == true
        activity = if (evening) Activity.SLEEP else Activity.DOZE; bedded = true; attention = .0; idea = null; stunt = 0
        puffs(a, Puff.HEART, 2)
        if (evening && !dozing) { settling = .0; lampHeld = true; sync = .0 } else { nap = .0; lampHeld = false; sync = .0 }
        tell(Cue.Tucked(evening))
    }

    private fun switch() {
        lampHeld = !lit; lit = !lit; sync = .0; tell(Cue.Lamp(lit))
        actor?.let { if (!it.asleep && settling < 0) { it.watch = .0 to 1.0; it.bump(-1.5) } }
    }

    private fun cover(gl: Gl, a: Actor, b: Gl.Body, dt: Double) {
        val q = quilt ?: return
        val on = !a.held && a.air <= 0 && (settling >= 0 || (a.asleep && resting)) && hypot(a.pose.x - Decor.BED_X, a.pose.depth - Decor.BED_DEPTH) < .3
        covered += ((if (on) 1f else 0f) - covered) * (1 - kotlin.math.exp(-dt * 6)).toFloat()
        if (covered < .04f) return
        val s = frame.unit * frame.scale(Decor.BED_DEPTH) * (.62f + .38f * b.growth.size.toFloat())
        q.draw(frame.x(Decor.BED_X) + s * .04f, frame.ground(Decor.BED_DEPTH) - s * (.02f + .02f * sin(time * 1.5).toFloat()), s * covered, night.toFloat() * .8f, 0f, 14f, 1f + .02f * sin(time * 1.5).toFloat())
    }

    /** Ce dont il rêve, au-dessus de sa tête. */
    private fun dreams(gl: Gl, a: Actor, b: Gl.Body, dt: Double) {
        if (activity != Activity.SLEEP || !a.asleep || a.held || dream.isEmpty() || onCard) { dreaming = .0; return }
        dreaming += dt
        val t = dreaming - 5; if (t < 0) return
        // Dix secondes de rêve, puis six de sommeil sans images.
        val u = t % 16; if (u > 10) return
        val show = min(1.0, min(u / .8, (10 - u) / .8)).toFloat()
        val (x, y) = over(a, b); val s = frame.unit; val sway = sin(time * .9).toFloat() * .04f
        val cx = x + s * 1.05f; val cy = y - s * (.75f + sway)
        gl.sprite(Decor.CLOUD, x + s * .34f, y - s * .02f, s * .2f, show * .8f); gl.sprite(Decor.CLOUD, x + s * .56f, y - s * .24f, s * .34f, show * .85f)
        gl.sprite(Decor.CLOUD, cx, cy, s * 1.6f * (.8f + .2f * show), show * .92f)
        // Les deux images se croisent, comme dans tout rêve qui se respecte.
        dream.forEachIndexed { i, p ->
            val k = ((if (i == 0) 6.2 - u else u - 4.4) / 1.2).coerceIn(.0, 1.0).toFloat()
            if (k > 0) gl.sprite(Decor.dream(p), cx + s * (.16f * sin(u * .7 + i * 2)).toFloat(), cy - s * (.02f + .06f * sin(u * 2.1 + i)).toFloat(), s * .62f, k * show, (sin(u * 1.3 + i) * .18).toFloat())
        }
    }

    // ---- Ce qu'il a dans les pattes : livre, arrosoir, cubes, trésor ----

    private var blocks = 0
    private var stacking = .0
    private var fall = -1.0
    private val towerX = if (onCard) .95 else .62

    private fun tools(gl: Gl, a: Actor, b: Gl.Body, dt: Double) {
        val n = b.growth.size.toFloat(); val s = frame.unit * frame.scale(a.pose.depth); val x = frame.x(a.pose.x); val foot = foot(a) - a.pose.lift.toFloat() * s
        when {
            a.clip == Clip.READ -> gl.sprite(Decor.BOOK, x + s * .08f * sin(a.pose.yaw).toFloat(), foot - s * b.height * .24f, s * .78f * (.6f + .4f * n))
            onCard && a.clip == Clip.SCRIBBLE -> gl.sprite(Decor.PENCIL, x + s * .5f * n, foot - s * b.height * .3f, s * .5f)
            a.clip == Clip.BUILD && activity == Activity.GARDEN -> { gl.sprite(Decor.CAN, x + s * (if (onCard) .95f else .55f) * n, foot - s * b.height * (if (onCard) .28f else .5f), s * .5f, 1f, .35f); if ((time % .5) < dt) puff(Puff.DROP, x + s * .8f, foot - s * .5f) }
            a.clip == Clip.CUDDLE && activity == Activity.CHERISH -> gl.sprite(home.ask { life.found.lastOrNull() }?.let(Decor::cell) ?: Decor.cell(Puff.HEART), x, foot - s * b.height * .22f, s * .46f)
        }
        // La tour garde ses cubes tant qu'il joue ; à cinq ou six, elle tombe.
        if (activity != Activity.BLOCKS && blocks > 0 && fall < 0) fall = .0
        if (stacking > 0 && time > stacking) { stacking = .0; if (a.clip == Clip.BUILD && fall < 0) { blocks++; if (inApp) tell(Cue.Heard(Noise.KICK)); if (blocks > 4 + (time * 7).toInt() % 3) topple(a) } }
        if (blocks == 0) return
        val d = .22; val u = frame.unit * frame.scale(d); val bx = frame.x(towerX); val by = frame.ground(d)
        if (fall >= 0) fall += dt
        gl.shadow(bx, by, u * .6f, if (fall >= 0) .1f else .35f)
        for (i in 0 until blocks) {
            val size = u * .42f; var px = bx + size * .12f * sin(i * 2.3).toFloat(); var py = by - size * (.42f + i * .82f); var turn = .06f * sin(i * 1.7).toFloat(); var alpha = 1f
            if (fall >= 0) { val t = fall.toFloat(); val go = (i + 1) * .16f * if (i % 2 == 0) 1 else -1; px += u * go * min(t, .8f) * 1.6f; py = min(by - size * .42f, py - u * t * 1.2f + u * 4.2f * t * t); turn += go * min(t, .8f) * 5; alpha = ((1.9f - t) / .4f).coerceIn(0f, 1f) } else if (i > 2) px += u * .02f * sin(time * 2 + i).toFloat()
            gl.sprite(Decor.BLOCK + i % Decor.BLOCKS, px, py, size, alpha, turn)
        }
        if (fall > 1.9) { fall = -1.0; blocks = 0 }
    }

    private fun topple(a: Actor) { if (fall >= 0 || blocks == 0) return; fall = .0; a.now(Clip.STARTLE); a.play(Clip.LAUGH); if (inApp) tell(Cue.Toppled) }

    // ---- Ses figures avec la balle : calculées, donc jamais ratées ----

    private var stunts = 0
    private var stunt = 0
    private var stuntAt = .0
    private var showedAt = -99.0
    private var fromX = .0; private var fromY = .0

    private fun start(kind: Int) { stunt = kind; stuntAt = .0; ball.live = true; fromX = ball.x; fromY = ball.y; actor?.let { it.hush(); it.halt() }; rally?.mine = false }

    private fun perform(a: Actor, dt: Double) {
        val b = body ?: return
        val old = stuntAt; stuntAt += dt; attention = max(attention, time + 3)
        a.halt(); a.facing = -.15; a.watch = .0 to 1.0
        val top = b.height + a.pose.lift - .04; val beat = if (stunt == 3) 1.7 else .62
        val t = stuntAt - .4; val u = (t / beat).coerceAtLeast(.0) % 1.0
        val y = when (stunt) { 1 -> top + 4 * u * (1 - u) * .5; 2 -> top + .02 * sin(t * 6); else -> top + 4 * u * (1 - u) * 1.5 }
        val x = a.pose.x + when (stunt) { 1 -> .04 * sin(t * 5); 2 -> .08 * sin(t * 2.6); else -> .0 }
        val k = (stuntAt / .4).coerceIn(.0, 1.0)
        ball.x = fromX + (x - fromX) * k; ball.y = fromY + (y - fromY) * k + .7 * 4 * k * (1 - k) * (if (k < 1) 1 else 0); ball.depth += (a.pose.depth - .02 - ball.depth) * min(1.0, dt * 9); ball.turn += dt * 2
        if (t >= 0 && (t / beat).toInt() != ((old - .4) / beat).toInt() || (t >= 0 && old < .4)) { if (stunt != 2) { a.bump(-1.8); tell(Cue.Kick(true)) }; if (stunt == 3) a.now(Clip.SPIN) }
        if (t > (if (stunt == 3) 3.4 else 3.8)) { stunt = 0; ball.toss(between(.4, .9), 1.6, .0); a.play(Clip.JUMP); puffs(a, Puff.STAR, 5); breather = time + 2; tell(Cue.Caught) }
    }

    private var landed = 0

    /** Quelqu'un est là : elle lui renvoie la balle. Seule, elle jongle, puis la lance au loin et court après. */
    private fun rally(a: Actor, b: Gl.Body) = Rally(a, ball, b.height.toDouble(), b.growth.size, random).also { r ->
        r.skill = home.ask { skill(Game.PASS) } ?: .9
        r.target = {
            landed = ball.bounces; volley++
            val here = time < attention && inApp
            r.solo = !here
            if (volley >= 5 + random.nextInt(3)) { volley = 0; breather = time + between(2.5, 4.5) }
            if (here) Aim(between(-.6, .6), .0, b.height + between(.5, 1.1))
            else if (random.nextDouble() < .7) Aim((a.pose.x + between(-.45, .45)).coerceIn(-.9, .9), between(.2, .45), b.height + between(.8, 1.3), b.height + Actor.HEADER_LIFT)
            else Aim(between(-1.1, 1.1), between(.05, .7), between(.7, 1.4))
        }
        r.onHit = { c -> tell(Cue.Kick(c == Clip.HEADER)); if (volley == 0) { tell(Cue.Caught); puffs(a, Puff.STAR, 3); if (random.nextDouble() < .6) a.play(Clip.JUMP) } }
        r.onMiss = { tell(Cue.Missed); puffs(a, Puff.DROP, 1) }
        rally = r
    }

    private fun puffs(a: Actor, p: Puff, n: Int) { val (x, y) = over(a, body ?: return); repeat(n) { puff(p, x, y) } }

    private fun whims(a: Actor) {
        if (time < whimAt || a.clip != null) return
        whimAt = time + 6
        val t = home.ask { whim(System.currentTimeMillis(), random.nextDouble(), random.nextDouble()) } ?: return
        a.play(Clip.of(t)); tell(Cue.Whim(t))
        // Puis elle te regarde, comme pour demander ce que tu en penses.
        attention = max(attention, time + Clip.of(t).seconds + 4)
    }

    private fun react(a: Actor, f: Feeling) {
        val (x, y) = over(a, body ?: return)
        fun many(p: Puff, n: Int) = repeat(n) { puff(p, x, y) }
        when (f) {
            Feeling.DELIGHT -> { many(Puff.HEART, 3); if (!petting) a.play(Clip.JUMP) }
            Feeling.PLEASED -> { many(Puff.HEART, 1); a.bump(-1.5) }
            Feeling.PROUD -> { many(Puff.STAR, 8); a.play(Clip.SPIN) }
            Feeling.MEH -> { many(Puff.DROP, 1); a.play(Clip.SHAKE) }
            Feeling.SURPRISED -> { many(Puff.QUESTION, 1); a.now(Clip.STARTLE) }
            Feeling.CURIOUS -> { many(Puff.QUESTION, 1); a.play(Clip.TILT) }
            Feeling.CALM, Feeling.SLEEPY -> {}
        }
    }

    // ---- Ordres de l'interface, à poster sur le fil du rendu ----

    /** On vient d'ouvrir l'application : durée de l'absence, à saluer dès la première image. */
    @Volatile var arrival: Long? = null

    /** Plus l'absence a duré, plus l'accueil est grand. */
    private fun greet(a: Actor, gone: Long) {
        if (activity == Activity.SLEEP) return
        attention = time + 9; ideaAt = time + if (gone > 20 * MINUTE) 6.0 else 14.0
        if (gone > 3 * HOUR) { a.play(Clip.STARTLE); a.play(Clip.JUMP); a.play(Clip.JUMP) } else if (gone > 20 * MINUTE) a.play(Clip.WAVE)
    }

    fun give(f: Food) { idea = null; actor?.paw = false; if (meal == null) { val a = actor ?: return; meal = Meal(f, if (a.pose.x > 0) -.35 else .35); a.now(Clip.STARTLE); attention = time + 12 } }

    fun throwBall() {
        val f = home.tell { play(System.currentTimeMillis()) } ?: return
        val a = actor ?: return
        if (f == Feeling.SURPRISED) react(a, f)
        ball.x = between(-.5, .5); ball.depth = .0; ball.y = .5; serve(a)
        attention = time + 25; sync = .0; idea = null; a.paw = false
    }

    /** Une cloche vers elle, à hauteur de tête. */
    private fun serve(a: Actor) {
        val h = body?.height?.toDouble() ?: 1.5
        (rally ?: rally(a, body ?: return)).mine = true; breather = .0; volley = 0
        ball.lob((a.pose.x + between(-.4, .4)).coerceIn(-.9, .9), .3, h + 1.2, h + Actor.HEADER_LIFT)
    }

    fun perform(t: Trick) { actor?.let { it.now(Clip.of(t)); attention = time + 7 } }
    fun feel(f: Feeling) { actor?.let { react(it, f); attention = time + 7 } }
    fun play(c: Clip) { actor?.let { it.play(c); attention = time + 7 } }
    fun listen(on: Boolean) { attention = if (on) time + 600 else time + 5; if (on) actor?.play(Clip.TILT) }
    fun refreshSoon() { sync = .0 }

    // ---- Le lien : la main, les capteurs, les idées, le salut ----

    private var trust = .0
    private var salute: List<Stroke> = emptyList()
    private var greeting = Greeting(salute)
    private var snore = false
    /** Ce doigt a déjà servi à répondre. */
    private var answered = false
    private var startX = .0; private var startY = .0

    /** Dans la main. */
    private var gripped = .0
    private var carrySpeed = .0
    private var carriedFor = .0
    private var snug = false
    private var nap = .0

    private fun lift(a: Actor) {
        val b = body ?: return
        val u = frame.unit * frame.scale(a.pose.depth) * zoom
        petting = false; idea = null; a.paw = false; rally?.mine = false; if (stunt > 0) { stunt = 0; ball.toss(.4, .5, .0) }
        settling = -1.0; drowsy = home.ask { bedtime(System.currentTimeMillis()) || life.fatigue >= .55 } == true; a.rest = Look.NEUTRAL
        gripped = ((foot(a) - lastY) / u).coerceIn(b.height * .3, b.height * 1.0)
        a.grab(); a.hand(a.pose.x, .25)
        carriedFor = .0; carrySpeed = .0; snug = false
        a.fuss = if (a.asleep) .0 else 1.0
        tell(Cue.Purr(false)); tell(Cue.Lifted)
        if (!a.asleep) tell(Cue.Heard(Noise.SQUEAK))
    }

    private fun hold(a: Actor, dt: Double) {
        carriedFor += dt; carrySpeed *= kotlin.math.exp(-dt * 3); attention = time + 6
        val now = System.currentTimeMillis()
        val patience = home.ask { fidget } ?: .0
        a.fuss = if (a.asleep) .0 else ((patience - carriedFor) / 1.2 + 1).coerceIn(.0, 1.0)
        a.watch = .0 to .3
        // Au-dessus de son lit, il descend dedans ; s'il est fatigué, le lit l'appelle.
        a.handDepth = if (a.pose.x < BED_REACH) Decor.BED_DEPTH else .0
        if (drowsy && (time % 1.1) < dt) puff(Puff.SLEEP, frame.x(Decor.BED_X), frame.ground(Decor.BED_DEPTH) - frame.unit * .35f)
        if (!snug && a.fuss == .0 && carriedFor > .8) {
            snug = true
            if (!a.asleep) { val first = home.tell { held(now) } == true; puffs(a, Puff.HEART, 2); tell(Cue.Heard(Noise.COO)); tell(Cue.Snug(first)) }
            tell(Cue.Purr(true))
        }
        // Une main qui ne bouge plus, et quelqu'un en qui il a confiance : il s'endort.
        val still = 5 + 8 * (1 - trust) - 3 * a.tired
        if (snug && !a.asleep && carrySpeed < .35 && carriedFor > patience + still) { a.asleep = true; nap = time + 20; val first = home.tell { dozed(now) } == true; tell(Cue.Dozed(first)) }
        if (a.asleep) nap = max(nap, time + 14)
    }

    private fun letGo(a: Actor) {
        // Endormie, on la repose sans la réveiller.
        val high = a.air
        a.release(); petting = false; tell(Cue.Purr(false))
        if (a.pose.x < BED_REACH) { attention = time + 3; bed(a); return }
        if (!a.asleep && high > 1.3) { tell(Cue.Heard(Noise.WHEE)); a.play(Clip.LAUGH) }
        attention = time + 6; ideaAt = max(ideaAt, time + 14)
    }

    /** Écrits par le capteur, lus ici. */
    @Volatile var lean = .0
    @Volatile var rock = .0
    @Volatile var shaken = false
    private var dizzy = .0
    private var slid = .0
    private var sliding = false
    private var rocked = false

    private fun feel(a: Actor, dt: Double) {
        if (!inApp) return
        // Il grandit en approchant de la vitre, à mesure de ses pas : jamais d'un coup.
        val b = body ?: return
        val close = (a.pose.depth / Actor.CLOSE).coerceIn(.0, 1.0).let { it * it * (3 - 2 * it) }.toFloat()
        val full = frame.w * .58f / (b.cheek * frame.unit * frame.scale(Actor.CLOSE))
        val low = frame.h * .47f + b.chin * full * frame.unit * frame.scale(Actor.CLOSE) - frame.ground(Actor.CLOSE)
        val k = (1 - kotlin.math.exp(-dt * 9)).toFloat()
        zoom += ((if (a.held) 1.1f else 1 + (max(1f, full) - 1) * close) - zoom) * k; sink += (low * close - sink) * k
        a.glued = idea == Idea.GLASS && step == 2
        if (a.pose.press > .6 && !stamped) { stamped = true; tell(Cue.Heard(Noise.SLAP)) } else if (a.pose.press < .1 && stamped) { stamped = false; tell(Cue.Heard(Noise.POP)) }
        if (petting && !a.held && travel < .16 && time - downAt > .42) lift(a)
        if (shaken) {
            shaken = false
            if (!a.held && a.air <= 0) { nap = .0; stunt = 0; if (blocks > 0) topple(a); a.asleep = false; idea = null; a.paw = false; a.slip = .0; a.now(Clip.DIZZY); dizzy = time + Clip.DIZZY.seconds; attention = time + 8; if (ball.live) ball.toss(between(-2.5, 2.5), between(2.0, 4.0), .0); tell(Cue.Dizzy) }
        }
        // Bercé : les yeux se ferment, puis il dort.
        val r = rock
        if (r > .45 && !a.asleep && !a.held && meal == null && time > dizzy) {
            a.rest = Look.SLEEPY; attention = max(attention, time + 2); ideaAt = max(ideaAt, time + 20)
            if (!rocked) { rocked = true; tell(Cue.Heard(Noise.HUM)) }
            if (r >= .98 - .3 * a.tired) { a.hush(); a.asleep = true; idea = null; a.paw = false; nap = time + 40; tell(Cue.Dozed(home.tell { dozed(System.currentTimeMillis()) } == true)) }
        } else if (r < .1) rocked = false
        val tip = if (abs(lean) > .36 && r < .4 && time > dizzy) lean else .0
        if (tip != .0 && ball.live && !held) { ball.vx += tip * 5 * dt }
        if (a.held || a.asleep || a.air > 0) { a.slip = .0; return }
        a.slip += tip * 5.5 * dt; a.slip *= kotlin.math.exp(-dt * if (tip == .0) 4.5 else 1.1)
        if (abs(a.slip) > .3 && !sliding) { sliding = true; a.hush(); idea = null; a.paw = false; if (time > slid) { slid = time + 7; tell(Cue.Slipping) } } else if (abs(a.slip) < .05) sliding = false
        if (abs(a.pose.x) > 1.27 && a.slip * a.pose.x > 0) { if (abs(a.slip) > .5) { tell(Cue.Heard(Noise.BOING)); a.bump(-4.0) }; a.slip *= -.45 }
    }

    private var stamped = false
    private var fog = 0f
    private var fogX = 0f; private var fogY = 0f; private var fogWide = 0f

    /** Son souffle sur la vitre : il s'étale à chaque expiration, et reste un moment après lui. */
    private fun mist(gl: Gl, a: Actor, b: Gl.Body, dt: Double) {
        val on = a.pose.press > .5
        if (on) {
            val s = frame.unit * frame.scale(a.pose.depth) * zoom
            fogX = frame.x(a.pose.x); fogY = foot(a) - s * (b.chin - b.cheek * .5f); fogWide = s * b.cheek
            fog += ((.42f + .3f * max(.0, sin(time * 2.4)).toFloat()) - fog) * (1 - kotlin.math.exp(-dt * 2.2)).toFloat()
        } else fog = max(0f, fog - (dt * .22).toFloat())
        if (fog < .02f) return
        for (i in -1..1) gl.sprite(Decor.MIST, fogX + i * fogWide * .27f, fogY + abs(i) * fogWide * .05f, fogWide * (.46f + .26f * fog - .1f * abs(i)), fog * .7f)
    }

    /** Une idée à elle : aller chercher, revenir, proposer, attendre. Jamais d'insistance. */
    private var idea: Idea? = null
    /** Un menu est ouvert par-dessus la chambre. */
    @Volatile var crowded = false
    private var step = 0
    private var ideaAt = 9.0
    private var until = .0
    private var side = 1
    private var gift = Gift.PEBBLE
    /** L'objet au sol, et son envol quand on l'accepte. */
    private var propX = .0
    private var rise = -1.0

    private fun start(i: Idea) {
        idea = i; step = 0; side = if (random.nextBoolean()) 1 else -1; rise = -1.0
        if (i == Idea.GIFT) gift = home.ask { gift() } ?: gift
        actor?.hush()
    }

    private fun pursue(a: Actor): Boolean {
        if (!inApp) return false
        // Version de développement : une idée soufflée de l'extérieur.
        if (time > 3) org.moflo.app.Debug.idea?.let { org.moflo.app.Debug.idea = null; start(it) }
        val i = idea
        if (i == null) {
            a.reach = 1.05
            val busy = petting || held || time < touchUntil || (ball.live && !ball.still) || time < breather || teaching || stunt > 0 || settling >= 0 || crowded
            if (busy) { ideaAt = max(ideaAt, time + 12); return false }
            if (time < ideaAt || a.clip != null || rock > .2) return false
            ideaAt = time + between(32.0, 60.0)
            start(home.ask { idea(System.currentTimeMillis(), random.nextDouble()) } ?: return false)
            return true
        }
        // Un menu s'ouvre : il recule, il gênerait.
        if (i == Idea.GLASS && crowded) { idea = null; attention = time + 5; return false }
        attention = max(attention, time + 4)
        val fetch = i == Idea.GIFT || i == Idea.BALL || i == Idea.BOWL || i == Idea.DRAW || i == Idea.BED
        when (step) {
            0 -> if (fetch) {
                // Elle file hors de la chambre et revient avec quelque chose dans la bouche.
                a.reach = 2.4; a.watch = side.toDouble() to .0; a.goTo(side * 2.3, .22, 2.6)
                if (abs(a.pose.x - side * 2.3) < .1) { step = 1; if (i == Idea.BALL) { ball.live = false }; tell(Cue.Heard(Noise.RUSTLE)) }
            } else step = 1
            1 -> {
                a.goTo(if (i == Idea.GLASS) .0 else side * -.12, if (i == Idea.GLASS) Actor.CLOSE else .04, if (fetch) 1.9 else if (i == Idea.GLASS) .8 else 1.6)
                a.facing = -.2
                if (!a.moving) {
                    step = 2; a.reach = 1.05; propX = a.pose.x + side * .62; tell(Cue.Wants(i))
                    until = time + when (i) { Idea.GIFT -> 26.0; Idea.BALL, Idea.BOWL, Idea.DRAW -> 20.0; Idea.SALUTE -> 14.0; Idea.BED -> 24.0; Idea.GLASS -> 13.0; else -> 9.0 }
                    when (i) {
                        Idea.GIFT -> { a.play(Clip.NOD); tell(Cue.Heard(Noise.POP)) }
                        Idea.BALL -> { ball.x = propX; ball.depth = .0; ball.y = .5; ball.toss(.0, .0, .0); a.play(Clip.JUMP) }
                        Idea.BOWL -> { a.play(Clip.TILT); tell(Cue.Heard(Noise.KICK)) }
                        Idea.GLASS -> a.play(Clip.KNOCK)
                        Idea.FIVE -> {}
                        Idea.SALUTE -> a.play(Clip.WAVE)
                        Idea.DRAW -> { a.play(Clip.SCRIBBLE); tell(Cue.Heard(Noise.POP)) }
                        Idea.DEAR -> { a.play(Clip.CUDDLE); puffs(a, Puff.HEART, 3) }
                        Idea.BED -> a.play(Clip.YAWN)
                        Idea.CHAT -> a.play(if (random.nextBoolean()) Clip.NOD else Clip.TILT)
                        Idea.SHOW -> show(a)
                    }
                }
            }
            else -> {
                a.goTo(a.pose.x, a.pose.depth)
                if (rise >= 0) { if (rise > .9) idea = null; return true }
                if (i == Idea.FIVE) a.paw = true
                if (i == Idea.BED) a.rest = Look.SLEEPY
                a.facing = if (fetch) side * .35 else if (i == Idea.GLASS) .0 else -.12
                // Un coup d'œil à toi, un coup d'œil à l'objet.
                if (time > touchUntil) a.watch = if (fetch && sin(time * 1.7) > .25) side * .8 to -.7 else .0 to if (i == Idea.GLASS) .0 else .15
                if (a.idle && time > pauseUntil && i != Idea.GLASS) { pauseUntil = time + between(3.0, 5.0); if (i != Idea.FIVE) a.play(if (random.nextBoolean()) Clip.TILT else Clip.NOD) }
                if (time > until) {
                    a.paw = false; idea = null; if (i == Idea.BED) a.rest = Look.NEUTRAL
                    if (i == Idea.GIFT) { home.tell { keep(System.currentTimeMillis()) }; tell(Cue.Kept) }
                }
            }
        }
        return true
    }

    /** La première fois qu'il réussit quelque chose, c'est devant toi. */
    private fun show(a: Actor) {
        val now = System.currentTimeMillis()
        val t = home.ask { life.path.fresh() }
        if (t == null) { idea = null; return }
        val rank = home.tell { showed(t, now) } ?: 1
        tell(Cue.Shown(t, rank)); puffs(a, Puff.STAR, 6); sync = .0
        when (t) {
            Talent.DRAW -> { a.play(Clip.SCRIBBLE); a.play(Clip.JUMP) }
            Talent.SONG -> a.play(Clip.SING)
            Talent.BALL -> { idea = null; ball.x = a.pose.x + .5; ball.depth = a.pose.depth; ball.y = .0; start(min(3, rank)); showedAt = time }
            Talent.TALK -> { a.play(Clip.NOD); a.play(Clip.LAUGH) }
            Talent.FRIENDS -> { a.play(Clip.WAVE); a.play(Clip.JUMP) }
        }
    }

    /** L'objet qu'elle porte ou qu'elle a posé. */
    private fun prop(gl: Gl, a: Actor, b: Gl.Body, dt: Double) {
        val i = idea ?: return
        if (step == 0 || i == Idea.GLASS || i == Idea.FIVE || i == Idea.SALUTE || i == Idea.DEAR || i == Idea.SHOW || i == Idea.CHAT) return
        val s = frame.unit * frame.scale(a.pose.depth)
        val cell = if (i == Idea.GIFT) Decor.cell(gift) else if (i == Idea.DRAW) Decor.PENCIL else if (i == Idea.BED) Decor.PILLOW else Decor.BOWL
        if (step == 1) {
            val x = frame.x(a.pose.x) + s * b.growth.size.toFloat() * .72f * sin(a.pose.yaw).toFloat(); val y = foot(a) - s * (b.height * .46f + a.pose.lift.toFloat())
            if (i == Idea.BALL) toy?.draw(x, y, s, night.toFloat(), 0f, 20f) else gl.sprite(cell, x, y, s * .5f)
            return
        }
        if (i == Idea.BALL) return
        val x = frame.x(propX); val y = frame.ground(.0)
        if (rise >= 0) { rise += dt; val k = min(1.0, rise / .9).toFloat(); gl.sprite(cell, x + (frame.w / 2f - x) * k, y - s * (.3f + 2.4f * k), s * (.62f + .5f * k), min(1f, (1 - k) * 3), sin(rise * 9).toFloat() * .2f); return }
        gl.shadow(x, y, s * .6f, .35f)
        gl.sprite(cell, x, y - s * (.28f + .05f * abs(sin(time * 3)).toFloat()), s * .62f)
    }

    /** Un doigt se pose alors qu'elle attend quelque chose. Vrai si c'était la réponse. */
    private fun answer(a: Actor, onIt: Boolean, x: Double, y: Double): Boolean {
        val i = idea ?: return false
        if (step < 2 || rise >= 0) return false
        val now = System.currentTimeMillis()
        val onProp = hypot(x - frame.x(propX), y - (frame.ground(.0) - frame.unit * .3)) < frame.unit * .55
        when (i) {
            Idea.GIFT -> { if (!onProp) return false; rise = .0; home.tell { accept(gift, now) }; puffs(a, Puff.STAR, 6); a.now(Clip.JUMP); tell(Cue.Taken(gift)); sync = .0 }
            Idea.BOWL -> { if (!onProp) return false; until = time + 25; tell(Cue.Feed) }
            Idea.FIVE -> { if (!onIt) return false; a.paw = false; idea = null; home.tell { met() }; a.now(Clip.JUMP); puffs(a, Puff.STAR, 5); tell(Cue.Clap) }
            Idea.GLASS -> { if (!onIt) return false; idea = null; home.tell { met() }; a.now(Clip.STARTLE); a.play(Clip.LAUGH); puffs(a, Puff.HEART, 3); tell(Cue.Boop) }
            Idea.BALL -> { if (hypot(x - frame.x(ball.x), y - frame.ground(ball.depth)) < frame.unit * .6) idea = null; return false }
            Idea.DRAW -> { if (!onProp) return false; idea = null; tell(Cue.Draw) }
            Idea.DEAR -> { if (!onIt) return false; idea = null; home.tell { met() }; a.now(Clip.CUDDLE); puffs(a, Puff.HEART, 4); tell(Cue.Boop) }
            Idea.SALUTE, Idea.BED, Idea.SHOW, Idea.CHAT -> return false
        }
        ideaAt = time + between(20.0, 40.0)
        return true
    }

    /** La lampe, la plante, la tour : la chambre aussi répond au doigt. */
    private fun around(x: Double, y: Double): Boolean {
        fun on(p: Triple<Float, Float, Float>) = hypot(x - p.first, y - p.second) < max(p.third * 1.25f, frame.unit * .26f)
        val a = actor ?: return false
        if (on(Decor.lamp(frame))) { switch(); return true }
        if (blocks > 0 && fall < 0 && abs(x - frame.x(towerX)) < frame.unit * .3 && y in (frame.ground(.22) - frame.unit * .36 * blocks)..frame.ground(.1).toDouble()) { topple(a); return true }
        val pot = Decor.pot(frame)
        if (on(pot) && !a.asleep) {
            if (home.tell { water(System.currentTimeMillis()) } == true) { repeat(5) { puff(Puff.DROP, pot.first, pot.second - pot.third) }; a.play(Clip.JUMP); tell(Cue.Watered); sync = .0 } else a.play(Clip.TILT)
            return true
        }
        return false
    }

    /** On lui apprend un salut : tous les gestes comptent, aucun ne caresse. */
    @Volatile var teaching = false

    fun teach(on: Boolean) { teaching = on; idea = null; actor?.let { it.paw = false; it.hush(); if (on) { nap = .0; it.asleep = false; home.tell { begin(System.currentTimeMillis()) }; it.play(Clip.TILT) } }; ball.live = false; attention = time + 8 }

    /** Ce qu'elle a encore à rejouer du salut. */
    private val echo = ArrayDeque<Stroke>()
    private var echoed = false

    /** Elle le refait à son tour, à sa façon. */
    fun recite() { echo.clear(); echo.addAll(salute); echoed = true; idea = null; actor?.let { it.paw = false; it.hush() } }

    private fun reply(a: Actor): Boolean {
        if (!echoed) return false
        attention = max(attention, time + 5); a.facing = -.2
        if (a.clip != null) return true
        val s = echo.removeFirstOrNull()
        if (s == null) { echoed = false; a.play(Clip.JUMP); puffs(a, Puff.HEART, 4); return true }
        a.brief(Clip.of(s))
        tell(Cue.Stroked(s, 0))
        return true
    }

    /** Un geste de tous les jours : avance-t-il dans le salut ? Vrai quand il l'achève. */
    private fun salute(s: Stroke): Boolean {
        if (salute.isEmpty() || echoed) return false
        val n = greeting.hear(s, time)
        if (n >= 2) tell(Cue.Stroked(s, n))
        if (n < salute.size) return false
        val a = actor ?: return false
        nap = .0; a.asleep = false
        home.tell { begin(System.currentTimeMillis()); saluted(System.currentTimeMillis()) }
        petting = false; held = false; attention = time + 12; recite(); tell(Cue.Purr(false)); tell(Cue.Saluted)
        return true
    }

    /** Position en fractions de l'écran. */
    fun touch(what: Touch, fx: Double, fy: Double) {
        val a = actor ?: return
        val b = body ?: return
        val x = fx * frame.w; val y = fy * frame.h; val u = frame.unit
        val s = u * frame.scale(a.pose.depth) * zoom
        val cx = frame.x(a.pose.x); val foot = foot(a)
        val dx = (x - cx) / s; val up = ((foot - y) / s - a.air) / b.height
        val onIt = abs(dx) < .95 * b.growth.size && up in -.1..1.15
        val bx = frame.x(ball.x); val by = frame.ground(ball.depth) - (.19 + ball.y) * u
        touchUntil = time + 2.5
        if (!a.asleep) a.watch = (dx / 1.6).coerceIn(-1.0, 1.0) to ((up - .62) * 1.4).coerceIn(-1.0, 1.0)
        when (what) {
            Touch.DOWN -> {
                downAt = time; travel = .0; stroke = .0; speedX = .0; speedY = .0; startX = x; startY = y
                answered = !teaching && ((!onIt && around(x, y)) || answer(a, onIt, x, y))
                if (teaching || answered) {}
                else if (ball.live && hypot(x - bx, y - by) < u * .5) held = true
                else if (onIt) { petting = true; pettedSince = .0; a.halt() }
            }
            Touch.MOVE -> {
                val mx = (x - lastX) / u; val my = (y - lastY) / u
                travel += hypot(mx, my)
                if (a.held) { a.hand((x - frame.w / 2) / u / 1.02, (foot - y) / s - gripped); carrySpeed = carrySpeed * .7 + hypot(mx, my) * 30 * .3 }
                else if (held) {
                    ball.x = (ball.x + mx / 1.02).coerceIn(-1.5, 1.5); ball.y = (ball.y - my).coerceIn(.0, 3.5)
                    speedX = speedX * .6 + mx * 30 * .4; speedY = speedY * .6 - my * 30 * .4
                } else if (petting && onIt) {
                    a.lean = (dx * 1.4).coerceIn(-1.0, 1.0)
                    stroke += hypot(mx, my)
                    if (pettedSince > .25) tell(Cue.Purr(true))
                    // Une caresse compte tous les passages de main, pas à chaque pixel.
                    if (stroke > 1.3) { stroke = .0; pet(a, up) }
                }
            }
            Touch.UP -> {
                val mark = Stroke.of((x - startX) / u, (y - startY) / u, travel, time - downAt)
                if (a.held) letGo(a)
                else if (teaching) mark?.let { a.bump(-2.5); tell(Cue.Stroked(it, 0)) }
                else if (inApp && mark != null && salute(mark)) {}
                else if (held) { held = false; if (travel < .15) serve(a) else { rally?.mine = true; breather = .0; volley = 0; ball.toss(speedX.coerceIn(-3.2, 3.2), speedY.coerceIn(-1.0, 4.5), .12) }; tell(Cue.Kick(false)); home.tell { play(System.currentTimeMillis()) }; attention = time + 25 }
                else if (petting) { if (travel < .15 && time - downAt < .5) { a.bump(-3.0); pet(a, up) } }
                else if (!answered && travel < .15 && time - downAt < .4) {
                    // Un petit tap sur le sol : elle vient voir.
                    if (y > frame.ground(1.0) - u * .2) { val d = ((frame.ground(.0) - y) / (frame.ground(.0) - frame.ground(1.0))).coerceIn(.0, 1.0); a.hush(); a.goTo((x - frame.w / 2) / u / 1.02, d, 1.5); a.play(Clip.SNIFF); pauseUntil = time + 3; attention = .0 }
                }
                petting = false; tell(Cue.Purr(false))
            }
        }
        lastX = x; lastY = y
    }

    private fun pet(a: Actor, up: Double) {
        val away = abs(a.pose.yaw) > 1.5
        val zone = if (up > .74) Zone.HEAD else if (away) Zone.BACK else if (up > .4) Zone.CHEEK else Zone.BELLY
        val (f, t) = home.tell { pet(zone, System.currentTimeMillis()) } ?: return
        react(a, f); tell(Cue.Petted(f, t))
        if (f != Feeling.SLEEPY) attention = max(attention, time + 4)
        sync = min(sync, .1)
    }
}

/** À gauche de cette limite, la main le tient au-dessus de son lit. */
private const val BED_REACH = -.42

/** L'œuf : on le réchauffe de la main, il bouge, puis ses facettes s'envolent. */
class Egg(private val sheet: Sheet, cue: (Cue) -> Unit) : Scene(cue) {
    private var egg: Gl.Solid? = null
    private var body: Gl.Body? = null
    private var baby: Actor? = null
    private var warmth = .0
    private var wobble = .0
    private var burst = -1.0
    private var over = .0
    private var lastX = .0; private var lastY = .0
    private var told = 0

    override val rate = 30

    override fun start(gl: Gl) {
        val c = sheet.colors
        // Sa coquille annonce ses couleurs, sans rien dire de sa forme.
        val r = Rng("${sheet.seed}/coquille")
        val tones = IntArray(80) { if (r.next() < .16) c.accent else if (r.next() < .5) blend(c.main, c.belly, .35) and 0xFFFFFF else c.main }
        val v = Mesh.ball(tones, 1.0, 2)
        for (i in v.indices step Mesh.STRIDE) { val y = v[i + 1]; val k = .78f - .16f * y; v[i] *= k; v[i + 2] *= k; v[i + 1] = y * 1.02f }
        egg = gl.Solid(v)
        body = gl.Body(sheet, Growth(.0), emptySet(), null)
        baby = Actor(sheet).also { a -> a.emit = { p -> val (x, y) = over(a, body!!); puff(p, x, y) }; a.place(.0, .3); a.facing = -.4 }
    }

    override fun resize(gl: Gl, w: Int, h: Int) { frame = Frame(w, h); gl.background(Decor.nest(frame)) }

    fun touch(what: Touch, fx: Double, fy: Double) {
        val x = fx * frame.w; val y = fy * frame.h
        val on = hypot(x - frame.x(.0), y - frame.ground(.3) + frame.unit * 1.0) < frame.unit * 1.5
        if (burst < 0 && on) {
            warmth += when (what) { Touch.MOVE -> min(.03, hypot(x - lastX, y - lastY) / frame.unit * .034); Touch.DOWN -> .02; Touch.UP -> .0 }
            if (what != Touch.UP) wobble = max(wobble, .5 + warmth)
            tell(Cue.Purr(what != Touch.UP))
            val step = (warmth * 20).toInt()
            if (step != told) { told = step; tell(Cue.Warm(min(1.0, warmth).toFloat())) }
            if (warmth >= 1) { burst = .0; tell(Cue.Purr(false)); tell(Cue.Hatched) }
        } else if (burst > 1) baby?.watch = ((x - frame.x(.0)) / frame.unit / 1.6).coerceIn(-1.0, 1.0) to .2
        if (what == Touch.UP) tell(Cue.Purr(false))
        lastX = x; lastY = y
    }

    override fun frame(gl: Gl, dt: Double) {
        time += dt
        gl.begin()
        val x = frame.x(.0); val y = frame.ground(.3)
        // De temps en temps, il bouge tout seul : quelqu'un attend là-dedans.
        if (burst < 0 && (time % 3.4) < dt) wobble = max(wobble, .35 + warmth * .5)
        wobble *= kotlin.math.exp(-dt * 2.2)
        val e = egg ?: return
        if (burst < 0) {
            gl.shadow(x, y, frame.unit * 2.2f, .5f)
            val tilt = (sin(time * 17) * wobble * 9).toFloat()
            e.draw(x, y - frame.unit * 1.0f, frame.unit, 0f, tilt, 25f + tilt, 1 + (sin(time * 5) * .012 * (1 + warmth * 2)).toFloat())
        } else {
            burst += dt
            over += dt
            if (burst - dt <= .0) { repeat(10) { puff(Puff.STAR, x, y - frame.unit) }; baby?.play(Clip.STARTLE); baby?.play(Clip.YAWN); baby?.play(Clip.JUMP); baby?.play(Clip.TILT) }
            actor(gl, baby!!, body!!, dt, 0f)
            if (burst < .9) { val t = (burst / .9).toFloat(); e.draw(x, y - frame.unit, frame.unit, 0f, 0f, 25f, 1f, t * 2.6f, 1 - t) }
            if (over > 1.5 && baby!!.watch == null) baby!!.watch = .0 to .2
        }
        bits(gl, dt)
    }
}

/** Deux créatures dans la cour, qui jouent la scène écrite par [Encounter]. */
class Yard(private val meeting: Encounter, cue: (Cue) -> Unit) : Scene(cue) {
    private val actors = listOf(Actor(meeting.a.sheet), Actor(meeting.b.sheet))
    private var bodies: List<Gl.Body> = emptyList()
    private var next = 0
    private var clock = -.6
    private var done = false

    override val rate = 30

    override fun start(gl: Gl) {
        bodies = listOf(meeting.a, meeting.b).map { gl.Body(it.sheet, Growth(it.age / 100.0), it.worn, null) }
        if (clock < 0) {
            actors[0].place(-2.6, .25); actors[1].place(2.6, .25)
        }
        actors.forEachIndexed { i, a -> a.emit = { p -> val (x, y) = over(a, bodies[i]); puff(p, x, y) }; a.mood = .4 + .6 * meeting.affinity; a.noise = { n -> tell(Cue.Heard(n, i == 0)) } }
    }

    override fun resize(gl: Gl, w: Int, h: Int) { frame = Frame(w, h, min(w / 4.7f, h / 6.4f), w / 2f, .76f, .12f); gl.background(Decor.yard(frame)) }

    override fun frame(gl: Gl, dt: Double) {
        time += dt; clock += dt
        while (next < meeting.beats.size && meeting.beats[next].at <= clock) beat(meeting.beats[next++])
        actors[0].facing = .75; actors[1].facing = -.75
        for ((i, a) in actors.withIndex()) if (a.watch == null || a.clip == null) a.watch = (if (i == 0) .8 else -.8) to .05
        gl.begin()
        for (i in actors.indices.sortedByDescending { actors[it].pose.depth }) actor(gl, actors[i], bodies[i], dt, 0f)
        bits(gl, dt)
        if (!done && clock > meeting.length + .6) { done = true; tell(Cue.Over) }
    }

    private fun beat(b: Beat) {
        val a = actors[if (b.first) 0 else 1]
        val s = if (b.first) -1 else 1
        when (b.act) {
            Act.ARRIVE -> a.goTo(s * .98, .25, 1.6)
            Act.NAP -> a.asleep = true
            else -> { a.asleep = false; Clip.of(b.act)?.let(a::now) }
        }
        if (b.act == Act.SHARE) puffs(b.first, Puff.QUESTION)
        if (b.act == Act.LAUGH && meeting.affinity > .5) puffs(b.first, Puff.HEART)
        tell(Cue.Beat(b.first, b.act))
    }

    private fun puffs(first: Boolean, p: Puff) { val i = if (first) 0 else 1; val (x, y) = over(actors[i], bodies.getOrNull(i) ?: return); repeat(2) { puff(p, x, y) } }
}

/** Un portrait sur fond transparent : amis, carnet, mélange. */
class Portrait(private val card: Card, private val look: Look = Look.NEUTRAL, private val sheet: Sheet = card.sheet) : Scene({}) {
    private var body: Gl.Body? = null
    override val rate = 1
    override fun start(gl: Gl) { body = gl.Body(sheet, Growth(card.age / 100.0), card.worn, null) }
    override fun resize(gl: Gl, w: Int, h: Int) { frame = Frame(w, h, min(w / 3f, h * .84f / max(1.6f, body!!.height)), w / 2f, .93f, 0f) }
    override fun frame(gl: Gl, dt: Double) {
        gl.begin()
        val p = Pose().apply { depth = .0; look = this@Portrait.look; yaw = -.45 }
        body!!.draw(p, frame.x(.0), frame.ground(.0), frame.unit, 0f)
    }
}
