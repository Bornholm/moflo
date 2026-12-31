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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
        // Les touches de volume règlent sa voix, même quand il se tait.
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        // Sur un téléphone, on penche l'écran pour jouer : il ne doit pas tourner.
        if (resources.configuration.smallestScreenWidthDp < 600) requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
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

    override fun onResume() { super.onResume(); Voice.onScreen = true; Home.of(this).zone() }
    override fun onPause() { super.onPause(); Voice.onScreen = false }
    override fun onStop() { super.onStop(); Home.of(this).save(); Widget.refresh(this) }
}

enum class Screen { HOME, BOOK, SHOW, SCAN, DRAW, BOX, PATH, FACTS, GARDEN }

@Composable
fun App() {
    val home = Home.of(LocalContext.current)
    var born by remember { mutableStateOf(home.born) }
    var screen by rememberSaveable { mutableStateOf(Debug.screen.also { Debug.screen = Screen.HOME }) }
    var guest by remember { mutableStateOf(Debug.guest.also { Debug.guest = null }) }
    if (!born) { EggScreen(home) { born = true }; return }
    BackHandler(screen != Screen.HOME || guest != null) { if (guest != null) guest = null else screen = when (screen) { Screen.SCAN -> Screen.SHOW; Screen.PATH, Screen.FACTS -> Screen.BOOK; else -> Screen.HOME } }
    var game by rememberSaveable { mutableStateOf(Debug.game.also { Debug.game = null }) }
    BackHandler(game != null) { game = null }
    val card = guest
    // Une étape franchie se fête à la première occasion, jamais au milieu d'un jeu.
    fun due() = home.ask { advance(System.currentTimeMillis()); life.path.feasts.firstOrNull() }
    var feast by remember { mutableStateOf(due()) }
    /** Sa fête attend qu'il soit réveillé. */
    fun cake() = home.ask { party(System.currentTimeMillis())?.takeIf { !asleep() } }
    var party by remember { mutableStateOf(cake()) }
    fun look() { feast = due(); party = cake() }
    LaunchedEffect(screen, game, guest) { if (screen == Screen.HOME && game == null && guest == null) look() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (screen == Screen.HOME && game == null && guest == null) look() }
    // Les icônes du système restent lisibles sur les écrans clairs.
    val window = (LocalContext.current as? android.app.Activity)?.window
    val light = card != null || screen == Screen.BOOK || screen == Screen.SHOW || screen == Screen.BOX || screen == Screen.PATH || screen == Screen.FACTS
    SideEffect { window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView).apply { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = light }
        // Avant Android 8, les boutons du système restent blancs : il leur faut un fond.
        @Suppress("DEPRECATION")
        if (android.os.Build.VERSION.SDK_INT < 26) it.navigationBarColor = if (light) 0xFF222A5C.toInt() else android.graphics.Color.TRANSPARENT
    } }
    when {
        card != null -> YardScreen(home, card) { guest = null; screen = Screen.HOME }
        game == Game.MATCH -> DuelScreen(home) { game = null }
        game != null -> GameScreen(home, game!!) { game = null }
        feast != null -> key(feast) { FeastScreen(home, feast!!) { home.tell { life.path.feasts.removeAll { it.key == feast!!.key } }; look(); if (feast == null) grew = true } }
        party != null && screen == Screen.HOME -> PartyScreen(home, party!!) { party = null }
        screen == Screen.GARDEN -> GardenScreen(home) { screen = Screen.HOME }
        screen == Screen.PATH -> PathScreen(home) { screen = Screen.BOOK }
        screen == Screen.FACTS -> FactsScreen(home) { screen = Screen.BOOK }
        screen == Screen.BOOK -> BookScreen(home, { screen = Screen.PATH }, { screen = Screen.FACTS }, { screen = Screen.BOX }) { screen = Screen.HOME }
        screen == Screen.DRAW -> DrawScreen(home) { screen = Screen.HOME }
        screen == Screen.BOX -> BoxScreen(home) { screen = Screen.HOME }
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
                is Cue.Warm -> { warm = c.part; if ((c.part * 20).toInt() % 3 == 0) voice.noise(if (c.part > .5f) Noise.SQUEAK else Noise.KICK) }
                is Cue.Purr -> purr.set(c.on)
                is Cue.Heard -> voice.noise(c.noise)
                is Cue.Hatched -> { hatched = true; home.hatch(); voice.noise(Noise.CHIME); voice.feel(Feeling.SURPRISED) }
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
    var muted by remember { mutableStateOf(Voice.muted(context) || Voice.down(context)) }
    /** La leçon de salut en cours, et le dessin des gestes à montrer. */
    var lesson by remember { mutableStateOf<Lesson?>(null) }
    var strokes by remember { mutableStateOf<List<Stroke>>(emptyList()) }
    var strokeAt by remember { mutableIntStateOf(0) }
    var learned by remember { mutableIntStateOf(0) }
    var guide by remember { mutableIntStateOf(R.string.salute_invent) }

    var panel by remember { mutableStateOf(Panel.NONE) }
    var said by remember { mutableStateOf<Line?>(null) }
    var saidAt by remember { mutableIntStateOf(0) }
    var mine by remember { mutableStateOf<String?>(null) }
    var hint by remember { mutableStateOf<Int?>(null) }
    var care by remember { mutableStateOf(false) }
    /** Un souvenir dont il vient de reparler. */
    var recall by remember { mutableStateOf<Souvenir?>(null) }
    var loop by remember { mutableStateOf<Loop?>(null) }
    /** Ce qu'il sait faire depuis un instant. */
    var news by remember { mutableStateOf<String?>(null) }

    fun say(s: Say, topic: Topic? = null, friend: String = "") {
        val line = home.ask { speech.line(s, life, topic, friend = friend) } ?: return
        said = line; saidAt++
        voice.speak(line.text, if (s == Say.COMFORT || s == Say.SLEEPING) .0 else .6)
    }

    /** L'histoire en cours : la consigne à toucher, puis ce qui s'est passé. */
    var page by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    fun tell(line: Line) { said = line; saidAt++; voice.speak(line.text, .6) }
    /** Une histoire attend demain : c'est de ça qu'il parle en te quittant. */
    fun tomorrow(): Boolean {
        val line = home.ask { life.saga.tale?.takeIf { due(System.currentTimeMillis()) == null }?.let { speech.after(Chapter(it, life.saga.chapter), life) } } ?: return false
        tell(line); return true
    }

    /** Il a envie de bavarder : une opinion, un copain, une histoire, selon ce qu'il sait faire. */
    var doing by remember { mutableStateOf<Room?>(null) }
    /** Il raconte ce qu'il a lu. Faux s'il n'a rien de nouveau à dire là-dessus. */
    fun recount(topic: Topic?): Boolean {
        val line = home.tell { recount(topic, System.currentTimeMillis())?.let { speech.fact(it, life) } } ?: return false
        said = line; saidAt++; voice.speak(line.text, .6)
        if (home.first("fact")) hint = R.string.hint_fact
        return true
    }
    fun chat(showing: Boolean = false) {
        if (!showing && Math.random() < .75 && recount(null)) return
        class Mood(val talk: Int, val pals: Int, val pal: Friend?, val topic: Topic?)
        val m = home.ask { Mood(life.path.shown[Talent.TALK.ordinal].toInt(), life.path.shown[Talent.FRIENDS.ordinal].toInt(), pal(Math.random()), life.interests.take(4).randomOrNull()) } ?: return
        if (m.pal != null && m.pals > 0 && (m.talk == 0 || Math.random() < .4)) {
            say(Say.FRIEND, friend = m.pal.card.sheet.name)
            if (m.pals > 1) m.pal.card.tricks.randomOrNull()?.let { t -> loop?.post { doing?.play(Clip.of(t)) } }
        } else say(listOf(Say.OPINION, Say.LINK, Say.STORY).take(m.talk.coerceIn(1, 3)).random(), m.topic ?: Topic.entries.random())
    }

    val room = remember {
        Room(home, inApp = true, cue = { c ->
            when (c) {
                is Cue.Purr -> { purr.set(c.on); voice.purr(c.on) }
                is Cue.Petted -> {
                    if (hint == R.string.hint_pet) hint = null
                    if (c.feeling != Feeling.SLEEPY || Math.random() < .4) voice.feel(c.feeling)
                    if (c.feeling == Feeling.PROUD) { hint = null; say(Say.PROUD) } else if (c.trick != null) { hint = null; say(Say.PRAISED) }
                    else if (c.feeling == Feeling.SLEEPY && Math.random() < .3) say(Say.SLEEPING)
                    else if (c.feeling == Feeling.DELIGHT && Math.random() < .3) say(Say.LOVED)
                }
                is Cue.Ate -> say(when (c.feeling) { Feeling.DELIGHT -> Say.FAVORITE; Feeling.MEH -> Say.YUCK; Feeling.CALM -> Say.FULL; else -> Say.YUM })
                is Cue.Whim -> { if (panel != Panel.TALK && c.trick != Trick.SING && c.trick != Trick.DANCE && Math.random() < .5) say(Say.WHIM); if (home.first("whim")) hint = R.string.hint_whim }
                is Cue.Caught -> if (Math.random() < .25) say(Say.GAME) else voice.feel(Feeling.PLEASED)
                is Cue.Kick -> voice.noise(if (c.hard) Noise.HEADER else Noise.KICK)
                is Cue.Missed -> voice.feel(Feeling.SURPRISED)
                is Cue.Heard -> voice.noise(c.noise)
                is Cue.Lifted -> { purr.tap(); if (hint == R.string.hint_hold) hint = null; if (Math.random() < .5) say(Say.CARRIED) }
                is Cue.Snug -> { if (c.first) voice.noise(Noise.CHIME); say(Say.HELD) }
                is Cue.Dozed -> { if (c.first) voice.noise(Noise.CHIME); say(Say.SLEEPING) }
                is Cue.Dizzy -> say(Say.DIZZY)
                is Cue.Slipping -> { voice.noise(Noise.SLIDE); say(Say.SLIDE) }
                is Cue.Opens -> { page = c.chapter?.let { speech.prompt(it) to true }; c.chapter?.let { n -> home.ask { speech.opens(n, life) }?.let(::tell) } }
                is Cue.Told -> { purr.tap(); voice.noise(Noise.CHIME); page = speech.outcome(c.chapter) to false; home.ask { speech.after(c.chapter, life) }?.let(::tell) }
                is Cue.Called -> { page = context.getString(if (c.first) R.string.caller_first else R.string.caller_again, speech.name(c.who)) to false; if (c.awake) home.ask { speech.about(c.who, life) }?.let(::tell) }
                is Cue.Wants -> if (c.idea == Idea.CHAT) chat() else if (c.idea != Idea.SHOW && c.idea != Idea.TALE) {
                    if (c.idea == Idea.DEAR) { home.tell { baptize(System.currentTimeMillis()) }; voice.noise(Noise.CHIME) }
                    say(when (c.idea) { Idea.GIFT -> Say.GIFT; Idea.BALL -> Say.BRING; Idea.BOWL -> Say.HUNGRY; Idea.GLASS -> Say.GLASS; Idea.FIVE -> Say.FIVE; Idea.SALUTE -> Say.SALUTE; Idea.DRAW -> Say.DRAW; Idea.DEAR -> Say.DEAR; else -> Say.BED })
                    // Sur un petit écran, l'astuce cacherait l'objet posé devant lui.
                    val room = context.resources.configuration.screenHeightDp >= 700 || c.idea !in setOf(Idea.GIFT, Idea.BALL, Idea.BOWL, Idea.DRAW, Idea.BED)
                    if (room && home.first("idea." + c.idea.name)) hint = when (c.idea) { Idea.GIFT -> R.string.hint_gift; Idea.BALL -> R.string.hint_ball; Idea.BOWL -> R.string.hint_bowl; Idea.GLASS -> R.string.hint_glass; Idea.FIVE -> R.string.hint_five; Idea.SALUTE -> R.string.hint_salute; Idea.DRAW -> R.string.hint_draw; Idea.DEAR -> R.string.hint_dear; else -> R.string.hint_bed }
                }
                is Cue.Shown -> {
                    hint = null; news = speech.able(c.talent, c.rank); voice.noise(Noise.CHIME)
                    if (c.talent == Talent.SONG) { voice.songs = c.rank + 1; voice.next = c.rank }
                    if (c.talent == Talent.TALK || c.talent == Talent.FRIENDS) chat(true) else say(Say.SHOW)
                }
                is Cue.Tucked -> { purr.tap(); voice.noise(Noise.COO); say(if (c.night) Say.TUCKED else Say.SLEEPING); hint = if (c.night && home.first("lamp")) R.string.hint_lamp else null }
                is Cue.NotTired -> if (home.first("nottired")) hint = R.string.hint_not_tired
                is Cue.Lamp -> { purr.tap(); voice.noise(Noise.KICK); if (hint == R.string.hint_lamp) hint = null }
                is Cue.Dark -> { if (!tomorrow()) say(Say.DARK); voice.noise(Noise.HUM) }
                is Cue.Toppled -> voice.noise(Noise.KNOCK)
                is Cue.Watered -> { voice.noise(Noise.POP); voice.feel(Feeling.PLEASED) }
                is Cue.Taken -> { hint = null; purr.tap(); voice.noise(Noise.CHIME); say(Say.TAKEN) }
                is Cue.Kept -> say(Say.KEPT)
                is Cue.Draw -> { voice.noise(Noise.POP); go(Screen.DRAW) }
                is Cue.Feed -> { hint = null; voice.noise(Noise.POP); panel = Panel.FOOD }
                is Cue.Clap -> { hint = null; purr.tap(); voice.noise(Noise.SLAP); say(Say.CLAP) }
                is Cue.Boop -> { hint = null; purr.tap(); voice.noise(Noise.POP) }
                is Cue.Saluted -> { hint = null; purr.tap(); voice.noise(Noise.CHIME); say(Say.SALUTED) }
                is Cue.Stroked -> {
                    voice.tone(c.stroke.ordinal)
                    lesson?.let { l ->
                        val r = l.hear(c.stroke); strokeAt++
                        strokes = when (r) { Lesson.Result.LEARN, Lesson.Result.AGAIN -> emptyList(); else -> l.now.toList() }
                        when (r) {
                            Lesson.Result.LEARN -> guide = R.string.salute_repeat
                            Lesson.Result.AGAIN -> { guide = R.string.salute_again; voice.feel(Feeling.CURIOUS) }
                            Lesson.Result.DONE -> { home.tell { invent(l.salute, System.currentTimeMillis()) }; lesson = null; voice.noise(Noise.CHIME); say(Say.LEARNED); hint = R.string.salute_done; learned++ }
                            else -> {}
                        }
                    }
                }
                else -> {}
            }
        })
    }

    LaunchedEffect(Unit) { doing = room; voice.songs = 1 + (home.ask { life.path.shown[Talent.SONG.ordinal].toInt() } ?: 0) }
    LaunchedEffect(news) { if (news != null) { delay(9000); news = null } }
    LaunchedEffect(page) { page?.let { (_, ask) -> delay(if (ask) 40_000 else 9000); page = null } }
    // Une phrase reste le temps de la lire, puis s'efface.
    LaunchedEffect(saidAt) { said?.let { delay(2600L + it.text.length * 55L); said = null } }
    LaunchedEffect(mine) { if (mine != null) { delay(7000); mine = null } }
    LaunchedEffect(strokeAt) {
        val l = lesson ?: return@LaunchedEffect
        if (strokeAt == 0) return@LaunchedEffect
        delay(1700)
        when (l.pause()) { Lesson.Result.LEARN -> guide = R.string.salute_repeat; Lesson.Result.SHORT -> guide = R.string.salute_short; Lesson.Result.SAME -> guide = R.string.salute_same; else -> {} }
        strokes = emptyList()
    }
    LaunchedEffect(learned) { if (learned > 0) loop?.post { room.refreshSoon(); room.teach(false); room.feel(Feeling.DELIGHT) } }
    val balance = remember { Balance(context, room) }
    DisposableEffect(Unit) { onDispose { balance.set(false) } }
    // Le dehors, par petites touches, et ses marmonnements quand il est tranquille.
    LaunchedEffect(Unit) {
        while (true) {
            delay(9000L + (Math.random() * 14_000).toLong())
            if (!Voice.onScreen) continue
            if (home.ask { asleep() } != true && said == null && Math.random() < .3) voice.noise(Noise.MUTTER) else voice.outside()
        }
    }
    LaunchedEffect(recall) { if (recall != null) { delay(14_000); recall = null } }
    LaunchedEffect(hint) { if (hint != null) { delay(9000); hint = null } }
    // Une nouvelle version : proposée quand rien d'autre n'est ouvert.
    var offer by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            withContext(Dispatchers.IO) { Updates.tidy(context); Updates.check(home) }
            delay(3000)
            while (panel != Panel.NONE || lesson != null || care || page != null) delay(1000)
            home.latest?.let { if (home.updates && !home.postponed(it)) offer = it }
        }
    }

    offer?.let { UpgradeDialog(it, home.ask { life.called } ?: "Moflo") { home.postpone(it); offer = null } }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val now = System.currentTimeMillis()
        val expected = home.ask { advance(now); life.activity == Activity.WAIT } ?: false
        val gone = home.tell { visit(now) } ?: 0
        room.arrival = gone
        balance.set(true); muted = Voice.muted(context) || Voice.down(context)
        val hour = Clock.LOCAL.hour(now)
        val asleep = home.ask { asleep() } ?: false
        if (home.first("pet")) hint = R.string.hint_pet
        else if (Voice.quiet(context) && home.sound && home.first("silent")) hint = R.string.hint_silent
        else if (!asleep && home.first("hold")) hint = R.string.hint_hold
        val favorite = home.ask { life.interests.firstOrNull() }
        val old = if (!asleep && (Debug.recall || gone > HOUR && Math.random() < .22)) home.ask { recall(now, Math.random()) } else null
        recall = old
        val dreamt = !asleep && home.tell { tell(now) } == true
        val alone = !asleep && home.surprise(gone)
        if (alone) loop?.post { room.refreshSoon() }
        val big = grew; grew = false
        val turned = if (asleep) null else home.tell { turned(now) }
        val fresh = !asleep && home.tell { newYear(now) } == true
        val ripe = !asleep && home.ask { life.garden.advance(now, clock); life.garden.ripe } == true && gone > 20 * MINUTE
        say(
            when {
                asleep -> Say.SLEEPING
                big -> Say.GREW
                renamed -> Say.NICKED
                fresh -> Say.NEWYEAR
                turned != null -> Say.valueOf(turned.name)
                alone -> Say.SOLO
                dreamt -> Say.DREAM
                old != null -> Say.RECALL
                expected && gone > 40 * MINUTE -> Say.WAITED
                gone > 20 * HOUR -> Say.MISSED
                ripe -> Say.RIPE
                home.ask { life.activity == Activity.BEG } == true -> Say.HUNGRY
                favorite != null && Math.random() < .35 -> Say.ASK
                hour < 10 && gone > 5 * HOUR -> Say.MORNING
                hour > 20 && gone > 2 * HOUR -> Say.EVENING
                else -> Say.HELLO
            },
            favorite,
        )
        if (renamed && !asleep) loop?.post { room.feel(Feeling.PLEASED) }
        renamed = false
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { purr.set(false); voice.hush(); balance.set(false) }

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
            Meaning.TOPIC -> { feel(Feeling.CURIOUS); if (fresh != null || !recount(u.topics.first())) say(if (fresh != null) Say.TOPIC_NEW else Say.TOPIC_OLD, fresh ?: u.topics.first()) }
            Meaning.PLAY -> { say(Say.YES); l?.post { room.throwBall() } }
            Meaning.FEED -> { panel = Panel.FOOD; say(Say.HUNGRY) }
            Meaning.CUDDLE, Meaning.LOVE -> { act(Clip.CUDDLE); say(Say.LOVED); home.tell { life.longing *= .6 } }
            Meaning.SAD -> { act(Clip.CUDDLE); say(Say.COMFORT) }
            Meaning.HAPPY -> { feel(Feeling.DELIGHT); say(Say.JOY) }
            Meaning.HELLO -> { act(Clip.WAVE); say(Say.HELLO) }
            Meaning.BYE -> { act(Clip.WAVE); if (!tomorrow()) say(Say.BYE) }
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

    fun teach(on: Boolean) {
        lesson = if (on) Lesson() else null; strokes = emptyList(); strokeAt = 0; guide = R.string.salute_invent; panel = Panel.NONE; hint = null
        loop?.post { room.teach(on) }
        if (on) say(Say.LEARNING)
    }
    LaunchedEffect(panel) { room.crowded = panel != Panel.NONE }
    BackHandler(lesson != null) { teach(false) }
    BackHandler(panel != Panel.NONE) { panel = Panel.NONE; loop?.post { room.listen(false) } }
    val called = remember { home.ask { life.called } ?: sheet.name }
    val label = called
    // Le clavier monte : la chambre monte avec lui, la créature reste visible.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val keyboard = WindowInsets.ime.getBottom(density)
    val lift = if (panel == Panel.TALK) maxOf(keyboard, with(density) { 70.dp.roundToPx() }) else if (lesson != null) with(density) { 96.dp.roundToPx() } else if (panel == Panel.PLAY) with(density) { 150.dp.roundToPx() } else 0
    Box(Modifier.fillMaxSize().background(Ink)) {
        GlView(room, { t, x, y -> room.touch(t, x, y) }, Modifier.fillMaxSize().offset { androidx.compose.ui.unit.IntOffset(0, -lift) }.semantics { contentDescription = label }, ready = { loop = it })
        Floor(lift)
        // Clavier ouvert, la place manque : le nom et les boutons s'effacent, la bulle monte.
        HeadBubble(room.head, said?.text, lift = lift, above = if (keyboard > 0) 8 else 72)
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            // Le menu ouvert, la chambre monte : le nom et les boutons lui laissent la place.
            if (panel != Panel.PLAY && keyboard == 0) Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(called, style = MaterialTheme.typography.headlineLarge, color = Cream, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                RoundIcon(if (muted) R.drawable.ic_mute else R.drawable.ic_sound, stringResource(if (muted) R.string.sound_on else R.string.sound_off), color = if (muted) Coral else Cream) {
                    Voice.toggle(context); muted = Voice.muted(context) || Voice.down(context)
                    if (hint == R.string.hint_silent) hint = null
                    if (muted) voice.hush() else voice.feel(Feeling.DELIGHT)
                }
                Spacer(Modifier.width(10.dp))
                RoundIcon(R.drawable.ic_book, stringResource(R.string.book)) { go(Screen.BOOK) }
            }
            if (panel == Panel.NONE && news == null) page?.let { (text, ask) ->
                // La consigne se touche aussi : TalkBack, ou un doigt qui rate l'objet.
                Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.TopCenter).padding(top = 78.dp, start = 24.dp, end = 24.dp).clip(RoundedCornerShape(24.dp)).background(if (ask) Sun else Mint)
                    .then(if (ask) Modifier.clickable(role = Role.Button) { page = null; loop?.post { room.unfold() } } else Modifier).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 12.dp))
            }
            if (panel == Panel.NONE) news?.let { Text(stringResource(R.string.news, it), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.TopCenter).padding(top = 78.dp, start = 24.dp, end = 24.dp).clip(RoundedCornerShape(24.dp)).background(Sun).clickable(role = Role.Button) { go(Screen.PATH) }.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 12.dp)) }
            if (lesson != null) SaluteGuide(stringResource(guide), strokes, Modifier.align(Alignment.BottomCenter)) { teach(false) }
            else Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                hint?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = Cream, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp).clip(RoundedCornerShape(16.dp)).background(Ink.copy(alpha = .75f)).padding(horizontal = 14.dp, vertical = 8.dp)) }
                if (panel == Panel.NONE) recall?.let { s ->
                    Text(stringResource(R.string.box_see, speech.note(Memory(s.at, s.event, s.arg))), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).clip(RoundedCornerShape(24.dp)).background(Sun).clickable(role = Role.Button) { recalled = s; go(Screen.BOX) }.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 12.dp))
                }
                mine?.let { Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), contentAlignment = Alignment.CenterEnd) { Bubble(it, Modifier.widthIn(max = 280.dp), mine = true) } }
                when (panel) {
                    Panel.NONE -> Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        BarButton(R.drawable.ic_snack, stringResource(R.string.snack)) { panel = Panel.FOOD }
                        BarButton(R.drawable.ic_ball, stringResource(R.string.play)) { panel = Panel.PLAY }
                        BarButton(R.drawable.ic_talk, stringResource(R.string.talk)) { panel = Panel.TALK; loop?.post { room.listen(true) } }
                        BarButton(R.drawable.ic_friends, stringResource(R.string.friends)) { go(Screen.SHOW) }
                        BarButton(R.drawable.ic_garden, stringResource(R.string.garden_short), dot = remember { home.ask { life.garden.ripe } == true }) { go(Screen.GARDEN) }
                    }
                    Panel.FOOD -> Row(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(8.dp)) {
                        for (f in Food.entries) {
                            val name = speech.name(f)
                            Box(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button) { panel = Panel.NONE; loop?.post { room.give(f) } }.semantics { contentDescription = name }, contentAlignment = Alignment.Center) { FoodIcon(f, 44.dp) }
                        }
                    }
                    Panel.PLAY -> Column(Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DuelTile(home) { onGame(Game.MATCH) }
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlayTile(R.string.ball, R.string.ball_about, Pale, 0) { panel = Panel.NONE; loop?.post { room.throwBall() } }
                            PlayTile(Game.PASS, home, onGame)
                        }
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) { PlayTile(Game.BOXES, home, onGame); PlayTile(Game.ECHO, home, onGame) }
                        val known = home.ask { life.salute.isNotEmpty() } == true
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PlayTile(R.string.draw_title, R.string.draw_about, Color(0xFFE2D4FF), 0) { go(Screen.DRAW) }
                            if (!known) PlayTile(R.string.salute_title, R.string.salute_about, Color(0xFFFFB3A6), 0) { teach(true) }
                            else Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(Color(0xFFFFB3A6)).padding(start = 14.dp, end = 6.dp, top = 10.dp)) {
                                Text(stringResource(R.string.salute_title), style = MaterialTheme.typography.labelLarge)
                                @OptIn(ExperimentalLayoutApi::class)
                                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    for ((text, run) in listOf(R.string.salute_do to { panel = Panel.NONE; hint = R.string.hint_salute; loop?.post { room.recite() }; Unit }, R.string.salute_change to { teach(true) }))
                                        Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = run).padding(end = 8.dp), contentAlignment = Alignment.CenterStart) { Text(stringResource(text), maxLines = 1, softWrap = false, style = MaterialTheme.typography.bodyMedium, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline) }
                                }
                            }
                        }
                    }
                    Panel.TALK -> TalkPanel(called, home.ask { life.known } ?: emptyList(), speech, lang, { hear(it) }) { t -> if (home.tell { ask(t, System.currentTimeMillis()) } == true) loop?.post { room.perform(t) } else say(Say.SLEEPING) }
                }
            }
        }
        if (care) CareDialog(true) { care = false }
    }
}

/** La leçon de salut : la consigne, et les gestes dessinés à mesure. */
@Composable
private fun SaluteGuide(text: String, strokes: List<Stroke>, modifier: Modifier, close: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp)).background(Cream).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Row(Modifier.height(40.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until maxOf(Lesson.LEAST, strokes.size)) StrokeIcon(strokes.getOrNull(i))
        }
        TextButton(close) { Text(stringResource(R.string.salute_stop), style = MaterialTheme.typography.labelLarge) }
    }
}

/** Un point pour une tape, une flèche pour un glissé, un creux pour ce qui reste à faire. */
@Composable
private fun StrokeIcon(s: Stroke?) = androidx.compose.foundation.Canvas(Modifier.size(36.dp)) {
    val c = center; val r = size.width / 2
    if (s == null) { drawCircle(Pale, r * .3f, c); return@Canvas }
    drawCircle(Sun, r, c)
    if (s == Stroke.TAP) { drawCircle(Ink, r * .32f, c); return@Canvas }
    rotate(when (s) { Stroke.RIGHT -> 0f; Stroke.DOWN -> 90f; Stroke.LEFT -> 180f; else -> 270f }) {
        fun line(ax: Float, ay: Float, bx: Float, by: Float) = drawLine(Ink, c + Offset(ax * r, ay * r), c + Offset(bx * r, by * r), r * .2f, androidx.compose.ui.graphics.StrokeCap.Round)
        line(-.5f, 0f, .5f, 0f); line(.5f, 0f, .12f, -.38f); line(.5f, 0f, .12f, .38f)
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
private fun RowScope.BarButton(icon: Int, text: String, dot: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f, fill = false).widthIn(max = 96.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Cream).clickable(role = Role.Button, onClick = onClick).padding(top = 12.dp, bottom = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box { Icon(painterResource(icon), null, tint = Color.Unspecified); if (dot) Box(Modifier.align(Alignment.TopEnd).offset(6.dp, (-3).dp).size(10.dp).clip(RoundedCornerShape(5.dp)).background(Coral)) }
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
