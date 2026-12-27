package org.moflo.core

import kotlin.math.min

/**
 * Ce qu'il sait faire de mieux en mieux. Aucun point à gagner ni à dépenser :
 * une capacité vient de ce que vous faites ensemble, un peu chaque jour.
 */
enum class Talent { DRAW, SONG, BALL, TALK, FRIENDS }

/** Le chemin : ce qu'il a pratiqué, jusqu'où il en est, et ce qu'il n'a pas encore montré. */
class Path {
    val practice = DoubleArray(Talent.entries.size)
    /** Déjà pratiqué aujourd'hui : au-delà d'une dose, recommencer n'apporte plus rien. */
    val today = DoubleArray(Talent.entries.size)
    var day = 0L
    /** Paliers déjà montrés. Un palier atteint en ton absence attend que tu sois là. */
    val shown = DoubleArray(Talent.entries.size)
    /** Ce qui l'a le plus porté, choisi une fois pour toutes en devenant grand. */
    var calling: Talent? = null
    /** Les saisons de sa vie d'adulte déjà fêtées. */
    var bloom = 0
    /** Les étapes à fêter ensemble, dès que tu ouvres l'application. */
    val feasts = ArrayList<Souvenir>()

    fun rank(t: Talent) = STEPS.count { practice[t.ordinal] >= it }

    fun practise(t: Talent, more: Double, now: Long) {
        if (now / DAY != day) { day = now / DAY; today.fill(.0) }
        val i = t.ordinal; val dose = min(more, DAILY - today[i]).coerceAtLeast(.0)
        today[i] += dose; practice[i] += dose
    }

    /** Une capacité nouvelle, pas encore montrée : une à la fois, palier par palier. */
    fun fresh(): Talent? = Talent.entries.firstOrNull { rank(it) > shown[it.ordinal] }

    companion object {
        const val RANKS = 3
        const val DAILY = 3.0
        /** Au mieux : un jour, quatre jours, douze jours. En pratique, des semaines. */
        val STEPS = doubleArrayOf(3.0, 12.0, 35.0)
        /** Les saisons : des jours vécus et des moments partagés, les deux. */
        val BLOOMS = listOf(21 to 180, 45 to 320, 90 to 520, 180 to 800)
    }
}

/** Ses rêves : deux choses de sa vie, qui n'ont rien à faire ensemble. */
object Dreams {
    /** La nuit en cours, numérotée de midi à midi. */
    fun night(at: Long, clock: Clock): Long = Math.floorDiv(at - (((clock.hour(at) + 12) % 24) * HOUR).toLong() + 30 * MINUTE, DAY)

    /** Ce dont un souvenir du carnet peut faire rêver. */
    private fun of(m: Memory): String? = when (m.event) {
        Event.TASTED -> "FOOD:" + m.arg.drop(1)
        Event.GIFT -> "GIFT:" + m.arg
        Event.TOPIC -> "TOPIC:" + m.arg
        Event.MET -> "FRIEND:" + m.arg
        Event.DRAWING -> "PENCIL:"
        Event.RECORD -> "BALL:"
        Event.FIRST, Event.NICK, Event.DEAR, Event.TUCKED -> "YOU:"
        Event.DID -> when { m.arg.startsWith("STUDY:") -> "TOPIC:" + m.arg.drop(6); m.arg == Activity.BALL.name -> "BALL:"; m.arg == Activity.SING.name || m.arg == Activity.DANCE.name -> "SONG:"; m.arg == Activity.DRAW.name -> "PENCIL:"; else -> null }
        else -> null
    }

    fun make(life: Life, night: Long): String {
        val r = Rng("${life.sheet.seed}/reve/$night")
        val day = life.journal.filter { life.at - it.at < DAY }.mapNotNull(::of).distinct()
        val old = life.interests.map { "TOPIC:$it" } + life.found.map { "GIFT:$it" } + life.friends.map { "FRIEND:" + it.card.sheet.name } + Food.entries.filter { life.meals[it.ordinal] > 0 }.map { "FOOD:$it" } + "YOU:" + "BALL:"
        // D'abord la journée, puis un vieux souvenir.
        val a = r.pick(day.ifEmpty { old })
        val b = r.pick(old.filter { it != a })
        return "$a+$b"
    }
}
