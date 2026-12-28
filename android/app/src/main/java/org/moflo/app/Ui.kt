package org.moflo.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.LruCache
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.moflo.core.Card
import org.moflo.core.Food
import org.moflo.core.Look
import org.moflo.core.Sheet
import org.moflo.gl.Decor
import org.moflo.gl.Loop
import org.moflo.gl.Portrait
import org.moflo.gl.Show
import org.moflo.gl.Touch

val Ink = Color(0xFF222A5C)
val Cream = Color(0xFFFFFAF0)
val Coral = Color(0xFFFF7D6B)
val Mint = Color(0xFF8EE0CF)
val Sun = Color(0xFFFFD166)
val Pale = Color(0xFFC9D1FF)

val Fredoka = FontFamily(Font(R.font.fredoka_400, FontWeight.Normal), Font(R.font.fredoka_600, FontWeight.SemiBold))

@Composable
fun MofloTheme(content: @Composable () -> Unit) {
    val base = TextStyle(fontFamily = Fredoka, color = Ink)
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Ink, onPrimary = Cream, surface = Cream, onSurface = Ink, background = Cream, onBackground = Ink, secondary = Coral),
        typography = Typography(
            headlineLarge = base.copy(fontSize = 34.sp, lineHeight = 37.sp, fontWeight = FontWeight.SemiBold),
            titleLarge = base.copy(fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.SemiBold),
            bodyLarge = base.copy(fontSize = 18.sp, lineHeight = 24.sp),
            bodyMedium = base.copy(fontSize = 16.sp, lineHeight = 22.sp),
            bodySmall = base.copy(fontSize = 14.sp, lineHeight = 19.sp),
            labelLarge = base.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
        ),
        content = content,
    )
}

/** Une scène OpenGL dans l'interface. `show` ne doit pas changer d'une composition à l'autre. */
@Composable
fun GlView(show: Show, onTouch: (Touch, Double, Double) -> Unit, modifier: Modifier = Modifier, cover: Color = Ink, ready: (Loop) -> Unit = {}) {
    val context = LocalContext.current
    val home = remember { Home.of(context) }
    val view = remember(show) { SurfaceView(context) }
    // Tant que la première image n'est pas prête, une surface est un trou noir : un voile la cache.
    var veiled by remember(show) { mutableStateOf(true) }
    fun shrink() { if (view.width > 0) view.holder.setFixedSize(view.width * 2 / 3, view.height * 2 / 3) }
    val loop = remember(show) {
        val main = Handler(Looper.getMainLooper())
        Loop(context, show, {
            // Trop lent : moins de pixels, l'écran agrandit.
            main.post { if (!home.modest) { home.modest = true; veiled = true; shrink() } }
        }) { main.postDelayed({ veiled = false }, 50) }
    }
    val veil by androidx.compose.animation.core.animateFloatAsState(if (veiled) 1f else 0f, androidx.compose.animation.core.tween(if (veiled) 0 else 260), label = "voile")
    Box(modifier) {
    AndroidView(
        // Android 7 : sans découpe, la surface efface tout ce qui est peint avant elle.
        modifier = Modifier.fillMaxSize().clipToBounds(),
        factory = {
            view.apply {
                if (home.modest) addOnLayoutChangeListener { _, l, t, r, b, ol, ot, orr, ob -> if (r - l != orr - ol || b - t != ob - ot) shrink() }
                holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(h: SurfaceHolder) {}
                    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) = loop.surface(h.surface)
                    override fun surfaceDestroyed(h: SurfaceHolder) = loop.release()
                })
                setOnTouchListener { v, e ->
                    fun send(t: Touch) { val x = e.x.toDouble() / v.width; val y = e.y.toDouble() / v.height; loop.post { onTouch(t, x, y) } }
                    when (e.actionMasked) { MotionEvent.ACTION_DOWN -> send(Touch.DOWN); MotionEvent.ACTION_MOVE -> send(Touch.MOVE); MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> send(Touch.UP) }
                    true
                }
            }
        },
    )
    if (veil > 0f) Box(Modifier.fillMaxSize().background(cover.copy(alpha = veil)))
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(show, owner) {
        val watch = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) loop.visible(true) else if (e == Lifecycle.Event.ON_PAUSE) loop.visible(false) }
        owner.lifecycle.addObserver(watch)
        ready(loop)
        onDispose { owner.lifecycle.removeObserver(watch); loop.quit() }
    }
}

/** Quand la scène monte, le sol continue dessous. */
@Composable
fun BoxScope.Floor(lift: Int) {
    if (lift <= 0) return
    val color = remember { Color(org.moflo.gl.Decor.floor(org.moflo.core.Clock.LOCAL.hour(System.currentTimeMillis())) or (0xFF shl 24)) }
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(with(androidx.compose.ui.platform.LocalDensity.current) { lift.toDp() }).background(color))
}

@Composable
fun RoundIcon(@DrawableRes icon: Int, label: String, modifier: Modifier = Modifier, color: Color = Cream, size: Dp = 52.dp, onClick: () -> Unit) {
    Box(
        modifier.size(size).clip(CircleShape).background(color).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), null, tint = Color.Unspecified) }
}

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, color: Color = Ink, ink: Color = Cream, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = enabled, shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(color, ink), elevation = null) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = ink, textAlign = TextAlign.Center)
    }
}

@Composable
fun Tag(text: String, color: Color, onClick: (() -> Unit)? = null) {
    Box(Modifier.clip(RoundedCornerShape(20.dp)).background(color).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick).heightIn(min = 44.dp) else Modifier).padding(horizontal = 14.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun Bubble(text: String, modifier: Modifier = Modifier, mine: Boolean = false) {
    Text(
        text, style = MaterialTheme.typography.bodyLarge, color = if (mine) Cream else Ink,
        modifier = modifier.clip(if (mine) RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp) else RoundedCornerShape(24.dp)).background(if (mine) Ink else Cream).padding(horizontal = 18.dp, vertical = 12.dp),
    )
}

/**
 * Une parole, posée au-dessus de la tête et qui la suit. La pointe vise
 * toujours la tête, même quand la bulle bute contre un bord.
 */
@Composable
fun HeadBubble(spot: org.moflo.gl.Spot, text: String?, modifier: Modifier = Modifier, lift: Int = 0, above: Int = 72) {
    var last by remember { mutableStateOf("") }
    if (text != null) last = text
    var x by remember { mutableFloatStateOf(spot.x) }
    var y by remember { mutableFloatStateOf(spot.y) }
    val shown by androidx.compose.animation.core.animateFloatAsState(if (text != null) 1f else 0f, if (text != null) androidx.compose.animation.core.spring(.6f, 500f) else androidx.compose.animation.core.tween(180), label = "bulle")
    val visible = text != null || shown > .01f
    LaunchedEffect(visible) { while (visible) androidx.compose.runtime.withFrameNanos { x = spot.x; y = spot.y } }
    if (!visible) return
    val top = WindowInsets.safeDrawing.getTop(androidx.compose.ui.platform.LocalDensity.current)
    androidx.compose.ui.layout.Layout(
        content = {
            Bubble(last, Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
            androidx.compose.foundation.Canvas(Modifier.size(24.dp, 14.dp)) {
                drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); quadraticTo(size.width * .6f, size.height * .4f, size.width * .5f, size.height); quadraticTo(size.width * .4f, size.height * .4f, 0f, 0f) }, Cream)
            }
        },
        modifier = modifier.fillMaxSize(),
    ) { parts, limits ->
        val w = limits.maxWidth; val h = limits.maxHeight; val edge = 14.dp.roundToPx()
        val bubble = parts[0].measure(androidx.compose.ui.unit.Constraints(maxWidth = minOf((if (last.length > 60) 380 else 290).dp.roundToPx(), w - 2 * edge)))
        val tail = parts[1].measure(androidx.compose.ui.unit.Constraints())
        layout(w, h) {
            val hx = (x * w).toInt(); val hy = (y * h).toInt() - lift - 4.dp.roundToPx()
            val by = (hy - tail.height - bubble.height).coerceAtLeast(top + above.dp.roundToPx())
            val bx = (hx - bubble.width / 2).coerceIn(edge, w - edge - bubble.width)
            val tx = (hx - tail.width / 2).coerceIn(bx + 18.dp.roundToPx(), maxOf(bx + 18.dp.roundToPx(), bx + bubble.width - 18.dp.roundToPx() - tail.width))
            // Elle sort de la tête : tout grandit depuis la pointe.
            fun grow(px: Int, py: Int): androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = { scaleX = .5f + .5f * shown; scaleY = .5f + .5f * shown; alpha = shown.coerceIn(0f, 1f); transformOrigin = androidx.compose.ui.graphics.TransformOrigin((hx - px) / size.width, (by + bubble.height + tail.height - py) / size.height) }
            bubble.placeWithLayer(bx, by, layerBlock = grow(bx, by))
            tail.placeWithLayer(tx, by + bubble.height - 1, layerBlock = grow(tx, by + bubble.height - 1))
        }
    }
}

// ---- Portraits : dessinés hors écran, gardés en mémoire ----

private val portraits = LruCache<String, Bitmap>(24)
private val drawing = java.util.concurrent.Executors.newSingleThreadExecutor()

@Composable
fun Portrait(card: Card, size: Dp, label: String?, modifier: Modifier = Modifier, look: Look = Look.NEUTRAL, sheet: Sheet = card.sheet) {
    val context = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }.coerceAtMost(720)
    val key = "$sheet/${card.age}/${card.worn}/$px/$look"
    var image by remember(key) { mutableStateOf<ImageBitmap?>(portraits.get(key)?.asImageBitmap()) }
    LaunchedEffect(key) {
        if (image == null) image = withContext(Dispatchers.Default) {
            drawing.submit<Bitmap?> { Loop.picture(context, px, px, Portrait(card, look, sheet)) }.get()?.also { portraits.put(key, it) }?.asImageBitmap()
        }
    }
    Box(modifier.size(size)) { image?.let { Image(it, label, Modifier.fillMaxSize()) } }
}

@Composable
fun FoodIcon(food: Food, size: Dp) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val image = remember(food, px) { Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.scale(px / 100f, px / 100f); Decor.food(c, food) }.asImageBitmap() }
    Image(image, null, Modifier.size(size))
}

@Composable
fun GiftIcon(gift: org.moflo.core.Gift, size: Dp) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val image = remember(gift, px) { Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.scale(px / 100f, px / 100f); Decor.gift(c, gift) }.asImageBitmap() }
    Image(image, null, Modifier.size(size))
}

/** Une vignette des histoires ou des visiteurs. [veiled] : seulement son ombre, pas encore rencontré. */
@Composable
fun TaleIcon(cell: Int, size: Dp, veiled: Boolean = false) {
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val image = remember(cell, px) { Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { val c = Canvas(it); c.scale(px / 100f, px / 100f); Decor.tale(c, cell) }.asImageBitmap() }
    Image(image, null, Modifier.size(size), alpha = if (veiled) .22f else 1f, colorFilter = if (veiled) androidx.compose.ui.graphics.ColorFilter.tint(Ink) else null)
}

/** Le ronronnement : une vibration très douce, tant que la main caresse. */
class Purring(context: Context) {
    @Suppress("DEPRECATION")
    private val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private var on = false

    /** Une petite secousse nette : on l'a prise en main, on a tapé dans sa patte. */
    fun tap() {
        val v = v?.takeIf { it.hasVibrator() } ?: return
        on = false
        try { if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(22, VibrationEffect.DEFAULT_AMPLITUDE)) else @Suppress("DEPRECATION") v.vibrate(22) } catch (_: RuntimeException) {}
    }

    fun set(want: Boolean) {
        if (want == on) return
        on = want
        val v = v?.takeIf { it.hasVibrator() } ?: return
        try {
            if (!want) v.cancel()
            else if (Build.VERSION.SDK_INT >= 26 && v.hasAmplitudeControl()) v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 14, 30), intArrayOf(0, 45, 0), 0))
            else @Suppress("DEPRECATION") v.vibrate(longArrayOf(0, 7, 55), 0)
        } catch (_: RuntimeException) {}
    }
}
