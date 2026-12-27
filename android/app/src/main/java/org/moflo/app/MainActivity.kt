package org.moflo.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import org.moflo.core.*
import org.moflo.core.Intent as Meaning
import org.moflo.gl.Cue
import org.moflo.gl.Egg
import org.moflo.gl.Loop
import org.moflo.gl.Room

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        language = resources.configuration.locales[0].toLanguageTag()
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (BuildConfig.DEBUG) Debug.apply(this, intent)
        setContent { MofloTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); if (BuildConfig.DEBUG) { Debug.apply(this, intent); restart() } }

    /**
     * Android 15 garde l'ancienne fenêtre quand il recrée un écran, et perd au
     * passage l'affichage bord à bord : on repart d'un écran neuf.
     */
    private fun restart() { finish(); startActivity(Intent(this, MainActivity::class.java)); @Suppress("DEPRECATION") overridePendingTransition(0, 0) }

    private var language: String? = null

    override fun onConfigurationChanged(now: android.content.res.Configuration) {
        super.onConfigurationChanged(now)
        if (now.locales[0].toLanguageTag() != language) restart()
    }

    override fun onStop() { super.onStop(); Home.of(this).save(); Widget.refresh(this) }
}

enum class Screen { HOME, BOOK, SHOW, SCAN }

@Composable
fun App() {
    val home = Home.of(LocalContext.current)
    var born by remember { mutableStateOf(home.born) }
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var guest by remember { mutableStateOf(Debug.guest.also { Debug.guest = null }) }
    if (!born) { EggScreen(home) { born = true }; return }
    BackHandler(screen != Screen.HOME || guest != null) { if (guest != null) guest = null else screen = if (screen == Screen.SCAN) Screen.SHOW else Screen.HOME }
    var game by rememberSaveable { mutableStateOf(Debug.game.also { Debug.game = null }) }
    BackHandler(game != null) { game = null }
    val card = guest
    // Les icônes du système restent lisibles sur les écrans clairs.
    val window = (LocalContext.current as? android.app.Activity)?.window
    val light = card != null || screen == Screen.BOOK || screen == Screen.SHOW
    SideEffect { window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light } } }
    when {
        card != null -> YardScreen(home, card) { guest = null; screen = Screen.HOME }
        game != null -> GameScreen(home, game!!) { game = null }
        screen == Screen.BOOK -> BookScreen(home) { screen = Screen.HOME }
        screen == Screen.SHOW -> ShowScreen(home, { screen = Screen.HOME }) { screen = Screen.SCAN }
        screen == Screen.SCAN -> ScanScreen(home, { screen = Screen.SHOW }) { guest = it }
        else -> RoomScreen(home, { game = it }) { screen = it }
    }
}

// ---------- Naissance ----------

@Composable
fun EggScreen(home: Home, onDone: () -> Unit) {
    val context = LocalContext.current
    val sheet = home.egg
    val voice = remember { Voice(context, sheet, .0) }
    val purr = remember { Purring(context) }
    DisposableEffect(Unit) { onDispose { voice.close(); purr.set(false) } }
    var warm by remember { mutableFloatStateOf(0f) }
    var hatched by remember { mutableStateOf(false) }
    var named by remember { mutableStateOf(false) }
    val egg = remember {
        Egg(sheet) { c ->
            when (c) {
                is Cue.Warm -> warm = c.part
                is Cue.Purr -> purr.set(c.on)
                is Cue.Hatched -> { hatched = true; home.hatch(); voice.feel(Feeling.SURPRISED) }
                else -> {}
            }
        }
    }
    LaunchedEffect(hatched) { if (hatched) { delay(2600); named = true; voice.feel(Feeling.DELIGHT) } }
    val label = stringResource(R.string.egg_help)
    Box(Modifier.fillMaxSize().background(Ink)) {
        // TalkBack ne sait pas frotter : une double pression réchauffe aussi l'œuf.
        GlView(egg, egg::touch, Modifier.fillMaxSize().semantics { contentDescription = label })
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(28.dp))
            if (named) {
                Text(stringResource(R.string.egg_born, sheet.name), style = MaterialTheme.typography.headlineLarge, color = Cream, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.egg_born_help), style = MaterialTheme.typography.bodyLarge, color = Pale, textAlign = TextAlign.Center)
            } else if (!hatched) {
                Text(stringResource(R.string.egg_title), style = MaterialTheme.typography.headlineLarge, color = Cream, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(if (warm > .55f) R.string.egg_almost else R.string.egg_help), style = MaterialTheme.typography.bodyLarge, color = Pale, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.weight(1f))
            if (named) BigButton(stringResource(R.string.egg_enter), color = Sun, ink = Ink, onClick = onDone)
            else if (!hatched) Text(stringResource(R.string.egg_unique), style = MaterialTheme.typography.bodyMedium, color = Pale, textAlign = TextAlign.Center)
        }
    }
}

// ---------- La chambre ----------

private enum class Panel { NONE, FOOD, PLAY, TALK }

@Composable
fun RoomScreen(home: Home, onGame: (Game) -> Unit, go: (Screen) -> Unit) {
    val context = LocalContext.current
    val sheet = remember { home.ask { life.sheet }!! }
    val speech = remember { Speech(Home.lang(context)) }
    val lang = remember { Home.lang(context) }
    val voice = remember { Voice(context, sheet, home.ask { life.growth.age } ?: .0) }
    val purr = remember { Purring(context) }
    DisposableEffect(Unit) { onDispose { voice.close(); purr.set(false) } }

    var panel by remember { mutableStateOf(Panel.NONE) }
    var said by remember { mutableStateOf<Line?>(null) }
    var saidAt by remember { mutableIntStateOf(0) }
    var mine by remember { mutableStateOf<String?>(null) }
    var hint by remember { mutableStateOf<Int?>(null) }
    var care by remember { mutableStateOf(false) }
    var loop by remember { mutableStateOf<Loop?>(null) }

    fun say(s: Say, topic: Topic? = null) {
        val line = home.ask { speech.line(s, life, topic) } ?: return
        said = line; saidAt++
        voice.speak(line.text, if (s == Say.COMFORT || s == Say.SLEEPING) .0 else .6)
    }

    val room = remember {
        Room(home, inApp = true, cue = { c ->
            when (c) {
                is Cue.Purr -> purr.set(c.on)
                is Cue.Petted -> {
                    if (hint == R.string.hint_pet) hint = null
                    voice.feel(c.feeling)
                    if (c.feeling == Feeling.PROUD) { hint = null; say(Say.PROUD) } else if (c.trick != null) { hint = null; say(Say.PRAISED) }
                    else if (c.feeling == Feeling.SLEEPY && Math.random() < .3) say(Say.SLEEPING)
                    else if (c.feeling == Feeling.DELIGHT && Math.random() < .3) say(Say.LOVED)
                }
                is Cue.Ate -> say(when (c.feeling) { Feeling.DELIGHT -> Say.FAVORITE; Feeling.MEH -> Say.YUCK; Feeling.CALM -> Say.FULL; else -> Say.YUM })
                is Cue.Whim -> { if (panel != Panel.TALK && Math.random() < .5) say(Say.WHIM); if (home.first("whim")) hint = R.string.hint_whim }
                is Cue.Caught -> if (Math.random() < .25) say(Say.GAME) else voice.feel(Feeling.PLEASED)
                is Cue.Kick -> voice.tick(c.hard)
                is Cue.Missed -> voice.feel(Feeling.SURPRISED)
                else -> {}
            }
        })
    }

    // Une phrase reste le temps de la lire, puis s'efface.
    LaunchedEffect(saidAt) { said?.let { delay(2600L + it.text.length * 55L); said = null } }
    LaunchedEffect(mine) { if (mine != null) { delay(7000); mine = null } }
    LaunchedEffect(hint) { if (hint != null) { delay(9000); hint = null } }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val now = System.currentTimeMillis()
        val expected = home.ask { advance(now); life.activity == Activity.WAIT } ?: false
        val gone = home.tell { visit(now) } ?: 0
        room.arrival = gone
        val hour = Clock.LOCAL.hour(now)
        val asleep = home.ask { asleep() } ?: false
        if (home.first("pet")) hint = R.string.hint_pet
        val favorite = home.ask { life.interests.firstOrNull() }
        say(
            when {
                asleep -> Say.SLEEPING
                expected && gone > 40 * MINUTE -> Say.WAITED
                gone > 20 * HOUR -> Say.MISSED
                home.ask { life.activity == Activity.BEG } == true -> Say.HUNGRY
                favorite != null && Math.random() < .35 -> Say.ASK
                hour < 10 && gone > 5 * HOUR -> Say.MORNING
                hour > 20 && gone > 2 * HOUR -> Say.EVENING
                else -> Say.HELLO
            },
            favorite,
        )
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { purr.set(false) }

    fun hear(text: String) {
        mine = text
        val u = Understanding.read(text, lang, said?.offer ?: Offer.NONE)
        val l = loop
        if (u.distress) { care = true; l?.post { room.play(Clip.CUDDLE) }; say(Say.COMFORT); return }
        val now = System.currentTimeMillis()
        val fresh = home.tell { hear(u.topics, now) }
        fun feel(f: Feeling) { l?.post { room.feel(f) } }
        fun act(c: Clip) { l?.post { room.play(c) } }
        when (u.intent) {
            Meaning.TRICK -> if (home.tell { ask(u.trick!!, now) } == true) { l?.post { room.perform(u.trick!!) }; voice.feel(Feeling.PROUD) } else { feel(Feeling.CURIOUS); say(Say.TRICK_NO) }
            Meaning.TOPIC -> { feel(Feeling.CURIOUS); say(if (fresh != null) Say.TOPIC_NEW else Say.TOPIC_OLD, fresh ?: u.topics.first()) }
            Meaning.PLAY -> { say(Say.YES); l?.post { room.throwBall() } }
            Meaning.FEED -> { panel = Panel.FOOD; say(Say.HUNGRY) }
            Meaning.CUDDLE, Meaning.LOVE -> { act(Clip.CUDDLE); say(Say.LOVED); home.tell { life.longing *= .6 } }
            Meaning.SAD -> { act(Clip.CUDDLE); say(Say.COMFORT) }
            Meaning.HAPPY -> { feel(Feeling.DELIGHT); say(Say.JOY) }
            Meaning.HELLO -> { act(Clip.WAVE); say(Say.HELLO) }
            Meaning.BYE -> { act(Clip.WAVE); say(Say.BYE) }
            Meaning.NIGHT -> { act(Clip.YAWN); say(Say.GOODNIGHT) }
            Meaning.HOW -> { act(Clip.NOD); say(Say.HOW) }
            Meaning.NAME -> { feel(Feeling.PLEASED); say(Say.NAME) }
            Meaning.PRAISE -> { feel(Feeling.DELIGHT); say(Say.PRAISED) }
            Meaning.SCOLD -> { act(Clip.HIDE); say(Say.SCOLDED) }
            Meaning.THANKS -> { act(Clip.NOD); say(Say.THANKS) }
            Meaning.LATER -> { act(Clip.NOD); say(Say.LATER) }
            Meaning.STAY -> { act(Clip.CUDDLE); say(Say.STAY) }
            Meaning.YES -> { feel(Feeling.DELIGHT); say(Say.YES) }
            Meaning.NO -> { act(Clip.NOD); say(Say.NO) }
            Meaning.HELP -> { act(Clip.TILT); say(Say.HELP) }
            Meaning.UNKNOWN -> if (fresh != null) say(Say.TOPIC_NEW, fresh) else { feel(Feeling.CURIOUS); say(Say.UNKNOWN) }
        }
    }

    BackHandler(panel != Panel.NONE) { panel = Panel.NONE; loop?.post { room.listen(false) } }
    val label = sheet.name
    // Le clavier monte : la chambre monte avec lui, la créature reste visible.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val keyboard = WindowInsets.ime.getBottom(density)
    val lift = if (panel == Panel.TALK) maxOf(keyboard, with(density) { 70.dp.roundToPx() }) else if (panel == Panel.PLAY) with(density) { 70.dp.roundToPx() } else 0
    Box(Modifier.fillMaxSize().background(Ink)) {
        GlView(room, { t, x, y -> room.touch(t, x, y) }, Modifier.fillMaxSize().offset { androidx.compose.ui.unit.IntOffset(0, -lift) }.semantics { contentDescription = label }, ready = { loop = it })
        Floor(lift)
        HeadBubble(room.head, said?.text, lift = lift)
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(sheet.name, style = MaterialTheme.typography.headlineLarge, color = Cream, modifier = Modifier.weight(1f))
                RoundIcon(R.drawable.ic_book, stringResource(R.string.book)) { go(Screen.BOOK) }
            }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                hint?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = Cream, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp).clip(RoundedCornerShape(16.dp)).background(Ink.copy(alpha = .75f)).padding(horizontal = 14.dp, vertical = 8.dp)) }
                mine?.let { Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), contentAlignment = Alignment.CenterEnd) { Bubble(it, Modifier.widthIn(max = 280.dp), mine = true) } }
                when (panel) {
                    Panel.NONE -> Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        BarButton(R.drawable.ic_snack, stringResource(R.string.snack)) { panel = Panel.FOOD }
                        BarButton(R.drawable.ic_ball, stringResource(R.string.play)) { panel = Panel.PLAY }
                        BarButton(R.drawable.ic_talk, stringResource(R.string.talk)) { panel = Panel.TALK; loop?.post { room.listen(true) } }
                        BarButton(R.drawable.ic_friends, stringResource(R.string.friends)) { go(Screen.SHOW) }
                    }
                    Panel.FOOD -> Row(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(8.dp)) {
                        for (f in Food.entries) {
                            val name = speech.name(f)
                            Box(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { panel = Panel.NONE; loop?.post { room.give(f) } }.semantics { contentDescription = name }, contentAlignment = Alignment.Center) { FoodIcon(f, 44.dp) }
                        }
                    }
                    Panel.PLAY -> Column(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlayTile(R.string.ball, R.string.ball_about, Pale, 0) { panel = Panel.NONE; loop?.post { room.throwBall() } }
                            PlayTile(Game.PASS, home, onGame)
                        }
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) { PlayTile(Game.BOXES, home, onGame); PlayTile(Game.ECHO, home, onGame) }
                    }
                    Panel.TALK -> TalkPanel(sheet.name, home.ask { life.known } ?: emptyList(), speech, lang, { hear(it) }) { t -> if (home.tell { ask(t, System.currentTimeMillis()) } == true) loop?.post { room.perform(t) } else say(Say.SLEEPING) }
                }
            }
        }
        if (care) CareDialog(true) { care = false }
    }
}

@Composable
private fun RowScope.PlayTile(g: Game, home: Home, onGame: (Game) -> Unit) = PlayTile(g.title, g.about, g.color, home.ask { life.best[g.ordinal].toInt() } ?: 0) { onGame(g) }

@Composable
private fun RowScope.PlayTile(title: Int, about: Int, color: Color, best: Int, onClick: () -> Unit) {
    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp)).background(color).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
        Text(stringResource(if (best > 0) R.string.best else about, best), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun RowScope.BarButton(icon: Int, text: String, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f, fill = false).widthIn(max = 96.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Cream).clickable(role = Role.Button, onClick = onClick).padding(top = 12.dp, bottom = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, tint = Color.Unspecified)
        Text(text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TalkPanel(name: String, tricks: List<Trick>, speech: Speech, lang: Lang, onText: (String) -> Unit, onTrick: (Trick) -> Unit) {
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    val ears = remember { Ears(context, lang) }
    DisposableEffect(Unit) { onDispose { ears.close() } }
    var note by remember { mutableStateOf<Int?>(null) }
    fun send() { val t = text.trim(); if (t.isNotEmpty()) { text = ""; onText(t) } }
    fun listen() { note = R.string.listening; ears.listen { heard -> note = if (heard == null) R.string.mic_failed else null; heard?.let(onText) } }
    val allow = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { if (it) listen() }
    Column(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (tricks.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (t in tricks) Tag(speech.name(t).replaceFirstChar { it.uppercase() }, Mint) { onTrick(t) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { text = it.take(200) }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(26.dp),
                placeholder = { Text(stringResource(R.string.talk_hint, name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                textStyle = MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Ink, unfocusedBorderColor = Ink),
            )
            if (text.isBlank() && ears.available) RoundIcon(R.drawable.ic_mic, stringResource(R.string.mic), color = Coral) {
                if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) listen() else allow.launch(android.Manifest.permission.RECORD_AUDIO)
            } else RoundIcon(R.drawable.ic_send, stringResource(R.string.send), color = Sun) { send() }
        }
        Text(stringResource(note ?: R.string.talk_private), style = MaterialTheme.typography.bodySmall)
    }
}

/** Sobre, sans jeu : la créature s'efface devant de vraies personnes. */
@Composable
fun CareDialog(written: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val tel = context.getSystemService(android.content.Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
    // Le pays du réseau, puis de la carte SIM, puis de la langue.
    val country = listOf(tel?.networkCountryIso, tel?.simCountryIso, context.resources.configuration.locales[0].country).firstOrNull { !it.isNullOrBlank() } ?: ""
    val number = Understanding.helpline(country)
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Cream,
        title = { Text(stringResource(if (written) R.string.care_title else R.string.care_open_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(if (written) R.string.care_text else R.string.care_open_text), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.care_adult), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { if (number != null) BigButton(stringResource(R.string.care_call, number)) { runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number.replace(" ", ""))))) } } },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.care_close), style = MaterialTheme.typography.labelLarge) } },
    )
}
