package org.moflo.core

import org.json.JSONArray
import org.json.JSONObject

/** Ce que la créature fait, par tranches de quelques minutes. */
enum class Activity { SLEEP, DOZE, WANDER, WINDOW, SING, DANCE, BALL, STUDY, STRETCH, WAIT, BEG, DRAW, READ, BLOCKS, GARDEN, CHERISH }

/** Les étages de sa pyramide, du plus pressant au plus libre. */
enum class Need { HUNGER, REST, SAFETY, BOND, PRIDE, CREATE }

/** Un petit comportement, que l'on peut encourager d'une caresse : il devient un tour. */
enum class Trick { SPIN, JUMP, WAVE, DANCE, ROLL, SING }

/** Les jeux à deux. */
enum class Game { PASS, BOXES, ECHO, MATCH }

enum class Food { BERRY, CARROT, COOKIE, CHEESE, SOUP, MELON }

enum class Topic { MUSIC, SPORT, GAMES, ANIMALS, ART, SPACE, FOOD, SCHOOL, SCREEN, BOOKS, NATURE, STYLE, DANCE, SEA, SCIENCE, FRIENDS }

enum class Zone { HEAD, CHEEK, BELLY, BACK }

enum class Stage { BABY, KID, GROWN }

/** Ce qui s'écrit dans le carnet. `arg` précise : une activité, un sujet, un tour, un nom d'ami. */
enum class Event { BORN, DID, WAITED, TASTED, TRICK, TOPIC, MET, STAGE, RECORD, GIFT, FIRST, DRAWING, NICK, DEAR, TALENT, BLOOM, SOLO, TUCKED, DREAM, PLANT, TALE, ENDING, CALL, SEASON, PARTY, CROP }

/** Ce qui n'arrive qu'une première fois, et qu'on n'oublie pas. */
enum class First { HAND, NAP, SALUTE }

data class Memory(val at: Long, val event: Event, val arg: String)

/** Un moment gardé dans la boîte, avec ce qu'il était alors : son âge, ce qu'il portait. */
data class Souvenir(val at: Long, val event: Event, val arg: String, val age: Double, val worn: Set<Accessory>) {
    /** Deux souvenirs de même clé n'en font qu'un. */
    val key get() = when (event) { Event.RECORD -> "RECORD:" + arg.substringBefore(':'); Event.NICK, Event.DEAR -> event.name; else -> "$event:$arg" }
}

data class Friend(val card: Card, val firstAt: Long, val lastAt: Long, val times: Int)

/**
 * L'heure telle que la vit le téléphone. Passée en paramètre : le cerveau reste
 * testable, et sans dépendance aux classes de date absentes d'Android 7.
 */
fun interface Clock {
    /** Heure locale, de 0 à 24. */
    fun hour(at: Long): Double
    fun weekend(at: Long): Boolean = java.util.Calendar.getInstance().let { it.timeInMillis = at; it.get(java.util.Calendar.DAY_OF_WEEK) in setOf(1, 7) }

    fun date(at: Long): Day = java.util.Calendar.getInstance().run { timeInMillis = at; Day(get(java.util.Calendar.YEAR), get(java.util.Calendar.MONTH) + 1, get(java.util.Calendar.DAY_OF_MONTH)) }

    companion object {
        val LOCAL = Clock { at ->
            java.util.Calendar.getInstance().run { timeInMillis = at; get(java.util.Calendar.HOUR_OF_DAY) + get(java.util.Calendar.MINUTE) / 60.0 }
        }
    }
}

const val MINUTE = 60_000L
const val HOUR = 60 * MINUTE
const val DAY = 24 * HOUR

/** Tout ce qui fait une vie : la seule chose enregistrée. */
class Life(val sheet: Sheet, val bornAt: Long) {
    /** Jusqu'où la vie a été calculée. */
    var at = bornAt

    // Besoins, de 0 (comblé) à 1 (au plus fort, jamais dangereux).
    var hunger = .35
    var fatigue = .1
    var longing = .5
    var boredom = .4

    /** La fierté, de 0 à 1 : tes encouragements, vos réussites. Elle s'émousse doucement, sans jamais tomber à zéro. */
    var pride = .5
    /** Sa plante : une fois par jour, l'un de vous l'arrose. */
    var plant = 0
    var wateredAt = 0L
    val leaves get() = PLANT.count { plant >= it }

    var activity = Activity.WINDOW
    var until = bornAt

    /** Moments partagés : ils font grandir, avec les jours. */
    var moments = 0

    /** Visites par heure : 24 en semaine, puis 24 le week-end. */
    val visits = DoubleArray(48)
    var lastSeen = bornAt

    val petting = DoubleArray(Zone.entries.size)
    val meals = DoubleArray(Food.entries.size)
    val tricks = DoubleArray(Trick.entries.size)
    val topics = DoubleArray(Topic.entries.size)
    /** Meilleurs scores et parties jouées : il progresse en jouant avec toi. */
    val best = DoubleArray(Game.entries.size)
    val played = DoubleArray(Game.entries.size)
    val worn = LinkedHashSet<Accessory>()

    /** La confiance, de 0 à 1. Elle ne fait que grandir : ni l'absence ni une maladresse ne l'entament. */
    var trust = .06
    /** Ce qu'il t'a rapporté, et combien de fois. */
    val treasures = DoubleArray(Gift.entries.size)
    /** Son dernier cadeau ; à la naissance, il en trouve un presque tout de suite. */
    var gaveAt = bornAt - Brain.FIND + 2 * MINUTE
    /** Votre salut secret, et la dernière fois que vous l'avez fait. */
    var salute: List<Stroke> = emptyList()
    var salutedAt = 0L
    val firsts = LinkedHashSet<First>()
    /** Le nom que tu lui donnes, sinon son nom de naissance. Reste sur ce téléphone. */
    var nick = ""
    val called get() = nick.ifEmpty { sheet.name }
    /** Le petit nom qu'il t'a trouvé, par son rang ; -1 tant qu'il cherche. */
    var dear = -1
    /** Les dessins accrochés au mur, le plus récent en dernier. */
    val hung = ArrayList<Long>()
    /** Les grands moments, qu'on peut rejouer. */
    val box = ArrayList<Souvenir>()
    val journal = ArrayList<Memory>()
    val friends = ArrayList<Friend>()
    var stageSeen = Stage.BABY

    val path = Path()
    val saga = Saga()
    val duels = Duels()
    val garden = Garden()
    /** Les mois déjà fêtés, la saison et l'année qu'il a déjà saluées. */
    var partied = 0
    var season = ""
    var year = 0
    /** Son dernier dessin fait tout seul. */
    var soloAt = bornAt
    /** La dernière fois que tu l'as mis au lit. */
    var tucked = 0L
    /** Le rêve de sa dernière nuit, la nuit en question, et s'il te l'a raconté. */
    var dream = ""
    var dreamNight = 0L
    var dreamTold = true
    /** Ce qu'il a lu, dans l'ordre, et ce qu'il t'en a déjà raconté : voir [Facts]. */
    val learnt = LinkedHashSet<String>()
    val told = LinkedHashSet<String>()
    var learntAt = 0L
    val untold get() = learnt.filter { it !in told }.mapNotNull(Facts::of)

    val days get() = (at - bornAt) / DAY.toDouble()

    /** De 0 à 1. Les jours seuls ne suffisent pas, les moments seuls non plus. */
    val age: Double get() = minOf(1.0, .5 * minOf(1.0, days / 14) + .5 * minOf(1.0, moments / 160.0), .15 + days / 6)
    val stage get() = when { age < .22 -> Stage.BABY; age < .62 -> Stage.KID; else -> Stage.GROWN }
    val growth get() = grown(age)

    /** Les saisons de l'âge adulte, de 0 à 4 : une fois grand, il continue de changer. */
    val bloom get() = if (stage != Stage.GROWN) 0 else Path.BLOOMS.count { (d, m) -> days >= d && moments >= m }
    fun rank(t: Talent) = path.rank(t)

    fun knows(t: Trick) = tricks[t.ordinal] >= LEARNED
    val known get() = Trick.entries.filter(::knows)
    val interests get() = Topic.entries.filter { topics[it.ordinal] >= 1 }.sortedByDescending { topics[it.ordinal] }

    /** Les confidences s'ajoutent de moins en moins vite : elle approche de 1 sans l'atteindre. */
    fun trust(more: Double) { trust += (1 - trust) * more }

    /** Vrai la première fois. */
    fun first(f: First, time: Long): Boolean = firsts.add(f).also { if (it) remember(Event.FIRST, f.name, time) }

    /** Ses trouvailles, de la première à la dernière du catalogue. */
    val found get() = Gift.entries.filter { treasures[it.ordinal] > 0 }

    fun remember(event: Event, arg: String = "", time: Long = at) {
        journal.add(Memory(time, event, arg))
        if (event in KEPT) keep(Souvenir(time, event, arg, age, worn.toSet()))
        while (journal.size > 60) journal.removeAt(journal.indexOfFirst { it.event == Event.DID || it.event == Event.WAITED || it.event == Event.GIFT || it.event == Event.DREAM || it.event == Event.TUCKED || it.event == Event.TALE || it.event == Event.CALL }.coerceAtLeast(0))
    }

    private fun keep(s: Souvenir) {
        // Une première fois reste la première ; un record ou un surnom remplace l'ancien.
        val i = box.indexOfFirst { it.key == s.key }
        if (i >= 0) { if (s.event != Event.RECORD && s.event != Event.NICK && s.event != Event.DEAR) return; box.removeAt(i) }
        box += s
    }

    fun hang(id: Long) { hung.remove(id); hung += id; while (hung.size > 2) hung.removeAt(0) }

    fun toJson(): String = JSONObject().apply {
        put("v", 1); put("sheet", Sheet.VERSION); put("seed", sheet.seed); put("born", bornAt); put("at", at)
        put("needs", JSONArray(listOf(hunger, fatigue, longing, boredom)))
        put("activity", activity.name); put("until", until); put("moments", moments); put("seen", lastSeen); put("stage", stageSeen.name)
        put("visits", JSONArray(visits.toList()))
        put("petting", named(Zone.entries, petting)); put("meals", named(Food.entries, meals))
        put("tricks", named(Trick.entries, tricks)); put("topics", named(Topic.entries, topics))
        put("best", named(Game.entries, best)); put("played", named(Game.entries, played))
        put("trust", trust); put("treasures", named(Gift.entries, treasures)); put("gave", gaveAt)
        put("salute", JSONArray(salute.map { it.name })); put("saluted", salutedAt); put("firsts", JSONArray(firsts.map { it.name }))
        put("worn", JSONArray(worn.map { it.name }))
        put("nick", nick); put("dear", dear); put("hung", JSONArray(hung))
        put("box", JSONArray(box.map(::packed)))
        put("practice", named(Talent.entries, path.practice)); put("today", named(Talent.entries, path.today)); put("day", path.day); put("shown", named(Talent.entries, path.shown))
        put("calling", path.calling?.name ?: ""); put("bloom", path.bloom); put("feasts", JSONArray(path.feasts.map(::packed)))
        put("pride", pride); put("plant", plant); put("watered", wateredAt); put("solo", soloAt); put("tucked", tucked); put("dream", dream); put("dreamNight", dreamNight); put("dreamTold", dreamTold)
        put("learnt", JSONArray(learnt)); put("told", JSONArray(told)); put("learntAt", learntAt)
        put("tale", saga.tale?.name ?: ""); put("chapter", saga.chapter); put("taleAt", saga.at); put("tales", JSONArray(saga.done.map { it.name })); put("callers", named(Caller.entries, saga.seen)); put("callAt", saga.callAt)
        put("duels", JSONArray(listOf(duels.rating, duels.peak, duels.wins, duels.games, duels.slump)))
        put("partied", partied); put("season", season); put("year", year)
        put("beds", JSONArray(garden.beds.map { JSONArray(listOf(it.plant?.name ?: "", it.grown, it.wet)) })); put("picked", named(Plant.entries, garden.picked)); put("gardenAt", garden.at); put("dried", garden.dried?.name ?: "")
        put("journal", JSONArray(journal.map { JSONArray(listOf(it.at, it.event.name, it.arg)) }))
        put("friends", JSONArray(friends.map { JSONArray(listOf(it.card.encode(), it.firstAt, it.lastAt, it.times)) }))
    }.toString()

    companion object {
        const val LEARNED = 3.0
        /** Arrosages avant chaque pousse, chaque feuille, puis la fleur. */
        val PLANT = listOf(1, 4, 9, 18)
        private val KEPT = setOf(Event.BORN, Event.TRICK, Event.MET, Event.STAGE, Event.RECORD, Event.GIFT, Event.FIRST, Event.DRAWING, Event.NICK, Event.DEAR, Event.TALENT, Event.BLOOM, Event.ENDING, Event.CALL, Event.SEASON, Event.PARTY, Event.CROP)
        fun grown(age: Double) = Growth((age / .8).coerceAtMost(1.0))

        private fun packed(s: Souvenir) = JSONArray(listOf(s.at, s.event.name, s.arg, s.age, s.worn.joinToString(" ") { w -> w.name }))
        private fun souvenir(m: JSONArray) = of<Event>(m.getString(1))?.let { e -> Souvenir(m.getLong(0), e, m.getString(2), m.getDouble(3), m.getString(4).split(' ').mapNotNull { of<Accessory>(it) }.toSet()) }

        // Par nom, pas par rang : une valeur ajoutée plus tard ne décale rien.
        private fun named(keys: List<Enum<*>>, a: DoubleArray) = JSONObject().apply { keys.forEach { if (a[it.ordinal] != .0) put(it.name, a[it.ordinal]) } }
        private fun read(o: JSONObject?, keys: List<Enum<*>>, a: DoubleArray) = keys.forEach { a[it.ordinal] = o?.optDouble(it.name, .0) ?: .0 }
        private inline fun <reified T : Enum<T>> of(name: String): T? = enumValues<T>().find { it.name == name }

        fun fromJson(text: String): Life {
            val o = JSONObject(text)
            return Life(Sheet.of(o.getString("seed")), o.getLong("born")).apply {
                at = o.getLong("at")
                o.getJSONArray("needs").let { hunger = it.getDouble(0); fatigue = it.getDouble(1); longing = it.getDouble(2); boredom = it.getDouble(3) }
                activity = of<Activity>(o.getString("activity")) ?: Activity.WINDOW
                until = o.getLong("until"); moments = o.getInt("moments"); lastSeen = o.getLong("seen")
                stageSeen = of<Stage>(o.optString("stage")) ?: Stage.BABY
                o.getJSONArray("visits").let { for (i in visits.indices) visits[i] = it.optDouble(i, .0) }
                read(o.optJSONObject("petting"), Zone.entries, petting); read(o.optJSONObject("meals"), Food.entries, meals)
                read(o.optJSONObject("tricks"), Trick.entries, tricks); read(o.optJSONObject("topics"), Topic.entries, topics)
                read(o.optJSONObject("best"), Game.entries, best); read(o.optJSONObject("played"), Game.entries, played)
                // Une vie d'avant : la confiance se déduit de ce qu'ils ont déjà partagé.
                trust = if (o.has("trust")) o.getDouble("trust") else 1 - .94 * kotlin.math.exp(-moments / 70.0)
                read(o.optJSONObject("treasures"), Gift.entries, treasures)
                gaveAt = o.optLong("gave", at - Brain.FIND)
                salute = o.optJSONArray("salute")?.let { a -> List(a.length()) { of<Stroke>(a.getString(it)) }.filterNotNull() } ?: emptyList()
                salutedAt = o.optLong("saluted", 0)
                o.optJSONArray("firsts")?.let { a -> for (i in 0 until a.length()) of<First>(a.getString(i))?.let(firsts::add) }
                o.optJSONArray("worn")?.let { a -> for (i in 0 until a.length()) of<Accessory>(a.getString(i))?.let(worn::add) }
                o.optJSONArray("journal")?.let { a -> for (i in 0 until a.length()) a.getJSONArray(i).let { m -> of<Event>(m.getString(1))?.let { e -> journal.add(Memory(m.getLong(0), e, m.getString(2))) } } }
                nick = o.optString("nick"); dear = o.optInt("dear", -1)
                o.optJSONArray("hung")?.let { a -> for (i in 0 until a.length()) hung += a.getLong(i) }
                val kept = o.optJSONArray("box")
                if (kept != null) { for (i in 0 until kept.length()) souvenir(kept.getJSONArray(i))?.let(box::add)
                } else {
                    // Une vie d'avant la boîte : le carnet la remplit, l'âge d'alors est estimé.
                    if (journal.none { it.event == Event.BORN }) keep(Souvenir(bornAt, Event.BORN, "", .0, emptySet()))
                    for (m in journal) if (m.event in KEPT) keep(Souvenir(m.at, m.event, m.arg, age * ((m.at - bornAt).toDouble() / (at - bornAt).coerceAtLeast(1)).coerceIn(.0, 1.0), emptySet()))
                }
                o.optJSONArray("friends")?.let { a -> for (i in 0 until a.length()) a.getJSONArray(i).let { m -> Card.decode(m.getString(0))?.let { c -> friends.add(Friend(c, m.getLong(1), m.getLong(2), m.getInt(3))) } } }
                if (o.has("practice")) {
                    read(o.optJSONObject("practice"), Talent.entries, path.practice); read(o.optJSONObject("today"), Talent.entries, path.today); read(o.optJSONObject("shown"), Talent.entries, path.shown)
                    path.day = o.optLong("day"); path.calling = of<Talent>(o.optString("calling")); path.bloom = o.optInt("bloom")
                    o.optJSONArray("feasts")?.let { a -> for (i in 0 until a.length()) souvenir(a.getJSONArray(i))?.let(path.feasts::add) }
                } else {
                    // Une vie d'avant : ce qu'ils ont déjà fait ensemble compte, sans aller d'emblée jusqu'au bout.
                    fun had(t: Talent, v: Double) { path.practice[t.ordinal] = v.coerceIn(.0, Path.STEPS[1] + 2) }
                    had(Talent.DRAW, box.count { it.event == Event.DRAWING } * 1.0); had(Talent.SONG, (tricks[Trick.SING.ordinal] + tricks[Trick.DANCE.ordinal]) / 2 + played[Game.ECHO.ordinal])
                    had(Talent.BALL, played[Game.PASS.ordinal] + played[Game.BOXES.ordinal]); had(Talent.TALK, topics.sum() / 2); had(Talent.FRIENDS, friends.sumOf { it.times } * 3.0)
                }
                for ((k, set) in listOf("learnt" to learnt, "told" to told)) o.optJSONArray(k)?.let { a -> for (i in 0 until a.length()) set += a.getString(i) }
                learntAt = o.optLong("learntAt")
                saga.tale = of<Tale>(o.optString("tale")); saga.chapter = o.optInt("chapter"); saga.at = o.optLong("taleAt"); saga.callAt = o.optLong("callAt"); read(o.optJSONObject("callers"), Caller.entries, saga.seen)
                o.optJSONArray("tales")?.let { a -> for (i in 0 until a.length()) of<Tale>(a.getString(i))?.let(saga.done::add) }
                o.optJSONArray("duels")?.let { duels.rating = it.optDouble(0, Duels.START); duels.peak = it.optDouble(1, Duels.START); duels.wins = it.optInt(2); duels.games = it.optInt(3); duels.slump = it.optInt(4) }
                partied = o.optInt("partied"); season = o.optString("season"); year = o.optInt("year")
                o.optJSONArray("beds")?.let { a -> for (i in 0 until minOf(a.length(), Garden.BEDS)) a.getJSONArray(i).let { m -> garden.beds[i].run { plant = of<Plant>(m.getString(0)); grown = m.getDouble(1); wet = m.getDouble(2) } } }
                read(o.optJSONObject("picked"), Plant.entries, garden.picked); garden.at = o.optLong("gardenAt"); garden.dried = of<Plant>(o.optString("dried"))
                pride = o.optDouble("pride", .5); plant = o.optInt("plant"); wateredAt = o.optLong("watered")
                soloAt = o.optLong("solo", at); tucked = o.optLong("tucked"); dream = o.optString("dream"); dreamNight = o.optLong("dreamNight"); dreamTold = o.optBoolean("dreamTold", true)
            }
        }
    }
}
