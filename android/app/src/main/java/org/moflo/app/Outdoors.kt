package org.moflo.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.moflo.core.*
import org.moflo.gl.Cake
import org.moflo.gl.Cue
import org.moflo.gl.Flora
import org.moflo.gl.Loop
import org.moflo.gl.Patch
import kotlin.math.ceil

/** Une plante mûre. [veiled] : pas encore récoltée, on n'en voit que l'ombre. */
@Composable
fun PlantIcon(p: Plant, size: Dp, veiled: Boolean = false) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val image = remember(p, px) { Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.scale(px / 100f, px / 100f); Flora.one(c, Flora.cell(p)) }.asImageBitmap() }
    Image(image, null, Modifier.size(size), alpha = if (veiled) .22f else 1f, colorFilter = if (veiled) androidx.compose.ui.graphics.ColorFilter.tint(Ink) else null)
}

private fun String.capital() = replaceFirstChar { it.uppercase() }

// ---------- Le jardin ----------

@Composable
fun GardenScreen(home: Home, done: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { Speech(Home.lang(context)) }
    val voice = remember { Voice(context, home.ask { life.sheet }!!, home.ask { life.growth.age } ?: .0) }
    val purr = remember { Purring(context) }
    DisposableEffect(Unit) { onDispose { voice.close(); purr.set(false) } }
    val name = remember { home.ask { life.called } ?: "" }
    var said by remember { mutableStateOf<String?>(null) }
    var saidAt by remember { mutableIntStateOf(0) }
    var loop by remember { mutableStateOf<Loop?>(null) }
    /** Le carré où l'on va semer. */
    var sowing by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var fresh by remember { mutableStateOf<Plant?>(null) }
    /** Change après chaque geste et chaque minute : les étiquettes suivent. */
    var turn by remember { mutableIntStateOf(0) }
    val patch = remember { Patch(home) { c -> when (c) { is Cue.Heard -> voice.noise(c.noise); is Cue.Petted -> { purr.tap(); voice.feel(c.feeling) }; else -> {} } } }

    fun say(s: Say) { if (patch.alone) return; home.ask { speech.line(s, life) }?.let { said = it.text; saidAt++; voice.speak(it.text, .6) } }
    LaunchedEffect(Unit) { delay(900); if (patch.alone) note = context.getString(R.string.garden_asleep, name) else say(Say.GARDEN) }
    LaunchedEffect(saidAt) { said?.let { delay(2600L + it.length * 55L); said = null } }
    LaunchedEffect(note) { if (note != null) { delay(7000); note = null } }
    LaunchedEffect(fresh) { if (fresh != null) { delay(9000); fresh = null } }
    LaunchedEffect(Unit) { while (true) { delay(20_000); turn++ } }
    BackHandler(sowing != null) { sowing = null }

    class Label(val plant: Plant?, val stage: Int, val thirsty: Boolean, val ripe: Boolean, val hours: Int, val quick: Boolean)
    val now = System.currentTimeMillis()
    val outside = org.moflo.gl.Outside.at(now); val season = outside.season
    val labels = remember(turn) { home.ask { life.garden.advance(now, clock); life.garden.beds.map { b -> Label(b.plant, b.stage, b.thirsty, b.ripe, ceil(life.garden.left(b, season)).toInt(), b.plant != null && (season == null || b.plant!!.season == season)) } } ?: emptyList() }

    fun press(i: Int) {
        val at = System.currentTimeMillis(); val b = labels.getOrNull(i) ?: return
        if (b.plant == null) { sowing = if (sowing == i) null else i; voice.noise(Noise.POP); return }
        sowing = null
        val crop = home.tell { harvest(i, at) }
        if (crop != null) {
            purr.tap(); voice.noise(Noise.CHIME); loop?.post { patch.picked(i, crop.plant) }
            say(if (crop.plant.flower) Say.SMELLED else Say.PICKED); fresh = crop.fresh
            note = if (crop.first) context.getString(R.string.garden_first, speech.name(crop.plant)) else null
        } else if (home.tell { sprinkle(i, at) } == true) { voice.noise(Noise.SLIDE); loop?.post { patch.watered(i) }; note = context.getString(R.string.garden_watered) }
        else note = context.getString(R.string.garden_left, speech.name(b.plant).capital(), b.hours) + if (b.quick && season != null) " " + context.getString(R.string.garden_season) else ""
        turn++
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        GlView(patch, patch::touch, Modifier.fillMaxSize().semantics { contentDescription = name }, ready = { loop = it })
        if (!patch.alone) HeadBubble(patch.head, said, above = 76)
        // Les carrés se touchent ici, pour qu'un lecteur d'écran les trouve aussi.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            for (i in 0 until Garden.BEDS) {
                val b = labels.getOrNull(i) ?: continue
                val state = if (b.plant == null) stringResource(R.string.bed_empty) else speech.name(b.plant).capital() + ". " + stringResource(if (b.ripe) R.string.bed_ripe else if (b.thirsty) R.string.bed_thirsty else R.string.bed_growing)
                val label = stringResource(R.string.bed, i + 1, state)
                Box(Modifier.offset(maxWidth * Patch.X[i % 3] - maxWidth * .155f, maxHeight * Patch.Y[i / 3] - maxHeight * .1f).size(maxWidth * .31f, maxHeight * .145f)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { press(i) }.semantics { contentDescription = label })
            }
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(R.drawable.ic_back, stringResource(R.string.back), onClick = done)
                Column(Modifier.weight(1f).padding(start = 14.dp).clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = .6f)).padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Text(stringResource(R.string.garden), style = MaterialTheme.typography.titleLarge, color = Cream)
                    val sky = stringResource(when (outside.weather) { Weather.CLEAR -> if (org.moflo.gl.Decor.dusk(Debug.hour ?: Clock.LOCAL.hour(now))) R.string.sky_night else R.string.sky_clear; Weather.RAIN -> R.string.sky_rain; Weather.SNOW -> R.string.sky_snow })
                    Text(listOfNotNull(season?.let { speech.name(it).capital() }, sky).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Pale)
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fresh?.let { p -> Row(Modifier.clip(RoundedCornerShape(24.dp)).background(Sun).padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { PlantIcon(p, 40.dp); Text(stringResource(R.string.garden_seeds, speech.name(p)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f, fill = false)) } }
                val spot = sowing
                if (spot != null) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Cream).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.garden_choose), Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.labelLarge)
                    val seeds = remember(turn) { home.ask { life.garden.seeds } ?: emptyList() }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (p in seeds) Column(
                            Modifier.width(92.dp).clip(RoundedCornerShape(20.dp)).background(if (season == null || p.season == season) Color(0xFFFFE9B8) else Color(0xFFEEF0FF)).clickable(role = Role.Button) {
                                if (home.tell { sow(spot, p, System.currentTimeMillis()) } == true) { voice.noise(Noise.RUSTLE); loop?.post { patch.sown(spot) }; if (home.first("sown")) note = context.getString(R.string.garden_sown) }
                                sowing = null; turn++
                            }.padding(vertical = 8.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            PlantIcon(p, 48.dp)
                            Text(speech.name(p).capital(), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, maxLines = 2, minLines = 2)
                            Text(if (season != null && p.season == season) stringResource(R.string.garden_now) else "", style = MaterialTheme.typography.bodySmall, color = Ink.copy(alpha = .75f), maxLines = 1)
                        }
                    }
                } else (note ?: if (labels.all { it.plant == null }) stringResource(R.string.garden_start) else null)?.let {
                    Text(it, Modifier.clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = .82f)).padding(horizontal = 16.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = Cream, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

// ---------- Son anniversaire ----------

@Composable
fun PartyScreen(home: Home, party: Party, done: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { Speech(Home.lang(context)) }
    val voice = remember { Voice(context, home.ask { life.sheet }!!, home.ask { life.growth.age } ?: .0) }
    val purr = remember { Purring(context) }
    DisposableEffect(Unit) { onDispose { voice.close(); purr.set(false) } }
    val name = remember { home.ask { life.called } ?: "" }
    var over by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var loop by remember { mutableStateOf<Loop?>(null) }
    fun say(s: Say) { home.ask { speech.line(s, life) }?.let { said = it.text; voice.speak(it.text, .8) } }
    val cake = remember { Cake(home, party) { c -> when (c) {
        is Cue.Heard -> voice.noise(c.noise); is Cue.Stroked -> { purr.tap(); voice.tone(c.stroke.ordinal) }
        is Cue.Over -> { over = true; voice.noise(Noise.CHIME); home.tell { celebrated(party, System.currentTimeMillis()) } }
        else -> {}
    } } }
    LaunchedEffect(Unit) { delay(900); if (!over) say(Say.PARTY) }
    LaunchedEffect(over) { if (over) { delay(900); say(Say.WISH) } }
    LaunchedEffect(said) { said?.let { delay(3000L + it.length * 55L); said = null } }
    // Quitter sans souffler : la fête attendra le prochain passage.
    BackHandler { done() }
    val help = stringResource(R.string.party_blow)
    Box(Modifier.fillMaxSize().background(Ink)) {
        GlView(cake, cake::touch, Modifier.fillMaxSize().semantics { contentDescription = help }.then(if (over) Modifier else Modifier.semantics { onClickHelp { loop?.post { cake.help() } } }), ready = { loop = it })
        HeadBubble(cake.head, said, above = 150)
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.party_title, name, speech.age(party)), style = MaterialTheme.typography.headlineLarge, color = Cream, textAlign = TextAlign.Center)
            Spacer(Modifier.weight(1f))
            if (over) BigButton(stringResource(R.string.party_done), color = Sun, ink = Ink, onClick = done)
            else Text(help, Modifier.clip(RoundedCornerShape(18.dp)).background(Ink.copy(alpha = .8f)).padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge, color = Cream, textAlign = TextAlign.Center)
        }
    }
}

/** Une action pour les lecteurs d'écran seulement : au doigt, on touche les flammes. */
private fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.onClickHelp(run: () -> Unit) { this[androidx.compose.ui.semantics.SemanticsActions.OnClick] = androidx.compose.ui.semantics.AccessibilityAction(null) { run(); true } }
