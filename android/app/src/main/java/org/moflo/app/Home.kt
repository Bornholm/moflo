package org.moflo.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.moflo.core.Almanac
import org.moflo.core.Brain
import org.moflo.core.Climate
import org.moflo.core.Lang
import org.moflo.core.Life
import org.moflo.core.Sheet

/**
 * La seule copie de la vie de la créature dans le processus. L'application, le
 * fond d'écran et le widget passent tous par ici, chacun sur son fil.
 */
class Home private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("moflo", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private var brain: Brain? = null

    init { zone(); load() }

    /** L'hémisphère se devine au fuseau horaire : aucune permission, et cela suit les voyages. */
    fun zone() { Almanac.climate = Climate.of(runCatching { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) }.getOrDefault("")) }

    private fun load() {
        val text = prefs.getString("life", null) ?: return
        try { brain = Brain(Life.fromJson(text)) } catch (e: Exception) {
            // On ne perd jamais une créature en silence : l'ancien texte est gardé, et la graine suffit à la retrouver.
            Log.e("moflo", "vie illisible", e)
            prefs.edit().putString("life.broken", text).apply()
            Regex("\"seed\":\"([a-z0-9]+)\"").find(text)?.let { brain = Brain(Life(Sheet.of(it.groupValues[1]), System.currentTimeMillis())) }
        }
    }

    val born: Boolean @Synchronized get() = brain != null

    /** L'œuf garde la même créature jusqu'à l'éclosion, même si l'on quitte l'application. */
    val egg: Sheet get() = Sheet.of(prefs.getString("egg", null) ?: Sheet.freshSeed().also { prefs.edit().putString("egg", it).apply() })

    @Synchronized
    fun hatch() {
        if (brain != null) return
        brain = Brain(Life(egg, System.currentTimeMillis()).apply { remember(org.moflo.core.Event.BORN) })
        save()
    }

    /** Essais seulement : revenir à l'œuf. */
    @Synchronized
    fun unhatch() { if (BuildConfig.DEBUG) { brain = null; prefs.edit().remove("life").remove("egg").apply() } }

    /** Essais seulement. */
    @Synchronized
    fun replace(b: Brain) { if (BuildConfig.DEBUG) { brain = b; prefs.edit().remove("card").apply(); save() } }

    /** Lire ou changer la vie, un fil à la fois. Nul avant la naissance. */
    @Synchronized
    fun <T> ask(run: Brain.() -> T): T? = brain?.let(run)

    /** Comme [ask], puis enregistre peu après. */
    fun <T> tell(run: Brain.() -> T): T? = ask(run).also {
        main.removeCallbacks(saver)
        main.postDelayed(saver, 1500)
    }

    private val saver = Runnable { save() }

    fun save() { ask { life.toJson() }?.let { prefs.edit().putString("life", it).apply() } }

    // ---- Les dessins : un fichier chacun, la vie n'en garde que la date ----

    private val album = java.io.File(context.filesDir, "dessins")
    private val sheets = android.util.LruCache<Long, org.moflo.core.Drawing>(4)

    fun drawing(id: Long): org.moflo.core.Drawing? = sheets.get(id) ?: try {
        org.moflo.core.Drawing.fromJson(java.io.File(album, "$id.json").readText()).also { sheets.put(id, it) }
    } catch (e: Exception) { Log.w("moflo", "dessin $id illisible", e); null }

    /** Garde le dessin et l'accroche. Faux si le téléphone n'a plus de place. */
    fun keep(d: org.moflo.core.Drawing, id: Long = System.currentTimeMillis(), alone: Boolean = false): Boolean {
        try { album.mkdirs(); java.io.File(album, "$id.json").writeText(d.toJson()) } catch (e: java.io.IOException) { Log.w("moflo", "dessin non gardé", e); return false }
        sheets.put(id, d); tell { if (alone) drewAlone(id, id) else drew(id, id) }
        return true
    }

    /** Resté seul assez longtemps, il a fait un dessin : le voilà au mur. */
    fun surprise(gone: Long): Boolean {
        val now = System.currentTimeMillis()
        val art = ask {
            if (!solo(now, gone)) null else {
                val friend = if (life.path.shown[org.moflo.core.Talent.FRIENDS.ordinal] >= 3) pal(Math.random())?.card?.sheet else null
                org.moflo.core.Artist(life.sheet, life.age, life.interests, life.path.shown[org.moflo.core.Talent.DRAW.ordinal].toInt()).alone(now / org.moflo.core.DAY, friend)
            }
        } ?: return false
        return keep(art, now, alone = true)
    }

    var sound: Boolean
        get() = prefs.getBoolean("sound", true)
        set(v) = prefs.edit().putBoolean("sound", v).apply()

    /**
     * La carte montrée aux amis, figée pour la journée : sinon, un tour appris
     * du premier téléphone changerait la scène jouée sur le second.
     */
    @Synchronized
    fun card(day: Long = System.currentTimeMillis() / org.moflo.core.DAY): org.moflo.core.Card? {
        val b = brain ?: return null
        val kept = prefs.getString("card", null)?.split(' ')
        if (kept?.getOrNull(0) == day.toString()) org.moflo.core.Card.decode(kept[1])?.takeIf { it.seed == b.life.sheet.seed }?.let { return it }
        return org.moflo.core.Card.of(b.life).also { prefs.edit().putString("card", "$day ${it.encode()}").apply() }
    }

    /** Ce téléphone a besoin de moins de pixels : retenu pour ne pas le remesurer à chaque écran. */
    var modest: Boolean
        get() = prefs.getBoolean("modest", false)
        set(v) = prefs.edit().putBoolean("modest", v).apply()

    /** Les animations sont coupées dans les réglages du téléphone. */
    val calm get() = android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    /** Demander à GitHub s'il existe une nouvelle version. */
    var updates: Boolean
        get() = prefs.getBoolean("updates", true)
        set(v) = prefs.edit().putBoolean("updates", v).apply()
    var checkedAt: Long
        get() = prefs.getLong("updates.at", 0)
        set(v) = prefs.edit().putLong("updates.at", v).apply()
    /** La dernière version connue, seulement si elle est plus récente que celle-ci. */
    var latest: String?
        get() = prefs.getString("updates.latest", null)?.takeIf { org.moflo.core.Release.newer(it, BuildConfig.VERSION_NAME) }
        set(v) = prefs.edit().putString("updates.latest", v).apply()

    /** « Plus tard » : on n'en reparle pas avant trois jours, sauf version encore plus récente. */
    fun postpone(version: String) = prefs.edit().putString("updates.later", "$version ${System.currentTimeMillis()}").apply()
    fun postponed(version: String): Boolean = prefs.getString("updates.later", null)?.split(' ')?.let { (v, at) -> v == version && System.currentTimeMillis() - at.toLong() in 0 until 3 * org.moflo.core.DAY } ?: false

    /** Les gestes déjà expliqués une fois. */
    fun first(hint: String): Boolean = !prefs.getBoolean("seen.$hint", false).also { if (!it) prefs.edit().putBoolean("seen.$hint", true).apply() }

    companion object {
        @Volatile private var one: Home? = null
        fun of(c: Context): Home = one ?: synchronized(this) { one ?: Home(c.applicationContext).also { one = it } }

        fun lang(c: Context) = when (c.resources.configuration.locales[0].language) { "fr" -> Lang.FR; "es" -> Lang.ES; else -> Lang.EN }
    }
}
