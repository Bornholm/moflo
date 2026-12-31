package org.moflo.core

enum class Season { SPRING, SUMMER, AUTUMN, WINTER }
enum class Weather { CLEAR, RAIN, SNOW }

/** Une date du calendrier, mois de 1 à 12. */
data class Day(val year: Int, val month: Int, val day: Int)

/** Où l'on vit, en gros : les saisons s'inversent au sud, et il n'y en a pas quatre sous les tropiques. */
enum class Climate {
    NORTH, SOUTH, TROPIC;

    /** Nulle sous les tropiques : tout y pousse toute l'année. */
    fun season(d: Day): Season? {
        if (this == TROPIC) return null
        val k = d.month * 100 + d.day
        val north = when { k < 320 -> 3; k < 621 -> 0; k < 922 -> 1; k < 1221 -> 2; else -> 3 }
        return Season.entries[if (this == NORTH) north else (north + 2) % 4]
    }

    companion object {
        private val SOUTHERN = "AR CL UY PY BR ZA LS SZ NA BW ZW MZ MG AU NZ".split(' ').toSet()
        private val TROPICAL = ("CO VE EC PE BO PA CR NI HN SV GT BZ CU DO PR HT JM TT GY SR GF GP MQ BL MF CW AW BB LC GD VC AG DM KN RE YT NC PF WF MU SC KM " +
            "SN GM GW GN SL LR CI GH TG BJ NG CM GQ GA CG CD CF BF ML NE TD CV ST KE UG TZ RW BI ET ER DJ SO SS SD AO ZM MW IN LK MV BD MM TH LA KH VN MY SG ID PH BN TL PG SB VU FJ WS TO").split(' ').toSet()

        /** Le pays du fuseau horaire suffit : pas besoin de savoir où est le téléphone. */
        fun of(country: String) = when (country.uppercase()) { in SOUTHERN -> SOUTH; in TROPICAL -> TROPIC; else -> NORTH }
    }
}

/** Le temps qu'il fait. Il change toutes les trois heures, et c'est le même pour tous les copains du coin. */
object Almanac {
    /** Écrit au démarrage par l'application. */
    @Volatile var climate = Climate.NORTH
    private const val SPELL = 3 * HOUR

    fun season(at: Long, clock: Clock, where: Climate = climate) = where.season(clock.date(at))

    fun weather(at: Long, clock: Clock, where: Climate = climate): Weather {
        val s = season(at, clock, where)
        val wet = when (s) { Season.SPRING -> .22; Season.SUMMER -> .12; Season.AUTUMN -> .26; Season.WINTER -> .34; null -> .28 }
        return if (Rng("ciel/${at / SPELL}").next() >= wet) Weather.CLEAR else if (s == Season.WINTER) Weather.SNOW else Weather.RAIN
    }

    /** La nuit du Nouvel An, de vingt heures à deux heures. */
    fun fireworks(at: Long, clock: Clock): Boolean {
        val d = clock.date(at); val h = clock.hour(at)
        return (d.month == 12 && d.day == 31 && h >= 20) || (d.month == 1 && d.day == 1 && h < 2)
    }

    private fun last(year: Int, month: Int) = when (month) { 2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }

    /** Mois révolus entre deux dates. Né un 31, on fête le dernier jour des mois plus courts. */
    fun months(from: Day, to: Day): Int =
        ((to.year - from.year) * 12 + to.month - from.month - if (to.day < minOf(from.day, last(to.year, to.month))) 1 else 0).coerceAtLeast(0)

    /** Le jour des [n] mois. */
    fun day(from: Day, n: Int): Day { val m = from.year * 12 + from.month - 1 + n; return Day(m / 12, m % 12 + 1, minOf(from.day, last(m / 12, m % 12 + 1))) }
}

/** Son anniversaire : petit gâteau chaque mois, grand gâteau chaque année. */
data class Party(val months: Int) {
    /** Zéro si ce n'est pas un anniversaire entier. */
    val years get() = if (months % 12 == 0) months / 12 else 0
    val candles get() = if (years > 0) minOf(years, 10) else months % 12
}

/** La fête qui attend. Manquée, elle patiente jusqu'au retour ; après une longue absence, on ne fête que la dernière. */
fun Brain.party(now: Long): Party? = Almanac.months(clock.date(life.bornAt), clock.date(now)).takeIf { it > life.partied }?.let(::Party)

fun Brain.celebrated(p: Party, now: Long) {
    life.partied = p.months; life.moments += 2; life.trust(.04); life.boredom *= .3; life.longing *= .5
    life.pride += (1 - life.pride) * .3
    life.remember(Event.PARTY, "${p.months}", now)
}

/** La prochaine fête. */
fun Brain.nextParty(now: Long): Pair<Party, Day> { val from = clock.date(life.bornAt); val n = Almanac.months(from, clock.date(now)) + 1; return Party(n) to Almanac.day(from, n) }

/** Une saison nouvelle, qu'il découvre avec toi. Rien à la naissance : il n'en a pas connu d'autre. */
fun Brain.turned(now: Long): Season? {
    val s = Almanac.season(now, clock) ?: return null
    if (life.season == s.name) return null
    val news = now - life.bornAt > DAY
    life.season = s.name
    if (news) life.remember(Event.SEASON, s.name, now)
    return s.takeIf { news }
}

/** Bonne année, une seule fois, la première semaine. */
fun Brain.newYear(now: Long): Boolean {
    val d = clock.date(now)
    if (d.month != 1 || d.day > 7 || life.year >= d.year || clock.date(life.bornAt).year >= d.year) return false
    life.year = d.year
    return true
}
