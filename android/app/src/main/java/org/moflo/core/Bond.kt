package org.moflo.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sqrt

/** Les gestes d'un salut. */
enum class Stroke {
    TAP, LEFT, RIGHT, UP, DOWN;

    companion object {
        /**
         * Le geste fait par un doigt : déplacement net et chemin parcouru en
         * unités de créature, durée en secondes. Nul si ce n'en est pas un :
         * une caresse va et vient, un appui long sert à prendre dans la main.
         */
        fun of(dx: Double, dy: Double, travel: Double, seconds: Double): Stroke? {
            val d = hypot(dx, dy)
            if (travel < .18) return if (seconds < .4) TAP else null
            if (seconds > .9 || d < .45 || travel > d * 1.6) return null
            return if (abs(dx) > abs(dy)) (if (dx > 0) RIGHT else LEFT) else if (dy > 0) DOWN else UP
        }
    }
}

/** Reconnaît le salut au vol, au milieu des autres gestes. */
class Greeting(private val salute: List<Stroke>) {
    private val seen = ArrayList<Stroke>()
    private var last = -99.0

    /** Combien de gestes du salut sont déjà faits. Égal à sa longueur : c'est lui. */
    fun hear(s: Stroke, at: Double): Int {
        if (salute.isEmpty()) return 0
        if (at - last > GAP) seen.clear()
        last = at; seen += s
        while (seen.size > salute.size) seen.removeAt(0)
        // La plus longue fin de suite qui commence le salut.
        while (seen.isNotEmpty() && seen != salute.subList(0, seen.size)) seen.removeAt(0)
        val n = seen.size
        if (n == salute.size) seen.clear()
        return n
    }

    companion object { const val GAP = 1.6 }
}

/** Inventer un salut : on le fait une fois, puis une seconde pour qu'il le retienne. */
class Lesson {
    enum class Step { INVENT, REPEAT, DONE }
    enum class Result { NONE, SHORT, SAME, LEARN, AGAIN, DONE }

    var step = Step.INVENT
        private set
    var salute: List<Stroke> = emptyList()
        private set
    val now = ArrayList<Stroke>()

    /** Un geste de plus. */
    fun hear(s: Stroke): Result {
        if (step == Step.DONE) return Result.NONE
        now += s
        return when (step) {
            Step.INVENT -> if (now.size == MOST) pause() else Result.NONE
            else -> if (now != salute.subList(0, now.size)) { now.clear(); Result.AGAIN } else if (now.size == salute.size) { step = Step.DONE; Result.DONE } else Result.NONE
        }
    }

    /** La main s'est arrêtée. */
    fun pause(): Result {
        if (step != Step.INVENT || now.isEmpty()) { if (step == Step.REPEAT) now.clear(); return Result.NONE }
        val s = now.toList(); now.clear()
        if (s.size < LEAST) return Result.SHORT
        // Une suite de tapes identiques se confondrait avec le jeu de tous les jours.
        if (s.distinct().size < 2) return Result.SAME
        salute = s; step = Step.REPEAT
        return Result.LEARN
    }

    companion object { const val LEAST = 3; const val MOST = 6 }
}

/** Ce qu'il prend l'initiative de faire ou de demander. */
enum class Idea { GIFT, BALL, BOWL, GLASS, FIVE, SALUTE, DRAW, DEAR, SHOW, BED, CHAT, TALE }

/** Ce qu'il trouve et te rapporte. */
enum class Gift { PEBBLE, LEAF, FEATHER, SHELL, BUTTON, ACORN, KEY, MARBLE, SOCK, SPRING }

/**
 * Le téléphone penché, secoué ou bercé, d'après l'accéléromètre seul.
 * Tout est relatif à la façon dont on le tient d'habitude : quelqu'un allongé
 * sur le côté ne doit pas le faire glisser sans fin.
 */
class Tilt {
    private val g = doubleArrayOf(.0, 9.8, .0)
    private var neutral = .0
    private var started = false
    private var time = .0

    /** Inclinaison sur le côté, en radians ; positive : le bord droit est plus bas. */
    var lean = .0
        private set
    /** De 0 à 1 : depuis combien de temps on le berce. */
    val rock get() = maxOf(side.level, front.level)

    private var peak = doubleArrayOf(.0, .0, .0)
    private val turns = ArrayDeque<Double>()
    private var calm = .0
    private var rough = .0

    /** Un balancement lent et régulier autour d'une position. */
    private class Swing {
        var mean = .0; var up = false; var since = .0; var far = .0; var count = .0
        val level get() = (count / 9).coerceIn(.0, 1.0)
        fun step(angle: Double, dt: Double) {
            mean += (angle - mean) * (1 - exp(-dt / 2.5)); since += dt
            val d = angle - mean; far = maxOf(far, abs(d))
            if ((d > 0) != up && abs(d) > .012) {
                // Trop vif, c'est la marche ; trop ample, on le penche ; trop petit, c'est la main qui tremble.
                if (since in .4..2.8 && far in .035..0.6) count = minOf(count + 1, 12.0) else count = maxOf(.0, count - 2)
                up = d > 0; since = .0; far = .0
            }
            if (since > 2.8) count = maxOf(.0, count - dt * 3)
        }
    }
    private val side = Swing()
    private val front = Swing()

    /** Une mesure, en m/s², axes de l'écran tel qu'on le regarde. Vrai si on vient de le secouer. */
    fun feel(x: Double, y: Double, z: Double, dt: Double): Boolean {
        time += dt
        val a = doubleArrayOf(x, y, z)
        if (!started) { a.copyInto(g) }
        val k = 1 - exp(-dt / .18)
        for (i in 0..2) g[i] += (a[i] - g[i]) * k
        val angle = atan2(-g[0], hypot(g[1], g[2]))
        if (!started) { neutral = angle; side.mean = angle; front.mean = atan2(g[2], g[1]); started = true }
        neutral += (angle - neutral) * (1 - exp(-dt / 5))
        // Pendant une secousse, l'inclinaison mesurée ne veut rien dire.
        lean = if (time < rough) .0 else angle - neutral
        side.step(angle, dt)
        // Couché à plat, l'avant et l'arrière se confondent avec le bruit : on borne.
        front.step(atan2(g[2], hypot(g[0], g[1])), dt)

        val d = DoubleArray(3) { a[it] - g[it] }
        val force = sqrt(d.sumOf { it * it })
        if (force > 7) {
            rough = time + .8
            if (d[0] * peak[0] + d[1] * peak[1] + d[2] * peak[2] <= 0) { turns.addLast(time); peak = d }
        }
        while (turns.isNotEmpty() && time - turns.first() > 1.3) turns.removeFirst()
        if (turns.isEmpty()) peak = doubleArrayOf(.0, .0, .0)
        if (turns.size >= 5 && time > calm) { calm = time + 3; turns.clear(); return true }
        return false
    }
}
