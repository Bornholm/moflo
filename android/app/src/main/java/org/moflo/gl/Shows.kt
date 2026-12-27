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

    /** Suit la créature sans trembler à chaque petit bond : on doit pouvoir lire. */
    protected fun follow(a: Actor, b: Gl.Body, dt: Double) {
        val s = frame.unit * frame.scale(a.pose.depth) * zoom
        val x = frame.x(a.pose.x) / frame.w; val y = (frame.ground(a.pose.depth) - s * b.crown * (if (a.asleep) .84f else 1f)) / frame.h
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
        val x = frame.x(p.x); val y = frame.ground(p.depth); val s = frame.unit * frame.scale(p.depth) * zoom
        gl.shadow(x, y, s * 2f * b.growth.size.toFloat() * (1 - .35f * min(1f, p.lift.toFloat())), .42f - .2f * min(1f, p.lift.toFloat()))
        b.draw(p, x, y, s, night)
        follow(a, b, dt)
    }

    /** Au-dessus de la tête. */
    protected fun over(a: Actor, b: Gl.Body) = frame.x(a.pose.x) to frame.ground(a.pose.depth) - b.height * 1.02f * zoom * frame.unit * frame.scale(a.pose.depth)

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
            return if (inApp) (if (quiet) 20 else 30) else if (quiet) 10 else if (slow) 14 else if (a.idle && time > touchUntil && ball.still) 15 else 24
        }

    override fun start(gl: Gl) { toy = gl.Solid(Mesh.ball(intArrayOf(0xFF7D6B, 0xFFFAF0, 0xFF7D6B, 0xFFD166), .19)) }

    override fun resize(gl: Gl, w: Int, h: Int) { frame = if (onCard) Frame.card(w, h) else Frame(w, h); decor = emptyList(); sync = .0; refresh(gl) }

    override fun stop() { body = null; actor = null }

    private fun refresh(gl: Gl) {
        val now = System.currentTimeMillis()
        data class View(val sheet: Sheet, val activity: Activity, val mood: Double, val fatigue: Double, val growth: Growth, val stage: Stage, val worn: Set<Accessory>, val topics: List<Topic>, val night: Boolean)
        val v = home.ask { advance(now); View(life.sheet, life.activity, mood, life.fatigue, life.growth, life.stage, life.worn.toSet(), life.interests, night(now)) } ?: return
        val emblem = v.topics.firstOrNull().takeIf { v.stage == Stage.GROWN }
        val want = listOf(v.sheet.seed, (v.growth.age * 40).toInt(), v.worn, emblem)
        if (want != key) { body?.free(); body = gl.Body(v.sheet, v.growth, v.worn, emblem); key = want; rally = null }
        val a = actor ?: Actor(v.sheet).also { actor = it; it.emit = { p -> val (x, y) = over(it, body!!); puff(p, x, y) }; it.place(.0, .32); pose(it, v.activity) }
        a.mood = v.mood; a.tired = v.fatigue
        // Seul un grognon boude, et c'est son charme : une absence n'est jamais reprochée.
        a.rest = if (v.mood < .1 && v.sheet.temper == "grognon") Look.SULKY else Look.NEUTRAL
        if (v.activity != activity) { activity = v.activity; pauseUntil = .0 }
        val hour = Clock.LOCAL.hour(now)
        night = if (v.night) 1.0 else if (hour in 18.5..24.0) .35 else .0
        // Le décor ne se repeint que lorsqu'il change vraiment.
        val scene = listOf((hour * 6).toInt(), v.topics.take(7), frame.w, frame.h)
        if (scene != decor) { gl.background(if (onCard) Decor.card(frame.w, frame.h, hour) else Decor.room(frame, hour, v.topics)); decor = scene }
    }

    /** Première image : déjà à sa place, comme si elle vivait là avant qu'on regarde. */
    private fun pose(a: Actor, act: Activity) {
        activity = act
        if (onCard) {
            a.asleep = act == Activity.SLEEP || act == Activity.DOZE
            a.facing = -.5
            when (act) { Activity.DANCE, Activity.SING -> a.now(Clip.valueOf(act.name)); Activity.WINDOW, Activity.WAIT -> { a.watch = .8 to .4; a.rest = Look.CURIOUS }; else -> {} }
            repeat(45) { a.update(.033) }
            return
        }
        when (act) {
            Activity.WINDOW -> { a.place(.78, .95); a.facing = 2.6 }
            Activity.STUDY -> { a.place(-.75, .95); a.facing = -2.3 }
            Activity.WAIT, Activity.BEG -> a.place(.0, .05)
            Activity.SLEEP, Activity.DOZE -> a.asleep = true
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
        if (!onCard) plan(a, dt)
        val n = night.toFloat()
        val m = meal
        if (ball.live) {
            if (!held) ball.update(dt)
            val draw = { ball(gl, toy!!, ball, n) }
            if (ball.depth > a.pose.depth) { draw(); actor(gl, a, b, dt, n) } else { actor(gl, a, b, dt, n); draw() }
        } else actor(gl, a, b, dt, n)
        if (m != null) {
            m.y = max(.0, m.y - dt * 3.2)
            val y = frame.ground(.1); val s = frame.unit * .62f * (.45f + .55f * m.left.toFloat())
            gl.shadow(frame.x(m.x), y, frame.unit * .6f, .35f * (1 - m.y.toFloat() * .4f))
            gl.sprite(Decor.cell(m.food), frame.x(m.x), y - s * .42f - m.y.toFloat() * frame.unit, s)
        }
        if (a.asleep) { sleepPuff -= dt; if (sleepPuff < 0) { sleepPuff = 2.4; val (x, y) = over(a, b); puff(Puff.SLEEP, x + frame.unit * .4f, y) } }
        bits(gl, dt)
    }

    private fun between(a: Double, b: Double) = a + random.nextDouble() * (b - a)
    private fun near(a: Actor, x: Double, d: Double) = hypot(a.pose.x - x, a.pose.depth - d) < .12

    /** Que faire maintenant ? La priorité va à la personne, puis à l'activité du moment. */
    private fun plan(a: Actor, dt: Double) {
        if (petting) { pettedSince += dt }
        a.petted = petting && pettedSince > .12
        if (time > touchUntil && !petting) a.watch = if (time < attention) .0 to .15 else null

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
        a.asleep = sleepy && time > attention && near(a, .0, .32)
        if (sleepy && time > attention) { if (!near(a, .0, .32)) a.goTo(.0, .32, .6); return }

        // La balle lancée passe avant le reste.
        if (ball.live && (activity == Activity.BALL || !ball.still || held || time < attention)) {
            val r = rally ?: rally(a, body!!)
            if (held) { a.strafe = true; a.watch = ((ball.x - a.pose.x) / 1.1).coerceIn(-1.0, 1.0) to ((ball.y - 1) / 1.5).coerceIn(-1.0, 1.0); a.facing = ((ball.x - a.pose.x) * .8).coerceIn(-.8, .8); if (a.idle && time > pauseUntil) { pauseUntil = time + 1.6; a.play(Clip.JUMP) }; return }
            // Personne ne l'a rattrapée : au rebond, elle va la chercher.
            if (!r.mine && ball.bounces > landed) r.mine = true
            if (time < breather) {
                a.strafe = true; a.facing = -.2; a.watch = if (sin(time * 1.3) > 0) .0 to .15 else (ball.x - a.pose.x).coerceIn(-1.0, 1.0) to -.5
                return
            }
            r.step(dt)
            return
        }
        a.strafe = false

        if (time < attention) {
            a.goTo(a.pose.x.coerceIn(-.35, .35), .08, 1.5)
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
            Activity.WINDOW -> { a.goTo(.78, .95); a.facing = 2.6; if (random.nextDouble() < .3) a.play(Clip.PEEK) }
            Activity.STUDY -> { a.goTo(-.75, .95); a.facing = -2.3; a.play(if (random.nextBoolean()) Clip.SNIFF else Clip.TILT) }
            Activity.SING, Activity.DANCE -> { a.goTo(.0, .32); a.facing = -.4; a.play(Clip.valueOf(activity.name)) }
            Activity.BALL -> { if (!ball.live) { ball.x = 1.4; ball.depth = .3; ball.toss(-1.4, 1.0, .0) } }
            Activity.STRETCH -> { a.play(Clip.STRETCH); a.play(Clip.YAWN) }
            Activity.WAIT -> { a.goTo(between(-.2, .2), .02); a.facing = between(-.4, .4); if (random.nextDouble() < .5) a.play(if (random.nextDouble() < .6) Clip.TILT else Clip.JUMP); a.watch = .0 to .2 }
            Activity.BEG -> { a.goTo(.0, .05); a.facing = -.2; a.play(if (random.nextBoolean()) Clip.JUMP else Clip.WAVE) }
            Activity.DRAW -> { a.goTo(.1, .2); a.play(Clip.SCRIBBLE) }
            Activity.SLEEP, Activity.DOZE -> {}
        }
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
        attention = time + 9
        if (gone > 3 * HOUR) { a.play(Clip.STARTLE); a.play(Clip.JUMP); a.play(Clip.JUMP) } else if (gone > 20 * MINUTE) a.play(Clip.WAVE)
    }

    fun give(f: Food) { if (meal == null) { val a = actor ?: return; meal = Meal(f, if (a.pose.x > 0) -.35 else .35); a.now(Clip.STARTLE); attention = time + 12 } }

    fun throwBall() {
        val f = home.tell { play(System.currentTimeMillis()) } ?: return
        val a = actor ?: return
        if (f == Feeling.SURPRISED) react(a, f)
        ball.x = between(-.5, .5); ball.depth = .0; ball.y = .5; serve(a)
        attention = time + 25; sync = .0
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

    /** Position en fractions de l'écran. */
    fun touch(what: Touch, fx: Double, fy: Double) {
        val a = actor ?: return
        val b = body ?: return
        val x = fx * frame.w; val y = fy * frame.h; val u = frame.unit
        val s = u * frame.scale(a.pose.depth)
        val cx = frame.x(a.pose.x); val foot = frame.ground(a.pose.depth)
        val dx = (x - cx) / s; val up = (foot - y) / s / b.height
        val onIt = abs(dx) < .95 * b.growth.size && up in -.1..1.15
        val bx = frame.x(ball.x); val by = frame.ground(ball.depth) - (.19 + ball.y) * u
        touchUntil = time + 2.5
        if (!a.asleep) a.watch = (dx / 1.6).coerceIn(-1.0, 1.0) to ((up - .62) * 1.4).coerceIn(-1.0, 1.0)
        when (what) {
            Touch.DOWN -> {
                downAt = time; travel = .0; stroke = .0; speedX = .0; speedY = .0
                if (ball.live && hypot(x - bx, y - by) < u * .5) held = true
                else if (onIt) { petting = true; pettedSince = .0; a.halt() }
            }
            Touch.MOVE -> {
                val mx = (x - lastX) / u; val my = (y - lastY) / u
                travel += hypot(mx, my)
                if (held) {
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
                if (held) { held = false; if (travel < .15) serve(a) else { rally?.mine = true; breather = .0; volley = 0; ball.toss(speedX.coerceIn(-3.2, 3.2), speedY.coerceIn(-1.0, 4.5), .12) }; tell(Cue.Kick(false)); home.tell { play(System.currentTimeMillis()) }; attention = time + 25 }
                else if (petting) { if (travel < .15) { a.bump(-3.0); pet(a, up) } }
                else if (travel < .15 && time - downAt < .4) {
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
        actors.forEachIndexed { i, a -> a.emit = { p -> val (x, y) = over(a, bodies[i]); puff(p, x, y) }; a.mood = .4 + .6 * meeting.affinity }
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
