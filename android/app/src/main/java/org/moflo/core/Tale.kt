package org.moflo.core

import kotlin.math.abs

/** Ses histoires : quatre chapitres chacune, un par jour au plus. Elles attendent, aussi longtemps qu'il faut. */
enum class Tale { COCOON, BOTTLE, CABIN;
    companion object {
        const val CHAPTERS = 4
        /** Moments partagés avant la toute première : dès le premier jour, pour qu'il y ait un lendemain. */
        const val FIRST = 8
        /** Nuits de repos entre deux histoires. */
        const val REST = 3
    }
}

/** Un chapitre précis d'une histoire, de 1 à [Tale.CHAPTERS]. */
data class Chapter(val tale: Tale, val number: Int) {
    val last get() = number == Tale.CHAPTERS
    /** Il apporte l'objet dans sa bouche ; sinon, c'est dans la chambre que ça se passe. */
    val carried get() = tale == Tale.CABIN || number == 1 || (tale == Tale.BOTTLE && number == 3)
}

/** De passage, et les heures où l'on peut les voir. [rare] : il faut de la chance. */
enum class Caller(val from: Double, val to: Double, val rare: Boolean = false) {
    SNAIL(7.0, 20.0), LADYBUG(8.0, 19.0), BIRD(5.0, 17.5), HEDGEHOG(17.0, 23.5), FIREFLY(19.0, 5.0), STAR(20.0, 5.0, true);

    fun out(hour: Double) = if (from < to) hour >= from && hour < to else hour >= from || hour < to
}

/** Où en sont ses histoires, et qui est déjà passé. */
class Saga {
    var tale: Tale? = null
    /** Le dernier chapitre vécu. */
    var chapter = 0
    var at = 0L
    val done = LinkedHashSet<Tale>()
    val seen = DoubleArray(Caller.entries.size)
    /** Pas de visite avant. */
    var callAt = 0L

    /** Jusqu'où une histoire a avancé, terminée ou non. */
    fun reached(t: Tale) = if (t in done) Tale.CHAPTERS else if (tale == t) chapter else 0
    fun met(c: Caller) = seen[c.ordinal] > 0
}

/** Combien de nuits séparent deux instants. La journée commence à quatre heures du matin. */
fun Clock.nights(from: Long, to: Long): Long {
    fun dawn(at: Long) = at - ((hour(at) + 20) % 24 * HOUR).toLong()
    return Math.round((dawn(to) - dawn(from)) / DAY.toDouble())
}

/** Le cocon d'abord ; la suite dépend de lui. */
private fun Brain.order() = Rng("${life.sheet.seed}/histoires").next().let { if (it < .5) listOf(Tale.COCOON, Tale.BOTTLE, Tale.CABIN) else listOf(Tale.COCOON, Tale.CABIN, Tale.BOTTLE) }

/** Le chapitre qui attend d'être vécu, s'il y en a un. Une horloge qu'on recule ne bloque rien. */
fun Brain.due(now: Long): Chapter? {
    val s = life.saga
    s.tale?.let { return if (clock.nights(s.at, now) != 0L) Chapter(it, s.chapter + 1) else null }
    val next = order().firstOrNull { it !in s.done } ?: return null
    val ready = if (s.done.isEmpty()) life.moments >= Tale.FIRST else abs(clock.nights(s.at, now)) >= Tale.REST
    return if (ready) Chapter(next, 1) else null
}

/** L'enfant tourne la page. */
fun Brain.turn(now: Long): Chapter? {
    val c = due(now) ?: return null
    val s = life.saga
    s.at = now
    if (c.last) { s.done += c.tale; s.tale = null; s.chapter = 0; life.remember(Event.ENDING, c.tale.name, now) }
    else { s.tale = c.tale; s.chapter = c.number; life.remember(Event.TALE, "${c.tale}:${c.number}", now) }
    life.trust(.02); life.moments++; life.boredom *= .5; life.longing *= .8
    return c
}

/** Quelqu'un passe-t-il ? Ceux qu'on n'a jamais vus viennent plus volontiers. [random] de 0 à 1. */
fun Brain.expected(now: Long, random: Double): Caller? {
    val s = life.saga
    // Une date absurde, après un changement d'heure, ne ferme pas la porte.
    if (life.moments < Tale.FIRST || (now < s.callAt && s.callAt - now < 2 * DAY)) return null
    val out = Caller.entries.filter { it.out(clock.hour(now)) }.associateWith { (if (s.met(it)) 1.0 else 3.0) * (if (it.rare) .25 else 1.0) }
    var x = random * out.values.sum()
    return out.entries.firstOrNull { x -= it.value; x <= 0 }?.key
}

/** Il est venu, vous l'avez vu ensemble. Vrai la première fois. */
fun Brain.hosted(c: Caller, now: Long, random: Double): Boolean {
    val s = life.saga; val first = !s.met(c)
    s.seen[c.ordinal] += 1.0; s.callAt = now + ((10 + 14 * random) * HOUR).toLong()
    life.moments++; life.boredom *= .6; life.remember(Event.CALL, c.name, now)
    return first
}
