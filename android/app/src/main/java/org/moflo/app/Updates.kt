package org.moflo.app

import android.content.Context
import android.util.Log
import org.moflo.core.DAY
import org.moflo.core.Release
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Les seules connexions du jeu : demander à GitHub le numéro de la dernière
 * version, au plus une fois par jour, application ouverte, ou quand on touche le
 * bouton ; et la télécharger si la personne le veut. Rien sur elle ni sur sa
 * créature n'est envoyé.
 */
object Updates {
    /** À appeler hors du fil principal. Sans réseau, on réessaiera à la prochaine ouverture. */
    fun check(home: Home, now: Long = System.currentTimeMillis()) {
        if (home.updates && now - home.checkedAt !in 0 until DAY) ask(home, now)
    }

    /** Demande maintenant. Vrai si GitHub a répondu. Hors du fil principal aussi. */
    fun ask(home: Home, now: Long = System.currentTimeMillis()): Boolean {
        try {
            val link = URL(Release.LATEST).openConnection() as HttpURLConnection
            try {
                link.connectTimeout = 20_000; link.readTimeout = 20_000
                link.setRequestProperty("Accept", "application/vnd.github+json")
                link.setRequestProperty("User-Agent", "Moflo")
                val code = link.responseCode
                if (code == 200) Release.read(link.inputStream.bufferedReader().use { it.readText() })?.let { home.latest = it }
                else Log.w("moflo", "versions : réponse $code")
                home.checkedAt = now
                return code == 200
            } finally { link.disconnect() }
        } catch (e: IOException) { Log.w("moflo", "versions : pas de réponse", e) } catch (e: SecurityException) { Log.w("moflo", "versions : réseau refusé", e) }
        return false
    }

    private fun dir(c: Context) = File(c.cacheDir, "partage").apply { mkdirs() }

    /** L'APK de la version, entier et vérifié, ou nul. Hors du fil principal ; [step] reçoit l'avancée, de 0 à 1. */
    fun fetch(c: Context, version: String, step: (Float) -> Unit): File? {
        val out = File(dir(c), Release.file(version))
        if (fits(c, out)) return out
        val part = File(dir(c), "version.part")
        try {
            val link = URL(Release.download(version)).openConnection() as HttpURLConnection
            try {
                link.connectTimeout = 20_000; link.readTimeout = 20_000
                link.setRequestProperty("User-Agent", "Moflo")
                if (link.responseCode != 200) { Log.w("moflo", "téléchargement : réponse ${link.responseCode}"); return null }
                val all = link.contentLength
                var read = 0L
                link.inputStream.use { from ->
                    part.outputStream().use { to ->
                        val block = ByteArray(32 * 1024)
                        while (true) {
                            val n = from.read(block)
                            if (n < 0) break
                            to.write(block, 0, n); read += n
                            step(if (all > 0) (read.toFloat() / all).coerceAtMost(1f) else 0f)
                        }
                    }
                }
                if (all > 0 && read != all.toLong()) { Log.w("moflo", "téléchargement incomplet : $read sur $all"); return null }
            } finally { link.disconnect() }
            if (!fits(c, part)) { Log.w("moflo", "le fichier reçu n'est pas une version plus récente"); return null }
            return out.takeIf { part.renameTo(it) }
        } catch (e: IOException) { Log.w("moflo", "téléchargement", e) } catch (e: SecurityException) { Log.w("moflo", "téléchargement refusé", e) }
        finally { part.delete() }
        return null
    }

    /** Bien Moflo, et plus récent. La signature, elle, est contrôlée par Android à l'installation. */
    @Suppress("DEPRECATION")
    private fun fits(c: Context, file: File): Boolean {
        if (!file.isFile) return false
        val info = c.packageManager.getPackageArchiveInfo(file.path, 0) ?: return false
        return info.packageName == c.packageName && info.versionCode > BuildConfig.VERSION_CODE
    }

    /** Une fois à jour, le fichier d'installation ne sert plus. Hors du fil principal. */
    fun tidy(c: Context) { dir(c).listFiles { f -> f.name.startsWith("moflo_") }?.forEach { if (!fits(c, it)) it.delete() } }
}
