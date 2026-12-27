package org.moflo.core

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/** Le tempérament : cinq curseurs de naissance, teintés par le caractère. */
class Temper(sheet: Sheet) {
    private val r = sheet.trait("temperament")
    private fun lean(vararg who: String, sheet: Sheet) = (r.next() * .7 + if (sheet.temper in who) .3 else .0)
    val playful = lean("taquin", "curieux", sheet = sheet)
    val social = lean("taquin", "gourmand", sheet = sheet)
    val greedy = lean("gourmand", "grognon", sheet = sheet)
    val dreamy = lean("rêveur", "timide", sheet = sheet)
    val lively = lean("curieux", "taquin", sheet = sheet)

    /** Heure du coucher et du lever, propres à chacun. */
    val bed = 20.8 + r.next() * 1.8
    val rise = 6.6 + r.next() * 1.6
}

/** Réponse du corps à un geste : le mouvement et la voix la jouent. */
enum class Feeling { DELIGHT, PLEASED, CALM, SURPRISED, SLEEPY, MEH, CURIOUS, PROUD }

/**
 * Le cerveau. Il fait avancer une vie d'un instant à un autre par pas de cinq
 * minutes. Chaque choix se tire d'après la graine et l'heure : l'application,
 * le widget et le fond d'écran, qui calculent chacun de leur côté, tombent
 * d'accord.
 */
class Brain(val life: Life, private val clock: Clock = Clock.LOCAL) {
    val temper = Temper(life.sheet)
    private val innate = life.sheet.trait("gouts").let { r -> DoubleArray(Food.entries.size) { r.next() * 2 - 1 } }
    private val favorite = life.sheet.trait("caresse").let { r -> DoubleArray(Zone.entries.size) { r.next() } }

    /** Le dernier petit comportement spontané, et quand : une caresse juste après l'encourage. */
    var lastTrick: Trick? = null
        private set
    private var lastTrickAt = 0L

    fun advance(now: Long) {
        // Une horloge reculée ne doit pas figer la créature.
        if (now < life.at - HOUR) { life.at = now; life.until = now }
        // Au-delà de deux semaines d'absence, le détail n'apporte plus rien.
        if (now - life.at > 14 * DAY) { life.at = now - 14 * DAY; life.until = life.at }
        while (life.at + STEP <= now) step()
        growUp()
    }

    private fun growUp() {
        if (life.stage.ordinal > life.stageSeen.ordinal) {
            life.stageSeen = life.stage
            life.remember(Event.STAGE, life.stage.name)
        }
    }

    private fun step() {
        val l = life
        l.at += STEP
        val h = STEP / HOUR.toDouble()
        val asleep = l.activity == Activity.SLEEP || l.activity == Activity.DOZE
        fun toward(v: Double, goal: Double, perHour: Double) = v + (goal - v) * (1 - exp(-perHour * h))
        l.hunger = toward(l.hunger, .85, if (asleep) .05 else .14)
        l.longing = toward(l.longing, .8, if (asleep) .02 else .1 + .1 * temper.social)
        l.fatigue = if (asleep) toward(l.fatigue, .0, if (l.activity == Activity.SLEEP) .45 else .3) else toward(l.fatigue, 1.0, .06 + .05 * (1 - temper.lively))
        l.boredom = toward(l.boredom, if (l.activity in FUN) .1 else .9, if (asleep) .02 else .35)
        // Livrée à elle-même, elle grignote : la faim ne devient jamais un drame.
        if (l.hunger > .78) l.hunger = .6
        // L'oubli, très lent : ce qui ne sert plus s'efface en quelques semaines.
        if (l.at / DAY != (l.at - STEP) / DAY) {
            for (i in l.visits.indices) l.visits[i] *= .93
            for (i in l.topics.indices) l.topics[i] *= .985
            for (i in l.tricks.indices) if (l.tricks[i] < Life.LEARNED) l.tricks[i] *= .97
        }
        if (l.at >= l.until) choose()
    }

    /** Une part de hasard qui ne dépend que de la créature, du moment et du sujet. */
    private fun chance(what: String, at: Long = life.at) = Rng("${life.sheet.seed}/$what/${at / STEP}").next()

    fun night(at: Long = life.at): Boolean { val h = clock.hour(at); return h >= temper.bed || h < temper.rise }

    /** À quel point une visite est attendue dans l'heure qui vient, de 0 à 1. */
    fun expects(at: Long = life.at): Double {
        val base = if (clock.weekend(at)) 24 else 0
        val h = clock.hour(at)
        val now = life.visits[base + h.toInt() % 24]
        val next = life.visits[base + (h + .75).toInt() % 24]
        val total = life.visits.sum()
        if (total < 3) return .0
        return min(1.0, maxOf(now, next) / total * 4)
    }

    private fun choose() {
        val l = life
        val scores = urges()
        var best = Activity.WINDOW
        // Tirage pondéré par le carré des notes : le goût domine, la surprise reste.
        var first = Double.MAX_VALUE
        for ((a, s) in scores) if (s > 0) {
            val wait = -ln(1 - chance("choix/${a.name}")) / (s * s)
            if (wait < first) { first = wait; best = a }
        }
        val same = best == l.activity
        l.activity = best
        val minutes = when (best) {
            Activity.SLEEP -> 60
            Activity.DOZE -> 25
            Activity.STRETCH -> 5
            Activity.WAIT -> 15
            else -> 10 + (chance("duree") * 25).toInt()
        }
        l.until = l.at + minutes * MINUTE
        if (!same && best in TOLD && chance("carnet") < .3) {
            val arg = if (best == Activity.STUDY && l.interests.isNotEmpty()) "STUDY:" + l.interests[(chance("sujet") * min(3, l.interests.size)).toInt()].name else best.name
            // Pas deux fois la même chose de suite dans le carnet.
            if (l.journal.lastOrNull { it.event == Event.DID }?.arg != arg) l.remember(if (best == Activity.WAIT) Event.WAITED else Event.DID, arg)
        }
    }

    /** Les envies du moment, d'après les règles floues de brain.fuzzy. */
    private fun urges(): Map<Activity, Double> {
        val l = life
        val out = Fuzzy.brain.infer(
            mapOf(
                "night" to if (night()) 1.0 else .0, "hunger" to l.hunger, "fatigue" to l.fatigue, "boredom" to l.boredom, "hope" to expects(),
                "playful" to temper.playful, "greedy" to temper.greedy, "dreamy" to temper.dreamy, "lively" to temper.lively,
                "music" to like(Topic.MUSIC), "sport" to like(Topic.SPORT), "art" to like(Topic.ART), "dance" to like(Topic.DANCE),
                "curious" to if (l.interests.isEmpty()) .0 else 1.0, "bent" to bent(Trick.DANCE),
            ),
        )
        // Une envie quasi nulle (l'arrondi du centre de gravité) ne doit jamais gagner.
        return Activity.entries.associateWith { out.getValue(RULE_NAMES.getValue(it)).let { v -> if (v < .02) .0 else v } }
    }

    private fun like(t: Topic) = min(1.0, life.topics[t.ordinal] / 6)
    private fun bent(t: Trick) = min(1.0, life.tricks[t.ordinal] / 5)

    // ---- Ce que fait la personne ----

    /** Une visite : l'heure compte une fois par heure, pas à chaque ouverture. Rend le temps d'absence. */
    fun visit(now: Long): Long {
        advance(now)
        val gone = now - life.lastSeen
        if (gone > 40 * MINUTE || life.visits.all { it == .0 }) {
            life.visits[(if (clock.weekend(now)) 24 else 0) + clock.hour(now).toInt() % 24] += 1.0
            life.moments++
        }
        if (life.activity == Activity.WAIT) { life.longing *= .6; life.until = now }
        life.lastSeen = now
        return gone
    }

    fun asleep() = life.activity == Activity.SLEEP || life.activity == Activity.DOZE

    private fun wake(now: Long) {
        life.activity = Activity.STRETCH
        life.until = now + 3 * MINUTE
    }

    fun favoriteZone(): Zone? = Zone.entries.maxByOrNull { favorite[it.ordinal] * 3 + life.petting[it.ordinal] / 15 }.takeIf { life.petting.sum() >= 5 }

    /** Une caresse. Rend le ressenti, et le tour encouragé s'il y en a un. */
    fun pet(zone: Zone, now: Long): Pair<Feeling, Trick?> {
        val l = life
        l.petting[zone.ordinal] += 1.0; l.trust(.004)
        val loved = favorite[zone.ordinal] + min(.4, l.petting[zone.ordinal] / 40)
        if (asleep()) {
            // On peut caresser une créature endormie sans la réveiller, sauf si elle dormait à peine.
            l.longing *= .9
            if (l.activity == Activity.SLEEP || night(now)) return Feeling.SLEEPY to null
            wake(now)
            return Feeling.SURPRISED to null
        }
        val wanted = l.longing
        l.longing *= .72
        if (wanted > .3) l.moments++
        val trick = lastTrick?.takeIf { now - lastTrickAt < PRAISE }
        if (trick != null) {
            lastTrick = null
            if (praise(trick)) return Feeling.PROUD to trick
        }
        return when {
            loved > .75 && wanted > .15 -> Feeling.DELIGHT
            loved < .25 && wanted < .4 -> Feeling.MEH
            wanted < .1 -> Feeling.CALM
            else -> Feeling.PLEASED
        } to trick
    }

    /** Renforce un comportement. Vrai quand il vient d'être appris. */
    fun praise(trick: Trick): Boolean {
        val before = life.knows(trick)
        life.tricks[trick.ordinal] = min(12.0, life.tricks[trick.ordinal] + 1)
        if (before || !life.knows(trick)) return false
        life.moments += 3
        life.remember(Event.TRICK, trick.name)
        return true
    }

    /** De -1 (il n'aime pas) à 1 (son préféré). L'habitude finit par adoucir un dégoût. */
    fun taste(f: Food) = (innate[f.ordinal] + life.meals[f.ordinal] * .12).coerceIn(-1.0, 1.0)

    val favoriteFood get() = Food.entries.filter { life.meals[it.ordinal] > 0 }.maxByOrNull(::taste)?.takeIf { taste(it) > .3 }

    fun feed(f: Food, now: Long): Feeling {
        if (asleep()) wake(now)
        val l = life
        val t = taste(f)
        val first = l.meals[f.ordinal] == .0
        l.meals[f.ordinal] += 1.0; l.trust(.008)
        if (first) l.remember(Event.TASTED, (if (t > .3) "+" else if (t < -.4) "-" else "=") + f.name, now)
        val full = l.hunger < .12
        l.hunger = (l.hunger - .35).coerceAtLeast(.0)
        if (!full) l.moments++
        if (l.activity == Activity.BEG) l.until = now
        return when { full -> Feeling.CALM; t > .3 -> Feeling.DELIGHT; t < -.4 -> Feeling.MEH; else -> Feeling.PLEASED }
    }

    fun play(now: Long): Feeling {
        if (asleep()) { wake(now); return Feeling.SURPRISED }
        val l = life
        if (l.boredom > .25) { l.moments++; l.trust(.006) }
        l.boredom *= .7
        l.fatigue = min(1.0, l.fatigue + .02)
        l.activity = Activity.BALL
        l.until = now + 4 * MINUTE
        return if (l.fatigue > .85) Feeling.SLEEPY else Feeling.DELIGHT
    }

    /** On commence une partie : elle se réveille s'il le faut. */
    fun begin(now: Long) { if (asleep()) wake(now) }

    /** De 0 à 1 : les premières parties, elle rate souvent ; à force de jouer ensemble, presque plus. */
    fun skill(g: Game) = 1 - .3 * kotlin.math.exp(-life.played[g.ordinal] / 8)

    /** Fin de partie. Vrai si c'est un record. */
    fun played(g: Game, score: Int, now: Long): Boolean {
        val l = life; val i = g.ordinal
        l.played[i] += 1.0; l.trust(.012)
        if (l.boredom > .25) l.moments++
        l.boredom *= .5; l.longing *= .8
        l.fatigue = min(1.0, l.fatigue + .03)
        val record = score > l.best[i]
        if (record) { l.best[i] = score.toDouble(); if (score >= 3) l.remember(Event.RECORD, "${g.name}:$score", now) }
        return record
    }

    // ---- Le lien ----

    /** Combien de secondes il gigote avant de se laisser porter. */
    val fidget get() = 5.5 * (1 - life.trust) * (when (life.sheet.temper) { "timide" -> 1.35; "grognon" -> 1.2; else -> 1.0 }) - .4

    /** Il s'est blotti dans la main. */
    fun held(now: Long): Boolean { life.longing *= .6; life.trust(.025); life.moments++; return life.first(First.HAND, now) }
    /** Il s'y est endormi. */
    fun dozed(now: Long): Boolean { life.fatigue *= .8; life.trust(.03); return life.first(First.NAP, now) }

    /** Vrai s'il a de quoi faire un cadeau. */
    fun found(now: Long) = now - life.gaveAt >= FIND

    /** Ce qu'il a trouvé : d'abord ce que tu n'as pas encore. */
    fun gift(): Gift {
        val fresh = Gift.entries.filter { life.treasures[it.ordinal] == .0 }.ifEmpty { Gift.entries.toList() }
        return fresh[Rng("${life.sheet.seed}/cadeau/${life.treasures.sum().toInt()}").int(fresh.size)]
    }

    fun accept(g: Gift, now: Long) {
        life.treasures[g.ordinal] += 1.0; life.gaveAt = now
        life.trust(.03); life.moments++; life.longing *= .8
        life.remember(Event.GIFT, g.name, now)
    }
    /** Pas maintenant : il le garde, et le proposera plus tard. */
    fun keep(now: Long) { life.gaveAt = now - FIND + 40 * MINUTE }

    /** Tu lui donnes un surnom ; vide, il reprend son nom. Vrai s'il a changé. */
    fun nickname(text: String, now: Long): Boolean {
        val n = text.filter { it.isLetterOrDigit() || it in " -'’" }.trim().take(NICK).trim().let { if (it.equals(life.sheet.name, true)) "" else it }
        if (n == life.nick) return false
        life.nick = n
        if (n.isNotEmpty()) { life.trust(.03); life.remember(Event.NICK, n, now) }
        return true
    }

    /** Il te trouve un petit nom, d'après ce que vous aimez tous les deux. [again] : un autre. */
    fun baptize(now: Long, again: Boolean = false) {
        val l = life
        l.dear = if (again && l.dear >= 0) (l.dear + 1) % DEARS else DEAR[l.interests.firstOrNull()] ?: Rng("${l.sheet.seed}/petit nom").int(DEARS)
        if (!again) { l.trust(.03); l.moments++ }
        l.remember(Event.DEAR, "${l.dear}", now)
    }

    /** Un dessin de plus, gardé et accroché. */
    fun drew(id: Long, now: Long) {
        life.trust(.03); life.moments++; life.boredom *= .4; life.longing *= .7
        life.topics[Topic.ART.ordinal] = min(20.0, life.topics[Topic.ART.ordinal] + .5)
        life.hang(id); life.remember(Event.DRAWING, "$id", now)
    }

    /** Un vieux souvenir dont il aurait envie de reparler. */
    fun recall(now: Long, random: Double): Souvenir? = life.box.filter { now - it.at > 2 * DAY }.let { old -> old.getOrNull((random * old.size).toInt()) }

    fun invent(salute: List<Stroke>, now: Long) { life.salute = salute; life.salutedAt = now; life.trust(.04); life.moments += 2; life.first(First.SALUTE, now) }

    fun saluted(now: Long) {
        // Le lien vient des retrouvailles, pas de la répétition.
        if (now - life.salutedAt > HOUR) { life.trust(.03); life.moments++ }
        life.salutedAt = now; life.longing *= .8
    }
    fun met() { life.trust(.006); life.longing *= .85 }

    /** Ce qu'il a envie de te proposer. [random] de 0 à 1. */
    fun idea(now: Long, random: Double): Idea? {
        if (asleep()) return null
        val l = life
        val w = mapOf(
            Idea.GIFT to if (found(now)) 6.0 else .0,
            Idea.BOWL to if (l.hunger > .5) 2 * l.hunger * (.6 + temper.greedy) else .0,
            Idea.BALL to if (l.boredom > .3 && l.fatigue < .8) 1.6 * l.boredom * (.6 + temper.playful) else .0,
            Idea.SALUTE to if (l.salute.isNotEmpty() && now - l.salutedAt > HOUR) 1.6 else .0,
            Idea.DEAR to if (l.dear < 0 && l.trust > .35) 5.0 else .0,
            Idea.DRAW to if (now - (l.box.lastOrNull { it.event == Event.DRAWING }?.at ?: 0) > 5 * HOUR && l.fatigue < .8) .5 + .9 * like(Topic.ART) + .5 * l.boredom else .0,
            Idea.FIVE to .35 + .5 * l.trust,
            Idea.GLASS to .3 + .4 * temper.social + .3 * l.trust,
        )
        var x = random * w.values.sum()
        return w.entries.first { x -= it.value; x <= 0 && it.value > 0 }.key
    }

    /** Un sujet abordé. Vrai quand il devient un centre d'intérêt. */
    fun hear(topics: Collection<Topic>, now: Long): Topic? {
        var fresh: Topic? = null
        for (t in topics) {
            val before = life.topics[t.ordinal]
            life.topics[t.ordinal] = min(20.0, before + 1)
            if (before < 1 && fresh == null) { fresh = t; life.remember(Event.TOPIC, t.name, now) }
        }
        if (topics.isNotEmpty()) { life.moments++; life.boredom *= .8 }
        life.longing *= .85
        return fresh
    }

    /**
     * Un petit comportement spontané, ou rien. À appeler toutes les quelques
     * secondes quand on regarde la créature ; ceux qu'on a encouragés reviennent
     * plus souvent.
     */
    fun whim(now: Long, random: Double, which: Double): Trick? {
        if (asleep() || life.activity == Activity.BEG) return null
        val drive = .12 + .14 * temper.lively + .1 * (1 - life.fatigue)
        if (random > drive) return null
        val weights = Trick.entries.map { .4 + min(life.tricks[it.ordinal], 6.0) }
        var x = which * weights.sum()
        val trick = Trick.entries.first { x -= weights[it.ordinal]; x <= 0 }
        did(trick, now)
        return trick
    }

    fun did(trick: Trick, now: Long) { lastTrick = trick; lastTrickAt = now }

    /** Un tour demandé : il le fait s'il le connaît et s'il en a envie. */
    fun ask(trick: Trick, now: Long): Boolean {
        if (!life.knows(trick) || asleep() || life.fatigue > .95) return false
        did(trick, now)
        return true
    }

    /** L'humeur du moment, pour le visage et la queue : de -1 (morose) à 1 (radieux). */
    val mood get() = (1 - .7 * life.longing - .5 * life.hunger - .35 * life.fatigue - .2 * life.boredom).coerceIn(-1.0, 1.0)

    /** L'heure où la personne vient le plus souvent, si une habitude se dessine. */
    fun usualHour(): Int? {
        val hours = DoubleArray(24) { life.visits[it] + life.visits[it + 24] }
        val total = hours.sum()
        val best = hours.indices.maxByOrNull { hours[it] } ?: return null
        val around = (-1..1).sumOf { hours[(best + it + 24) % 24] }
        return best.takeIf { total >= 4 && around / total > .35 && hours[best] >= 2 }
    }

    companion object {
        const val STEP = 5 * MINUTE
        const val PRAISE = 8_000L
        /** Le temps qu'il lui faut pour dénicher un cadeau. */
        const val FIND = 3 * HOUR
        /** Longueur d'un surnom. */
        const val NICK = 12
        /** Combien de petits noms il connaît : voir [Speech]. */
        const val DEARS = 8
        private val DEAR = mapOf(Topic.SPORT to 0, Topic.GAMES to 0, Topic.FOOD to 1, Topic.SPACE to 2, Topic.SEA to 3, Topic.STYLE to 4, Topic.MUSIC to 5, Topic.SCIENCE to 5, Topic.BOOKS to 6, Topic.NATURE to 7)
        private val RULE_NAMES = Activity.entries.associateWith { if (it == Activity.DANCE) "dance_act" else it.name.lowercase() }
        private val FUN = setOf(Activity.BALL, Activity.DANCE, Activity.STUDY, Activity.DRAW, Activity.SING)
        private val TOLD = setOf(Activity.WINDOW, Activity.SING, Activity.DANCE, Activity.BALL, Activity.STUDY, Activity.WAIT, Activity.DRAW, Activity.DOZE)
    }
}
