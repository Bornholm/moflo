package org.moflo.core

/**
 * Ce qui pousse au jardin. [hours] : heures arrosées pour passer d'un stade au
 * suivant. [after] : récoltes avant d'en recevoir les graines.
 */
enum class Plant(val hours: Double, val season: Season, val after: Int, val food: Food? = null) {
    CARROT(5.0, Season.AUTUMN, 0, Food.CARROT), TULIP(6.0, Season.SPRING, 0), BERRY(7.0, Season.SPRING, 1, Food.BERRY), SUNFLOWER(9.0, Season.SUMMER, 3),
    MELON(11.0, Season.SUMMER, 5, Food.MELON), LAVENDER(8.0, Season.SUMMER, 8), PUMPKIN(13.0, Season.AUTUMN, 11), SNOWDROP(7.0, Season.WINTER, 15);

    val flower get() = this == TULIP || this == SUNFLOWER || this == LAVENDER || this == SNOWDROP
    companion object {
        /** Graine, pousse, feuilles, bouton, puis mûr. */
        const val RIPE = 4
    }
}

/** Un carré de terre. */
class Bed {
    var plant: Plant? = null
    /** Heures de croissance. */
    var grown = .0
    /** Heures d'eau qu'il reste dans la terre. */
    var wet = .0
    val stage get() = plant?.let { (grown / it.hours).toInt().coerceIn(0, Plant.RIPE) } ?: 0
    val ripe get() = plant != null && stage == Plant.RIPE
    val thirsty get() = plant != null && !ripe && wet <= Garden.DRY
}

/** Le jardin. Rien n'y meurt : sans eau, une plante s'arrête et attend. */
class Garden {
    val beds = List(BEDS) { Bed() }
    val picked = DoubleArray(Plant.entries.size)
    var at = 0L
    /** La dernière fleur cueillie : il la fait sécher sous l'étagère. */
    var dried: Plant? = null

    val harvests get() = picked.sum().toInt()
    val seeds get() = Plant.entries.filter { harvests >= it.after }
    val ripe get() = beds.any { it.ripe }

    fun rate(p: Plant, s: Season?) = if (s == null || s == p.season) FAST else 1.0

    /** Fait passer le temps, heure par heure : la pluie arrose. Au-delà d'un mois, plus rien ne change. */
    fun advance(now: Long, clock: Clock, where: Climate = Almanac.climate) {
        if (at == 0L || now < at - HOUR) at = now
        if (now - at > 30 * DAY) at = now - 30 * DAY
        while (at < now) {
            val step = minOf(HOUR, now - at); val h = step / HOUR.toDouble()
            if (beds.any { it.plant != null }) {
                val season = Almanac.season(at, clock, where)
                if (Almanac.weather(at, clock, where) == Weather.RAIN) beds.forEach { it.wet = SOAK }
                for (b in beds) { val p = b.plant; if (p != null && b.wet > 0 && !b.ripe) b.grown += minOf(h, b.wet) * rate(p, season); b.wet = maxOf(.0, b.wet - h) }
            }
            at += step
        }
    }

    /** Heures avant la récolte, si la terre reste humide. */
    fun left(b: Bed, s: Season?) = b.plant?.let { maxOf(.0, it.hours * Plant.RIPE - b.grown) / rate(it, s) } ?: .0

    companion object {
        const val BEDS = 6
        /** Un arrosage tient presque une journée. */
        const val SOAK = 22.0
        /** En dessous, on peut arroser. */
        const val DRY = 6.0
        /** À la bonne saison, tout va plus vite. */
        const val FAST = 1.5
    }
}

fun Brain.sow(i: Int, p: Plant, now: Long): Boolean {
    val g = life.garden; g.advance(now, clock); val b = g.beds[i]
    if (b.plant != null || p !in g.seeds) return false
    b.plant = p; b.grown = .0; b.wet = maxOf(b.wet, .0)
    life.boredom *= .8
    return true
}

fun Brain.sprinkle(i: Int, now: Long): Boolean {
    val g = life.garden; g.advance(now, clock); val b = g.beds[i]
    if (!b.thirsty) return false
    b.wet = Garden.SOAK; life.trust(.004); life.boredom *= .9
    return true
}

/** Ce que donne une récolte : la plante, et les graines qu'elle fait découvrir. */
data class Crop(val plant: Plant, val first: Boolean, val fresh: Plant?)

fun Brain.harvest(i: Int, now: Long): Crop? {
    val g = life.garden; g.advance(now, clock); val b = g.beds[i]
    if (!b.ripe) return null
    val p = b.plant!!; val before = g.seeds; val first = g.picked[p.ordinal] == .0
    b.plant = null; b.grown = .0
    g.picked[p.ordinal] += 1.0; if (p.flower) g.dried = p
    life.moments++; life.trust(.01); life.pride += (1 - life.pride) * .15; life.boredom *= .6
    if (!p.flower) life.hunger = (life.hunger - .3).coerceAtLeast(.0)
    p.food?.let { life.meals[it.ordinal] += .5 }
    if (first) life.remember(Event.CROP, p.name, now)
    return Crop(p, first, (g.seeds - before.toSet()).firstOrNull())
}

/** Entre deux visites, il arrose lui-même le carré qui a le plus soif. */
fun Brain.lend(now: Long) { val g = life.garden; g.advance(now, clock); g.beds.filter { it.thirsty }.minByOrNull { it.wet }?.wet = Garden.SOAK }
