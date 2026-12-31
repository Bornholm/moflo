package org.moflo.app

import android.content.Context
import android.content.Intent
import org.moflo.core.*

/**
 * Raccourcis des essais, dans la version de développement seulement :
 * `adb shell am start -n org.moflo.app/.MainActivity --es seed abc --ei days 20 …`
 */
object Debug {
    var guest: Card? = null
    var game: Game? = null
    /** L'objectif du duel, avec tous les bonus et tous les malus. */
    var goal: Goal? = null
    var energy = 0
    var idea: Idea? = null
    var screen = Screen.HOME
    var recall = false
    var caller: Caller? = null
    /** Une main robot joue aux mini-jeux. */
    var auto = false

    /** N'importe quel mot devient une graine valide. */
    private fun seed(word: String) = word.filter { it in Sheet.SEED_ALPHABET }.padEnd(Sheet.SEED_LENGTH, 'a').take(Sheet.SEED_LENGTH)

    @Volatile var outside: org.moflo.gl.Outside? = null
    @Volatile var rockets = false
    @Volatile var hour: Double? = null

    fun apply(c: Context, i: Intent) {
        val home = Home.of(c)
        if (i.getBooleanExtra("egg", false)) home.unhatch()
        i.getStringExtra("seed")?.let { word ->
            val seed = seed(word)
            val now = System.currentTimeMillis()
            val days = i.getIntExtra("days", 0)
            val life = Life(Sheet.of(seed), now - days * DAY)
            val brain = Brain(life)
            life.moments = i.getIntExtra("moments", 0)
            i.getStringExtra("topics")?.split(',')?.forEachIndexed { k, t -> life.topics[Topic.valueOf(t).ordinal] = 12.0 - k }
            i.getStringExtra("tricks")?.split(',')?.forEach { life.tricks[Trick.valueOf(it).ordinal] = 4.0 }
            i.getStringExtra("worn")?.split(',')?.forEach { life.worn += Accessory.valueOf(it) }
            brain.advance(now)
            i.getStringExtra("activity")?.let { life.activity = Activity.valueOf(it); life.until = now + HOUR }
            life.path.feasts.clear()
            home.replace(brain)
        }
        // Le lien : --ef trust .8 --es salute TAP,TAP,UP --es idea GIFT --es found KEY,SOCK
        if (i.hasExtra("trust")) home.tell { life.trust = i.getFloatExtra("trust", 0f).toDouble() }
        i.getStringExtra("salute")?.let { s -> home.tell { life.salute = s.split(',').map(Stroke::valueOf) } }
        i.getStringExtra("found")?.let { s -> home.tell { s.split(',').forEach { life.treasures[Gift.valueOf(it).ordinal] = 1.0 } } }
        i.getStringExtra("idea")?.let { idea = Idea.valueOf(it) }
        // --es tale COCOON:2 : le deuxième chapitre a été vécu hier. --es tales COCOON,CABIN : terminées. --es caller SNAIL --es callers SNAIL,BIRD
        i.getStringExtra("tales")?.let { s -> home.tell { life.saga.done.clear(); s.split(',').filter { it.isNotEmpty() }.forEach { life.saga.done += Tale.valueOf(it) } } }
        i.getStringExtra("tale")?.let { s -> home.tell { life.saga.at = System.currentTimeMillis() - (if (s.endsWith("!")) 0 else 5 * DAY); s.removeSuffix("!").split(':').let { (t, n) -> life.saga.chapter = n.toInt(); life.saga.tale = if (n == "0") null else Tale.valueOf(t) } } }
        i.getStringExtra("callers")?.let { s -> home.tell { s.split(',').forEach { life.saga.seen[Caller.valueOf(it).ordinal] = 1.0 } } }
        i.getStringExtra("caller")?.let { caller = Caller.valueOf(it) }
        // Le chemin : --es practice BALL:12,DRAW:3 --es shown BALL:2 --ei bloom 2 --es feast STAGE:KID --es dream TOPIC:SEA+GIFT:SOCK --ei plant 9
        fun pairs(k: String, set: (Talent, Double) -> Unit) = i.getStringExtra(k)?.split(',')?.forEach { p -> set(Talent.valueOf(p.substringBefore(':')), p.substringAfter(':').toDouble()) }
        home.tell {
            pairs("practice") { t, v -> life.path.practice[t.ordinal] = v }; pairs("shown") { t, v -> life.path.shown[t.ordinal] = v; life.path.practice[t.ordinal] = maxOf(life.path.practice[t.ordinal], Path.STEPS[v.toInt() - 1]) }
            i.getStringExtra("calling")?.let { life.path.calling = Talent.valueOf(it) }; if (i.hasExtra("bloom")) life.path.bloom = i.getIntExtra("bloom", 0)
            i.getStringExtra("feast")?.let { f -> val s = Souvenir(System.currentTimeMillis(), Event.valueOf(f.substringBefore(':')), f.substringAfter(':'), life.age, emptySet()); life.path.feasts.clear(); life.path.feasts += s }
            i.getStringExtra("dream")?.let { life.dream = it; life.dreamTold = false }; if (i.hasExtra("plant")) life.plant = i.getIntExtra("plant", 0)
            // --ez solo true : comme après cinq heures d'absence, avec de quoi dessiner seul.
            if (i.getBooleanExtra("solo", false)) { life.soloAt = 0; life.lastSeen = System.currentTimeMillis() - 5 * HOUR }
            // --ei facts 5 : cinq choses lues, toutes racontées sauf les trois dernières, sur ses sujets.
            if (i.hasExtra("facts")) { life.learnt.clear(); life.told.clear(); Facts.all.shuffled().sortedByDescending { it.topic in life.interests }.take(i.getIntExtra("facts", 0)).reversed().forEach { life.learnt += it.id }; life.told += life.learnt.toList().dropLast(3) }
            if (i.hasExtra("tired")) life.fatigue = i.getFloatExtra("tired", 0f).toDouble()
        }
        // --es screen BOX --es nick Zou --ez box true : des souvenirs de toutes sortes.
        recall = i.getBooleanExtra("recall", false)
        i.getStringExtra("screen")?.let { screen = Screen.valueOf(it) }
        i.getStringExtra("nick")?.let { n -> home.tell { nickname(n, System.currentTimeMillis()) } }
        if (i.getBooleanExtra("box", false)) home.tell {
            val now = System.currentTimeMillis(); val pal = Card(seed("pistache"), 90, setOf(Trick.WAVE), listOf(Topic.SPACE), setOf(Accessory.HAT))
            life.friends += Friend(pal, now - 6 * DAY, now - 6 * DAY, 1); life.box.clear()
            fun add(d: Int, e: Event, a: String, age: Double, vararg w: Accessory) { life.box += Souvenir(now - d * DAY, e, a, age, w.toSet()) }
            add(20, Event.BORN, "", .0); add(19, Event.FIRST, "HAND", .05); add(18, Event.FIRST, "NAP", .08); add(16, Event.GIFT, "KEY", .14); add(14, Event.STAGE, "KID", .22)
            add(12, Event.TRICK, "SPIN", .3); add(9, Event.FIRST, "SALUTE", .45, Accessory.SCARF); add(8, Event.RECORD, "PASS:12", .5, Accessory.SCARF); add(6, Event.MET, pal.sheet.name, .6, Accessory.SCARF); add(3, Event.DEAR, "2", .7)
            if (life.salute.isEmpty()) life.salute = listOf(Stroke.TAP, Stroke.TAP, Stroke.UP)
        }
        if (i.hasExtra("auto")) auto = i.getBooleanExtra("auto", false)
        // --es game MATCH --es goal PAINT --ei energy 24 --ei wins 6 --ef level 900
        goal = i.getStringExtra("goal")?.let(Goal::valueOf)
        energy = i.getIntExtra("energy", 0)
        if (i.hasExtra("wins")) home.tell { life.duels.wins = i.getIntExtra("wins", 0) }
        if (i.hasExtra("level")) home.tell { life.duels.rating = i.getFloatExtra("level", 620f).toDouble(); life.duels.peak = life.duels.rating }
        i.getStringExtra("game")?.let { game = Game.valueOf(it) }
        i.getStringExtra("guest")?.let { guest = Card.decode(it) ?: Card(seed(it), 90, setOf(Trick.WAVE), listOf(Topic.SPACE, Topic.SPORT), setOf(Accessory.HAT)) }
        // --ez cards true : le widget dans chaque activité, trois fois, dans files/cartes/.
        if (i.getBooleanExtra("cards", false)) kotlin.concurrent.thread {
            val dir = java.io.File(c.filesDir, "cartes").apply { mkdirs() }
            for (act in Activity.entries) for (k in 0..2) {
                home.ask { life.activity = act; life.until = System.currentTimeMillis() + HOUR }
                org.moflo.gl.Loop.picture(c, 500, if (k == 2) 500 else 240, org.moflo.gl.Room(home, inApp = false, onCard = true))
                    ?.let { b -> java.io.File(dir, "$act-$k.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            }
            android.util.Log.i("moflo", "cartes prêtes")
        }
        // --es outside WINTER:SNOW --ez rockets true --es beds CARROT:20:10,TULIP:3:0,-,MELON:25:20 (heures poussées, heures d'eau) --ei picked 12
        // --ef hour 14 : quelle que soit l'heure du téléphone, pour les décors seulement.
        if (i.hasExtra("hour")) hour = i.getFloatExtra("hour", 12f).toDouble()
        if (i.hasExtra("outside")) outside = i.getStringExtra("outside")?.split(':')?.let { (s, w) -> org.moflo.gl.Outside(Season.entries.find { it.name == s }, Weather.valueOf(w)) }
        if (i.hasExtra("rockets")) rockets = i.getBooleanExtra("rockets", false)
        i.getStringExtra("beds")?.let { s -> home.tell { life.garden.at = System.currentTimeMillis(); s.split(',').forEachIndexed { k, b -> life.garden.beds[k].run { val p = b.split(':'); plant = Plant.entries.find { it.name == p[0] }; grown = p.getOrNull(1)?.toDouble() ?: .0; wet = p.getOrNull(2)?.toDouble() ?: .0 } } } }
        if (i.hasExtra("picked")) home.tell { life.garden.picked[0] = i.getIntExtra("picked", 0).toDouble() }
        i.replaceExtras(null as android.os.Bundle?)
    }
}
