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
    var idea: Idea? = null
    /** Une main robot joue aux mini-jeux. */
    var auto = false

    /** N'importe quel mot devient une graine valide. */
    private fun seed(word: String) = word.filter { it in Sheet.SEED_ALPHABET }.padEnd(Sheet.SEED_LENGTH, 'a').take(Sheet.SEED_LENGTH)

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
            home.replace(brain)
        }
        // Le lien : --ef trust .8 --es salute TAP,TAP,UP --es idea GIFT --es found KEY,SOCK
        if (i.hasExtra("trust")) home.tell { life.trust = i.getFloatExtra("trust", 0f).toDouble() }
        i.getStringExtra("salute")?.let { s -> home.tell { life.salute = s.split(',').map(Stroke::valueOf) } }
        i.getStringExtra("found")?.let { s -> home.tell { s.split(',').forEach { life.treasures[Gift.valueOf(it).ordinal] = 1.0 } } }
        i.getStringExtra("idea")?.let { idea = Idea.valueOf(it) }
        if (i.hasExtra("auto")) auto = i.getBooleanExtra("auto", false)
        i.getStringExtra("game")?.let { game = Game.valueOf(it) }
        i.getStringExtra("guest")?.let { guest = Card.decode(it) ?: Card(seed(it), 90, setOf(Trick.WAVE), listOf(Topic.SPACE, Topic.SPORT), setOf(Accessory.HAT)) }
        i.replaceExtras(null as android.os.Bundle?)
    }
}
