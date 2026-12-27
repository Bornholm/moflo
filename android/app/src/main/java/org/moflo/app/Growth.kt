package org.moflo.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path as Curve
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke as Line
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.moflo.core.*
import org.moflo.gl.Cue
import org.moflo.gl.Reel
import kotlin.math.sin

/** Il vient de grandir : il en dira quelque chose en rentrant dans sa chambre. */
var grew = false

// ---------- La fête d'une étape ----------

@Composable
fun FeastScreen(home: Home, step: Souvenir, done: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { Speech(Home.lang(context)) }
    val voice = remember { Voice(context, home.ask { life.sheet }!!, home.ask { life.growth.age } ?: .0) }
    DisposableEffect(Unit) { onDispose { voice.close() } }
    val name = remember { home.ask { life.called } ?: "" }
    val reel = remember { Reel(home) { c -> if (c is Cue.Heard) voice.noise(c.noise) } }
    LaunchedEffect(Unit) { reel.show(step, null); delay(3200); voice.feel(Feeling.DELIGHT) }
    BackHandler { done() }
    val stage = step.event == Event.STAGE
    val about = when { !stage -> R.string.feast_bloom; step.arg == Stage.KID.name -> R.string.feast_kid; else -> R.string.feast_grown }
    Column(Modifier.fillMaxSize().background(Ink).safeDrawingPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(if (stage) R.string.feast_title else R.string.feast_season, name), style = MaterialTheme.typography.headlineLarge, color = Cream, textAlign = TextAlign.Center)
        Text(speech.note(Memory(step.at, step.event, step.arg)), style = MaterialTheme.typography.bodyLarge, color = Sun, textAlign = TextAlign.Center)
        Box(Modifier.weight(1f).widthIn(max = 460.dp).fillMaxWidth().background(Color.White).padding(10.dp)) { GlView(reel, { t, _, _ -> if (t == org.moflo.gl.Touch.DOWN) reel.again() }, Modifier.fillMaxSize().clearAndSetSemantics {}) }
        Text(stringResource(about), style = MaterialTheme.typography.bodyMedium, color = Pale, textAlign = TextAlign.Center)
        BigButton(stringResource(R.string.feast_ok), color = Sun, ink = Ink, onClick = done)
    }
}

// ---------- Son chemin ----------

private class Way(val card: Card, val called: String, val need: Need, val stage: Stage, val bloom: Int, val along: Double, val ranks: List<Int>, val calling: Talent?)

/** Où il en est sur le chemin, en nombre d'étapes. Entre deux, sa place dit s'il approche. */
private fun Brain.along(): Double {
    val a = life.age
    fun part(from: Double, to: Double) = ((a - from) / (to - from)).coerceIn(.0, .95)
    return when (life.stage) {
        Stage.BABY -> part(.0, .22)
        Stage.KID -> 1 + part(.22, .62)
        Stage.GROWN -> 2.0 + life.bloom + (Path.BLOOMS.getOrNull(life.bloom)?.let { (d, m) ->
            val (d0, m0) = Path.BLOOMS.getOrNull(life.bloom - 1) ?: (10 to 90)
            minOf((life.days - d0) / (d - d0), (life.moments - m0) / (m - m0).toDouble()).coerceIn(.0, .95)
        } ?: .0)
    }
}

@Composable
fun PathScreen(home: Home, back: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { Speech(Home.lang(context)) }
    val w = remember { home.ask { advance(System.currentTimeMillis()); Way(Card.of(life), life.called, need, life.stage, life.bloom, along(), Talent.entries.map { life.path.shown[it.ordinal].toInt() }, life.path.calling) } } ?: return
    Column(Modifier.fillMaxSize().background(Cream).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(Mint).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundIcon(R.drawable.ic_back, stringResource(R.string.back), size = 48.dp, onClick = back)
            Text(stringResource(R.string.path_title), style = MaterialTheme.typography.headlineLarge)
            Text(speech.need(w.need), style = MaterialTheme.typography.bodyLarge)
        }
        Column(Modifier.padding(20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Trail(w)
            Text(stringResource(if (w.bloom >= Path.BLOOMS.size) R.string.path_all else R.string.path_next), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.path_talents), style = MaterialTheme.typography.titleLarge)
            for (t in Talent.entries) TalentRow(speech, t, w.ranks[t.ordinal], w.calling == t)
        }
    }
}

/** Un sentier qui serpente, de l'œuf à ses étoiles, et lui dessus. */
@Composable
private fun Trail(w: Way) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val names = listOf(R.string.step_born, R.string.step_kid, R.string.step_grown, R.string.step_bloom1, R.string.step_bloom2, R.string.step_bloom3, R.string.step_bloom4)
    val gap = 76.dp; val high = gap * (names.size - 1) + 88.dp
    val middle = 74.dp; val swing = 34.dp
    // Du bas vers le haut : on monte.
    fun y(i: Double) = high - 44.dp - gap * i.toFloat()
    fun x(i: Double) = middle + swing * sin(i * 1.75).toFloat()
    val reached = w.along.toInt()
    Box(Modifier.fillMaxWidth().height(high)) {
        Canvas(Modifier.fillMaxSize()) {
            fun line(to: Double) = Curve().apply { var i = .0; moveTo(x(.0).toPx(), y(.0).toPx()); while (i < to) { i = (i + .05).coerceAtMost(to); lineTo(x(i).toPx(), y(i).toPx()) } }
            drawPath(line(names.size - 1.0), Pale, style = Line(6.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 14.dp.toPx()))))
            if (w.along > 0) drawPath(line(w.along), Coral, style = Line(8.dp.toPx(), cap = StrokeCap.Round))
            for (i in names.indices) { val c = Offset(x(i.toDouble()).toPx(), y(i.toDouble()).toPx()); drawCircle(if (i <= reached) Sun else Pale, 13.dp.toPx(), c); if (i <= reached) drawCircle(Ink, 4.dp.toPx(), c) }
        }
        names.forEachIndexed { i, n ->
            Text(stringResource(n), Modifier.align(Alignment.TopStart).padding(start = 158.dp).offset(y = y(i.toDouble()) - 13.dp), style = if (i == reached) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge, color = if (i <= reached) Ink else Ink.copy(alpha = .7f))
        }
        Portrait(w.card, 72.dp, w.called, Modifier.offset(x(w.along) - 36.dp, y(w.along) - 62.dp), Look.HAPPY)
    }
}

@Composable
private fun TalentRow(speech: Speech, t: Talent, rank: Int, calling: Boolean) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (rank > 0) Color(0xFFFFE9B8) else Color(0xFFEEF0FF)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(speech.name(t), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(5.dp)) { for (i in 1..Path.RANKS) Box(Modifier.size(14.dp).clip(CircleShape).background(if (i <= rank) Coral else Ink.copy(alpha = .15f))) }
    }
    if (calling) Text(stringResource(R.string.path_calling), style = MaterialTheme.typography.labelLarge)
    for (i in 1..rank) Text(speech.able(t, i).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium)
    // Ce qui vient reste une surprise ; on dit seulement comment l'aider.
    if (rank < Path.RANKS) Text(stringResource(R.string.path_how, speech.how(t)), style = MaterialTheme.typography.bodySmall)
}
