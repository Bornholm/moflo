package org.moflo.core

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Une balle. Hauteurs depuis le sol, distances en unités de créature. */
class Ball {
    var x = .5; var depth = .2; var y = .0; var vx = .0; var vy = .0; var vz = .0; var turn = .0
    var live = false
    /** Plus elle est forte, plus le jeu est vif. */
    var gravity = GRAVITY
    var bounces = 0
        private set
    /** Elle s'écrase un peu à chaque choc. */
    var squash = 1.0
        private set
    val still get() = abs(vx) + abs(vz) < .06 && y < .01 && abs(vy) < .3

    fun toss(vx: Double, vy: Double, vz: Double) { this.vx = vx; this.vy = vy; this.vz = vz; live = true }

    /** Une cloche qui monte à [apex] et redescend à la hauteur [end] exactement en ([tx], [td]). Rend la durée du vol. */
    fun lob(tx: Double, td: Double, apex: Double, end: Double): Double {
        val high = max(apex, max(y, end) + .15)
        val up = sqrt(2 * gravity * (high - y))
        val t = up / gravity + sqrt(2 * (high - end) / gravity)
        toss((tx - x) / t, up, (td - depth) / t)
        squash = .72
        return t
    }

    fun update(dt: Double) {
        var left = dt
        while (left > 1e-9) { val d = min(left, STEP); step(d); left -= d }
        squash += (1 - squash) * (1 - exp(-dt * 14))
    }

    private fun step(dt: Double) {
        y += vy * dt - gravity * dt * dt / 2; vy -= gravity * dt; x += vx * dt; depth += vz * dt
        if (y <= 0) {
            y = .0
            if (vy < -.7) { bounces++; squash = 1 - min(.35, -vy * .07); vy = -vy * .6; vx *= .86; vz *= .86 } else vy = .0
        }
        if (y == .0) { val f = exp(-dt * 1.3); vx *= f; vz *= f }
        if (x < -WALL && vx < 0 || x > WALL && vx > 0) vx *= -.7
        if (depth < 0 && vz < 0 || depth > 1 && vz > 0) vz *= -.7
        turn -= vx * dt / RADIUS * .8
    }

    fun copy() = Ball().also { it.x = x; it.depth = depth; it.y = y; it.vx = vx; it.vy = vy; it.vz = vz; it.live = live; it.gravity = gravity }

    companion object { const val GRAVITY = 7.5; const val RADIUS = .19; const val WALL = 1.5; const val STEP = 1 / 120.0 }
}

/** Où renvoyer la balle : position, sommet de la cloche, hauteur d'arrivée. */
class Aim(val x: Double, val depth: Double, val apex: Double, val end: Double = .0)

/**
 * La créature joue à la balle. Elle prévoit la trajectoire, court là où la
 * balle va tomber, et choisit : la tête si elle peut être dessous à temps,
 * la patte sinon. La balle ne part qu'à l'instant du contact.
 */
class Rally(private val a: Actor, private val ball: Ball, private val head: Double, size: Double, private val random: java.util.Random) {
    /** De 0 à 1 : la part de têtes réussies. */
    var skill = 1.0
    /** À elle de jouer. Faux quand la balle est partie vers quelqu'un d'autre. */
    var mine = true
    var hurry = 2.4
    /** Distance entre le milieu du corps et une balle au pied. */
    val foot = .5 * size + .24
    /** Où la balle est renvoyée. Vers elle-même : elle jongle. */
    var target: () -> Aim = { Aim(.0, .0, 2.8) }
    var onHit: (Clip) -> Unit = {}
    var onMiss: () -> Unit = {}
    /** Renvoyer à elle-même garde la balle. */
    var solo = false

    private class Plan(val clip: Clip, val wait: Double, val x: Double, val depth: Double, val side: Int)
    private var plan: Plan? = null
    private var think = .0
    private val touch = head + Actor.HEADER_LIFT
    private val lead = Clip.HEADER.seconds * Clip.CONTACT
    private val swing = Clip.KICK.seconds * Clip.CONTACT

    fun step(dt: Double) {
        watch()
        if (a.clip != null) return
        a.strafe = true
        if (!mine) { a.facing = lerp(ball.x - a.pose.x) * .5; return }
        think -= dt
        if (think <= 0) { think = .08; plan = foresee() }
        val p = plan ?: return
        a.facing = if (p.clip == Clip.KICK) p.side * .95 else lerp(ball.x - a.pose.x)
        a.goTo(p.x, p.depth, hurry)
        val near = hypot(p.x - a.pose.x, p.depth - a.pose.depth)
        val wait = p.wait - (.08 - think)
        if (p.clip == Clip.HEADER && wait <= lead) header() else if (p.clip == Clip.KICK && near < .12 && wait <= swing) kick(p.side)
    }

    private fun lerp(d: Double) = (d * 1.1).coerceIn(-.9, .9)

    /** Les yeux et la tête suivent la balle, en l'air comme au sol. */
    private fun watch() { a.watch = ((ball.x - a.pose.x) / 1.1).coerceIn(-1.0, 1.0) to ((ball.y + Ball.RADIUS - head * .62) / 1.3).coerceIn(-1.0, 1.0) }

    private fun foresee(): Plan? {
        val b = ball.copy(); val speed = a.top * hurry * .9
        var t = .0; var last = b.y
        while (t < 3) {
            b.update(Ball.STEP * 2); t += Ball.STEP * 2
            // Assez de temps pour courir, après un départ arrêté.
            val run = max(.0, t - .12) * speed + .12
            if (last > touch && b.y <= touch && t >= lead * .7 && hypot(b.x - a.pose.x, b.depth - a.pose.depth) < run && abs(b.x) < a.reach + .1 && b.depth in .0..1.0)
                return Plan(Clip.HEADER, t, b.x, (b.depth + .03).coerceIn(.0, 1.0), 0)
            if (b.y < .14 && abs(b.vy) < 1.2 && abs(b.vx) < 1.3) {
                val near = if (b.x > a.pose.x) 1 else -1
                val side = if (abs(b.x - near * foot) <= a.reach) near else -near
                val x = b.x - side * foot
                if (hypot(x - a.pose.x, b.depth - a.pose.depth) < run) return Plan(Clip.KICK, t, x, b.depth, side)
            }
            last = b.y
        }
        return null
    }

    private fun header() {
        plan = null
        val good = random.nextDouble() < skill
        a.strike(Clip.HEADER, { ball.x }) {
            if (abs(ball.x - a.pose.x) > .5 || abs(ball.y - touch) > .5) return@strike
            // La balle repart du dessus de la tête, où qu'elle ait été à un cheveu près.
            ball.y = touch; ball.x += (a.pose.x - ball.x) * .4
            if (good) send(Clip.HEADER) else { ball.toss((if (random.nextBoolean()) 1 else -1) * (.35 + random.nextDouble() * .3), 1.1, -.05); a.play(if (a.sheet.temper == "grognon") Clip.SHAKE else Clip.LAUGH); onMiss() }
        }
    }

    private fun kick(side: Int) {
        plan = null
        a.facing = side * .95
        a.strike(Clip.KICK, { ball.x - side * foot }) {
            if (abs(ball.x - side * foot - a.pose.x) < .35 && ball.y < .6) send(Clip.KICK)
        }
    }

    private fun send(how: Clip) {
        val g = target()
        ball.lob(g.x, g.depth, g.apex, g.end)
        mine = solo
        think = .0
        onHit(how)
    }
}

// ---------- Les jeux ----------

/** Une passe chacun. La partie s'arrête quand la balle touche le sol de ton côté. */
class PassGame(private val a: Actor, private val ball: Ball, private val head: Double, size: Double, skill: Double, private val random: java.util.Random) {
    val rally = Rally(a, ball, head, size, random).also { it.skill = skill }
    var score = 0
        private set
    var over = false
        private set
    var onScore: (Int) -> Unit = {}
    var onOver: () -> Unit = {}
    private var floor = 0

    init {
        ball.x = .3; ball.depth = .22; ball.y = .0; ball.toss(.0, .0, .0)
        a.place(-.75, .34)
        rally.target = { floor = ball.bounces; Aim((random.nextDouble() * 1.7 - .85) * min(1.0, .45 + score * .05), .0, head + 1.15) }
    }

    /** La balle est-elle à toi ? */
    val yours get() = !over && !rally.mine

    /** Le temps de s'installer avant la première balle. */
    private var ready = 1.6

    fun step(dt: Double) {
        if (ready > 0) { ready -= dt; a.watch = .0 to .15; a.facing = .3; return }
        ball.gravity = Ball.GRAVITY * min(1.9, .82 + score * .04)
        rally.hurry = 2.4 * sqrt(ball.gravity / Ball.GRAVITY) + .2
        if (over) return
        ball.update(dt)
        // Tant qu'on n'a pas réussi une passe, rien n'est perdu : elle va rechercher la balle.
        if (yours && ball.bounces > floor && score == 0) rally.mine = true
        if (yours && ball.bounces > floor) { over = true; a.watch = .0 to .2; a.facing = -.3; a.play(if (score > 0) Clip.LAUGH else Clip.TILT); onOver(); return }
        rally.step(dt)
        // La passe faite, elle revient au milieu et attend.
        if (yours && a.clip == null) a.goTo(a.pose.x * .5, .36, 1.2)
    }

    /** Un doigt posé à ([dx], [dy]) du centre de la balle. Taper d'un côté l'envoie de l'autre. */
    fun tap(dx: Double, dy: Double): Boolean {
        if (!yours || ball.vy > 1.2 || hypot(dx, dy) > REACH) return false
        val x = (a.pose.x - dx / REACH * .8 + (random.nextDouble() - .5) * .5).coerceIn(-.95, .95)
        ball.lob(x, .34, head + 1.25, head + Actor.HEADER_LIFT)
        rally.mine = true
        score++
        onScore(score)
        return true
    }

    companion object { const val REACH = .62 }
}

/** Elle se cache sous un carton, les cartons s'échangent : où est-elle ? */
class BoxGame(private val a: Actor, private val gap: Double, private val random: java.util.Random) {
    enum class Step { PLACE, COVER, MIX, PICK, FOUND, LOST, OVER }

    class Box { var x = .0; var depth = .3; var lift = HIGH; var tilt = .0 }

    val boxes = List(3) { Box() }
    var step = Step.PLACE
        private set
    /** Le carton qui la cache. */
    var hidden = 1
        private set
    var score = 0
        private set
    val covered get() = boxes[hidden].lift < .25 && step != Step.PLACE
    var onScore: (Int) -> Unit = {}
    var onOver: () -> Unit = {}
    var onTurn: (Boolean) -> Unit = {}
    /** Un carton touche le sol, ou deux s'échangent. */
    var onMove: () -> Unit = {}

    private var t = .0
    private var swaps = 0
    private var pair = 0 to 1
    private var start = .0 to .0
    private var chosen = 0

    init { a.reach = gap + .2; a.place(.0, .3); setUp() }

    private fun go(s: Step) { step = s; t = .0 }

    private fun setUp() {
        hidden = random.nextInt(3)
        boxes.forEachIndexed { i, b -> b.x = (i - 1) * gap; b.depth = .3; b.lift = HIGH; b.tilt = .0 }
        a.strafe = false; a.goTo(boxes[hidden].x, .3, 2.2); a.facing = -.2
        go(Step.PLACE)
    }

    /** Durée d'un échange : de plus en plus courte. */
    val pace get() = max(.3, .8 - score * .06)

    fun step(dt: Double) {
        t += dt
        when (step) {
            Step.PLACE -> if (!a.moving && t > .7) { a.now(Clip.HIDE); go(Step.COVER) }
            Step.COVER -> {
                boxes.forEachIndexed { i, b ->
                    val from = if (i == hidden) .55 else .12 * i
                    val k = ((t - from) / .42).coerceIn(.0, 1.0); val was = b.lift
                    b.lift = HIGH * (1 - k * k)
                    if (was > 0 && b.lift == .0) onMove()
                }
                if (t > 1.35) { swaps = 3 + score; swap() }
            }
            Step.MIX -> {
                val k = (t / pace).coerceIn(.0, 1.0); val e = k * k * (3 - 2 * k)
                val (i, j) = pair
                boxes[i].x = start.first + (start.second - start.first) * e; boxes[j].x = start.second + (start.first - start.second) * e
                boxes[i].depth = .3 - .28 * sin(k * Math.PI); boxes[j].depth = .3 + .3 * sin(k * Math.PI)
                boxes[i].tilt = -.08 * sin(k * 2 * Math.PI) * (if (start.second > start.first) 1 else -1); boxes[j].tilt = -boxes[i].tilt
                if (k >= 1) { boxes[i].tilt = .0; boxes[j].tilt = .0; if (--swaps > 0) swap() else { go(Step.PICK); onTurn(true) } }
            }
            // Si on hésite longtemps, un carton glousse.
            Step.PICK -> boxes[hidden].tilt = if (t > 4 && t % 3 < .5) sin(t * 45) * .035 else .0
            Step.FOUND -> {
                raise(boxes[chosen], dt)
                if (t > 1.9) { for (b in boxes) b.lift += dt * 9; if (boxes.all { it.lift >= HIGH }) setUp() }
            }
            Step.LOST -> { raise(boxes[chosen], dt); if (t > .8) { if (!shown) { shown = true; reveal(Clip.LAUGH) }; raise(boxes[hidden], dt) }; if (t > 2.4) { go(Step.OVER); onOver() } }
            Step.OVER -> {}
        }
    }

    private var shown = false
    private fun raise(b: Box, dt: Double) { b.tilt = .0; if (b.lift < UP) b.lift = min(UP, b.lift + (UP - b.lift + .1) * dt * 9) }

    private fun swap() {
        val i = random.nextInt(3); val j = (i + 1 + random.nextInt(2)) % 3
        pair = i to j; start = boxes[i].x to boxes[j].x
        go(Step.MIX); onMove()
    }

    private fun reveal(c: Clip) { a.place(boxes[hidden].x, .08); a.facing = -.3; a.watch = .0 to .2; a.now(c) }

    fun pick(i: Int) {
        if (step != Step.PICK) return
        chosen = i; onTurn(false); boxes[hidden].tilt = .0
        if (i == hidden) { score++; reveal(Clip.JUMP); go(Step.FOUND); onScore(score) } else { shown = false; go(Step.LOST) }
    }

    companion object { const val HIGH = 5.5; const val UP = 2.3 }
}

/** Elle enchaîne des gestes, à toi de les refaire. Un de plus à chaque tour. */
class EchoGame(private val a: Actor, known: List<Trick>, private val random: java.util.Random) {
    /** Ses tours à elle d'abord, ceux que tu lui as appris. */
    val moves = (known + listOf(Trick.JUMP, Trick.SPIN, Trick.WAVE, Trick.ROLL)).distinct().take(4).sorted()
    var score = 0
        private set
    var over = false
        private set
    var yours = false
        private set
    var onMove: (Int) -> Unit = {}
    var onTurn: (Boolean) -> Unit = {}
    var onScore: (Int) -> Unit = {}
    var onOver: () -> Unit = {}
    private val chain = ArrayList<Int>()
    private var at = 0
    private var wait = 1.4

    init { a.place(.0, .3); a.facing = -.25; more() }

    private fun more() { var n = random.nextInt(4); if (chain.size > 1 && n == chain.last() && n == chain[chain.size - 2]) n = (n + 1) % 4; chain.add(n); at = 0 }

    private fun play(i: Int) { a.brief(Clip.of(moves[i])); onMove(i) }

    fun step(dt: Double) {
        a.watch = .0 to .15
        if (over || yours) return
        wait -= dt
        if (wait > 0) return
        if (at < chain.size) { play(chain[at++]); wait = max(.95, 1.25 - chain.size * .03) } else { yours = true; at = 0; onTurn(true) }
    }

    fun press(i: Int) {
        if (!yours || over) return
        play(i)
        if (i != chain[at]) { over = true; yours = false; a.play(Clip.LAUGH); onTurn(false); onOver(); return }
        if (++at == chain.size) { yours = false; score = chain.size; onTurn(false); onScore(score); more(); wait = 1.9 }
    }

    /** Pour les tests : la suite attendue. */
    internal val expected: List<Int> get() = chain
}
