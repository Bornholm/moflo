package org.moflo.app

import android.util.Log
import org.moflo.core.DAY
import org.moflo.core.Release
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * La seule connexion du jeu : demander à GitHub le numéro de la dernière version,
 * au plus une fois par jour, application ouverte. Rien sur la créature ni sur la
 * personne n'est envoyé, et l'installation reste un geste de la personne.
 */
object Updates {
    /** À appeler hors du fil principal. Sans réseau, on réessaiera à la prochaine ouverture. */
    fun check(home: Home, now: Long = System.currentTimeMillis()) {
        if (!home.updates || now - home.checkedAt in 0 until DAY) return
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
            } finally { link.disconnect() }
        } catch (e: IOException) { Log.w("moflo", "versions : pas de réponse", e) } catch (e: SecurityException) { Log.w("moflo", "versions : réseau refusé", e) }
    }
}
