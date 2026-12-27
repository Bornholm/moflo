package org.moflo.core

/**
 * La carte de visite d'une créature : ce qu'un QR code transmet. Aucun texte
 * libre, rien sur la personne. Le nom se déduit de la graine.
 */
data class Card(val seed: String, val age: Int, val tricks: Set<Trick>, val topics: List<Topic>, val worn: Set<Accessory>) {
    val sheet by lazy { Sheet.of(seed) }

    /** Lettres et chiffres seulement : le mode compact des QR codes, donc de gros carrés, lisibles par une vieille caméra. */
    fun encode(): String {
        val bytes = ArrayList<Int>()
        bytes += FORMAT
        for (c in seed) bytes += Sheet.SEED_ALPHABET.indexOf(c)
        bytes += age.coerceIn(0, 100)
        bytes += tricks.fold(0) { m, t -> m or (1 shl t.ordinal) }
        bytes += worn.fold(0) { m, t -> m or (1 shl t.ordinal) }
        for (i in 0 until TOPICS) bytes += topics.getOrNull(i)?.ordinal ?: 255
        val sum = check(bytes)
        bytes += sum shr 8 and 255
        bytes += sum and 255
        return PREFIX + bytes.joinToString("") { HEX[it shr 4].toString() + HEX[it and 15] }
    }

    companion object {
        const val PREFIX = "MOFLO:"
        private const val FORMAT = 1
        private const val TOPICS = 3
        private const val HEX = "0123456789ABCDEF"
        private const val SIZE = 1 + Sheet.SEED_LENGTH + 3 + TOPICS + 2

        private fun check(b: List<Int>) = hash(b.joinToString(",")) and 0xFFFF

        fun of(life: Life) = Card(life.sheet.seed, (life.growth.age * 100).toInt(), life.known.toSet(), life.interests.take(TOPICS), life.worn.toSet())

        /** Nul si le texte n'est pas une carte intacte : un QR code peut contenir n'importe quoi. */
        fun decode(text: String): Card? {
            if (!text.startsWith(PREFIX) || text.length != PREFIX.length + SIZE * 2) return null
            val b = text.drop(PREFIX.length).chunked(2).map { it.toIntOrNull(16) ?: return null }
            if (b[0] != FORMAT || check(b.dropLast(2)) != (b[SIZE - 2] shl 8 or b[SIZE - 1])) return null
            val seed = b.subList(1, 1 + Sheet.SEED_LENGTH).map { Sheet.SEED_ALPHABET.getOrNull(it) ?: return null }.joinToString("")
            val o = 1 + Sheet.SEED_LENGTH
            return Card(
                seed, b[o].coerceAtMost(100), Trick.entries.filter { b[o + 1] shr it.ordinal and 1 == 1 }.toSet(),
                b.subList(o + 3, o + 3 + TOPICS).mapNotNull(Topic.entries::getOrNull), Accessory.entries.filter { b[o + 2] shr it.ordinal and 1 == 1 }.toSet(),
            )
        }
    }
}

/** Un moment de la scène : qui fait quoi, et quand (en secondes). */
data class Beat(val at: Double, val first: Boolean, val act: Act)

enum class Act { ARRIVE, SNIFF, HIDE, WAVE, JUMP, SPIN, DANCE, SING, ROLL, LAUGH, NAP, SHARE }

/**
 * La rencontre de deux créatures. Tout découle des deux cartes et du jour :
 * les deux téléphones, chacun de leur côté, jouent la même scène.
 */
class Encounter(one: Card, two: Card, day: Long) {
    // Un ordre commun aux deux téléphones.
    val a = if (one.seed <= two.seed) one else two
    val b = if (one.seed <= two.seed) two else one
    private val r = Rng("${a.encode()}/${b.encode()}/$day")

    /** De 0 (méfiance) à 1 (coup de foudre) : tempéraments et goûts communs. */
    val affinity: Double
    val beats: List<Beat>
    val length: Double

    /** Ce que chacune ramène chez elle. */
    val lessonForA: Trick?
    val lessonForB: Trick?
    val topicForA: Topic?
    val topicForB: Topic?

    init {
        val ta = Temper(a.sheet); val tb = Temper(b.sheet)
        val common = a.topics.count { it in b.topics }
        affinity = (.35 + .2 * (ta.social + tb.social) - .25 * kotlin.math.abs(ta.lively - tb.lively) + .15 * common + .2 * r.next()).coerceIn(.0, 1.0)
        val list = ArrayList<Beat>()
        var t = .0
        fun beat(first: Boolean, act: Act, d: Double) { list += Beat(t, first, act); t += d }
        fun both(act: Act, d: Double) { list += Beat(t, true, act); list += Beat(t + .15 + .3 * r.next(), false, act); t += d }
        both(Act.ARRIVE, 2.2)
        if (ta.dreamy > .6) beat(true, Act.HIDE, 1.8)
        if (tb.dreamy > .6) beat(false, Act.HIDE, 1.8)
        beat(ta.social >= tb.social, Act.SNIFF, 1.6)
        beat(ta.social < tb.social, Act.SNIFF, 1.6)
        lessonForA = b.tricks.filter { it !in a.tricks }.let { if (it.isEmpty()) null else r.pick(it) }
        lessonForB = a.tricks.filter { it !in b.tricks }.let { if (it.isEmpty()) null else r.pick(it) }
        // Le maître montre, l'élève essaie, puis ils recommencent ensemble.
        lessonForA?.let { beat(false, act(it), 1.9); beat(true, act(it), 1.9); both(act(it), 2.0) }
        lessonForB?.let { beat(true, act(it), 1.9); beat(false, act(it), 1.9); both(act(it), 2.0) }
        topicForA = b.topics.firstOrNull { it !in a.topics }
        topicForB = a.topics.firstOrNull { it !in b.topics }
        if (topicForA != null) beat(false, Act.SHARE, 2.0)
        if (topicForB != null) beat(true, Act.SHARE, 2.0)
        repeat(if (affinity > .6) 3 else 2) { both(r.pick(if (affinity > .45) listOf(Act.DANCE, Act.JUMP, Act.SPIN, Act.LAUGH, Act.SING, Act.ROLL) else listOf(Act.JUMP, Act.SNIFF, Act.LAUGH, Act.SING)), 2.2) }
        if (affinity > .75) both(Act.NAP, 2.6)
        both(Act.WAVE, 1.8)
        beats = list
        length = t
    }

    /** Pour la créature de ce téléphone. */
    fun lessonFor(me: Card) = if (me.seed == a.seed) lessonForA else lessonForB
    fun topicFor(me: Card) = if (me.seed == a.seed) topicForA else topicForB

    companion object {
        private fun act(t: Trick) = Act.valueOf(t.name)

        /**
         * Le portrait de ce que donnerait le mélange des deux : chaque trait
         * vient de l'une ou de l'autre, avec une mutation rare.
         */
        fun blend(x: Sheet, y: Sheet): Sheet {
            val (a, b) = if (x.seed <= y.seed) x to y else y to x
            val mutant = Sheet.of("${a.seed}+${b.seed}")
            val r = Rng("melange/${a.seed}/${b.seed}")
            fun <T> trait(get: (Sheet) -> T): T { val d = r.next(); return get(if (d < .1) mutant else if (d < .55) a else b) }
            fun mean(get: (Measures) -> Double) = round3(get(a.m) + (get(b.m) - get(a.m)) * r.next())
            return Sheet(
                mutant.seed, mutant.name, trait { it.temper }, trait { it.dominant }, trait { it.body }, trait { it.ears }, trait { it.tail }, trait { it.eyes }, trait { it.mouth }, trait { it.mark }, trait { it.palette }, mutant.facets,
                Measures(mean { it.width }, mean { it.height }, mean { it.girth }, mean { it.ears }, mean { it.angle }, mean { it.tail }, mean { it.eyes }, mean { it.gap }, mean { it.gaze }, mean { it.mark }),
            )
        }
    }
}

/** Au retour d'une rencontre : l'ami, le tour appris, le sujet attrapé. Une fois par jour et par ami. */
fun Brain.met(other: Card, encounter: Encounter, now: Long): Boolean {
    val i = life.friends.indexOfFirst { it.card.seed == other.seed }
    val old = life.friends.getOrNull(i)
    val again = old != null && now / DAY == old.lastAt / DAY
    val friend = Friend(other, old?.firstAt ?: now, now, (old?.times ?: 0) + if (again) 0 else 1)
    if (i >= 0) life.friends[i] = friend else life.friends.add(friend)
    if (again) return false
    val me = if (encounter.a.seed == life.sheet.seed) encounter.a else encounter.b
    encounter.lessonFor(me)?.let { t -> life.tricks[t.ordinal] = maxOf(life.tricks[t.ordinal], Life.LEARNED - .5); praise(t) }
    encounter.topicFor(me)?.let { hear(listOf(it), now) }
    life.moments += 6
    life.path.practise(Talent.FRIENDS, 3.0, now)
    life.boredom = .05
    life.longing *= .7
    life.remember(Event.MET, other.sheet.name, now)
    return true
}
