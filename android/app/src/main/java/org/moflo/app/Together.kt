package org.moflo.app

import android.graphics.Bitmap
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.moflo.core.*
import org.moflo.gl.Cue
import org.moflo.gl.Decor
import org.moflo.gl.Easel
import org.moflo.gl.Loop
import org.moflo.gl.Reel
import kotlin.math.hypot

// ---------- Dessiner à deux ----------

private val pencils = listOf(0x222A5C to R.string.ink_blue, 0xFF7D6B to R.string.ink_coral, 0xFFC048 to R.string.ink_yellow, 0x3FAE92 to R.string.ink_green, 0x9A7BE0 to R.string.ink_purple)

@Composable
fun DrawScreen(home: Home, back: () -> Unit) {
    val context = LocalContext.current
    val sheet = remember { home.ask { life.sheet }!! }
    val speech = remember { Speech(Home.lang(context)) }
    val voice = remember { Voice(context, sheet, home.ask { life.growth.age } ?: .0) }
    DisposableEffect(Unit) { onDispose { voice.close() } }
    val artist = remember { home.ask { Artist(life.sheet, life.age, life.interests, life.path.shown[Talent.DRAW.ordinal].toInt()) }!! }
    var loop by remember { mutableStateOf<Loop?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var saidAt by remember { mutableIntStateOf(0) }
    fun say(s: Say) { said = home.ask { speech.line(s, life) }?.text; saidAt++; said?.let { voice.speak(it) } }
    val easel = remember { Easel(home) { c -> if (c is Cue.Heard && c.noise != Noise.RUSTLE) voice.noise(c.noise) } }

    /** Tout ce qui est posé sur la feuille, dans l'ordre. */
    val traces = remember { mutableStateListOf<Trace>() }
    /** Tes traits depuis son dernier tour. */
    var fresh by remember { mutableIntStateOf(0) }
    /** Un geste ou une annulation de plus : le silence qui suit lui donne la main. */
    var stir by remember { mutableIntStateOf(0) }
    val points = remember { mutableStateListOf<Int>() }
    var drawing by remember { mutableStateOf(false) }
    var color by remember { mutableIntStateOf(pencils[0].first) }
    /** Ce qu'il est en train de tracer, et jusqu'où. */
    var his by remember { mutableStateOf<List<Trace>>(emptyList()) }
    var shown by remember { mutableFloatStateOf(0f) }
    var asking by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }

    LaunchedEffect(saidAt) { if (said != null) { delay(3200); said = null } }
    LaunchedEffect(Unit) { delay(500); say(Say.LEARNING) }
    LaunchedEffect(stir, drawing) {
        if (fresh == 0 || drawing || done || his.isNotEmpty()) return@LaunchedEffect
        delay(1500)
        val r = artist.reply(traces.toList(), traces.takeLast(fresh))
        his = r.traces; fresh = 0
    }
    // Il trace sous tes yeux, point après point.
    LaunchedEffect(his) {
        if (his.isEmpty()) return@LaunchedEffect
        val all = his; val total = all.sumOf { it.size }
        easel.busy = true; voice.noise(Noise.HUM)
        val seconds = (.7f + total * .022f).coerceAtMost(3.2f)
        val from = withFrameNanos { it }
        while (true) {
            val t = (withFrameNanos { it } - from) / 1e9f / seconds
            shown = t.coerceAtMost(1f) * total
            var k = shown.toInt().coerceAtMost(total - 1)
            all.firstOrNull { tr -> if (k < tr.size) true else { k -= tr.size; false } }?.let { easel.pencil = it.x(k) / 500.0 - 1 }
            if (t >= 1) break
        }
        traces += all; his = emptyList(); shown = 0f
        easel.busy = false; easel.pencil = null
        loop?.post { easel.cheer(done) }
        voice.feel(Feeling.PLEASED)
        if (!done && Math.random() < .6) { delay(450); say(Say.DRAWN) }
    }
    fun leave() { if (traces.isEmpty() || done) back() else asking = true }
    BackHandler { if (asking) asking = false else leave() }
    fun undo() {
        if (his.isNotEmpty()) return
        // Sa réponse part avec le trait qui l'a provoquée.
        while (traces.isNotEmpty() && traces.last().his) traces.removeAt(traces.lastIndex)
        if (traces.isNotEmpty()) traces.removeAt(traces.lastIndex)
        fresh = (fresh - 1).coerceAtLeast(0); stir++
    }

    val label = stringResource(R.string.draw_title)
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink)) {
        val density = LocalDensity.current
        val wide = minOf(maxWidth - 24.dp, 560.dp); val tall = wide * .75f
        val low = with(density) { WindowInsets.safeDrawing.getBottom(this).toDp() } + 84.dp
        // Ses pieds se cachent derrière le haut de la feuille.
        val lift = with(density) { (maxHeight * .738f - (maxHeight - low - tall)).roundToPx() }.coerceAtLeast(0)
        GlView(easel, { _, _, _ -> }, Modifier.fillMaxSize().offset { IntOffset(0, -lift) }, ready = { loop = it })
        Floor(lift)
        // Écran court : la bulle lui cacherait le visage, sa voix suffit.
        if (maxHeight >= 700.dp) HeadBubble(easel.head, said, lift = lift)
        Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(start = 16.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(R.drawable.ic_back, stringResource(R.string.back)) { leave() }
            Text(label, style = MaterialTheme.typography.titleLarge, color = Cream, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
            if (traces.isNotEmpty() && !done) RoundIcon(R.drawable.ic_check, stringResource(R.string.draw_done), color = Mint) { asking = true }
        }
        val help = stringResource(R.string.draw_help)
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = low).size(wide, tall).clip(RoundedCornerShape(14.dp)).background(Color.White).semantics { contentDescription = help }) {
            // Les traits finis sont peints une fois pour toutes : un vieux téléphone ne redessine que le dernier.
            val px = with(density) { wide.roundToPx() }
            val base = remember { arrayOfNulls<Bitmap>(1) }; val count = traces.size
            val image = remember(count, traces.lastOrNull(), px) { Decor.sheet(Drawing(traces.toList()), px).also { base[0] = it }.asImageBitmap() }
            Canvas(
                Modifier.fillMaxSize().pointerInput(done) {
                    if (done) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (his.isNotEmpty() || asking) return@awaitEachGesture
                        down.consume()
                        fun put(x: Float, y: Float) {
                            val a = (x / size.width * 1000).toInt().coerceIn(0, 1000); val b = (y / size.width * 1000).toInt().coerceIn(0, 750)
                            val n = points.size
                            if (n < 2 || (n < 1600 && hypot((a - points[n - 2]).toDouble(), (b - points[n - 1]).toDouble()) > 7)) { points.add(a); points.add(b) }
                            easel.pencil = a / 500.0 - 1
                        }
                        points.clear(); drawing = true; put(down.position.x, down.position.y)
                        while (true) {
                            val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            for (h in e.historical) put(h.position.x, h.position.y)
                            put(e.position.x, e.position.y); e.consume()
                            if (!e.pressed) break
                        }
                        traces += Trace(color, 13, points.toIntArray()); points.clear(); fresh++; stir++; drawing = false; easel.pencil = null
                    }
                },
            ) {
                drawImage(image)
                val k = size.width / 1000f
                drawIntoCanvas { c ->
                    c.save(); c.scale(k, k)
                    if (points.size >= 2) Decor.trace(c.nativeCanvas, Trace(color, 13, points.toIntArray()))
                    var left = shown.toInt()
                    for (t in his) { if (left <= 0) break; Decor.trace(c.nativeCanvas, if (left >= t.size) t else Trace(t.color, t.width, t.points.copyOf(left * 2), true)); left -= t.size }
                    c.restore()
                }
            }
            if (traces.isEmpty() && points.isEmpty()) Text(help, Modifier.align(Alignment.Center).padding(24.dp), style = MaterialTheme.typography.bodyLarge, color = Ink.copy(alpha = .6f), textAlign = TextAlign.Center)
        }
        if (!asking) Row(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(horizontal = 12.dp, vertical = 10.dp).height(60.dp).clip(RoundedCornerShape(30.dp)).background(Cream).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            for ((c, name) in pencils) {
                val on = c == color; val text = stringResource(name)
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.RadioButton) { color = c }.semantics { contentDescription = text; selected = on }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(if (on) 40.dp else 28.dp).clip(CircleShape).background(Color(c or (0xFF shl 24))))
                }
            }
            RoundIcon(R.drawable.ic_undo, stringResource(R.string.draw_undo), size = 48.dp) { undo() }
        }
        if (asking) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding().padding(12.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.draw_ask), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            BigButton(stringResource(R.string.draw_keep), color = Sun, ink = Ink) {
                val art = Drawing(traces.toList() + his + artist.sign())
                if (home.keep(art)) { asking = false; done = true; his = his + artist.sign(); voice.noise(Noise.CHIME); say(Say.FRAMED) }
                else android.widget.Toast.makeText(context, R.string.draw_full, android.widget.Toast.LENGTH_LONG).show()
            }
            Row { TextButton({ asking = false }) { Text(stringResource(R.string.draw_more), style = MaterialTheme.typography.labelLarge) }; TextButton(back) { Text(stringResource(R.string.draw_drop), style = MaterialTheme.typography.labelLarge) } }
        }
    }
    LaunchedEffect(done) { if (done) { delay(4200); back() } }
}

// ---------- La boîte à souvenirs ----------

/** Celui à ouvrir en premier, quand c'est lui qui en a reparlé. */
var recalled: Souvenir? = null

@Composable
fun BoxScreen(home: Home, back: () -> Unit) {
    val context = LocalContext.current
    val speech = remember { Speech(Home.lang(context)) }
    val voice = remember { Voice(context, home.ask { life.sheet }!!, home.ask { life.growth.age } ?: .0) }
    DisposableEffect(Unit) { onDispose { voice.close() } }
    val box = remember { home.ask { life.box.sortedByDescending { it.at } } ?: emptyList() }
    val friends = remember { home.ask { life.friends.associate { it.card.sheet.name to it.card } } ?: emptyMap() }
    var i by remember { mutableIntStateOf(box.indexOfFirst { it.key == recalled?.key }.coerceAtLeast(0).also { recalled = null }) }
    var hung by remember { mutableStateOf(home.ask { life.hung.toList() } ?: emptyList()) }
    val now = box.getOrNull(i) ?: return
    val reel = remember { Reel(home) { c -> when (c) { is Cue.Heard -> if (c.first) voice.noise(c.noise); is Cue.Stroked -> voice.tone(c.stroke.ordinal); else -> {} } } }
    fun play() = reel.show(now, friends[now.arg])
    LaunchedEffect(i) { play() }
    fun note(s: Souvenir) = speech.note(Memory(s.at, s.event, s.arg))
    fun date(s: Souvenir) = DateUtils.formatDateTime(context, s.at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR)
    val again = stringResource(R.string.box_replay)
    Column(Modifier.fillMaxSize().background(Cream).safeDrawingPadding(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIcon(R.drawable.ic_back, stringResource(R.string.back), color = Sun, onClick = back)
            Text(stringResource(R.string.box_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 14.dp))
        }
        // Pas de défilement ici : sur les vieux Android, une surface 3D y laisse un trou noir.
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
            val art = if (now.event == Event.DRAWING) remember(now.arg) { now.arg.toLongOrNull()?.let { home.drawing(it) }?.let { Decor.sheet(it, 720).asImageBitmap() } } else null
            // Une photo, avec sa large marge blanche : mais elle bouge.
            Column(Modifier.weight(1f, fill = false).widthIn(max = 460.dp).background(Color.White).border(1.dp, Pale).padding(12.dp)) {
                GlView(reel, { t, _, _ -> if (t == org.moflo.gl.Touch.DOWN) reel.again() }, Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 420.dp).semantics { contentDescription = again }, cover = Color.White)
                Text(note(now), Modifier.fillMaxWidth().padding(top = 10.dp), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(date(now), Modifier.fillMaxWidth().padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            art?.let { Image(it, stringResource(R.string.draw_title), Modifier.height((LocalConfiguration.current.screenHeightDp * .24f).dp).aspectRatio(4 / 3f).border(1.dp, Pale)) }
            if (art != null && now.arg.toLong() !in hung) BigButton(stringResource(R.string.box_hang), color = Mint, ink = Ink) { home.tell { life.hang(now.arg.toLong()) }; hung = home.ask { life.hung.toList() } ?: hung }
        }
        val list = rememberLazyListState(i)
        LazyRow(state = list, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 12.dp)) {
            itemsIndexed(box) { k, s ->
                Column(Modifier.size(150.dp, 104.dp).clip(RoundedCornerShape(20.dp)).background(if (k == i) Sun else Pale).clickable(role = Role.Button) { if (k == i) play() else i = k }.semantics { selected = k == i }.padding(12.dp)) {
                    Text(date(s), style = MaterialTheme.typography.bodySmall)
                    Text(note(s), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ---------- Les surnoms ----------

/** Il vient de changer de nom : il en dira quelque chose. */
var renamed = false

@Composable
fun NickDialog(home: Home, close: () -> Unit) {
    val name = remember { home.ask { life.sheet.name } ?: "" }
    var text by remember { mutableStateOf(home.ask { life.nick } ?: "") }
    fun done() { if (home.tell { nickname(text, System.currentTimeMillis()) } == true) renamed = true; close() }
    AlertDialog(
        onDismissRequest = { close() }, containerColor = Cream,
        title = { Text(stringResource(R.string.nick_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    text, { text = it.take(Brain.NICK) }, singleLine = true, shape = RoundedCornerShape(26.dp), placeholder = { Text(name) }, textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { done() }),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Ink, unfocusedBorderColor = Ink),
                )
                Text(stringResource(R.string.nick_about, name), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(::done) { Text(stringResource(R.string.nick_ok), style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton({ close() }) { Text(stringResource(R.string.care_close), style = MaterialTheme.typography.labelLarge) } },
    )
}
