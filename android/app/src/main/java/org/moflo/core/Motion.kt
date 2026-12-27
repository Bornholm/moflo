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
    YAWN(1.9), STRETCH(2.0), SNIFF(1.5), HIDE(2.0), STARTLE(.7), CUDDLE(1.6), SCRIBBLE(3.0), TILT(1.6), PEEK(2.2),
    HEADER(.72), KICK(.66), KNOCK(1.3), DIZZY(2.6), READ(4.2), BUILD(1.7);

    companion object {
        /** L'instant de l'impact, en part de la durée. */
        const val CONTACT = .52
        fun of(t: Trick) = valueOf(t.name)
        /** Sa façon de refaire chaque geste du salut. */
        fun of(s: Stroke) = when (s) { Stroke.TAP -> NOD; Stroke.LEFT -> TILT; Stroke.RIGHT -> WAVE; Stroke.UP -> JUMP; Stroke.DOWN -> STRETCH }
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
    /** De 0 à 1 : le visage écrasé contre la vitre. */
    var press = .0
}

private fun ease(t: Double) = t.coerceIn(.0, 1.0).let { it * it * (3 - 2 * it) }
/** Monte de 0 à 1 puis redescend, avec un plateau. */
private fun hump(t: Double, edge: Double = .25) = min(ease(t / edge), ease((1 - t) / edge))

/** Rapproche [from] de [to] : [rate] par seconde, sans jamais dépasser. */
private fun lag(from: Double, to: Double, rate: Double, dt: Double) = from + (to - from) * (1 - exp(-dt * rate))

/** Un bond complet, de 0 à 1 : elle se tasse, s'étire en l'air, amortit. Rend la hauteur et l'étirement. */
private fun hop(u: Double): Pair<Double, Double> = when {
    u < .22 -> .0 to 1 - .24 * sin(u / .22 * PI * .75)
    u < .8 -> ((u - .22) / .58).let { k -> 4 * k * (1 - k) to 1 + .16 * abs(1 - 2 * k) }
    else -> .0 to 1 - .22 * (1 - (u - .8) / .2)
}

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
    /** Ce que ses gestes font entendre. */
    var noise: (Noise) -> Unit = {}

    /** Portée dans une main : elle pend, se balance, gigote ou se blottit. */
    var held = false
        private set
    /** De 1 (elle se débat) à 0 (elle se laisse faire). */
    var fuss = .0
    private var handX = .0
    private var handY = .0
    /** Hauteur au-dessus du sol, quand on la porte ou qu'elle retombe. */
    var air = .0
        private set
    private var drop = .0
    private var sway = Spring(.0, 60.0, 5.0)
    private var hang = .0
    /** Patte levée, tenue : « tope là ». */
    var paw = false
    /** Le visage collé à la vitre, dès qu'aucun geste ne l'occupe. */
    var glued = false
    private val pressing = Spring(.0, 120.0, 11.0)
    /** Elle glisse : vitesse sur le côté, quand on penche le téléphone. */
    var slip = .0

    /** À quelle profondeur la main le tient : au-dessus de son lit, il descend dedans. */
    var handDepth = .0

    fun grab() { held = true; handDepth = .0; hush(); halt(); handX = pose.x; handY = air; drop = .0; bump(2.0) }
    fun hand(x: Double, y: Double) { handX = x.coerceIn(-1.7, 1.7); handY = y.coerceIn(.0, 4.5) }
    fun release() { held = false; drop = .0; goalX = pose.x.coerceIn(-reach, reach) }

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
    private var aim: (() -> Double)? = null
    private var hit: (() -> Unit)? = null
    private var rush = 1.0
    private var cut = 99.0
    /** Orientation au début du mouvement. */
    private var from = .0
    /** Vitesse de marche du moment : elle démarre et freine en douceur. */
    private var go = .0
    private var rolled = .0
    private var lifted = .0
    private val limbs = DoubleArray(4)
    private val legs = Array(4) { Spring(.0, 420.0, 32.0) }

    /** Jusqu'où elle peut aller, à gauche comme à droite. */
    var reach = 1.05
    /** Petits pas de côté : elle garde les yeux sur le jeu au lieu de tourner le dos. */
    var strafe = false
    /** Vitesse de pointe, en unités par seconde, à l'allure 1. */
    val top get() = .62 * tempo * (1 - .35 * tired)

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
    fun goTo(x: Double, depth: Double, speed: Double = 1.0) { goalX = x.coerceIn(-reach, reach); goalDepth = depth.coerceIn(CLOSE, 1.0); hurry = speed }
    fun halt() { goalX = pose.x; goalDepth = pose.depth }
    fun play(c: Clip) { if (!held) queue.addLast(c) }
    fun now(c: Clip) { if (held) return; queue.clear(); begin(c) }
    /** Une version d'une seconde, pour les jeux de mémoire. */
    fun brief(c: Clip) { now(c); if (c == Clip.DANCE || c == Clip.SING) cut = .9 else rush = max(1.0, c.seconds / .9) }
    /** Frapper la balle : [aim] dit où se placer jusqu'à l'impact, [hit] part au moment précis où elle la touche. */
    fun strike(c: Clip, aim: () -> Double, hit: () -> Unit) { now(c); this.aim = aim; this.hit = hit }

    private fun begin(c: Clip) {
        if (!asleep) when (c) {
            Clip.SPIN -> noise(Noise.WHOOSH); Clip.JUMP, Clip.HEADER -> noise(Noise.HOP); Clip.DANCE -> noise(Noise.DANCE); Clip.ROLL -> noise(Noise.RUSTLE); Clip.SING -> noise(Noise.SING)
            Clip.EAT -> noise(Noise.MUNCH); Clip.SHAKE -> noise(Noise.GRUMBLE); Clip.LAUGH -> noise(Noise.LAUGH); Clip.YAWN -> noise(Noise.YAWN); Clip.STRETCH -> noise(Noise.STRETCH)
            Clip.SNIFF -> noise(Noise.SNIFF); Clip.STARTLE -> noise(Noise.GASP); Clip.CUDDLE -> noise(Noise.COO); Clip.SCRIBBLE -> noise(Noise.RUSTLE); Clip.DIZZY -> noise(Noise.DIZZY); Clip.READ -> noise(Noise.RUSTLE)
            Clip.WAVE, Clip.NOD, Clip.HIDE, Clip.TILT, Clip.PEEK, Clip.KICK, Clip.KNOCK, Clip.BUILD -> {}
        }
        clip = c; clipAt = .0; emitted = 0; aim = null; hit = null; rush = 1.0; cut = 99.0; from = yaw.value; jumps = 0
    }
    private var jumps = 0
    fun hush() { queue.clear(); clip = null; aim = null; hit = null }
    fun bump(v: Double) { squash.speed += v }

    companion object {
        const val HEADER_LIFT = .34
        /** Contre la vitre : plus près que le bord du tapis. */
        const val CLOSE = -.5
    }

    fun update(dt: Double) {
        time += dt
        if (clip == null && queue.isNotEmpty()) { begin(queue.removeFirst()) }
        val p = pose
        var lift = .0; var roll = .0; limbs.fill(.0)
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

        // Marche : petits bonds, pattes alternées ; elle démarre, puis freine en arrivant.
        if (moving && !asleep && clip == null && !held && air <= 0 && abs(slip) < .05) {
            val dx = goalX - p.x; val dz = goalDepth - p.depth
            val d = hypot(dx, dz * 1.2)
            val most = top * hurry
            go = lag(go, min(most, .12 + d * 4.5), 9.0, dt)
            val v = min(d, dt * go)
            p.x += dx / d * v; p.depth += dz / d * v
            stride += dt * 9 * tempo * (.6 + .4 * hurry) * (.45 + .55 * min(1.0, go / most))
            if ((stride / PI).toInt() != ((stride - dt * 9 * tempo) / PI).toInt()) noise(Noise.STEP)
            val s = sin(stride); val high = abs(s); val zest = min(1.0, go / .5)
            lift = high * .12 * bounce * (.6 + .4 * hurry) * zest
            wantSquash = 1 + (high - .55) * .16 * zest
            limbs[0] = s * .65 * zest; limbs[3] = limbs[0]; limbs[1] = -limbs[0]; limbs[2] = -limbs[0]
            wantRoll = s * .07
            earGoal += (high - .5) * .5 * zest
            wantYaw = if (strafe) facing else if (abs(dx) < .06) (if (dz > 0) 2.7 * side else -.3 * side) else kotlin.math.atan2(dx, -dz * .9).coerceIn(-2.5, 2.5)
            tailSize = .25
        } else go = lag(go, .0, 12.0, dt)

        val c = clip
        if (c != null && !asleep) {
            clipAt += dt * rush
            val t = clipAt / c.seconds
            // Avant l'impact, elle glisse sous la balle ; à l'impact, la balle part.
            aim?.let { p.x = lag(p.x, it().coerceIn(-reach - .2, reach + .2), 9.0, dt); goalX = p.x }
            if (t >= Clip.CONTACT) hit?.let { hit = null; aim = null; it() }
            fun every(n: Int, puff: Puff) { if ((t * n).toInt() > emitted) { emitted = (t * n).toInt(); emit(puff) } }
            when (c) {
                Clip.SPIN -> {
                    // Un peu d'élan dans l'autre sens, puis un tour complet en sautant.
                    val k = if (t < .18) -.35 * sin(t / .18 * PI / 2) / (2 * PI) else ease((t - .18) / .72).let { it + (1 - it) * -.35 / (2 * PI) }
                    yaw.value = from + 2 * PI * k * side; yaw.speed = .0; wantYaw = yaw.value
                    val (h, q) = hop(t.coerceIn(.0, 1.0)); lift = h * .3; wantSquash = q; earGoal = .7 * h; look = Look.HAPPY
                    if (t >= 1) yaw.value = from
                }
                Clip.JUMP -> { val (h, q) = hop(t * 2 % 1.0); if ((t * 2 + .2).toInt() > jumps) { jumps++; noise(Noise.LAND); if (jumps == 1) noise(Noise.HOP) }; lift = h * .52 * bounce; wantSquash = q; earGoal = .9 * h - .3; limbs.fill(-.55 * h); look = Look.HAPPY }
                Clip.HEADER -> {
                    // Se tasser, bondir, donner le coup de tête pile à l'impact.
                    val k = Clip.CONTACT
                    val u = ((t - k * .45) / (k * 1.1)).coerceIn(.0, 1.0)
                    lift = 4 * u * (1 - u) * HEADER_LIFT; wantSquash = if (t < k * .45) .76 else if (t < k * 1.3) 1.14 else if (t < .86) .84 else 1.0
                    wantPitch = if (t < k * .8) -.42 else if (t < k * 1.35) .5 else .0
                    limbs[0] = -.7 * u; limbs[1] = -.7 * u; limbs[2] = .5 * u; limbs[3] = .5 * u
                    earGoal = if (t < k) -.5 else .7; look = if (t > k) Look.HAPPY else Look.CURIOUS; tailSize = .4; lid = .0
                }
                Clip.KICK -> {
                    // La patte part en arrière, puis fouette ; le corps bascule pour compenser.
                    val k = Clip.CONTACT; val leg = if (facing > 0) 0 else 1
                    val back = ease(t / (k * .62)); val swing = ease((t - k * .62) / (k * .5)); val home = ease((t - k * 1.35) / .3)
                    limbs[leg] = (1.0 * back - 2.5 * swing) * (1 - home); limbs[3 - leg] = -.35 * swing * (1 - home)
                    roll = (if (facing > 0) -1 else 1) * (.07 * back - .2 * swing) * (1 - home) * -1
                    wantPitch = .28 * back - .4 * swing; wantSquash = 1 - .1 * back + .16 * swing * (1 - home); lift = .1 * sin(swing * PI)
                    earGoal = .5 * swing - .2; look = if (t > k) Look.HAPPY else Look.CURIOUS; tailSize = .4; lid = .0
                }
                Clip.WAVE -> { val h = hump(t); wantYaw = -.25 * side; limbs[if (side < 0) 0 else 1] = -1.9 * h + sin(clipAt * 13) * .35 * h; wantRoll = .14 * h * side; look = Look.HAPPY }
                Clip.DANCE -> { val b = clipAt * PI * 2 / .6; roll = sin(b / 2) * .16; lift = abs(sin(b / 2)) * .12; wantYaw = sin(b / 4) * .8; wantSquash = 1 + sin(b) * .07; wantRoll = -sin(b / 2) * .22; earGoal = sin(b) * .4; tailSize = .5; tailSpeed = 10.0; look = Look.HAPPY; limbs[0] = max(.0, sin(b / 2)) * -.7; limbs[1] = max(.0, -sin(b / 2)) * -.7; every(3, Puff.NOTE) }
                Clip.ROLL -> { val k = ease(t); roll = -2 * PI * k * side; lift = .1 * sin(k * PI); wantSquash = 1 - .16 * hump(t, .3); look = Look.HAPPY; p.x = (p.x + sin(t * PI * 2) * dt * .9 * side).coerceIn(-1.25, 1.25); goalX = p.x }
                Clip.SING -> { val h = hump(t); wantPitch = -.3 * h; wantSquash = 1 + sin(clipAt * 7) * .05; wantRoll = sin(clipAt * 3.5) * .16; look = Look.HAPPY; earGoal = sin(clipAt * 7) * .2; every(4, Puff.NOTE) }
                Clip.EAT -> { wantPitch = .42 + .2 * sin(clipAt * 12) * hump(t, .15); look = if (t > .75) Look.HAPPY else Look.NEUTRAL; every(6, Puff.CRUMB); tailSize = .4 }
                Clip.NOD -> { wantPitch = .3 * sin(t * PI * 4) * (1 - t); look = Look.HAPPY }
                Clip.SHAKE -> { wantHeadYaw = .5 * sin(t * PI * 5) * (1 - t); look = Look.SULKY; earGoal = -.4 }
                Clip.LAUGH -> { wantSquash = 1 + sin(clipAt * 22) * .05; wantPitch = -.15; look = Look.HAPPY; tailSize = .5; tailSpeed = 11.0 }
                Clip.YAWN -> { val h = hump(t, .35); wantPitch = -.35 * h; wantSquash = 1 + .07 * h; look = if (t in .2.. .8) Look.SLEEPY else rest; earGoal = -.35 * h }
                Clip.STRETCH -> { val h = hump(t, .3); wantSquash = 1 - .2 * h; wantPitch = -.3 * h; limbs[0] = -.8 * h; limbs[1] = -.8 * h; look = Look.SLEEPY.takeIf { h > .5 } ?: rest; tailSize = .5 * h }
                Clip.SNIFF -> { wantPitch = .16 + .05 * sin(clipAt * 24); look = Look.CURIOUS; earGoal = .35 }
                Clip.HIDE -> { val h = hump(t); wantSquash = 1 - .24 * h; wantYaw = facing + 1.6 * h * side; lid = .45 * h; earGoal = -.6 * h; wantPitch = .25 * h }
                Clip.STARTLE -> { lift = sin(min(1.0, t * 1.6) * PI) * .28; earGoal = .8; look = Look.CURIOUS; lid = .0 }
                Clip.CUDDLE -> { val h = hump(t); wantRoll = .3 * h * side; wantSquash = 1 - .06 * h; look = Look.HAPPY; every(2, Puff.HEART) }
                Clip.SCRIBBLE -> { wantPitch = .4; limbs[if (side < 0) 0 else 1] = -.7 + .3 * sin(clipAt * 15); wantRoll = .1 * sin(clipAt * 2); wantYaw = -.4 * side; look = Look.CURIOUS.takeIf { sin(clipAt * 2) > .4 } ?: Look.NEUTRAL }
                Clip.TILT -> { wantRoll = .38 * hump(t) * side; look = Look.CURIOUS; earGoal = .3 }
                Clip.KNOCK -> { val h = hump(t, .2); val beat = abs(sin(t * PI * 3)); limbs[if (side < 0) 0 else 1] = (-1.5 - .45 * beat) * h; wantYaw = -.12 * side; wantPitch = -.12 * h; look = Look.CURIOUS; earGoal = .4; if (t > .2 && emitted == 0) { emitted = 1; noise(Noise.KNOCK) } }
                Clip.DIZZY -> { val h = hump(t, .2); val w = clipAt * 7; wantRoll = .34 * sin(w) * h; wantPitch = .24 * cos(w) * h; roll = .13 * sin(w * .5) * h; wantYaw = facing + .5 * sin(w * .5) * h; limbs[0] = .3 * sin(w) * h; limbs[1] = -.3 * sin(w) * h; look = if (t < .8) Look.SLEEPY else Look.CURIOUS; earGoal = -.4 * h; every(6, Puff.STAR) }
                Clip.READ -> { val h = hump(t, .12); wantPitch = .34 * h; wantHeadYaw = .22 * sin(clipAt * 2.6) * h; limbs[0] = -1.15 * h; limbs[1] = -1.15 * h; look = if (t > .8) Look.HAPPY else Look.NEUTRAL; lid = .18 * h; earGoal = .1 }
                Clip.BUILD -> { val h = hump(t, .3); limbs[if (facing > 0) 0 else 1] = -1.7 * h + .2 * sin(clipAt * 9); wantPitch = .18 * h; wantRoll = (if (facing > 0) .1 else -.1) * h; wantSquash = 1 + .08 * h; look = Look.CURIOUS; earGoal = .35 }
                Clip.PEEK -> { wantYaw = 2.6 * side + if (t > .55) -2.4 * side * hump((t - .55) / .45, .3) else .0; look = if (t > .6) Look.CURIOUS else rest }
            }
            if (t >= 1 || clipAt >= cut) { if (c == Clip.ROLL && t >= 1) { rolled += 2 * PI * side; roll = .0 }; clip = null; aim = null; hit = null }
        }

        if (paw && c == null && !asleep) { limbs[if (side < 0) 0 else 1] = -2.5 + .08 * sin(time * 5); wantYaw = -.2 * side; wantRoll += .1 * side; earGoal = .4; look = Look.HAPPY; tailSize = .4 }

        // Contre la vitre : deux pattes posées, le museau écrasé, il pousse un peu puis se cale.
        val stuck = glued && c == null && !asleep && !held && !moving
        if (stuck) {
            limbs[0] = -1.75; limbs[1] = -1.75; wantYaw = .0; wantHeadYaw = .0; wantPitch = -.1 + .03 * sin(time * 1.1); wantRoll += .07 * sin(time * .8)
            wantSquash = .95 + .015 * sin(time * 2.1); look = Look.CURIOUS; earGoal = .1
        }
        p.press = pressing.to(if (stuck) 1.0 else .0, dt).coerceIn(.0, 1.2)

        // Dans la main : le corps suit avec un temps de retard, les pattes pendent.
        if (held) {
            val x = p.x
            p.x = lag(p.x, handX, 16.0, dt); air = lag(air, handY, 16.0, dt); p.depth = lag(p.depth, handDepth, 8.0, dt)
            goalX = p.x; goalDepth = p.depth
            if (dt > 0) hang = lag(hang, ((p.x - x) / dt).coerceIn(-4.0, 4.0), 12.0, dt)
            val f = if (asleep) .0 else fuss
            for (i in 0..3) limbs[i] = (if (i < 2) .35 else -.25) + .1 * sin(time * 2.3 + i) + f * .75 * sin(time * 17 + i * 1.9)
            wantYaw = -.3 * side + f * .3 * sin(time * 5); wantRoll += f * .2 * sin(time * 9); wantSquash = 1.07 - .05 * (1 - f)
            earGoal = if (f > .3) .5 else -.15; tailSize = if (f > .3) .5 else .22
            if (!asleep) look = if (f > .3) Look.CURIOUS else Look.HAPPY
        } else if (air > 0) {
            drop -= 9.5 * dt; air += drop * dt
            wantSquash = 1.12; limbs.fill(-.5); if (!asleep) { earGoal = .9; look = Look.CURIOUS }
            if (air <= 0) { air = .0; squash.speed -= min(6.0, -drop * 1.1); if (drop < -1.2) noise(Noise.LAND); drop = .0 }
        }
        roll += sway.to(if (held) -hang * .16 else .0, dt).coerceIn(-.7, .7)

        // Le sol penche : elle glisse, pattes écartées, et penche dans l'autre sens.
        if (abs(slip) >= .05) {
            p.x = (p.x + slip * dt).coerceIn(-1.3, 1.3); goalX = p.x
            val s = slip.coerceIn(-1.5, 1.5) / 1.5
            limbs[0] = .5; limbs[1] = .5; limbs[2] = -.5; limbs[3] = -.5
            roll += s * .16; wantRoll += s * .2 + .08 * sin(time * 15); wantSquash = .93; earGoal = .6; if (!asleep) look = Look.CURIOUS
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
            limbs[1] += z * max(.0, sin(time * .7) - .93) * 6 * sin(time * 30) * .3
            if (z > .5) look = Look.SLEEPY
        }

        blinkAt -= dt
        if (blinkAt < 0) { blinkAt = if (random.nextDouble() < .18) .25 else 1.6 + random.nextDouble() * 4.5; blink = .0 }
        blink = min(1.0, blink + dt / .19)
        twitchAt -= dt
        if (twitchAt < 0) { twitchAt = 1.5 + random.nextDouble() * 6; twitch = 1.0; twitchSide = if (random.nextBoolean()) 1 else -1 }
        twitch *= exp(-dt * 7)

        // Rien ne saute d'une position à l'autre : pattes, bonds et penchés se rejoignent.
        for (i in 0..3) p.legs[i] = legs[i].to(limbs[i], dt)
        lifted = lag(lifted, lift, 34.0, dt); p.lift = lifted + air
        // Une roulade interrompue se termine par le chemin le plus court, sans claquer.
        if (c != Clip.ROLL) { while (rolled > PI) rolled -= 2 * PI; while (rolled < -PI) rolled += 2 * PI }
        rolled += (lag(rolled, roll, 26.0, dt) - rolled).coerceIn(-10 * dt, 10 * dt); p.roll = rolled
        // Le plus court chemin pour se tourner.
        if (c != Clip.SPIN) { while (yaw.value - wantYaw > PI) yaw.value -= 2 * PI; while (yaw.value - wantYaw < -PI) yaw.value += 2 * PI }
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
