package org.moflo.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.moflo.core.Release
import java.io.File

/** Confier le fichier à Android, qui demande toujours confirmation avant d'installer. */
private fun install(c: Context, file: File): Boolean = try {
    val uri = FileProvider.getUriForFile(c, c.packageName + ".partage", file)
    c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) { Log.w("moflo", "installation", e); false } catch (e: SecurityException) { Log.w("moflo", "installation", e); false }

/** « Une nouvelle version est sortie » : un seul bouton pour la télécharger puis l'installer. */
@Composable
fun UpgradeDialog(version: String, name: String, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var done by remember { mutableFloatStateOf(0f) }
    var file by remember { mutableStateOf<File?>(null) }
    var failed by remember { mutableStateOf(false) }
    val busy = job != null
    fun go() {
        file?.let { failed = !install(context, it); return }
        failed = false; done = 0f
        job = scope.launch {
            val got = withContext(Dispatchers.IO) { Updates.fetch(context, version) { ensureActive(); done = it } }
            job = null; file = got
            failed = got == null || !install(context, got)
        }
    }
    AlertDialog(
        // Un doigt à côté ne doit pas annuler le téléchargement.
        onDismissRequest = { if (!busy) close() }, containerColor = Cream,
        title = { Text(stringResource(R.string.update_title, version), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val text = if (failed) stringResource(R.string.update_failed) else if (busy) stringResource(R.string.update_loading) else if (file != null) stringResource(R.string.update_allow) else stringResource(R.string.update_about, name)
                Text(text, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge)
                if (busy && done == 0f) LinearProgressIndicator(Modifier.fillMaxWidth().height(10.dp), color = Ink, trackColor = Pale)
                else if (busy) LinearProgressIndicator({ done }, Modifier.fillMaxWidth().height(10.dp), color = Ink, trackColor = Pale)
                else BigButton(stringResource(if (failed) R.string.update_again else R.string.update_get), color = Sun, ink = Ink) { go() }
                if (failed) TextButton({ open(context, Release.SOURCE + "/releases/latest") }) { Text(stringResource(R.string.update_page), style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { TextButton({ job?.cancel(); close() }) { Text(stringResource(R.string.update_later), style = MaterialTheme.typography.labelLarge) } },
    )
}
