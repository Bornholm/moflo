package org.moflo.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import org.moflo.core.*

/** Ce qu'il a lu et déjà raconté, par sujet. Ce qu'il n'a pas encore dit reste une surprise. */
@Composable
fun FactsScreen(home: Home, back: () -> Unit) {
    val context = LocalContext.current
    val lang = remember { Home.lang(context) }
    val speech = remember { Speech(lang) }
    val (told, more) = remember { home.ask { life.told.mapNotNull(Facts::of) to life.untold.isNotEmpty() } } ?: return
    Column(Modifier.fillMaxSize().background(Cream).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(Pale).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundIcon(R.drawable.ic_back, stringResource(R.string.back), size = 48.dp, onClick = back)
            Text(stringResource(R.string.facts_title), style = MaterialTheme.typography.headlineLarge)
            if (more || told.isEmpty()) Text(stringResource(if (more) R.string.facts_more else R.string.facts_none), style = MaterialTheme.typography.bodyLarge)
        }
        Column(Modifier.padding(20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((topic, facts) in told.groupBy { it.topic }) {
                Text(speech.name(topic).replaceFirstChar { it.uppercase() }, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge)
                for (f in facts.reversed()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFFFFE9B8)).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
                    Text(f.text(lang), style = MaterialTheme.typography.bodyLarge)
                    val read = stringResource(R.string.facts_read); val label = "$read : ${f.title(lang)}"
                    // Le navigateur ne s'ouvre que sur ce geste : l'application n'a pas accès au réseau.
                    TextButton({ open(context, f.source(lang)) }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = label }, contentPadding = PaddingValues(0.dp)) {
                        Text(read, style = MaterialTheme.typography.bodyMedium, color = Ink, textDecoration = TextDecoration.Underline)
                    }
                }
            }
            if (told.isNotEmpty()) Text(stringResource(R.string.facts_about), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun open(context: android.content.Context, url: String) = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
} catch (_: ActivityNotFoundException) { Toast.makeText(context, R.string.facts_nobrowser, Toast.LENGTH_LONG).show() }
