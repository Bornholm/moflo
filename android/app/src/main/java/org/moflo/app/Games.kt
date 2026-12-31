package org.moflo.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.moflo.core.*
import org.moflo.gl.Arena
import org.moflo.gl.Cue
import org.moflo.gl.Loop

val Game.title get() = when (this) { Game.PASS -> R.string.pass_title; Game.BOXES -> R.string.boxes_title; Game.ECHO -> R.string.echo_title; Game.MATCH -> R.string.duel_title }
val Game.about get() = when (this) { Game.PASS -> R.string.pass_about; Game.BOXES -> R.string.boxes_about; Game.ECHO -> R.string.echo_about; Game.MATCH -> R.string.duel_about }
val Game.color get() = when (this) { Game.PASS -> Sun; Game.BOXES -> Mint; Game.ECHO -> Coral; Game.MATCH -> Color(0xFFB9A7FF) }

@Composable
fun GameScreen(home: Home, game: Game, done: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { Speech(Home.lang(context)) }
    val voice = remember { Voice(context, home.ask { life.sheet }!!, home.ask { life.growth.age } ?: .0) }
    DisposableEffect(Unit) { onDispose { voice.close() } }
    var loop by remember { mutableStateOf<Loop?>(null) }
    var score by remember { mutableIntStateOf(0) }
    var over by remember { mutableStateOf(false) }
    var record by remember { mutableStateOf(false) }
    var yours by remember { mutableStateOf(false) }
    var lit by remember { mutableIntStateOf(-1) }
    var litAt by remember { mutableIntStateOf(0) }
    var said by remember { mutableStateOf<String?>(null) }
    fun say(s: Say) { said = home.ask { speech.line(s, life, null) }?.text }

    val arena = remember {
        Arena(home, game) { c ->
            when (c) {
                is Cue.Score -> { score = c.points; if (game != Game.PASS) voice.feel(Feeling.DELIGHT); if (c.points % 5 == 0) say(Say.GAME) }
                is Cue.Kick -> voice.noise(if (c.hard) Noise.HEADER else Noise.KICK)
                is Cue.Missed -> voice.feel(Feeling.SURPRISED)
                is Cue.Knock -> voice.noise(Noise.WHOOSH)
                is Cue.Heard -> if (game != Game.ECHO || !c.noise.mouth) voice.noise(c.noise)
                is Cue.Move -> { lit = c.index; litAt++; voice.tone(c.index) }
                is Cue.Turn -> yours = c.yours
                is Cue.Over -> {
                    record = home.tell { played(game, score, System.currentTimeMillis()) } == true && score > 0
                    over = true; yours = false
                    voice.feel(if (record) Feeling.PROUD else Feeling.PLEASED); say(if (record) Say.JOY else Say.GAME)
                }
                else -> {}
            }
        }
    }
    LaunchedEffect(over) { if (over) { val r = record; loop?.post { arena.cheer(r) } } }
    LaunchedEffect(litAt) { if (lit >= 0) { delay(520); lit = -1 } }
    LaunchedEffect(said) { if (said != null) { delay(2600); said = null } }

    // Des boutons en bas : la scène monte pour la garder visible.
    val up by androidx.compose.animation.core.animateDpAsState(if (over || game == Game.ECHO) 104.dp else 0.dp, label = "montée")
    val lift = with(androidx.compose.ui.platform.LocalDensity.current) { up.roundToPx() }
    Box(Modifier.fillMaxSize().background(Ink)) {
        val label = stringResource(game.title)
        GlView(arena, { t, x, y -> arena.touch(t, x, y) }, Modifier.fillMaxSize().offset { androidx.compose.ui.unit.IntOffset(0, -lift) }.semantics { contentDescription = label }, ready = { loop = it })
        Floor(lift)
        HeadBubble(arena.head, said, lift = lift)
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(R.drawable.ic_back, stringResource(R.string.back), onClick = done)
                Text(label, style = MaterialTheme.typography.titleLarge, color = Cream, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
                val spoken = stringResource(R.string.score, score)
                Text("$score", style = MaterialTheme.typography.headlineLarge, color = Sun, modifier = Modifier.semantics { contentDescription = spoken; liveRegion = LiveRegionMode.Polite })
            }
            // En haut : elle ne cache jamais la créature.
            val help = if (over) null else when (game) { Game.PASS -> if (score < 2) R.string.pass_help else null; Game.BOXES -> if (yours) R.string.boxes_help else R.string.boxes_watch; Game.ECHO -> if (yours) R.string.echo_help else R.string.echo_watch; Game.MATCH -> null }
            if (help != null) Text(stringResource(help), style = MaterialTheme.typography.bodyLarge, color = Cream, textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp).clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = .75f)).padding(horizontal = 18.dp, vertical = 10.dp))
            Spacer(Modifier.weight(1f))
            if (over) {
                Column(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (record) stringResource(R.string.game_record, score) else if (score > 0) stringResource(R.string.game_over, score) else stringResource(R.string.game_zero), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    BigButton(stringResource(R.string.again), color = Sun, ink = Ink) { over = false; record = false; score = 0; said = null; loop?.post { arena.restart() } }
                    BigButton(stringResource(R.string.yard_home), onClick = done)
                }
            } else {
                if (game == Game.ECHO) Pads(arena.moves.map { speech.name(it).replaceFirstChar(Char::uppercase) }, lit, yours) { i -> loop?.post { arena.press(i) } }
            }
        }
    }
}

@Composable
private fun Pads(names: List<String>, lit: Int, on: Boolean, press: (Int) -> Unit) {
    val colors = listOf(Coral, Sun, Mint, Pale)
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (row in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (i in row * 2..row * 2 + 1) Box(
                Modifier.weight(1f).height(72.dp).alpha(if (on || lit == i) 1f else .45f).clip(RoundedCornerShape(24.dp)).background(if (lit == i) Color.White else colors[i]).clickable(enabled = on, role = Role.Button) { press(i) }.padding(8.dp),
                contentAlignment = Alignment.Center,
            ) { Text(names[i], style = MaterialTheme.typography.labelLarge, color = Ink, textAlign = TextAlign.Center) }
        }
    }
}
