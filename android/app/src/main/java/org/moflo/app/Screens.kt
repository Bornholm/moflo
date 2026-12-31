package org.moflo.app

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.text.format.DateUtils
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.moflo.core.*
import org.moflo.gl.Cue
import org.moflo.gl.Yard
import java.util.concurrent.Executors

// ---------- Le carnet ----------

/** Combien de moments partagés avant chaque cadeau. */
private val gifts = listOf(Triple(Accessory.SCARF, 15, R.string.scarf), Triple(Accessory.HAT, 40, R.string.hat), Triple(Accessory.GLASSES, 80, R.string.glasses))

/** Les pages du carnet. */
private enum class Tab(val title: Int) { LIFE(R.string.tab_life), BOND(R.string.tab_bond), THINGS(R.string.tab_things), SETTINGS(R.string.tab_settings) }

/** Un point sur les réglages quand une nouvelle version attend. */
@Composable
private fun Tabs(now: Tab, dot: Boolean, choose: (Tab) -> Unit) = Row(
    Modifier.fillMaxWidth().background(Sun).horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 10.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp),
) {
    for (t in Tab.entries) Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(if (t == now) Ink else Color.Transparent).selectable(t == now, role = Role.Tab) { choose(t) }.padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(stringResource(t.title), style = MaterialTheme.typography.labelLarge, color = if (t == now) Cream else Ink, maxLines = 1)
        if (dot && t == Tab.SETTINGS) Box(Modifier.size(9.dp).clip(RoundedCornerShape(5.dp)).background(Coral))
    }
}

@Composable
private fun NewVersion(version: String, install: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Sun).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.update_title, version), style = MaterialTheme.typography.titleLarge)
        BigButton(stringResource(R.string.update_get), color = Ink, ink = Cream, onClick = install)
    }
}

/** Demander tout de suite, sans attendre la vérification du jour. */
@Composable
private fun CheckNow(home: Home, done: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<Int?>(null) }
    BigButton(stringResource(if (busy) R.string.check_busy else R.string.check_now), color = Pale, ink = Ink) {
        if (!busy) scope.launch {
            busy = true; answer = null
            val heard = withContext(Dispatchers.IO) { Updates.ask(home) }
            answer = if (!heard) R.string.check_failed else if (home.latest != null) R.string.check_found else R.string.check_same
            busy = false; done()
        }
    }
    answer?.let { Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookScreen(home: Home, path: () -> Unit, facts: () -> Unit, memories: () -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { Speech(Home.lang(context)) }
    var worn by remember { mutableStateOf(home.ask { life.worn.toSet() } ?: emptySet()) }
    var mix by remember { mutableStateOf<Friend?>(null) }
    var care by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(Tab.LIFE) }
    var latest by remember { mutableStateOf(home.latest) }
    var upgrade by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf(false) }
    var names by remember { mutableStateOf(home.ask { life.called to life.dear }!!) }
    class View(val life: Life, val card: Card, val hour: Int?, val zone: Zone?, val food: Food?, val known: List<Trick>, val topics: List<Topic>, val journal: List<Memory>, val friends: List<Friend>, val days: Int, val moments: Int)
    val v = remember(worn) { home.ask { View(life, Card.of(life), usualHour(), favoriteZone(), favoriteFood, life.known, life.interests, life.journal.takeLast(7).reversed(), life.friends.sortedByDescending { it.lastAt }, life.days.toInt(), life.moments) } } ?: return
    val sheet = v.life.sheet
    Column(Modifier.fillMaxSize().background(Cream)) {
        Box(Modifier.fillMaxWidth().background(Sun).statusBarsPadding()) {
            Portrait(v.card, 132.dp, sheet.name, Modifier.align(Alignment.BottomEnd).padding(end = 8.dp), Look.HAPPY)
            Column(Modifier.padding(start = 20.dp, top = 12.dp, end = 144.dp, bottom = 12.dp).heightIn(min = 124.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RoundIcon(R.drawable.ic_back, stringResource(R.string.back), size = 48.dp, onClick = back)
                Text(names.first, style = MaterialTheme.typography.headlineLarge)
                if (names.first != sheet.name) Text(stringResource(R.string.born_as, sheet.name), style = MaterialTheme.typography.bodySmall)
                val age = if (v.days < 1) stringResource(R.string.born_today) else pluralStringResource(R.plurals.age, v.days, v.days)
                Text(stringResource(R.string.temper, age, speech.temper(sheet.temper)), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Tabs(tab, latest != null) { tab = it }
        // Chaque onglet s'ouvre en haut.
        Column(Modifier.weight(1f).verticalScroll(key(tab) { rememberScrollState() }).padding(horizontal = 20.dp, vertical = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            if (tab == Tab.LIFE || tab == Tab.SETTINGS) latest?.let { NewVersion(it) { upgrade = it } }
            when (tab) {
            Tab.LIFE -> {
            BigButton(stringResource(R.string.path_title), color = Mint, ink = Ink, onClick = path)
            BigButton(stringResource(R.string.facts_title), color = Pale, ink = Ink, onClick = facts)
            BigButton(stringResource(R.string.box_open), color = Coral, ink = Ink, onClick = memories)
            Section(R.string.almanac) {
                val now = System.currentTimeMillis()
                val (party, day) = remember { home.ask { nextParty(now) }!! }
                val date = java.util.Calendar.getInstance().apply { clear(); set(day.year, day.month - 1, day.day, 12, 0) }.timeInMillis
                Text(stringResource(R.string.almanac_party, DateUtils.formatDateTime(context, date, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR), speech.age(party)), style = MaterialTheme.typography.bodyMedium)
            }
            Section(R.string.lately) {
                for (m in v.journal) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val flags = if (DateUtils.isToday(m.at)) DateUtils.FORMAT_SHOW_TIME else DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY or DateUtils.FORMAT_SHOW_TIME
                    Text(DateUtils.formatDateTime(context, m.at, flags), Modifier.width(92.dp), style = MaterialTheme.typography.bodySmall, color = Ink.copy(alpha = .75f))
                    Text(speech.note(m), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            }
            Tab.BOND -> {
            Section(R.string.names) {
                Named(stringResource(R.string.nick_yours, names.first), stringResource(R.string.nick_change)) { naming = true }
                if (names.second >= 0) Named(stringResource(R.string.dear_mine, speech.dear(names.second)), stringResource(R.string.dear_change)) { home.tell { baptize(System.currentTimeMillis(), true) }; names = home.ask { life.called to life.dear }!! }
                else Text(stringResource(R.string.dear_none), style = MaterialTheme.typography.bodyMedium)
            }
            Section(R.string.learned) {
                val lines = listOfNotNull(
                    v.hour?.let { h -> stringResource(R.string.usual_hour, android.text.format.DateFormat.getTimeFormat(context).format(java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, 0) }.time)) },
                    v.zone?.let { stringResource(R.string.favorite_zone, speech.name(it)) },
                    v.food?.let { stringResource(R.string.favorite_food, speech.name(it)) },
                )
                if (lines.isNotEmpty()) Text(lines.joinToString(" "), style = MaterialTheme.typography.bodyMedium)
                if (v.known.isEmpty()) Text(stringResource(R.string.learned_none), style = MaterialTheme.typography.bodyMedium)
                else Tags { for (t in v.known) Tag(speech.name(t).replaceFirstChar { it.uppercase() }, Mint) }
            }
            Section(R.string.interests) {
                if (v.topics.isEmpty()) Text(stringResource(R.string.interests_none), style = MaterialTheme.typography.bodyMedium)
                else Tags { v.topics.forEachIndexed { i, t -> Tag(speech.name(t).replaceFirstChar { it.uppercase() }, listOf(Color(0xFFFFB3A6), Pale, Color(0xFFFFE3A1))[i % 3]) } }
            }
            Section(R.string.friends_met) {
                if (v.friends.isEmpty()) Text(stringResource(R.string.friends_none), style = MaterialTheme.typography.bodyMedium)
                else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (f in v.friends) Column(Modifier.clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { mix = f }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Portrait(f.card, 84.dp, null); Text(f.card.sheet.name, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            }
            Tab.THINGS -> {
            Section(R.string.tales) {
                val saga = v.life.saga
                val begun = Tale.entries.filter { saga.reached(it) > 0 }
                if (begun.isEmpty()) Text(stringResource(R.string.tales_none), style = MaterialTheme.typography.bodyMedium)
                for (t in begun) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val at = Chapter(t, saga.reached(t))
                    TaleIcon(if (at.last) org.moflo.gl.Decor.cell(t) else org.moflo.gl.Decor.cell(at), 48.dp)
                    Column(Modifier.weight(1f)) {
                        Text(speech.name(t), style = MaterialTheme.typography.labelLarge)
                        Text(speech.outcome(at), style = MaterialTheme.typography.bodyMedium)
                        if (!at.last) Text(stringResource(R.string.tales_next), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Section(R.string.callers) {
                Text(stringResource(R.string.callers_about), style = MaterialTheme.typography.bodyMedium)
                Tags { for (c in Caller.entries) Column(Modifier.width(88.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val n = v.life.saga.seen[c.ordinal].toInt()
                    TaleIcon(org.moflo.gl.Decor.cell(c), 52.dp, veiled = n == 0)
                    Text(if (n == 0) stringResource(R.string.callers_unknown) else speech.name(c) + if (n > 1) " ×$n" else "", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                } }
            }
            Section(R.string.crops) {
                val picked = v.life.garden.picked
                Tags { for (p in Plant.entries) Column(Modifier.width(88.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val n = picked[p.ordinal].toInt()
                    PlantIcon(p, 52.dp, veiled = n == 0)
                    Text(if (n == 0) stringResource(R.string.callers_unknown) else speech.name(p).replaceFirstChar { it.uppercase() } + if (n > 1) " ×$n" else "", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                } }
            }
            Section(R.string.treasures) {
                val found = v.life.found
                if (found.isEmpty()) Text(stringResource(R.string.treasures_none), style = MaterialTheme.typography.bodyMedium)
                else Tags { for (g in found) Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    GiftIcon(g, 52.dp)
                    val n = v.life.treasures[g.ordinal].toInt()
                    Text(speech.name(g) + if (n > 1) " ×$n" else "", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                } }
            }
            Section(R.string.wardrobe) {
                val open = gifts.filter { v.moments >= it.second }
                if (open.size < gifts.size) Text(stringResource(R.string.wardrobe_none), style = MaterialTheme.typography.bodyMedium)
                for ((a, _, name) in open) Switched(stringResource(name), a in worn) { on -> home.tell { if (on) life.worn += a else life.worn -= a }; worn = if (on) worn + a else worn - a }
            }
            }
            Tab.SETTINGS -> {
            Section(R.string.at_home) {
                BigButton(stringResource(R.string.wallpaper), color = Sun, ink = Ink) { wallpaper(context) }
                val widgets = context.getSystemService(AppWidgetManager::class.java)
                if (Build.VERSION.SDK_INT >= 26 && widgets?.isRequestPinAppWidgetSupported == true) BigButton(stringResource(R.string.widget_add), color = Pale, ink = Ink) { widgets.requestPinAppWidget(ComponentName(context, Widget::class.java), null, null) }
                var sound by remember { mutableStateOf(home.sound) }
                Switched(stringResource(R.string.sound), sound, stringResource(R.string.sound_about)) { sound = it; home.sound = it }
            }
            Section(R.string.versions) {
                var updates by remember { mutableStateOf(home.updates) }
                Switched(stringResource(R.string.updates), updates, stringResource(R.string.updates_about)) { updates = it; home.updates = it }
                CheckNow(home) { latest = home.latest; upgrade = latest }
            }
            Section(R.string.about) {
                Text(stringResource(R.string.privacy), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.licence, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall)
                TextButton({ open(context, Release.SOURCE) }) { Text(stringResource(R.string.source), style = MaterialTheme.typography.bodyMedium) }
            }
            }
            }
            TextButton({ care = true }) { Text(stringResource(R.string.care_open), style = MaterialTheme.typography.bodyMedium) }
        }
    }
    upgrade?.let { UpgradeDialog(it, names.first) { home.postpone(it); upgrade = null } }
    mix?.let { MixDialog(v.card, it.card) { mix = null } }
    if (care) CareDialog(false) { care = false }
    if (naming) NickDialog(home) { naming = false; names = home.ask { life.called to life.dear }!! }
}

private fun wallpaper(context: Context) {
    val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(context, Wallpaper::class.java))
    try { context.startActivity(direct) } catch (_: ActivityNotFoundException) {
        try { context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) } catch (_: ActivityNotFoundException) { Toast.makeText(context, R.string.wallpaper_missing, Toast.LENGTH_LONG).show() }
    }
}

@Composable
private fun Named(text: String, change: String, onClick: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    TextButton(onClick) { Text(change, style = MaterialTheme.typography.labelLarge) }
}

@Composable
private fun Section(title: Int, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
    content()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tags(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun Switched(text: String, on: Boolean, about: String? = null, set: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Switch) { set(!on) }, verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) { Text(text, style = MaterialTheme.typography.bodyLarge); about?.let { Text(it, style = MaterialTheme.typography.bodySmall) } }
    Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Sun))
}

@Composable
private fun MixDialog(me: Card, friend: Card, close: () -> Unit) {
    val mix = remember { Encounter.blend(me.sheet, friend.sheet) }
    val key = remember { Card(mix.seed, 100, emptySet(), emptyList(), emptySet()) }
    AlertDialog(
        onDismissRequest = close, containerColor = Cream,
        title = { Text(stringResource(R.string.mix_title, me.sheet.name, friend.sheet.name), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Portrait(key, 220.dp, mix.name, look = Look.HAPPY, sheet = mix)
                Text(stringResource(R.string.mix_help, mix.name), style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = { TextButton(close) { Text(stringResource(R.string.care_close), style = MaterialTheme.typography.labelLarge) } },
    )
}

// ---------- La rencontre ----------

private fun qr(text: String): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2))
    val px = IntArray(m.width * m.height) { if (m[it % m.width, it / m.width]) 0xFF222A5C.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
}

@Composable
fun ShowScreen(home: Home, back: () -> Unit, scan: () -> Unit) {
    val card = remember { home.card() } ?: return
    val name = card.sheet.name
    // Un écran clair aide la caméra d'en face.
    val window = (LocalContext.current as? android.app.Activity)?.window
    DisposableEffect(Unit) {
        val before = window?.attributes?.screenBrightness
        window?.let { it.attributes = it.attributes.apply { screenBrightness = 1f } }
        onDispose { window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = before ?: -1f } } }
    }
    Column(Modifier.fillMaxSize().background(Mint).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth()) { RoundIcon(R.drawable.ic_back, stringResource(R.string.back), size = 48.dp, onClick = back) }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.show_title, name), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.fillMaxWidth())
        Portrait(card, 116.dp, null, look = Look.HAPPY)
        Box(Modifier.offset(y = (-10).dp).widthIn(max = 300.dp).fillMaxWidth(.8f).aspectRatio(1f).clip(RoundedCornerShape(28.dp)).background(Color.White).padding(12.dp)) {
            Image(remember { qr(card.encode()).asImageBitmap() }, stringResource(R.string.code, name), Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.show_help), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        BigButton(stringResource(R.string.scan), onClick = scan)
        Spacer(Modifier.height(10.dp))
        var give by remember { mutableStateOf(false) }
        TextButton({ give = true }) { Text(stringResource(R.string.give), style = MaterialTheme.typography.bodyLarge) }
        if (give) GiveDialog { give = false }
    }
}

/** Donner l'application à un ami qui ne l'a pas. */
@Composable
private fun GiveDialog(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val possible = remember { Share.possible(context) }
    fun send(zip: Boolean) {
        busy = true; failed = false
        scope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { Share.prepare(context, zip) }.onFailure { Log.e("moflo", "partage", it) }.getOrNull() }
            busy = false
            if (file != null && Share.send(context, file)) close() else failed = true
        }
    }
    AlertDialog(
        onDismissRequest = close, containerColor = Cream,
        title = { Text(stringResource(R.string.give_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (possible) {
                    BigButton(stringResource(R.string.give_quick), color = Sun, ink = Ink, enabled = !busy) { send(false) }
                    Text(stringResource(R.string.give_quick_about), style = MaterialTheme.typography.bodyMedium)
                    BigButton(stringResource(R.string.give_bluetooth), color = Pale, ink = Ink, enabled = !busy) { send(true) }
                    Text(stringResource(R.string.give_bluetooth_about), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(if (failed) R.string.give_failed else R.string.give_note), style = MaterialTheme.typography.bodySmall)
                } else Text(stringResource(R.string.give_store), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(close) { Text(stringResource(R.string.care_close), style = MaterialTheme.typography.labelLarge) } },
    )
}

@Composable
fun ScanScreen(home: Home, back: () -> Unit, met: (Card) -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(android.Manifest.permission.CAMERA) }
    var note by remember { mutableIntStateOf(R.string.scan_help) }
    Box(Modifier.fillMaxSize().background(Ink)) {
        if (allowed) Camera({ note = R.string.camera_missing }) { text ->
            val c = Card.decode(text)
            when { c == null -> note = R.string.scan_wrong; c.seed == home.ask { life.sheet.seed } -> note = R.string.scan_self; else -> met(c) }
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp)) {
            RoundIcon(R.drawable.ic_back, stringResource(R.string.back), size = 48.dp, onClick = back)
            Spacer(Modifier.weight(1f))
            Text(stringResource(if (allowed) note else R.string.camera_needed), Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Cream).padding(18.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            if (!allowed) { Spacer(Modifier.height(12.dp)); BigButton(stringResource(R.string.camera_allow), color = Sun, ink = Ink) { ask.launch(android.Manifest.permission.CAMERA) } }
        }
    }
}

/** L'appareil photo et la lecture du code, image par image. `onText` est appelé sur le fil principal, une fois par code lu. */
@Composable
private fun Camera(onFail: () -> Unit, onText: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    AndroidView({ view }, Modifier.fillMaxSize())
    DisposableEffect(owner) {
        val worker = Executors.newSingleThreadExecutor()
        var last = ""
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        analysis.setAnalyzer(worker) { image -> image.use { read(it) }?.let { t -> view.post { if (t != last) { last = t; onText(t) } } } }
        val future = ProcessCameraProvider.getInstance(context)
        var gone = false
        future.addListener({
            if (!gone) try {
                val provider = future.get()
                provider.unbindAll()
                val preview = Preview.Builder().build().apply { surfaceProvider = view.surfaceProvider }
                val side = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                provider.bindToLifecycle(owner, side, preview, analysis)
            } catch (e: Exception) { Log.e("moflo", "caméra", e); onFail() }
        }, context.mainExecutor())
        onDispose { gone = true; runCatching { if (future.isDone) future.get().unbindAll() }; worker.shutdown() }
    }
}

private fun Context.mainExecutor(): java.util.concurrent.Executor { val h = android.os.Handler(mainLooper); return java.util.concurrent.Executor { h.post(it) } }

private val reader = QRCodeReader()

private fun read(image: ImageProxy): String? {
    // Le premier plan d'une image YUV est la luminosité : tout ce qu'il faut pour un QR code.
    val plane = image.planes[0]
    val bytes = ByteArray(plane.buffer.remaining()); plane.buffer.get(bytes)
    val stride = plane.rowStride
    if (bytes.size < stride * (image.height - 1) + image.width) return null
    val full = if (bytes.size < stride * image.height) bytes.copyOf(stride * image.height) else bytes
    val source = PlanarYUVLuminanceSource(full, stride, image.height, 0, 0, image.width, image.height, false)
    return try { reader.decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text } catch (_: ReaderException) { null } finally { reader.reset() }
}

@Composable
fun YardScreen(home: Home, guest: Card, done: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { Speech(Home.lang(context)) }
    val now = remember { System.currentTimeMillis() }
    val me = remember { home.card() } ?: return
    val meeting = remember { Encounter(me, guest, now / DAY) }
    val voices = remember { listOf(meeting.a, meeting.b).map { Voice(context, it.sheet, it.age / 100.0) } }
    DisposableEffect(Unit) { onDispose { voices.forEach { it.close() } } }
    // La rencontre compte dès qu'elle commence : fermer l'application ne la perd pas.
    LaunchedEffect(Unit) { home.tell { met(guest, meeting, now) } }
    var over by remember { mutableStateOf(false) }
    var mix by remember { mutableStateOf(false) }
    val yard = remember {
        Yard(meeting) { c ->
            when (c) {
                is Cue.Beat -> voices[if (c.first) 0 else 1].let { v -> when (c.act) { Act.WAVE -> v.feel(Feeling.DELIGHT); Act.HIDE -> v.feel(Feeling.CURIOUS); Act.SHARE -> v.speak("lapi doumé, tika lou", .9); else -> {} } }
                is Cue.Heard -> voices[if (c.first) 0 else 1].noise(c.noise)
                is Cue.Over -> over = true
                else -> {}
            }
        }
    }
    val a = meeting.a.sheet.name; val b = meeting.b.sheet.name
    Box(Modifier.fillMaxSize()) {
        GlView(yard, { _, _, _ -> }, Modifier.fillMaxSize(), cover = Color(0xFF9FDCF5))
        Text(stringResource(R.string.yard_title, a, b), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp))
        if (over) Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(Cream).navigationBarsPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val lines = listOfNotNull(
                meeting.lessonForA?.let { stringResource(R.string.yard_taught, b, a, speech.name(it)) }, meeting.lessonForB?.let { stringResource(R.string.yard_taught, a, b, speech.name(it)) },
                meeting.topicForA?.let { stringResource(R.string.yard_told, b, a, speech.name(it)) }, meeting.topicForB?.let { stringResource(R.string.yard_told, a, b, speech.name(it)) },
            )
            Text(stringResource(if (meeting.affinity > .7) R.string.yard_love else R.string.yard_calm), style = MaterialTheme.typography.titleLarge)
            for (l in lines) Text(l, style = MaterialTheme.typography.bodyMedium)
            BigButton(stringResource(R.string.yard_mix), color = Sun, ink = Ink) { mix = true }
            BigButton(stringResource(R.string.yard_home), onClick = done)
        }
        if (mix) MixDialog(me, guest) { mix = false }
    }
}
