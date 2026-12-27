package org.moflo.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * L'application se donne elle-même, de téléphone à téléphone, sans réseau.
 * Android refuse de recevoir un .apk par Bluetooth, mais accepte un .zip : on
 * l'emballe pour cette route-là. Quick Share prend l'.apk tel quel.
 */
object Share {
    /** Installée par morceaux (Play Store) : le fichier principal seul ne marcherait pas ailleurs. */
    fun possible(c: Context) = c.applicationInfo.splitSourceDirs.isNullOrEmpty()

    /** À appeler hors du fil principal. */
    fun prepare(c: Context, zip: Boolean): File {
        val dir = File(c.cacheDir, "partage").apply { mkdirs() }
        val out = File(dir, if (zip) "Moflo.zip" else "Moflo.apk")
        val part = File(dir, out.name + ".part")
        File(c.applicationInfo.sourceDir).inputStream().use { from ->
            if (zip) ZipOutputStream(part.outputStream().buffered()).use { z -> z.setLevel(1); z.putNextEntry(ZipEntry("Moflo.apk")); from.copyTo(z); z.closeEntry() }
            else part.outputStream().use(from::copyTo)
        }
        check(part.renameTo(out)) { "fichier de partage non prêt" }
        return out
    }

    fun send(c: Context, file: File): Boolean = try {
        val uri = FileProvider.getUriForFile(c, c.packageName + ".partage", file)
        val send = Intent(Intent.ACTION_SEND).setType(if (file.extension == "zip") "application/zip" else "application/vnd.android.package-archive")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("Moflo", uri)
        // Droit vers Bluetooth quand le téléphone le permet, sinon le choix habituel.
        val direct = if (file.extension == "zip") c.packageManager.queryIntentActivities(send, 0).firstOrNull { "bluetooth" in it.activityInfo.packageName } else null
        if (direct != null) c.startActivity(send.setClassName(direct.activityInfo.packageName, direct.activityInfo.name)) else c.startActivity(Intent.createChooser(send, null))
        true
    } catch (e: ActivityNotFoundException) { Log.w("moflo", "partage", e); false } catch (e: SecurityException) { Log.w("moflo", "partage", e); false }
}
