package org.moflo.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Les visages dessinés d'avance. */
enum class Look { NEUTRAL, HAPPY, SLEEPY, CURIOUS, SULKY }

enum class Puff { HEART, NOTE, SLEEP, STAR, CRUMB, DROP, QUESTION }

/** Les mouvements complets, avec leur durée en secondes. */
enum class Clip(val seconds: Double) {
    SPIN(1.3), JUMP(1.1), WAVE(1.9), DANCE(3.6), ROLL(1.7), SING(3.0), EAT(2.6), NOD(.9), SHAKE(1.0), LAUGH(1.3),
    YAWN(1.9), STRETCH(2.0), SNIFF(1.5), HIDE(2.0), STARTLE(.7), CUDDLE(1.6), SCRIBBLE(3.0), TILT(1.6), PEEK(2.2);

    companion object {
        fun of(t: Trick) = valueOf(t.name)
        fun of(a: Act) = when (a) { Act.ARRIVE, Act.NAP -> null; Act.SHARE -> NOD; else -> valueOf(a.name) }
    }
}

/** La position du corps à un instant. Angles en radians, longueurs en unités de créature. */
class Pose {
    var x = .0
    /** 0 au premier plan, 1 contre le mur. */
    var depth = .3
    var lift = .0
    var yaw = -.6
    var roll = .0
    var squash = 1.0
    var headYaw = .0
    var headPitch = .0
    var headRoll = .0
    var earLeft = .0
    var earRight = .0
    var tail = .0
    val legs = DoubleArray(4)
    var breath = .0
    var gazeX = .0
    var gazeY = .0
    var lid = .0
    var look = Look.NEUTRAL
}

private fun ease(t: Double) = t.coerceIn(.0, 1.0).let { it * it * (3 - 2 * it) }
/** Monte de 0 à 1 puis redescend, avec un plateau. */
private fun hump(t: Double, edge: Double = .25) = min(ease(t / edge), ease((1 - t) / edge))

private class Spring(var value: Double = .0, private val stiff: Double = 90.0, private val damp: Double = 13.0) {
    var speed = .0
    fun to(goal: Double, dt: Double): Double {
        // Par petits pas : à dix images par seconde, un seul grand pas ferait diverger le ressort.
        var left = dt
        while (left > 0) {
            val d = min(left, .012)
            speed += ((goal - value) * stiff - speed * damp) * d
            value += speed * d
            left -= d
        }
        return value
    }
}

/**
 * Le corps d'une créature. Il respire, cligne des yeux, bouge les oreilles et
 * suit du regard sans qu'on le lui demande ; par-dessus viennent la marche et
 * les mouvements demandés. Tout est calculé, rien n'est enregistré : chaque
 * créature a son rythme.
 */
class Actor(val sheet: Sheet, private val random: java.util.Random = java.util.Random()) {
    val pose = Pose()
    private val own = sheet.trait("allure")
    private val tempo = .85 + own.next() * .35
    private val bounce = .75 + own.next() * .5
    private val side = if (own.next() < .5) -1 else 1

    var emit: (Puff) -> Unit = {}

    /** De -1 à 1 : la queue et les oreilles la montrent. */
    var mood = .5
    var tired = .0
    var asleep = false
    /** Le visage au repos. */
    var rest = Look.NEUTRAL
    /** Où regarder, de -1 à 1 ; nul : le regard vagabonde. */
    var watch: Pair<Double, Double>? = null
    /** Orientation voulue à l'arrêt. */
    var facing = -.6
    /** Une main posée dessus : elle s'y appuie. */
    var petted = false
    var lean = .0

    private var goalX = .0
    private var goalDepth = .3
    private var hurry = 1.0
    var clip: Clip? = null
        private set
    private var clipAt = .0
    private val queue = ArrayDeque<Clip>()
    private var time = random.nextDouble() * 10
    private var stride = .0
    private var blinkAt = 1.0
    private var blink = 1.0
    private var twitchAt = 2.0
    private var twitch = .0
    private var twitchSide = 1
    private var gazeAt = .0
    private var wander = .0 to .0
    private var emitted = 0

    private val yaw = Spring(-.6, 70.0, 14.0)
    private val squash = Spring(1.0, 160.0, 12.0)
    private val headYaw = Spring()
    private val headPitch = Spring()
    private val headRoll = Spring()
    private val gazeX = Spring(.0, 220.0, 26.0)
    private val gazeY = Spring(.0, 220.0, 26.0)
    private val ears = Spring(.0, 120.0, 10.0)
    private val sleep = Spring(.0, 14.0, 7.0)
    private val petting = Spring(.0, 40.0, 11.0)

    val moving get() = hypot(goalX - pose.x, (goalDepth - pose.depth) * 1.2) > .02
    val idle get() = clip == null && queue.isEmpty() && !moving

    fun place(x: Double, depth: Double) { pose.x = x; pose.depth = depth; goalX = x; goalDepth = depth }
    fun goTo(x: Double, depth: Double, speed: Double = 1.0) { goalX = x.coerceIn(-1.05, 1.05); goalDepth = depth.coerceIn(.0, 1.0); hurry = speed }
    fun halt() { goalX = pose.x; goalDepth = pose.depth }
    fun play(c: Clip) { queue.addLast(c) }
    fun now(c: Clip) { queue.clear(); clip = c; clipAt = .0; emitted = 0 }
    fun hush() { queue.clear(); clip = null }
    fun bump(v: Double) { squash.speed += v }

    fun update(dt: Double) {
        time += dt
        if (clip == null && queue.isNotEmpty()) { clip = queue.removeFirst(); clipAt = .0; emitted = 0 }
        val p = pose
        p.lift = .0; p.roll = .0; p.legs.fill(.0)
        var wantYaw = facing
        var wantPitch = .0
        var wantRoll = .0
        var wantHeadYaw = .0
        var wantSquash = 1.0
        var look = rest
        var lid = .12 * tired.coerceIn(.0, 1.0) + if (tired > .8) .15 else .0
        var earGoal = .16 * mood
        var tailSpeed = 2.2 + 5 * max(.0, mood)
        var tailSize = .1 + .22 * max(.0, mood)

        // Marche : petits bonds, pattes alternées, toujours tournée vers où elle va.
        if (moving && !asleep && clip == null) {
            val dx = goalX - p.x; val dz = goalDepth - p.depth
            val d = hypot(dx, dz * 1.2)
            val v = min(d, dt * .62 * tempo * hurry * (1 - .35 * tired))
            p.x += dx / d * v; p.depth += dz / d * v
            stride += dt * 9 * tempo * (.7 + .3 * hurry)
            val s = sin(stride)
            p.lift = abs(s) * .1 * bounce * (.6 + .4 * hurry)
            p.legs[0] = s * .5; p.legs[3] = s * .5; p.legs[1] = -s * .5; p.legs[2] = -s * .5
            wantRoll = s * .05
            wantYaw = if (abs(dx) < .06) (if (dz > 0) 2.7 * side else -.3 * side) else kotlin.math.atan2(dx, -dz * .9).coerceIn(-2.5, 2.5)
            tailSize = .25
        }

        val c = clip
        if (c != null && !asleep) {
            clipAt += dt
            val t = clipAt / c.seconds
            fun every(n: Int, puff: Puff) { if ((t * n).toInt() > emitted) { emitted = (t * n).toInt(); emit(puff) } }
            when (c) {
                Clip.SPIN -> { yaw.value += dt * 2 * PI / c.seconds * side; yaw.speed = .0; wantYaw = yaw.value; p.lift = abs(sin(t * PI * 2)) * .16; earGoal = .5; look = Look.HAPPY; if (t >= 1) yaw.value -= 2 * PI * side }
                Clip.JUMP -> { val h = abs(sin(t * PI * 2)); p.lift = h * .5 * bounce; wantSquash = 1 + (h - .4) * .22; earGoal = .7 * (h - .3); p.legs.fill(-.3 * h); look = Look.HAPPY }
                Clip.WAVE -> { val h = hump(t); wantYaw = -.25 * side; p.legs[if (side < 0) 0 else 1] = -1.9 * h + sin(clipAt * 13) * .35 * h; wantRoll = .14 * h * side; look = Look.HAPPY }
                Clip.DANCE -> { val b = clipAt * PI * 2 / .6; p.roll = sin(b / 2) * .16; p.lift = abs(sin(b / 2)) * .12; wantYaw = sin(b / 4) * .8; wantSquash = 1 + sin(b) * .07; wantRoll = -sin(b / 2) * .22; earGoal = sin(b) * .4; tailSize = .5; tailSpeed = 10.0; look = Look.HAPPY; p.legs[0] = max(.0, sin(b / 2)) * -.7; p.legs[1] = max(.0, -sin(b / 2)) * -.7; every(3, Puff.NOTE) }
                Clip.ROLL -> { val k = ease(t); p.roll = -2 * PI * k * side; p.lift = .06; look = Look.HAPPY; p.x = (p.x + sin(t * PI * 2) * dt * .9 * side).coerceIn(-1.25, 1.25); goalX = p.x }
                Clip.SING -> { val h = hump(t); wantPitch = -.3 * h; wantSquash = 1 + sin(clipAt * 7) * .05; wantRoll = sin(clipAt * 3.5) * .16; look = Look.HAPPY; earGoal = sin(clipAt * 7) * .2; every(4, Puff.NOTE) }
                Clip.EAT -> { wantPitch = .42 + .2 * sin(clipAt * 12) * hump(t, .15); look = if (t > .75) Look.HAPPY else Look.NEUTRAL; every(6, Puff.CRUMB); tailSize = .4 }
                Clip.NOD -> { wantPitch = .3 * sin(t * PI * 4) * (1 - t); look = Look.HAPPY }
                Clip.SHAKE -> { wantHeadYaw = .5 * sin(t * PI * 5) * (1 - t); look = Look.SULKY; earGoal = -.4 }
                Clip.LAUGH -> { wantSquash = 1 + sin(clipAt * 22) * .05; wantPitch = -.15; look = Look.HAPPY; tailSize = .5; tailSpeed = 11.0 }
                Clip.YAWN -> { val h = hump(t, .35); wantPitch = -.35 * h; wantSquash = 1 + .07 * h; look = if (t in .2.. .8) Look.SLEEPY else rest; earGoal = -.35 * h }
                Clip.STRETCH -> { val h = hump(t, .3); wantSquash = 1 - .2 * h; wantPitch = -.3 * h; p.legs[0] = -.8 * h; p.legs[1] = -.8 * h; look = Look.SLEEPY.takeIf { h > .5 } ?: rest; tailSize = .5 * h }
                Clip.SNIFF -> { wantPitch = .16 + .05 * sin(clipAt * 24); look = Look.CURIOUS; earGoal = .35 }
                Clip.HIDE -> { val h = hump(t); wantSquash = 1 - .24 * h; wantYaw = facing + 1.6 * h * side; lid = .45 * h; earGoal = -.6 * h; wantPitch = .25 * h }
                Clip.STARTLE -> { p.lift = sin(min(1.0, t * 1.6) * PI) * .28; earGoal = .8; look = Look.CURIOUS; lid = .0 }
                Clip.CUDDLE -> { val h = hump(t); wantRoll = .3 * h * side; wantSquash = 1 - .06 * h; look = Look.HAPPY; every(2, Puff.HEART) }
                Clip.SCRIBBLE -> { wantPitch = .4; p.legs[if (side < 0) 0 else 1] = -.7 + .3 * sin(clipAt * 15); wantRoll = .1 * sin(clipAt * 2); wantYaw = -.4 * side; look = Look.CURIOUS.takeIf { sin(clipAt * 2) > .4 } ?: Look.NEUTRAL }
                Clip.TILT -> { wantRoll = .38 * hump(t) * side; look = Look.CURIOUS; earGoal = .3 }
                Clip.PEEK -> { wantYaw = 2.6 * side + if (t > .55) -2.4 * side * hump((t - .55) / .45, .3) else .0; look = if (t > .6) Look.CURIOUS else rest }
            }
            if (t >= 1) { clip = null; bump(-1.2) }
        }

        // Le regard : la main d'abord, sinon il se pose ici et là.
        gazeAt -= dt
        if (gazeAt < 0) { gazeAt = .8 + random.nextDouble() * 3; wander = (random.nextDouble() * 1.6 - .8) to (random.nextDouble() * .9 - .35) }
        val (gx, gy) = watch ?: wander
        val follow = if (watch != null) 1.0 else .35
        // Tournée d'un côté, elle ramène la tête vers ce qu'elle regarde.
        wantHeadYaw += (gx * .75 - if (watch != null) yaw.value.coerceIn(-1.2, 1.2) * .7 else .0).coerceIn(-.8, .8) * follow
        wantPitch += -gy * .28 * follow
        if (watch != null) earGoal += .15

        // Une caresse : elle ferme les yeux et pousse la tête contre la main.
        val k = petting.to(if (petted) 1.0 else .0, dt).coerceIn(.0, 1.2)
        wantRoll += k * lean * .3; wantPitch += k * -.08; wantSquash -= k * .05
        if (k > .45 && !asleep) { look = Look.HAPPY; tailSize = .35; earGoal = -.25 }

        val z = sleep.to(if (asleep) 1.0 else .0, dt).coerceIn(.0, 1.1)
        if (z > .02) {
            wantSquash -= .17 * z; wantPitch = wantPitch * (1 - z) + .3 * z; wantHeadYaw *= 1 - z; wantRoll = wantRoll * (1 - z) + .14 * z * side
            earGoal = earGoal * (1 - z) - .45 * z; tailSize *= 1 - z
            // Un rêve : une oreille ou une patte qui frémit.
            p.legs[1] += z * max(.0, sin(time * .7) - .93) * 6 * sin(time * 30) * .3
            if (z > .5) look = Look.SLEEPY
        }

        blinkAt -= dt
        if (blinkAt < 0) { blinkAt = if (random.nextDouble() < .18) .25 else 1.6 + random.nextDouble() * 4.5; blink = .0 }
        blink = min(1.0, blink + dt / .19)
        twitchAt -= dt
        if (twitchAt < 0) { twitchAt = 1.5 + random.nextDouble() * 6; twitch = 1.0; twitchSide = if (random.nextBoolean()) 1 else -1 }
        twitch *= exp(-dt * 7)

        // Le plus court chemin pour se tourner.
        yaw.to(wantYaw, dt)
        p.yaw = yaw.value
        p.squash = squash.to(wantSquash, dt).coerceIn(.6, 1.35)
        p.headYaw = headYaw.to(wantHeadYaw, dt); p.headPitch = headPitch.to(wantPitch, dt); p.headRoll = headRoll.to(wantRoll, dt)
        p.gazeX = gazeX.to(gx, dt); p.gazeY = gazeY.to(gy, dt)
        val e = ears.to(earGoal, dt)
        val shake = twitch * sin(twitch * 20) * .3
        p.earLeft = e + if (twitchSide < 0) shake else .0
        p.earRight = e + if (twitchSide > 0) shake else .0
        p.tail = sin(time * tailSpeed) * tailSize
        p.breath = sin(time * 2 * PI / (if (asleep) 4.2 else 2.6 / tempo)) * if (asleep) .03 else .014
        p.lid = max(lid, sin(blink * PI))
        p.look = look
    }
}

/** Une balle, dans le plan de la chambre. */
class Ball {
    var x = .5; var depth = .2; var y = .0; var vx = .0; var vy = .0; var vz = .0; var turn = .0
    var live = false
    val still get() = abs(vx) + abs(vz) < .06 && y < .01 && abs(vy) < .3

    fun toss(vx: Double, vy: Double, vz: Double) { this.vx = vx; this.vy = vy; this.vz = vz; live = true }

    fun update(dt: Double) {
        vy -= 7.5 * dt; y += vy * dt; x += vx * dt; depth += vz * dt
        if (y < 0) { y = .0; vy = if (vy < -.6) -vy * .62 else .0; val f = exp(-dt * 1.1); vx *= f; vz *= f }
        if (y == .0) { val f = exp(-dt * .9); vx *= f; vz *= f }
        if (x < -1.5 && vx < 0 || x > 1.5 && vx > 0) vx *= -.75
        if (depth < 0 && vz < 0 || depth > 1 && vz > 0) vz *= -.75
        turn -= vx * dt * 3.4
    }
}
