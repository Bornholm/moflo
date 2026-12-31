package org.moflo.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.moflo.core.*
import org.moflo.gl.Bout
import org.moflo.gl.Contest
import org.moflo.gl.Cue
import org.moflo.gl.Decor
import org.moflo.gl.Loop

private val Goal.title get() = when (this) { Goal.POINTS -> R.string.duel_points; Goal.COLLECT -> R.string.duel_collect; Goal.PAINT -> R.string.duel_paint }
private val Goal.how get() = when (this) { Goal.POINTS -> R.string.duel_points_how; Goal.COLLECT -> R.string.duel_collect_how; Goal.PAINT -> R.string.duel_paint_how }
private val Power.title get() = when (this) { Power.HAMMER -> R.string.duel_hammer; Power.SWIRL -> R.string.duel_swirl; Power.TICKLE -> R.string.duel_tickle }
private val Power.icon get() = when (this) { Power.HAMMER -> R.drawable.ic_hammer; Power.SWIRL -> R.drawable.ic_swirl; Power.TICKLE -> R.drawable.ic_feather }
/** Sa couleur à lui sur la grille ; le corail est celle de l'enfant. */
private val His = Color(0xFF6FD6C2)

/** Ce qui change au fil des victoires s'explique au moment où cela arrive, une fois. */
private fun news(home: Home, r: Rules): Pair<Int, Int>? = when {
    home.first("duel.special") -> R.string.duel_new_special to Decor.BOMB
    r.twice > 0 && home.first("duel.twice") -> R.string.duel_new_twice to Decor.TWICE
    Power.SWIRL in r.powers && home.first("duel.swirl") -> R.string.duel_new_swirl to -1
    r.ice > 0 && home.first("duel.ice") -> R.string.duel_new_ice to Decor.ICE
    Power.TICKLE in r.powers && home.first("duel.tickle") -> R.string.duel_new_tickle to -2
    r.thorn > 0 && home.first("duel.thorn") -> R.string.duel_new_thorn to Decor.THORN
    else -> null
}

/** Le duel : lui derrière la table, la grille entre vous. */
@Composable
fun DuelScreen(home: Home, done: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { Speech(Home.lang(context)) }
    val voice = remember { Voice(context, home.ask { life.sheet }!!, home.ask { life.growth.age } ?: .0) }
    val buzz = remember { Purring(context) }
    DisposableEffect(Unit) { onDispose { voice.close() } }
    val called = remember { home.ask { life.called } ?: "" }
    var loop by remember { mutableStateOf<Loop?>(null) }
    var tally by remember { mutableStateOf(Bout.Tally(0, 0, 0, 0, false, 0, 1, false, false)) }
    var said by remember { mutableStateOf<String?>(null) }
    var saidAt by remember { mutableIntStateOf(0) }
    var shout by remember { mutableStateOf<Bout.Shout?>(null) }
    var shoutAt by remember { mutableIntStateOf(0) }
    var end by remember { mutableStateOf<Double?>(null) }
    var up by remember { mutableStateOf<Rank?>(null) }
    var intro by remember { mutableStateOf(true) }
    var armed by remember { mutableStateOf(false) }
    // Les règles de la partie à venir : relues après chaque partie, car une victoire en ajoute.
    var set by remember { mutableIntStateOf(0) }
    // Sur un petit écran, une bulle cacherait les scores : en plein jeu, on l'entend seulement.
    val roomy = remember { mutableStateOf(true) }
    val holder = remember { arrayOfNulls<Contest>(1) }
    val contest = remember {
        Contest(home) { c ->
            when (c) {
                is Cue.Heard -> voice.noise(c.noise)
                is Cue.Duelled -> when (val b = c.what) {
                    is Bout.Tally -> { tally = b; if (!b.yours) armed = false }
                    is Bout.Burst -> { voice.chain(b.chain, b.rich); if (b.blast) { voice.noise(Noise.HEADER); voice.noise(Noise.WHOOSH); buzz.tap() } }
                    is Bout.Shout -> { shout = b; shoutAt++; if (b.level == 0 || b.level == 3) voice.noise(Noise.CHIME) }
                    is Bout.Talk -> home.ask { speech.retort(b.retort, life) }?.text?.let { t -> voice.speak(t, .8); if (roomy.value || b.retort !in setOf(Retort.MINE, Retort.YOURS, Retort.LUCKY)) { said = t; saidAt++ } }
                    Bout.Slide -> voice.noise(Noise.SLIDE)
                    Bout.Wrong -> voice.noise(Noise.KICK)
                    Bout.Land -> voice.noise(Noise.LAND)
                    Bout.Mixed -> voice.noise(Noise.WHOOSH)
                    Bout.Tickle -> voice.noise(Noise.BOING)
                    is Bout.End -> {
                        up = home.tell { duelled(b.result, holder[0]!!.fought, System.currentTimeMillis()) }
                        end = b.result; home.save()
                        voice.noise(Noise.CHIME); voice.feel(if (b.result == 1.0) Feeling.DELIGHT else Feeling.PROUD)
                    }
                }
                else -> {}
            }
        }.also { holder[0] = it }
    }
    val rules = remember(set) { contest.rules }
    val fresh = remember(set) { news(home, rules) }
    LaunchedEffect(saidAt) { if (said != null) { delay(2400); said = null } }
    LaunchedEffect(shoutAt) { if (shout != null) { delay(1100); shout = null } }
    // Le panneau de fin laisse d'abord voir la fête.
    var ended by remember { mutableStateOf(false) }
    LaunchedEffect(end) { ended = false; if (end != null) { delay(1500); ended = true } }

    BoxWithConstraints(Modifier.fillMaxSize().background(Ink)) {
        val density = LocalDensity.current
        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val above = insets.calculateTopPadding(); val below = insets.calculateBottomPadding()
        val bar = 72.dp; val header = 62.dp
        val side = min(maxWidth - 28.dp, min(560.dp, maxHeight - above - below - bar - header - 124.dp)).coerceAtLeast(160.dp)
        val top = maxHeight - below - bar - 14.dp - side
        SideEffect { roomy.value = top - above - header > 200.dp }
        val card = min(112.dp, maxWidth * .3f)
        val w = maxWidth; val h = maxHeight
        contest.table = floatArrayOf((w - side) / w / 2, top / h, side / w)
        contest.goals = floatArrayOf((12.dp + card / 2) / w, (above + header + 34.dp) / h, 1 - (12.dp + card / 2) / w, (above + header + 34.dp) / h)
        val label = stringResource(R.string.duel_title)
        GlView(contest, contest::touch, Modifier.fillMaxSize().semantics { contentDescription = label }, ready = { loop = it })

        // En haut : l'objectif et le tour.
        Row(Modifier.fillMaxWidth().padding(top = above).height(header).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(R.drawable.ic_back, stringResource(R.string.back), size = 48.dp, onClick = done)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(stringResource(rules.goal.title), style = MaterialTheme.typography.labelLarge, color = Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (intro || end != null) "" else stringResource(if (tally.turn == 0) R.string.duel_yours else R.string.duel_his), style = MaterialTheme.typography.bodySmall, color = if (tally.turn == 0) Sun else Pale, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (rules.goal != Goal.COLLECT) Text(stringResource(R.string.duel_round, tally.round, rules.rounds), style = MaterialTheme.typography.labelLarge, color = Cream, modifier = Modifier.clip(CircleShape).background(Ink.copy(alpha = .6f)).padding(horizontal = 14.dp, vertical = 8.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = above + header, start = 12.dp, end = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val much = if (rules.goal == Goal.POINTS) 10 else 1
            ScoreCard(stringResource(R.string.duel_you), tally.you * much, rules.goal, 0, null, Coral, tally.turn == 0 && !intro && end == null, tally.teased && end == null, card)
            ScoreCard(called, tally.him * much, rules.goal, 1, tally.his, His, tally.turn == 1 && !intro && end == null, tally.ticklish && end == null, card)
        }

        HeadBubble(contest.head, said, above = if (roomy.value) 130 else 58)

        // Le cri, au milieu de la grille.
        shout?.let { s -> key(shoutAt) { Box(Modifier.offset(y = top).fillMaxWidth().height(side), contentAlignment = Alignment.Center) { Shout(stringResource(when (s.level) { 0 -> R.string.duel_shout_again; 1 -> R.string.duel_shout_1; 2 -> R.string.duel_shout_2; else -> R.string.duel_shout_3 }), if (s.yours) Sun else His, s.level) } } }

        // En bas : l'énergie, puis les pouvoirs.
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = below).widthIn(max = 560.dp).fillMaxWidth().height(bar).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val ready = tally.charge >= Duel.FULL
            val part by animateFloatAsState(tally.charge / Duel.FULL.toFloat(), spring(.7f, 300f), label = "énergie")
            Box(Modifier.weight(1f).height(38.dp).clip(CircleShape).background(Color(0xFF3A4585)), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(part.coerceIn(0f, 1f)).background(if (ready) Sun else Color(0xFF8E7BE8)))
                Text(if (armed) stringResource(R.string.duel_aim) else if (ready && tally.yours) stringResource(R.string.duel_ready) else stringResource(R.string.duel_energy, tally.charge * 100 / Duel.FULL), style = MaterialTheme.typography.bodySmall, color = if (ready) Ink else Cream, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp), textAlign = TextAlign.Center)
            }
            for (p in rules.powers) PowerButton(p, ready && tally.yours && end == null, armed && p == Power.HAMMER) { if (p == Power.HAMMER) armed = !armed; loop?.post { contest.arm(p) } }
        }

        if (intro) Card(top, side, above, below) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DuelIcon(when (rules.goal) { Goal.POINTS -> 2; Goal.COLLECT -> 0; Goal.PAINT -> 4 }, 52.dp)
                Text(stringResource(rules.goal.title), style = MaterialTheme.typography.titleLarge)
            }
            Text(stringResource(rules.goal.how, if (rules.goal == Goal.COLLECT) Duel.HARVEST else rules.rounds, called), style = MaterialTheme.typography.bodyMedium)
            fresh?.let { (text, icon) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFFE9E2FF)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (icon >= 0) Box { if (icon != Decor.ICE) DuelIcon(if (icon == Decor.THORN) icon else 3, 42.dp); if (icon == Decor.THORN) Box(Modifier.align(Alignment.Center)) { DuelIcon(3, 30.dp) } else DuelIcon(icon, 42.dp) } else Icon(painterResource((if (icon == -1) Power.SWIRL else Power.TICKLE).icon), null, Modifier.size(38.dp), tint = Color.Unspecified)
                    Text(stringResource(text), style = MaterialTheme.typography.bodySmall)
                }
            }
            BigButton(stringResource(R.string.duel_start), color = Sun, ink = Ink) { intro = false; loop?.post { contest.begin() } }
        }
        val e = end
        if (e != null && ended) Card(top, side, above, below) {
            val d = remember(set) { home.ask { Triple(life.duels.rank, life.duels.climb.toFloat(), life.duels.wins) }!! }
            Text(when (e) { 1.0 -> stringResource(R.string.duel_won); .5 -> stringResource(R.string.duel_even); else -> stringResource(R.string.duel_lost, called) }, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(up?.let { stringResource(R.string.duel_up, speech.name(it)) } ?: stringResource(R.string.duel_rank, speech.name(d.first)), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().then(if (up != null) Modifier.clip(CircleShape).background(Sun).padding(8.dp) else Modifier))
            var go by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { go = true }
            val part by animateFloatAsState(if (go) d.second else 0f, tween(900, 200), label = "rang")
            Box(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(Pale)) { Box(Modifier.fillMaxHeight().fillMaxWidth(part).clip(CircleShape).background(Coral)) }
            Text(stringResource(R.string.duel_wins, d.third), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            BigButton(stringResource(R.string.again), color = Sun, ink = Ink) { contest.plan(); set++; end = null; up = null; said = null; intro = true; loop?.post { contest.set() } }
            BigButton(stringResource(R.string.yard_home), onClick = done)
        }
    }
}

/** Un panneau posé sur la grille ; il défile si l'écran est trop petit. */
@Composable
private fun BoxScope.Card(top: Dp, side: Dp, above: Dp, below: Dp, content: @Composable ColumnScope.() -> Unit) {
    val pop = remember { Animatable(.85f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(.55f, 400f)) }
    Column(
        Modifier.align(Alignment.BottomCenter).padding(top = above + 8.dp, bottom = below + 14.dp, start = 14.dp, end = 14.dp).widthIn(max = 480.dp).fillMaxWidth().heightIn(max = side + 78.dp)
            .graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(RoundedCornerShape(28.dp)).background(Cream).verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
    )
}

@Composable
private fun ScoreCard(name: String, score: Int, goal: Goal, who: Int, charge: Int?, color: Color, active: Boolean, half: Boolean, wide: Dp) {
    val shown by animateIntAsState(score, tween(450), label = "score")
    // Le score tressaute quand il monte.
    val jump = remember { Animatable(1f) }
    LaunchedEffect(score) { if (score > 0) { jump.snapTo(1.25f); jump.animateTo(1f, spring(.4f, 500f)) } }
    val spoken = "$name : " + stringResource(R.string.score, score)
    Column(Modifier.width(wide).clip(RoundedCornerShape(20.dp)).background(Ink.copy(alpha = .82f)).then(if (active) Modifier.border(3.dp, color, RoundedCornerShape(20.dp)) else Modifier.border(3.dp, Color.Transparent, RoundedCornerShape(20.dp))).padding(horizontal = 8.dp, vertical = 7.dp).semantics(mergeDescendants = true) { contentDescription = spoken }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(name, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.graphicsLayer { scaleX = jump.value; scaleY = jump.value }) {
            if (goal == Goal.COLLECT) DuelIcon(Duel.CROP[who], 24.dp) else if (goal == Goal.PAINT) Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(color))
            Text(if (goal == Goal.COLLECT) "$shown/${Duel.HARVEST}" else "$shown", style = TextStyle(fontFamily = Fredoka, fontSize = if (goal == Goal.COLLECT) 20.sp else 25.sp, fontWeight = FontWeight.SemiBold, color = Cream), maxLines = 1)
        }
        if (charge != null) Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0xFF3A4585))) { Box(Modifier.fillMaxHeight().fillMaxWidth(charge / Duel.FULL.toFloat()).background(if (charge >= Duel.FULL) Sun else Color(0xFF8E7BE8))) }
        if (half) Text(stringResource(R.string.duel_half), style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 14.sp), color = Color(0xFFFFB3D9), textAlign = TextAlign.Center)
    }
}

@Composable
private fun PowerButton(p: Power, on: Boolean, held: Boolean, run: () -> Unit) {
    val beat = if (on) rememberInfiniteTransition(label = "prêt").animateFloat(1f, 1.09f, infiniteRepeatable(tween(480), RepeatMode.Reverse), label = "battement") else null
    val name = stringResource(p.title)
    Box(
        Modifier.size(56.dp).graphicsLayer { val s = beat?.value ?: 1f; scaleX = s; scaleY = s; alpha = if (on) 1f else .45f }.clip(CircleShape).background(if (held) Coral else if (on) Sun else Cream).clickable(enabled = on, role = Role.Button, onClick = run).semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(p.icon), null, tint = Color.Unspecified) }
}

@Composable
private fun Shout(text: String, color: Color, level: Int) {
    val k = remember { Animatable(0f) }
    LaunchedEffect(Unit) { k.animateTo(1f, spring(.42f, 420f)); delay(420); k.animateTo(2f, tween(260)) }
    val style = TextStyle(fontFamily = Fredoka, fontSize = if (level >= 2) 46.sp else 38.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    Box(Modifier.graphicsLayer { val v = k.value; val s = if (v <= 1.2f && v < 2f && v <= 1f) v else 1f + (v - 1f) * .3f; scaleX = s; scaleY = s; alpha = if (v > 1.3f) (2f - v) / .7f else 1f; rotationZ = -4f }.semantics { liveRegion = LiveRegionMode.Polite }) {
        // Un contour, pour rester lisible sur les pièces de toutes les couleurs.
        Text(text, style = style.copy(drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(with(LocalDensity.current) { 9.dp.toPx() }, join = androidx.compose.ui.graphics.StrokeJoin.Round)), color = Ink, modifier = Modifier.semantics { contentDescription = "" })
        Text(text, style = style, color = color)
    }
}

@Composable
fun DuelIcon(cell: Int, size: Dp) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val image = remember(cell, px) { Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.scale(px / 100f, px / 100f); Decor.duel(c, cell) }.asImageBitmap() }
    Image(image, null, Modifier.size(size))
}

/** La tuile du duel, en tête des jeux : sur toute la largeur, avec quelques pièces et le rang. */
@Composable
fun DuelTile(home: Home, onClick: () -> Unit) {
    val lang = Home.lang(LocalContext.current)
    val rank = remember { home.ask { life.duels.rank.takeIf { life.duels.games > 0 } } }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Game.MATCH.color).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.duel_title), style = MaterialTheme.typography.labelLarge)
            Text(rank?.let { stringResource(R.string.duel_rank, Speech(lang).name(it)) } ?: stringResource(R.string.duel_about), style = MaterialTheme.typography.bodySmall)
        }
        for (k in 0..2) DuelIcon(k, 32.dp)
    }
}
