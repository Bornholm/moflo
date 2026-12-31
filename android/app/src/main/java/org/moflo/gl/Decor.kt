package org.moflo.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import org.moflo.core.Almanac
import org.moflo.core.Caller
import org.moflo.core.Chapter
import org.moflo.core.Clock
import org.moflo.core.Drawing
import org.moflo.core.Food
import org.moflo.core.Gift
import org.moflo.core.Plant
import org.moflo.core.Puff
import org.moflo.core.Season
import org.moflo.core.Tale
import org.moflo.core.Topic
import org.moflo.core.Trace
import org.moflo.core.Weather
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Où poser les choses à l'écran, quelle que soit sa forme. */
class Frame(
    val w: Int, val h: Int,
    /** Pixels par unité de créature. */
    val unit: Float = min(w / 3.5f, h / 5.6f),
    private val cx: Float = w / 2f, private val front: Float = .775f, private val rise: Float = .115f,
) {
    fun x(x: Double) = cx + (x * unit * 1.02).toFloat()
    fun ground(depth: Double) = h * (front - rise * depth.toFloat())
    fun scale(depth: Double) = (1 - .26 * depth).toFloat()

    companion object {
        /** Petite image du widget : la créature occupe presque toute la hauteur, à gauche. */
        fun card(w: Int, h: Int) = if (tall(w, h)) Frame(w, h, min(w / 3f, h / 3.9f), w / 2f, .9f, .0f) else Frame(w, h, h / 3.15f, h * .5f, .9f, .0f)

        /** Plus haut que large : le texte passe au-dessus de la créature. */
        fun tall(w: Int, h: Int) = h > w * .75f
    }
}

/** Ce qu'on voit dehors. */
data class Outside(val season: Season?, val weather: Weather) {
    companion object { fun at(t: Long) = org.moflo.app.Debug.outside ?: Outside(Almanac.season(t, Clock.LOCAL), Almanac.weather(t, Clock.LOCAL)) }
}

/** Le décor, peint une fois dans une image puis affiché d'un bloc. */
object Decor {
    private const val INK = 0x222A5C
    private const val CREAM = 0xFFFAF0
    private const val CORAL = 0xFF7D6B
    private const val MINT = 0x8EE0CF
    private const val SUN = 0xFFD166
    private const val PALE = 0xC9D1FF

    internal class Pen(val c: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        fun box(l: Float, t: Float, r: Float, b: Float, rgb: Int, radius: Float = 0f) { p.color = solid(rgb); if (radius > 0) c.drawRoundRect(RectF(l, t, r, b), radius, radius, p) else c.drawRect(l, t, r, b, p) }
        fun disc(x: Float, y: Float, r: Float, rgb: Int, ry: Float = r) { p.color = solid(rgb); c.drawOval(RectF(x - r, y - ry, x + r, y + ry), p) }
        fun poly(rgb: Int, vararg v: Float) { p.color = solid(rgb); c.drawPath(Path().apply { for (i in v.indices step 2) if (i == 0) moveTo(v[0], v[1]) else lineTo(v[i], v[i + 1]); close() }, p) }
        fun line(rgb: Int, w: Float, vararg v: Float) { p.color = solid(rgb); p.style = Paint.Style.STROKE; p.strokeWidth = w; c.drawPath(Path().apply { for (i in v.indices step 2) if (i == 0) moveTo(v[0], v[1]) else lineTo(v[i], v[i + 1]) }, p); p.style = Paint.Style.FILL }
        fun arc(rgb: Int, w: Float, x: Float, y: Float, r: Float, from: Float, sweep: Float) { p.color = solid(rgb); p.style = Paint.Style.STROKE; p.strokeWidth = w; c.drawArc(RectF(x - r, y - r, x + r, y + r), from, sweep, false, p); p.style = Paint.Style.FILL }
    }

    /** Ciel et lumière selon l'heure : matin, jour, soir, nuit, avec des passages progressifs. */
    /** La couleur du sol à cette heure, pour prolonger la chambre sous la scène. */
    fun floor(hour: Double) = Light(hour).floor

    /** Son lit, au fond à gauche. Et la lampe, au bout de son fil : centre et rayon, en pixels. */
    const val BED_X = -.72
    const val BED_DEPTH = .62
    fun lamp(f: Frame): Triple<Float, Float, Float> { val (u, base) = furniture(f); return Triple(f.w / 2f - 11 * u, base - 392 * u, 24 * u) }
    /** L'échelle des meubles et le bas du mur. */
    private fun furniture(f: Frame): Pair<Float, Float> { val base = f.h * .632f; return min(f.unit / 111f, (base - f.h * .2f) / 442f) to base }

    /** Fait-il assez noir dehors pour allumer ? */
    fun dusk(hour: Double) = hour >= 19 || hour < 7

    /** [lamp] : allumée, éteinte, ou nulle quand la question ne se pose pas. */
    internal class Light(private val hour: Double, private val lamp: Boolean? = null) {
        private val keys = listOf(0.0 to 0, 5.5 to 0, 7.5 to 1, 10.0 to 2, 17.0 to 2, 19.5 to 3, 21.5 to 0, 24.0 to 0)
        private val i = keys.indexOfLast { it.first <= hour }.coerceIn(0, keys.size - 2)
        private val t = ((hour - keys[i].first) / (keys[i + 1].first - keys[i].first)).coerceIn(.0, 1.0)
        private fun of(vararg c: Int) = blend(c[keys[i].second], c[keys[i + 1].second], t)
        /** Dedans : la lampe réchauffe la pièce, le noir la bleuit. */
        private fun inside(vararg c: Int) = of(*c).let { if (lamp == null || !dusk(hour)) it else if (lamp) blend(it, 0x8E6FB0, .28) else blend(it, 0x0B1030, .5) }
        val sky = of(0x1B2250, 0xFFD9B8, 0x9FDCF5, 0xFFB59A)
        val wall = inside(0x2C3778, 0x6275D9, 0x6478E0, 0x5B6FD6)
        val floor = inside(0x1F2860, 0x4353AD, 0x4757B5, 0x3C4AA3)
        val rug = inside(0xB88A4A, 0xFFD166, 0xFFD166, 0xFFC95C)
        val rugIn = inside(0xA3763C, 0xFFC048, 0xFFC048, 0xFFB740)
        val orb = 0xFFF1C9
        val hills = of(0x3A2F6B, 0x9C74B8, 0x6CC3A0, 0x8A5FA8)
        val dim = of(1, 0, 0, 0) and 0xFF
        /** Dehors, la nuit bleuit tout ; la lampe n'y peut rien. */
        fun out(rgb: Int) = blend(rgb, 0x1B2250, .55 * stars)
        /** Les collines au fil des saisons ; sans saison, elles restent comme avant. */
        fun land(s: Season?) = when (s) { Season.WINTER -> out(0xE9F0FF); Season.AUTUMN -> out(0xD98B4A); Season.SPRING -> out(0x8FD08A); else -> hills }
        val stars = when { keys[i].second == 0 && keys[i + 1].second == 0 -> 1.0; keys[i + 1].second == 0 -> t; keys[i].second == 0 -> 1 - t; else -> .0 }
        /** Course du soleil ou de la lune, de 0 à 1. */
        val course = if (hour in 6.5..20.5) (hour - 6.5) / 14 else ((hour + 24 - 20.5) % 24) / 10
        fun shade(rgb: Int) = when { lamp == false && dusk(hour) -> blend(rgb, 0x0B1030, .62); lamp == true && dusk(hour) -> blend(rgb, 0x6A4A7A, .16); stars > 0 -> blend(rgb, 0x1B2250, .38 * stars); else -> rgb }
    }

    internal fun canvas(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565).let { it to Pen(Canvas(it)) }

    fun room(f: Frame, hour: Double, topics: List<Topic>, treasures: List<Gift> = emptyList(), drawings: List<Drawing> = emptyList(), lamp: Boolean = false, leaves: Int = 0, bloom: Int = 0, bed: Boolean = true, hut: Int = 0, bottle: Int = 0, outside: Outside = Outside.at(System.currentTimeMillis()), dried: Plant? = null): Bitmap {
        val (bmp, d) = canvas(f.w, f.h)
        val l = Light(hour, lamp)
        val rug = f.unit / 111f
        val w = f.w.toFloat(); val h = f.h.toFloat()
        val base = h * .632f
        d.box(0f, 0f, w, h, l.wall)
        d.box(0f, base, w, h, l.floor)
        // Sur un écran court, les meubles rapetissent pour rester sous le nom et la bulle.
        val u = furniture(f).first
        // Avec les saisons de sa vie, la chambre change aussi : des étoiles au mur, d'abord.
        if (bloom >= 4) for ((a, b) in listOf(.08f to .16f, .2f to .24f, .36f to .13f, .52f to .2f, .66f to .11f, .8f to .17f, .93f to .12f, .12f to .34f, .46f to .29f)) { val k = 5 * rug; val sx = w * a; val sy = h * b; d.poly(blend(l.wall, 0xFFE9A8, if (lamp) .5 else .75), sx, sy - k * 1.6f, sx + k * .5f, sy - k * .5f, sx + k * 1.6f, sy, sx + k * .5f, sy + k * .5f, sx, sy + k * 1.6f, sx - k * .5f, sy + k * .5f, sx - k * 1.6f, sy, sx - k * .5f, sy - k * .5f) }
        val (lx, ly, lr) = lamp(f)
        if (lamp) for ((k, a) in listOf(6.2f to .07, 4.4f to .1, 2.8f to .16)) d.disc(lx, ly + lr * .4f, lr * k, blend(l.wall, 0xFFD98A, a))
        d.box(0f, base - 9 * u, w, base + 3 * u, l.shade(CREAM))
        // Fenêtre à droite, étagère à gauche, à la même hauteur au-dessus du sol.
        val cx = w / 2
        fun x(v: Float) = cx + (v - 195) * u
        fun y(v: Float) = base - (548 - v) * u
        fun arch(l0: Float, t0: Float, r0: Float, b0: Float, rgb: Int) { d.box(x(l0), y(t0 + (r0 - l0) / 2), x(r0), y(b0), rgb); d.disc(x((l0 + r0) / 2), y(t0 + (r0 - l0) / 2), (r0 - l0) / 2 * u, rgb) }
        arch(206f, 106f, 350f, 262f, l.shade(CREAM))
        d.c.save()
        d.c.clipPath(Path().apply { addArc(RectF(x(216f), y(116f), x(340f), y(240f)), 180f, 180f); lineTo(x(340f), y(252f)); lineTo(x(216f), y(252f)); close() })
        val sky = if (outside.weather == Weather.CLEAR) l.sky else blend(l.sky, 0x8C97B8, .5)
        d.box(x(216f), y(116f), x(340f), y(252f), sky)
        if (l.stars > .3 && outside.weather == Weather.CLEAR) for ((a, b) in listOf(232f to 150f, 262f to 190f, 318f to 142f, 330f to 210f, 290f to 168f, 250f to 132f, 305f to 224f)) d.disc(x(a), y(b), 2 * u, blend(l.sky, 0xFFFFFF, l.stars))
        val a = PI * (1 - l.course)
        d.disc(x(278f + (cos(a) * 58).toFloat()), y(226f - (sin(a) * 84).toFloat()), 17 * u, if (outside.weather == Weather.CLEAR) l.orb else blend(sky, l.orb, .35))
        if (outside.weather != Weather.CLEAR) for ((a, b, r) in listOf(Triple(236f, 134f, 20f), Triple(262f, 126f, 24f), Triple(296f, 136f, 22f), Triple(328f, 128f, 22f))) d.disc(x(a), y(b), r * u, blend(sky, 0xFFFFFF, .3), r * .62f * u)
        d.p.color = solid(l.land(outside.season))
        d.c.drawPath(Path().apply { moveTo(x(216f), y(252f)); lineTo(x(216f), y(234f)); quadTo(x(246f), y(208f), x(278f), y(228f)); quadTo(x(310f), y(246f), x(340f), y(220f)); lineTo(x(340f), y(252f)); close() }, d.p)
        tree(d, x(318f), y(236f), .5f * u, outside.season) { l.out(it) }
        d.c.restore()
        d.box(x(275f), y(116f), x(281f), y(252f), l.shade(CREAM)); d.box(x(216f), y(184f), x(340f), y(190f), l.shade(CREAM))
        d.box(x(196f), y(258f), x(360f), y(272f), l.shade(CREAM), 4 * u)
        // Ses trouvailles s'alignent sur le rebord de la fenêtre.
        treasures.takeLast(5).forEachIndexed { i, g -> d.c.save(); d.c.translate(x(202f + i * 31f), y(229f)); d.c.scale(30 * u / 100, 30 * u / 100); gift(d.c, g); d.c.restore() }

        // Une guirlande de fanions, puis des rideaux.
        if (bloom >= 1) { val tones = listOf(CORAL, SUN, MINT, CREAM); for (i in 0..11) { val a = x(14f + i * 13.4f); val b = y(286f) + sin(i / 11f * PI).toFloat() * 14 * u; d.poly(l.shade(tones[i % 4]), a, b, a + 11 * u, b, a + 5.5f * u, b + 14 * u) } }
        if (bloom >= 3) for (k in listOf(-1, 1)) { val e = 278f + k * 78f; d.poly(l.shade(CORAL), x(e), y(100f), x(e - k * 34f), y(100f), x(e - k * 22f), y(170f), x(e - k * 6f), y(196f), x(e - k * 14f), y(262f), x(e + k * 3f), y(262f)); d.poly(l.shade(0xE8576B), x(e), y(100f), x(e - k * 12f), y(100f), x(e - k * 5f), y(196f), x(e + k * 3f), y(262f)) }

        // La lampe pend au bout de son fil.
        d.box(lx - 1.2f * u, 0f, lx + 1.2f * u, ly - lr * .6f, l.shade(CREAM))
        d.disc(lx, ly + lr * .42f, lr * .42f, if (lamp) 0xFFF3C4 else l.shade(PALE))
        d.poly(if (lamp) 0xFFB35C else l.shade(CORAL), lx - lr * .35f, ly - lr * .7f, lx + lr * .35f, ly - lr * .7f, lx + lr, ly + lr * .4f, lx - lr, ly + lr * .4f)

        d.box(x(26f), y(250f), x(166f), y(260f), l.shade(SUN), 3 * u)
        // Vos dessins : le dernier au-dessus de l'étagère, bien en vue ; l'autre sous la fenêtre.
        drawings.takeLast(2).reversed().forEachIndexed { i, art ->
            val left = if (i == 0) 36f else 262f; val high = if (i == 0) 102f else 290f; val turn = if (i == 0) -3f else 2.5f
            d.c.save(); d.c.translate(x(left), y(high)); d.c.scale(u, u); d.c.rotate(turn, 56f, 42f)
            d.box(-4f, -4f, 112f, 85f, l.shade(CREAM), 2f)
            d.c.save(); d.c.scale(.108f, .108f); for (t in art.traces) trace(d.c, t, l::shade); d.c.restore()
            d.disc(54f, 0f, 4.5f, l.shade(CORAL)); d.c.restore()
        }
        // Les objets arrivent avec les sujets dont on lui parle : une chambre vide au début, à son image ensuite.
        val frames = if (drawings.isEmpty()) 124f else 292f
        val slots = listOf(Triple(30f, 200f, 46f), Triple(76f, 200f, 46f), Triple(120f, 200f, 46f), Triple(30f, frames, 52f), Triple(96f, frames, 52f), Triple(6f, 478f, 66f))
        topics.take(slots.size).forEachIndexed { i, t ->
            val (sx, sy, size) = slots[i]
            if (i in 3..4) d.box(x(sx - 5), y(sy - 5), x(sx + size + 5), y(sy + size + 5), l.shade(CREAM), 4 * u)
            d.c.save(); d.c.translate(x(sx), y(sy)); d.c.scale(size * u / 100, size * u / 100)
            thing(d, t, l::shade)
            d.c.restore()
        }
        if (hut > 0) hut(d, x(192f), y(436f), 1.16f * u, hut, l::shade)
        if (bottle >= Tale.CHAPTERS) compass(d, x(170f), y(328f), .76f * u, l::shade)
        plant(d, x(312f), y(552f), 72 * u, leaves, l::shade)
        // Sa dernière fleur du jardin sèche, tête en bas, sous l'étagère.
        dried?.let { d.line(l.shade(CREAM), 1.6f * u, x(158f), y(259f), x(158f), y(270f)); d.c.save(); d.c.translate(x(158f), y(294f)); d.c.rotate(180f); d.c.scale(.5f * u, .5f * u); d.c.translate(-50f, -50f); Flora.plant(d, it, Plant.RIPE) { c -> l.shade(blend(c, 0xC9A27A, .25)) }; d.c.restore() }
        val gy = f.ground(.32)
        d.disc(cx, gy + 6 * rug, 172 * rug, l.rug, 50 * rug); d.disc(cx, gy + 4 * rug, 138 * rug, l.rugIn, 37 * rug)
        if (bloom >= 2) for (i in 0 until 14) { val a = i * 2 * PI / 14; d.disc(cx + (cos(a) * 155).toFloat() * rug, gy + 5 * rug + (sin(a) * 43).toFloat() * rug, 7 * rug, l.shade(if (i % 2 == 0) CORAL else CREAM), 4 * rug) }
        // La croix de la carte, tant qu'on n'a pas creusé.
        if (bottle == Tale.CHAPTERS - 1) { val (px, py, r) = cross(f); d.line(l.shade(CORAL), r * .34f, px - r, py - r * .42f, px + r, py + r * .42f); d.line(l.shade(CORAL), r * .34f, px - r, py + r * .42f, px + r, py - r * .42f) }
        // Son lit : un panier moelleux, posé devant le mur.
        if (!bed) return bmp
        val bx = f.x(BED_X); val by = f.ground(BED_DEPTH)
        d.disc(bx, by + 10 * rug, 90 * rug, blend(l.floor, 0x0B1030, .3), 33 * rug)
        d.disc(bx, by, 88 * rug, l.shade(0xC98A4B), 34 * rug); d.disc(bx, by - 5 * rug, 84 * rug, l.shade(0xE8B777), 30 * rug); d.disc(bx, by - 3 * rug, 70 * rug, l.shade(0x8ECDF2), 23 * rug)
        d.disc(bx - 34 * rug, by - 14 * rug, 33 * rug, l.shade(CREAM), 13 * rug)
        return bmp
    }

    /** L'arbre du dehors, son pied en ([x], [y]) : en fleurs, vert, roux, puis nu sous la neige. */
    internal fun tree(d: Pen, x: Float, y: Float, k: Float, season: Season?, s: (Int) -> Int) {
        d.c.save(); d.c.translate(x, y); d.c.scale(k, k)
        val wood = s(0x7A5240)
        d.poly(wood, -6f, 4f, -3f, -44f, 3f, -44f, 7f, 4f); d.line(wood, 4f, 0f, -26f, 16f, -46f); d.line(wood, 4f, 0f, -32f, -15f, -52f)
        if (season == Season.WINTER) {
            d.line(wood, 3f, 0f, -44f, 2f, -66f); d.line(wood, 2.4f, 16f, -46f, 26f, -52f); d.line(wood, 2.4f, 16f, -46f, 18f, -60f); d.line(wood, 2.4f, -15f, -52f, -25f, -56f); d.line(wood, 2.4f, -15f, -52f, -14f, -66f)
            for ((a, b) in listOf(16f to -48f, 26f to -54f, -15f to -54f, -25f to -58f, 2f to -68f)) d.disc(a, b, 4.5f, s(0xFFFFFF), 2.6f); d.disc(0f, 4f, 15f, s(0xFFFFFF), 4f)
        } else {
            val (a, b, c) = when (season) { Season.SPRING -> Triple(0xFFB9CC, 0xFFD5DF, 0xFFFFFF); Season.AUTUMN -> Triple(0xE8792F, 0xFFB03B, 0xE8576B); else -> Triple(0x3F9C78, 0x5DB88F, 0x7FD0A6) }
            d.disc(0f, -58f, 27f, s(a), 25f); d.disc(-17f, -50f, 17f, s(a)); d.disc(18f, -48f, 17f, s(a)); d.disc(-6f, -65f, 17f, s(b), 14f); d.disc(-19f, -53f, 9f, s(b))
            for ((m, n) in listOf(10f to -70f, 21f to -51f, -3f to -48f, -13f to -67f)) d.disc(m, n, 3.4f, s(c))
        }
        d.c.restore()
    }

    /** Sa plante, de la graine à la fleur, dans un carré de [size] posé en ([x], [y]) par son bas à gauche. */
    private fun plant(d: Pen, x: Float, y: Float, size: Float, leaves: Int, s: (Int) -> Int) {
        d.c.save(); d.c.translate(x, y - size); d.c.scale(size / 100, size / 100)
        d.poly(s(CORAL), 26f, 62f, 74f, 62f, 66f, 100f, 34f, 100f); d.poly(s(0xE8576B), 58f, 62f, 74f, 62f, 66f, 100f, 56f, 100f); d.box(22f, 56f, 78f, 66f, s(0xFF9D8C), 3f); d.disc(50f, 57f, 22f, s(0x7A4E2B), 4f)
        val green = s(0x4FA884); val light = s(0x6CC3A0)
        if (leaves == 1) { d.line(green, 5f, 50f, 56f, 50f, 40f); d.poly(light, 50f, 42f, 36f, 36f, 40f, 28f); d.poly(green, 50f, 42f, 64f, 34f, 58f, 27f) }
        if (leaves >= 2) { val top = if (leaves == 2) 14f else -6f; d.line(green, 5f, 50f, 56f, 50f, top); d.poly(light, 50f, 46f, 18f, 38f, 24f, 18f, 44f, 26f); d.poly(green, 50f, 40f, 82f, 30f, 76f, 10f, 56f, 20f); d.poly(green, 50f, 26f, 28f, 14f, 34f, 0f, 48f, 8f) }
        if (leaves == 3) d.poly(s(0xFF9FAE), 50f, -22f, 60f, -8f, 50f, 2f, 40f, -8f)
        if (leaves >= 4) { for (i in 0 until 6) { val a = i * PI / 3; d.disc(50f + (cos(a) * 15).toFloat(), -12f + (sin(a) * 15).toFloat(), 10f, s(if (i % 2 == 0) 0xFF9FAE else 0xFFB9C4)) }; d.disc(50f, -12f, 9f, s(SUN)) }
        d.c.restore()
    }

    /** La cabane, à mesure qu'elle se construit, dans un carré de 100. */
    private fun hut(d: Pen, x: Float, y: Float, k: Float, level: Int, s: (Int) -> Int) {
        d.c.save(); d.c.translate(x, y); d.c.scale(k, k)
        val wood = s(0xC98A4B); val pale = s(0xE8B777); val dark = s(0x8A5A44)
        if (level >= 2) {
            d.box(14f, 38f, 86f, 94f, pale); for (i in 0..3) d.line(wood, 2f, 14f, 48f + i * 12, 86f, 48f + i * 12)
            d.box(11f, 34f, 20f, 94f, wood, 2f); d.box(80f, 34f, 89f, 94f, wood, 2f)
            d.disc(50f, 68f, 18f, s(0x4A3040)); d.box(32f, 68f, 68f, 94f, s(0x4A3040))
        }
        if (level >= 3) { d.poly(s(CORAL), 2f, 42f, 50f, 8f, 98f, 42f); d.poly(s(0xE8576B), 50f, 8f, 98f, 42f, 60f, 42f); d.line(dark, 4f, 2f, 42f, 50f, 8f, 98f, 42f) }
        if (level >= 4) { d.line(dark, 3.5f, 50f, 9f, 50f, -16f); d.poly(s(SUN), 51f, -16f, 76f, -9f, 51f, -1f); d.poly(s(CREAM), 50f, 18f, 53.5f, 25f, 61f, 26f, 55.5f, 31f, 57f, 38f, 50f, 34.5f, 43f, 38f, 44.5f, 31f, 39f, 26f, 46.5f, 25f) }
        d.box(6f, 92f, 94f, 100f, wood, 2f); d.line(dark, 2f, 34f, 92f, 34f, 100f); d.line(dark, 2f, 66f, 92f, 66f, 100f)
        d.c.restore()
    }
    /** Le bas de sa porte : où toucher la cabane. */
    fun hut(f: Frame): Triple<Float, Float, Float> { val (u, base) = furniture(f); return Triple(f.w / 2f + 55 * u, base - 46 * u, 46 * u) }

    /** La carte recollée, au mur, et la boussole pendue dessous : son aiguille est un cœur, tournée vers toi. */
    private fun compass(d: Pen, x: Float, y: Float, k: Float, s: (Int) -> Int) {
        d.c.save(); d.c.translate(x, y); d.c.scale(k, k)
        d.poly(s(0xFFE3A1), 0f, 2f, 28f, 0f, 56f, 4f, 90f, 0f, 88f, 58f, 58f, 62f, 30f, 57f, 2f, 61f); d.line(s(0xE5B53F), 2f, 45f, 4f, 43f, 26f, 47f, 38f, 44f, 60f)
        for ((a, b) in listOf(12f to 44f, 22f to 36f, 33f to 38f, 52f to 28f, 62f to 26f)) d.disc(a, b, 2.6f, s(INK)); d.line(s(CORAL), 4f, 68f, 14f, 80f, 26f); d.line(s(CORAL), 4f, 68f, 26f, 80f, 14f)
        d.line(s(CREAM), 2f, 45f, 60f, 45f, 74f); d.disc(45f, 92f, 20f, s(0xE5B53F)); d.disc(45f, 92f, 15.5f, s(CREAM))
        d.poly(s(CORAL), 45f, 104f, 38f, 94f, 40f, 88f, 45f, 91f, 50f, 88f, 52f, 94f); d.disc(45f, 83f, 2.2f, s(INK))
        d.c.restore()
    }

    // ---- Où se passent les histoires et les visites, en pixels : milieu et rayon ----

    /** Sous le rebord de la fenêtre. */
    fun cocoon(f: Frame): Triple<Float, Float, Float> { val (u, base) = furniture(f); return Triple(f.w / 2f + 42 * u, base - 252 * u, 29 * u) }
    fun bottle(f: Frame) = Triple(f.x(BOTTLE_X), f.ground(BOTTLE_DEPTH) - f.unit * .27f, f.unit * .33f)
    const val BOTTLE_X = 1.28
    const val BOTTLE_DEPTH = .45
    fun cross(f: Frame) = Triple(f.x(CROSS_X), f.ground(.03), f.unit * .2f)
    const val CROSS_X = -1.1
    /** Le rebord de la fenêtre : ses deux bouts et son dessus. */
    fun sill(f: Frame): Triple<Float, Float, Float> { val (u, base) = furniture(f); return Triple(f.w / 2f + 8 * u, f.w / 2f + 160 * u, base - 290 * u) }
    /** Le ciel par la fenêtre : milieu en haut, et demi-largeur. */
    fun sky(f: Frame): Triple<Float, Float, Float> { val (u, base) = furniture(f); return Triple(f.w / 2f + 83 * u, base - 352 * u, 50 * u) }

    /** Où toucher la plante. */
    fun pot(f: Frame): Triple<Float, Float, Float> { val (u, base) = furniture(f); return Triple(f.w / 2f + 153 * u, base - 30 * u, 44 * u) }

    /** Le coin dessin : la chambre sans ses meubles, pour ne pas distraire de la feuille. */
    fun corner(f: Frame, hour: Double): Bitmap {
        val (bmp, d) = canvas(f.w, f.h); val l = Light(hour); val u = f.unit / 111f; val w = f.w.toFloat(); val base = f.h * .632f
        d.box(0f, 0f, w, base, l.wall); d.box(0f, base, w, f.h.toFloat(), l.floor); d.box(0f, base - 9 * u, w, base + 3 * u, l.shade(CREAM))
        d.disc(f.x(.0), f.ground(.32) + 6 * u, 172 * u, l.rug, 50 * u); d.disc(f.x(.0), f.ground(.32) + 4 * u, 138 * u, l.rugIn, 37 * u)
        return bmp
    }

    /** Un trait de crayon, adouci, sur une feuille de 1000 sur 750. */
    fun trace(c: Canvas, t: Trace, shade: (Int) -> Int = { it }) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = t.width.toFloat(); color = solid(shade(t.color)) }
        if (t.size == 0) return
        if (t.dot) { p.style = Paint.Style.FILL; c.drawCircle(t.x(0).toFloat(), t.y(0).toFloat(), t.width / 2f, p); return }
        c.drawPath(Path().apply {
            moveTo(t.x(0).toFloat(), t.y(0).toFloat())
            for (i in 1 until t.size) quadTo(t.x(i - 1).toFloat(), t.y(i - 1).toFloat(), (t.x(i - 1) + t.x(i)) / 2f, (t.y(i - 1) + t.y(i)) / 2f)
            lineTo(t.x(t.size - 1).toFloat(), t.y(t.size - 1).toFloat())
        }, p)
    }

    /** La feuille entière. */
    fun sheet(d: Drawing, w: Int): Bitmap = Bitmap.createBitmap(w, w * Drawing.H / Drawing.W, Bitmap.Config.ARGB_8888).also { b ->
        b.eraseColor(solid(0xFFFFFF)); val c = Canvas(b); c.scale(w / 1000f, w / 1000f); d.traces.forEach { trace(c, it) }
    }

    /** L'objet d'un sujet, dans un carré de 100, posé sur sa base. */
    private fun thing(d: Pen, t: Topic, s: (Int) -> Int) {
        val ink = s(INK); val cream = s(CREAM); val coral = s(CORAL); val mint = s(MINT); val sun = s(SUN); val pale = s(PALE)
        when (t) {
            Topic.MUSIC -> { d.disc(46f, 68f, 30f, coral); d.disc(46f, 40f, 22f, coral); d.disc(46f, 62f, 9f, ink); d.line(ink, 9f, 50f, 44f, 80f, 2f); d.line(cream, 2.5f, 47f, 76f, 78f, 6f) }
            Topic.SPORT -> { d.disc(50f, 62f, 38f, cream); d.poly(ink, 50f, 44f, 67f, 56f, 60f, 76f, 40f, 76f, 33f, 56f); d.line(ink, 4f, 50f, 44f, 50f, 26f); d.line(ink, 4f, 67f, 56f, 86f, 52f); d.line(ink, 4f, 33f, 56f, 14f, 52f); d.line(ink, 4f, 60f, 76f, 70f, 92f); d.line(ink, 4f, 40f, 76f, 30f, 92f) }
            Topic.GAMES -> { d.box(6f, 44f, 94f, 96f, pale, 24f); d.box(22f, 62f, 44f, 70f, ink); d.box(29f, 55f, 37f, 77f, ink); d.disc(66f, 72f, 6f, coral); d.disc(80f, 60f, 6f, sun) }
            Topic.ANIMALS -> { d.disc(50f, 72f, 26f, coral, 22f); for ((a, b) in listOf(18f to 48f, 38f to 28f, 62f to 28f, 82f to 48f)) d.disc(a, b, 11f, coral, 14f) }
            Topic.ART -> { d.box(4f, 6f, 96f, 94f, cream); d.poly(mint, 10f, 88f, 36f, 44f, 56f, 68f, 72f, 52f, 90f, 88f); d.disc(68f, 28f, 11f, coral) }
            Topic.SPACE -> { d.poly(cream, 50f, 4f, 68f, 36f, 66f, 76f, 34f, 76f, 32f, 36f); d.poly(coral, 34f, 56f, 16f, 86f, 36f, 78f); d.poly(coral, 66f, 56f, 84f, 86f, 64f, 78f); d.disc(50f, 42f, 9f, ink); d.poly(sun, 40f, 78f, 60f, 78f, 50f, 98f) }
            Topic.FOOD -> { d.poly(sun, 8f, 24f, 92f, 24f, 50f, 98f); d.box(4f, 14f, 96f, 30f, coral, 8f); d.disc(40f, 46f, 7f, coral); d.disc(60f, 52f, 7f, coral); d.disc(50f, 70f, 6f, coral) }
            Topic.SCHOOL -> { d.box(18f, 24f, 82f, 98f, coral, 18f); d.box(28f, 58f, 72f, 88f, sun, 6f); d.arc(ink, 6f, 50f, 24f, 14f, 180f, 180f); d.line(ink, 4f, 28f, 68f, 72f, 68f) }
            Topic.SCREEN -> { d.box(6f, 36f, 94f, 96f, ink, 6f); d.poly(cream, 6f, 34f, 88f, 12f, 92f, 24f, 10f, 46f); d.poly(coral, 24f, 30f, 38f, 26f, 48f, 35f, 34f, 39f); d.poly(coral, 58f, 21f, 72f, 17f, 82f, 26f, 68f, 30f); d.poly(sun, 42f, 56f, 66f, 69f, 42f, 82f) }
            Topic.BOOKS -> { d.box(12f, 26f, 32f, 98f, coral, 3f); d.box(34f, 14f, 54f, 98f, cream, 3f); d.box(56f, 32f, 72f, 98f, mint, 3f); d.poly(sun, 76f, 38f, 90f, 34f, 98f, 96f, 84f, 98f); d.box(34f, 28f, 54f, 36f, ink) }
            Topic.NATURE -> { d.poly(coral, 26f, 66f, 74f, 66f, 66f, 98f, 34f, 98f); d.poly(mint, 50f, 66f, 20f, 44f, 14f, 16f, 44f, 34f); d.poly(mint, 50f, 66f, 80f, 44f, 86f, 16f, 56f, 34f); d.poly(s(0x6CC3A0), 50f, 66f, 36f, 34f, 50f, 2f, 64f, 34f) }
            Topic.STYLE -> { d.poly(coral, 10f, 70f, 34f, 64f, 44f, 40f, 62f, 40f, 66f, 60f, 92f, 72f, 94f, 88f, 10f, 88f); d.box(8f, 86f, 96f, 98f, cream, 5f); d.line(cream, 4f, 46f, 56f, 60f, 54f); d.line(cream, 4f, 48f, 48f, 60f, 46f) }
            Topic.DANCE -> { d.disc(50f, 54f, 34f, pale); for (i in 0..3) d.line(ink, 2f, 18f, 36f + i * 13, 82f, 36f + i * 13); d.arc(ink, 2f, 50f, 54f, 34f, 0f, 360f); d.line(ink, 3f, 50f, 0f, 50f, 20f); d.disc(38f, 42f, 7f, cream); d.disc(64f, 62f, 5f, sun) }
            Topic.SEA -> { d.poly(cream, 48f, 6f, 48f, 62f, 12f, 62f); d.poly(coral, 54f, 18f, 54f, 62f, 86f, 62f); d.line(ink, 4f, 51f, 4f, 51f, 74f); d.poly(sun, 6f, 72f, 94f, 72f, 78f, 96f, 22f, 96f) }
            Topic.SCIENCE -> { d.poly(pale, 38f, 10f, 62f, 10f, 62f, 40f, 88f, 92f, 84f, 98f, 16f, 98f, 12f, 92f, 38f, 40f); d.poly(mint, 30f, 58f, 70f, 58f, 86f, 92f, 82f, 96f, 18f, 96f, 14f, 92f); d.disc(44f, 76f, 6f, cream); d.disc(60f, 84f, 4f, cream); d.box(32f, 4f, 68f, 14f, ink, 4f) }
            Topic.FRIENDS -> { d.box(4f, 8f, 96f, 96f, cream); d.disc(35f, 46f, 17f, coral); d.disc(66f, 50f, 15f, mint); d.poly(coral, 12f, 88f, 20f, 66f, 50f, 66f, 56f, 88f); d.poly(mint, 50f, 88f, 54f, 68f, 80f, 68f, 88f, 88f); d.disc(30f, 44f, 2.5f, ink); d.disc(41f, 44f, 2.5f, ink); d.disc(61f, 48f, 2.5f, ink); d.disc(71f, 48f, 2.5f, ink) }
        }
    }

    /** La cour de récréation. */
    fun yard(f: Frame): Bitmap {
        val (bmp, d) = canvas(f.w, f.h)
        val u = f.unit / 111f; val w = f.w.toFloat(); val h = f.h.toFloat(); val cx = w / 2; val g = h * .56f
        d.box(0f, 0f, w, h, 0x9FDCF5)
        d.disc(cx + 125 * u, g - 320 * u, 38 * u, 0xFFF1C9)
        for ((a, b, s) in listOf(Triple(-120f, -350f, 1f), Triple(40f, -270f, .7f))) { d.disc(cx + a * u, g + b * u, 40 * u * s, CREAM, 17 * u * s); d.disc(cx + (a + 34 * s) * u, g + (b - 10 * s) * u, 30 * u * s, CREAM, 20 * u * s) }
        d.poly(0x6CC3A0, 0f, g - 20 * u, cx - 105 * u, g - 80 * u, cx - 35 * u, g - 50 * u, cx + 55 * u, g - 120 * u, w, g - 50 * u, w, g, 0f, g)
        d.poly(0xFFE3A1, cx + 20 * u, g, cx + 20 * u, g - 110 * u, cx + 105 * u, g - 150 * u, cx + 190 * u, g - 110 * u, cx + 190 * u, g)
        d.poly(CORAL, cx + 8 * u, g - 104 * u, cx + 105 * u, g - 156 * u, cx + 202 * u, g - 104 * u, cx + 202 * u, g - 118 * u, cx + 105 * u, g - 172 * u, cx + 8 * u, g - 118 * u)
        for (i in 0..2) d.box(cx + (38 + i * 52) * u, g - 84 * u, cx + (68 + i * 52) * u, g - 46 * u, 0x6478E0, 3 * u)
        d.box(0f, g, w, h, 0xE8A877); d.box(0f, g, w, g + 14 * u, CREAM)
        d.line(CREAM, 6 * u, cx - 26 * u, g + 14 * u, cx - 70 * u, h); d.line(CREAM, 6 * u, cx + 22 * u, g + 14 * u, cx + 66 * u, h)
        for (k in 1..3) { val y = g + (h - g) * k * .27f; val e = 26 * u + 44 * u * (y - g) / (h - g); d.line(CREAM, 6 * u, cx - e, y, cx + e - 4 * u, y) }
        val t = cx - 135 * u
        d.box(t - 8 * u, g - 170 * u, t + 8 * u, g + 6 * u, 0x8A5A44)
        d.poly(0x4FA884, t, g - 290 * u, t + 52 * u, g - 256 * u, t + 68 * u, g - 198 * u, t + 28 * u, g - 160 * u, t - 26 * u, g - 160 * u, t - 64 * u, g - 194 * u, t - 48 * u, g - 254 * u)
        d.poly(0x6CC3A0, t, g - 290 * u, t + 52 * u, g - 256 * u, t + 6 * u, g - 216 * u, t - 48 * u, g - 254 * u)
        return bmp
    }

    /** Le nid de la naissance. */
    fun nest(f: Frame): Bitmap {
        val (bmp, d) = canvas(f.w, f.h)
        val u = f.unit / 111f; val cy = f.ground(.3) - 130 * u
        d.box(0f, 0f, f.w.toFloat(), f.h.toFloat(), INK)
        d.disc(f.w / 2f, cy, 250 * u, 0x2F3A7C); d.disc(f.w / 2f, cy, 180 * u, 0x4353AD)
        return bmp
    }

    /** Fond du widget. */
    fun card(w: Int, h: Int, hour: Double): Bitmap {
        val (bmp, d) = canvas(w, h)
        val l = Light(hour)
        d.box(0f, 0f, w.toFloat(), h.toFloat(), l.wall); d.box(0f, h * (if (Frame.tall(w, h)) .8f else .71f), w.toFloat(), h.toFloat(), l.floor)
        val f = Frame.card(w, h)
        d.disc(f.x(.0), f.ground(.0) - f.unit * .05f, f.unit * 1.2f, l.rug, f.unit * .28f)
        return bmp
    }

    // ---- Vignettes : bouffées d'humeur goûters, trouvailles, objets du quotidien et sujets, 7 colonnes de 7 ----

    const val GRID = 7
    fun cell(p: Puff) = p.ordinal
    /** Une buée, sur la vitre. */
    const val MIST = 7
    fun cell(f: Food) = 8 + f.ordinal
    const val BOWL = 14
    fun cell(g: Gift) = 15 + g.ordinal
    const val PENCIL = 25
    const val PILLOW = 26
    const val CLOUD = 27
    const val BOOK = 28
    const val CAN = 29
    const val BLOCK = 30
    const val BLOCKS = 3
    fun cell(t: Topic) = 33 + t.ordinal

    /** Ce qui flotte dans la bulle d'un rêve. */
    fun dream(part: String): Int { val arg = part.substringAfter(':'); return when (part.substringBefore(':')) {
        "FOOD" -> cell(Food.valueOf(arg)); "GIFT" -> cell(Gift.valueOf(arg)); "TOPIC" -> cell(Topic.valueOf(arg)); "FRIEND" -> cell(Topic.FRIENDS)
        "PENCIL" -> PENCIL; "BALL" -> cell(Topic.SPORT); "SONG" -> cell(Topic.MUSIC); else -> cell(Puff.HEART)
    } }

    fun sprites(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); val s = size / GRID.toFloat()
        fun at(i: Int, draw: () -> Unit) { c.save(); c.translate(i % GRID * s, i / GRID * s); c.scale(s / 100, s / 100); draw(); c.restore() }
        for (p in Puff.entries) at(cell(p)) { puff(c, p) }
        at(MIST) { c.drawCircle(50f, 50f, 48f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.RadialGradient(50f, 50f, 48f, intArrayOf(0xFFFFFFFF.toInt(), 0xD0FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, .45f, 1f), android.graphics.Shader.TileMode.CLAMP) }) }
        for (f in Food.entries) at(cell(f)) { food(c, f) }
        at(BOWL) { val d = Pen(c); d.poly(0xFF7D6B, 10f, 50f, 90f, 50f, 78f, 90f, 22f, 90f); d.poly(0xE8576B, 60f, 50f, 90f, 50f, 78f, 90f, 58f, 90f); d.disc(50f, 50f, 40f, CREAM, 11f); d.disc(50f, 51f, 32f, 0xC9B59A, 7f) }
        at(PENCIL) { val d = Pen(c); d.poly(SUN, 24f, 62f, 70f, 10f, 88f, 26f, 42f, 78f); d.poly(0xE5B53F, 33f, 70f, 79f, 18f, 88f, 26f, 42f, 78f); d.poly(0xFFE3C4, 24f, 62f, 42f, 78f, 12f, 92f); d.poly(INK, 17f, 80f, 24f, 87f, 12f, 92f); d.poly(CORAL, 70f, 10f, 78f, 2f, 96f, 18f, 88f, 26f) }
        for (g in Gift.entries) at(cell(g)) { gift(c, g) }
        at(PILLOW) { val d = Pen(c); d.poly(CREAM, 8f, 34f, 26f, 26f, 74f, 26f, 92f, 34f, 86f, 54f, 92f, 76f, 74f, 82f, 26f, 82f, 8f, 76f, 14f, 54f); d.poly(PALE, 26f, 82f, 74f, 82f, 92f, 76f, 88f, 62f, 50f, 70f, 12f, 62f, 8f, 76f); d.disc(34f, 46f, 5f, SUN); d.disc(58f, 42f, 5f, CORAL); d.disc(70f, 56f, 5f, MINT) }
        at(CLOUD) { val d = Pen(c); d.disc(28f, 56f, 24f, CREAM, 22f); d.disc(50f, 42f, 30f, CREAM, 28f); d.disc(74f, 54f, 23f, CREAM, 22f); d.disc(52f, 64f, 34f, CREAM, 20f) }
        at(BOOK) { val d = Pen(c); d.poly(CORAL, 4f, 30f, 50f, 38f, 96f, 30f, 96f, 86f, 50f, 94f, 4f, 86f); d.poly(0xE8576B, 50f, 38f, 96f, 30f, 96f, 86f, 50f, 94f); d.line(CREAM, 4f, 10f, 28f, 50f, 34f, 90f, 28f); d.poly(SUN, 24f, 50f, 30f, 60f, 24f, 72f, 18f, 60f); d.poly(SUN, 76f, 50f, 82f, 60f, 76f, 72f, 70f, 60f) }
        at(CAN) { val d = Pen(c); d.arc(0x3E88BC, 7f, 66f, 40f, 20f, 180f, 220f); d.poly(0x5AA7D6, 38f, 40f, 86f, 40f, 82f, 88f, 42f, 88f); d.poly(0x3E88BC, 66f, 40f, 86f, 40f, 82f, 88f, 66f, 88f); d.line(0x5AA7D6, 9f, 42f, 72f, 14f, 38f); d.poly(0x8ECDF2, 4f, 38f, 20f, 26f, 22f, 40f, 10f, 48f) }
        listOf(CORAL to 0xE8576B, SUN to 0xE5B53F, MINT to 0x6CC3B0).forEachIndexed { i, (a, b) -> at(BLOCK + i) { val d = Pen(c); d.poly(a, 8f, 26f, 66f, 26f, 66f, 94f, 8f, 94f); d.poly(b, 66f, 26f, 90f, 10f, 90f, 76f, 66f, 94f); d.poly(blend(a, 0xFFFFFF, .4), 8f, 26f, 32f, 10f, 90f, 10f, 66f, 26f); when (i) { 0 -> d.disc(37f, 60f, 13f, CREAM); 1 -> d.poly(CREAM, 37f, 44f, 53f, 74f, 21f, 74f); else -> d.box(25f, 48f, 49f, 72f, CREAM) } } }
        for (t in Topic.entries) at(cell(t)) { thing(Pen(c), t) { it } }
        return bmp
    }

    // ---- La planche des histoires et des visiteurs, 4 colonnes de 4 ----

    const val TALES = 100
    const val TALE_GRID = 4
    const val COCOON = TALES
    const val BUTTERFLY = TALES + 1
    /** Le même, ailes jointes. */
    const val FOLDED = TALES + 2
    const val BOTTLE = TALES + 3
    const val SCRAP = TALES + 4
    const val PLANK = TALES + 5
    const val FLAG = TALES + 6
    const val CHEST = TALES + 7
    /** L'escargot rentré, le hérisson en boule. */
    const val SHELL = TALES + 14
    const val CURLED = TALES + 15
    fun cell(c: Caller) = TALES + 8 + c.ordinal
    val GLOW = cell(Caller.FIREFLY)
    /** L'objet d'un chapitre. */
    fun cell(c: Chapter) = when (c.tale) { Tale.COCOON -> if (c.last) BUTTERFLY else COCOON; Tale.BOTTLE -> when (c.number) { 1 -> BOTTLE; 4 -> CHEST; else -> SCRAP }; Tale.CABIN -> if (c.last) FLAG else PLANK }
    fun cell(t: Tale) = when (t) { Tale.COCOON -> BUTTERFLY; Tale.BOTTLE -> CHEST; Tale.CABIN -> FLAG }

    fun tales(size: Int): Bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val s = size / TALE_GRID.toFloat()
        // Une petite marge : de loin, les vignettes voisines ne débordent pas.
        for (i in 0 until TALE_GRID * TALE_GRID) { c.save(); c.translate(i % TALE_GRID * s, i / TALE_GRID * s); c.scale(s / 100, s / 100); c.translate(3f, 3f); c.scale(.94f, .94f); tale(c, TALES + i); c.restore() }
    }

    /** Une vignette, dans un carré de 100. Les animaux regardent à gauche. Sert aussi au carnet. */
    fun tale(c: Canvas, cell: Int) {
        val d = Pen(c); val ink = INK
        fun eye(x: Float, y: Float, r: Float = 4f) { d.disc(x, y, r, ink); d.disc(x - r * .3f, y - r * .35f, r * .35f, 0xFFFFFF) }
        when (cell) {
            COCOON -> { d.line(0x8A5A44, 4f, 50f, 0f, 50f, 16f); d.poly(0xBFD98A, 50f, 10f, 70f, 28f, 76f, 54f, 66f, 82f, 50f, 98f, 34f, 82f, 24f, 54f, 30f, 28f); d.poly(0x9CBF68, 50f, 10f, 70f, 28f, 76f, 54f, 66f, 82f, 50f, 98f, 56f, 54f); d.line(0x86A855, 3f, 30f, 32f, 54f, 40f, 72f, 34f); d.line(0x86A855, 3f, 26f, 52f, 56f, 60f, 75f, 54f); d.line(0x86A855, 3f, 32f, 76f, 54f, 80f, 68f, 74f); d.disc(39f, 44f, 3f, SUN); d.disc(42f, 68f, 3f, SUN) }
            BUTTERFLY -> { for (k in listOf(-1, 1)) { val p = { x: Float -> 50 + k * x }; d.poly(0xFF9D4D, p(3f), 48f, p(18f), 14f, p(42f), 8f, p(48f), 30f, p(32f), 52f); d.poly(CORAL, p(3f), 52f, p(32f), 54f, p(38f), 74f, p(24f), 90f, p(8f), 74f); d.disc(p(33f), 27f, 7f, SUN); d.disc(p(24f), 70f, 5.5f, CREAM); d.line(ink, 2.6f, p(1f), 30f, p(12f), 12f) }; d.line(ink, 8f, 50f, 32f, 50f, 78f); d.disc(50f, 30f, 6.5f, ink) }
            FOLDED -> { d.poly(0xE8792F, 48f, 74f, 50f, 34f, 70f, 6f, 90f, 12f, 84f, 44f); d.poly(CORAL, 48f, 76f, 84f, 48f, 88f, 68f, 70f, 84f); d.disc(74f, 28f, 7f, SUN); d.disc(72f, 66f, 5f, CREAM); d.line(ink, 8f, 24f, 72f, 66f, 86f); d.disc(22f, 70f, 7f, ink); d.line(ink, 2.6f, 20f, 66f, 10f, 48f); d.line(ink, 2.6f, 23f, 66f, 22f, 46f) }
            BOTTLE -> { d.poly(0x6CC3B0, 40f, 26f, 60f, 26f, 62f, 40f, 78f, 54f, 78f, 98f, 22f, 98f, 22f, 54f, 38f, 40f); d.poly(MINT, 40f, 26f, 48f, 26f, 48f, 42f, 36f, 56f, 36f, 98f, 22f, 98f, 22f, 54f, 38f, 40f); d.poly(0xFFE3A1, 38f, 88f, 62f, 60f, 70f, 68f, 46f, 94f); d.line(CORAL, 4f, 47f, 71f, 59f, 81f); d.box(41f, 8f, 59f, 27f, 0xC98A4B, 3f); d.box(37f, 24f, 63f, 31f, 0x3E9C8E, 3f); d.line(0xFFFFFF, 4f, 28f, 60f, 28f, 82f) }
            SCRAP -> { d.poly(0xFFE3A1, 14f, 14f, 88f, 8f, 90f, 88f, 20f, 94f, 32f, 74f, 18f, 56f, 32f, 38f); d.poly(0xF4CF7F, 70f, 90f, 90f, 66f, 90f, 88f); for ((x, y) in listOf(36f to 66f, 44f to 56f, 54f to 52f)) d.disc(x, y, 3.6f, ink); d.line(CORAL, 7f, 62f, 28f, 78f, 44f); d.line(CORAL, 7f, 78f, 28f, 62f, 44f) }
            PLANK -> { d.poly(0xE8B777, 4f, 66f, 82f, 22f, 94f, 36f, 16f, 82f); d.poly(0xC98A4B, 16f, 82f, 94f, 36f, 94f, 46f, 16f, 93f); d.poly(0xA86E3A, 4f, 66f, 16f, 82f, 16f, 93f, 4f, 77f); d.line(0xC98A4B, 2.6f, 22f, 66f, 60f, 45f); d.disc(24f, 71f, 2.8f, 0x7E89AD); d.disc(80f, 38f, 2.8f, 0x7E89AD) }
            FLAG -> { d.line(0x8A5A44, 7f, 24f, 96f, 24f, 8f); d.poly(SUN, 27f, 10f, 90f, 28f, 27f, 52f); d.poly(0xE5B53F, 27f, 34f, 90f, 28f, 27f, 52f); d.disc(24f, 7f, 6f, CORAL) }
            CHEST -> { d.box(10f, 48f, 90f, 94f, 0xC98A4B, 4f); d.poly(0xE8B777, 10f, 40f, 18f, 12f, 82f, 12f, 90f, 40f); d.poly(0x4A3040, 12f, 40f, 88f, 40f, 88f, 54f, 12f, 54f); d.disc(50f, 44f, 17f, 0xE5B53F); d.disc(50f, 44f, 12.5f, CREAM); d.poly(CORAL, 50f, 54f, 43f, 45f, 46f, 39f, 50f, 42f, 54f, 39f, 57f, 45f); d.box(10f, 54f, 90f, 94f, 0xC98A4B, 3f); d.box(20f, 54f, 29f, 94f, 0xE5B53F); d.box(71f, 54f, 80f, 94f, 0xE5B53F); d.box(43f, 60f, 57f, 76f, SUN, 3f) }
            cell(Caller.SNAIL), SHELL -> {
                val out = cell != SHELL
                if (out) { d.poly(0xE8C9A0, 96f, 95f, 80f, 82f, 34f, 80f, 26f, 50f, 12f, 48f, 6f, 62f, 12f, 84f, 20f, 95f); d.line(0xD3AC7D, 4f, 14f, 50f, 8f, 30f); d.line(0xD3AC7D, 4f, 22f, 50f, 24f, 30f); eye(8f, 28f, 4.5f); eye(24f, 28f, 4.5f); d.line(ink, 2.4f, 9f, 66f, 13f, 69f, 18f, 67f) }
                val y = if (out) 56f else 64f; d.disc(58f, y, 31f, 0xE8576B); d.disc(56f, y - 2, 27f, CORAL); d.disc(58f, y + 1, 19f, 0xE8576B); d.disc(57f, y, 14f, 0xFF9D8C); d.disc(59f, y + 1, 6f, 0xE8576B)
            }
            cell(Caller.LADYBUG) -> { for (x in listOf(38f, 54f, 70f)) d.line(ink, 5f, x, 74f, x - 5, 90f); d.disc(24f, 60f, 16f, ink); d.line(ink, 3f, 18f, 48f, 8f, 32f); d.line(ink, 3f, 26f, 46f, 26f, 28f); d.c.save(); d.c.clipRect(0f, 0f, 100f, 80f); d.disc(58f, 66f, 36f, 0xE8413F, 40f); d.disc(52f, 58f, 24f, 0xFF5A50, 26f); d.c.restore(); d.line(ink, 3f, 48f, 27f, 62f, 78f); for ((x, y) in listOf(42f to 50f, 44f to 70f, 70f to 44f, 78f to 66f)) d.disc(x, y, 6f, ink); d.disc(18f, 57f, 5f, 0xFFFFFF); d.disc(16.5f, 57f, 2.6f, ink) }
            cell(Caller.BIRD) -> { d.poly(0x7A5C48, 70f, 52f, 98f, 40f, 98f, 52f, 76f, 70f); d.disc(50f, 58f, 32f, 0x9A7657, 30f); d.disc(32f, 36f, 23f, 0x9A7657); d.poly(0xFF7A3D, 12f, 42f, 30f, 30f, 44f, 44f, 48f, 70f, 34f, 84f, 20f, 70f); d.poly(CREAM, 32f, 84f, 48f, 68f, 62f, 84f, 50f, 88f); d.poly(0x7A5C48, 50f, 44f, 76f, 52f, 72f, 72f, 54f, 68f); d.poly(SUN, 14f, 34f, -2f, 40f, 14f, 44f); eye(27f, 31f, 4.6f); d.line(0x5B3524, 3.4f, 46f, 86f, 44f, 98f); d.line(0x5B3524, 3.4f, 58f, 85f, 58f, 98f) }
            cell(Caller.HEDGEHOG), CURLED -> {
                val ball = cell == CURLED; val cx = if (ball) 50f else 58f; val cy = if (ball) 60f else 58f; val r = if (ball) 36f else 34f
                if (!ball) { d.poly(0xF0D2AC, 2f, 72f, 28f, 46f, 52f, 56f, 48f, 88f, 20f, 86f); for (x in listOf(32f, 50f, 68f, 80f)) d.disc(x, 91f, 7f, 0xD9B287, 5f) }
                val n = 13; val from = if (ball) .0 else -.72 * PI; val span = if (ball) 2 * PI else 1.2 * PI
                for (i in 0 until if (ball) n * 2 else n) { val a = from + span * i / (if (ball) n * 2 else n); val w = .17; val x = { b: Double, k: Float -> cx + (cos(b) * r * k).toFloat() }; val y = { b: Double, k: Float -> cy + (sin(b) * r * k).toFloat() }; d.poly(0x6B4A3A, x(a - w, .9f), y(a - w, .9f), x(a, 1.24f), y(a, 1.24f), x(a + w, .9f), y(a + w, .9f)) }
                d.disc(cx, cy, r, 0x8A6350, r * .9f); for ((x, y) in listOf(-14f to -14f, 2f to -20f, 16f to -8f, -4f to -2f, 12f to 8f, -12f to 12f)) d.line(0x6B4A3A, 3f, cx + x, cy + y, cx + x + 7, cy + y - 7)
                if (!ball) { d.disc(3f, 71f, 5f, ink); eye(24f, 64f, 4.4f); d.disc(42f, 54f, 6.5f, 0xD9B287) }
            }
            cell(Caller.FIREFLY) -> c.drawCircle(50f, 50f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.RadialGradient(50f, 50f, 48f, intArrayOf(0xFFFFFBD6.toInt(), 0xE6FFE36B.toInt(), 0x50FFD166, 0x00FFD166), floatArrayOf(0f, .16f, .42f, 1f), android.graphics.Shader.TileMode.CLAMP) })
            cell(Caller.STAR) -> { d.poly(blend(0xFFF1C9, 0x6478E0, .25), 44f, 38f, 98f, 2f, 60f, 58f); d.p.color = solid(0xFFE27A); c.drawPath(Path().apply { for (i in 0 until 10) { val w = -PI / 2 + .3 + i * PI / 5; val r = if (i % 2 == 1) 15 else 33; val x = 36 + cos(w) * r; val y = 62 + sin(w) * r; if (i == 0) moveTo(x.toFloat(), y.toFloat()) else lineTo(x.toFloat(), y.toFloat()) }; close() }, d.p) }
        }
    }

    /** Un cadeau, dans un carré de 100, posé sur sa base. */
    // ---- Le duel : les pièces, ce qu'elles portent, et de quoi faire des étincelles ----

    const val DUEL_GRID = 6
    const val ROW = 7; const val COLUMN = 8; const val BOMB = 9; const val TWICE = 10; const val THORN = 11; const val ICE = 12
    const val TILE = 13; const val HALO = 14; const val SHARD = 15; const val RING = 16; const val BEAM = 17; const val DOT = 18; const val MARK = 19; const val PAPER = 20; const val PAW = 21; const val CHIP = 22
    const val MINUS = 23; const val DIGIT = 24; const val PLUS = 34; const val TIMES = 35
    /** La couleur des éclats de chaque pièce ; la dernière est l'arc-en-ciel. */
    val GEMS = intArrayOf(0xFF7D6B, 0x5DB8F5, 0xFFD166, 0x6FCF6B, 0xB98CF0, 0xF6EFDC, 0xFFFFFF, 0xFFFFFF)

    fun duel(size: Int): Bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val s = size / DUEL_GRID.toFloat()
        for (i in 0 until DUEL_GRID * DUEL_GRID) { c.save(); c.translate(i % DUEL_GRID * s, i / DUEL_GRID * s); c.clipRect(0f, 0f, s, s); c.scale(s / 100, s / 100); duel(c, i); c.restore() }
    }

    /** Une vignette du duel, dans un carré de cent. Des formes toutes différentes : la couleur n'est jamais seule à les distinguer. */
    fun duel(c: Canvas, cell: Int) {
        val d = Pen(c); val white = 0xFFFFFF
        /** Une forme pleine, son ombre au pied, son reflet. */
        fun gem(rgb: Int, shape: Path) {
            val dark = blend(rgb, INK, .38)
            d.p.color = solid(dark); d.p.style = Paint.Style.FILL_AND_STROKE; d.p.strokeWidth = 7f; c.drawPath(shape, d.p); d.p.style = Paint.Style.FILL
            c.save(); c.clipPath(shape); d.p.color = solid(blend(rgb, dark, .35)); c.drawPath(shape, d.p)
            c.translate(0f, -7f); d.p.color = solid(rgb); c.drawPath(shape, d.p); c.restore()
        }
        fun shine(x: Float, y: Float) { d.p.color = solid(white); d.p.alpha = 190; c.save(); c.rotate(-32f, x, y); c.drawOval(RectF(x - 10, y - 5.5f, x + 10, y + 5.5f), d.p); c.restore(); d.p.alpha = 255 }
        fun petals(n: Int, r: Float, at: Float) = Path().apply { for (k in 0 until n) { val a = 2 * PI * k / n - PI / 2; addCircle(50 + at * cos(a).toFloat(), 50 + at * sin(a).toFloat(), r, Path.Direction.CW) }; if (android.os.Build.VERSION.SDK_INT >= 19) op(Path().apply { addCircle(50f, 50f, at, Path.Direction.CW) }, Path.Op.UNION) }
        fun burst(n: Int, far: Float, near: Float) = Path().apply { for (k in 0 until 2 * n) { val a = PI * k / n - PI / 2; val r = if (k % 2 == 0) far else near; val x = 50 + r * cos(a).toFloat(); val y = 50 + r * sin(a).toFloat(); if (k == 0) moveTo(x, y) else lineTo(x, y) }; close() }
        fun radial(vararg stops: Pair<Float, Int>) { d.p.shader = android.graphics.RadialGradient(50f, 50f, 48f, stops.map { it.second }.toIntArray(), stops.map { it.first }.toFloatArray(), android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, 100f, 100f, d.p); d.p.shader = null }
        fun letter(t: String) { d.p.textSize = 92f; d.p.isFakeBoldText = true; d.p.textAlign = Paint.Align.CENTER; d.p.style = Paint.Style.STROKE; d.p.strokeWidth = 15f; d.p.color = solid(INK); c.drawText(t, 50f, 82f, d.p); d.p.style = Paint.Style.FILL; d.p.color = solid(white); c.drawText(t, 50f, 82f, d.p) }
        fun arrows() { for (m in 0..1) { c.save(); if (m == 1) c.rotate(180f, 50f, 50f); d.line(INK, 15f, 28f, 34f, 12f, 50f, 28f, 66f); d.line(white, 8f, 28f, 34f, 12f, 50f, 28f, 66f); c.restore() }; d.line(INK, 14f, 32f, 50f, 68f, 50f); d.line(white, 7f, 32f, 50f, 68f, 50f) }
        when (cell) {
            0 -> { gem(GEMS[0], Path().apply { moveTo(50f, 88f); cubicTo(4f, 58f, 8f, 16f, 32f, 16f); cubicTo(42f, 16f, 48f, 22f, 50f, 30f); cubicTo(52f, 22f, 58f, 16f, 68f, 16f); cubicTo(92f, 16f, 96f, 58f, 50f, 88f); close() }); shine(29f, 32f) }
            1 -> { gem(GEMS[1], Path().apply { moveTo(50f, 9f); cubicTo(58f, 28f, 80f, 42f, 80f, 62f); cubicTo(80f, 80f, 67f, 91f, 50f, 91f); cubicTo(33f, 91f, 20f, 80f, 20f, 62f); cubicTo(20f, 42f, 42f, 28f, 50f, 9f); close() }); shine(37f, 57f) }
            2 -> { gem(GEMS[2], burst(5, 42f, 21f)); shine(41f, 38f) }
            3 -> { gem(GEMS[3], Path().apply { moveTo(16f, 86f); cubicTo(8f, 40f, 40f, 12f, 88f, 13f); cubicTo(90f, 60f, 62f, 92f, 16f, 86f); close() }); d.line(blend(GEMS[3], INK, .38), 5f, 20f, 82f, 66f, 35f); shine(39f, 38f) }
            4 -> { gem(GEMS[4], petals(6, 16f, 25f)); d.disc(50f, 48f, 12f, SUN); shine(36f, 28f) }
            5 -> { gem(GEMS[5], Path().apply { moveTo(60f, 10f); cubicTo(28f, 8f, 10f, 32f, 14f, 56f); cubicTo(18f, 82f, 46f, 97f, 72f, 85f); cubicTo(80f, 81f, 85f, 76f, 88f, 70f); cubicTo(58f, 76f, 36f, 44f, 60f, 10f); close() }); shine(29f, 38f) }
            6 -> { val colors = intArrayOf(GEMS[0], GEMS[2], GEMS[3], GEMS[1], GEMS[4]); d.disc(50f, 50f, 42f, INK); d.p.style = Paint.Style.FILL; for (k in 0..4) { d.p.color = solid(colors[k]); c.drawArc(RectF(12f, 12f, 88f, 88f), k * 72f - 90, 73f, true, d.p) }; d.disc(50f, 50f, 17f, INK); d.p.color = solid(white); c.drawPath(burst(4, 17f, 6f), d.p); shine(34f, 28f) }
            ROW -> arrows()
            COLUMN -> { c.save(); c.rotate(90f, 50f, 50f); arrows(); c.restore() }
            BOMB -> { d.arc(INK, 15f, 50f, 50f, 24f, 0f, 360f); d.arc(white, 8f, 50f, 50f, 24f, 0f, 360f); d.disc(50f, 50f, 9f, INK); d.disc(50f, 50f, 6f, white) }
            TWICE -> { d.disc(72f, 73f, 25f, INK); d.disc(72f, 73f, 21f, SUN); d.p.textSize = 30f; d.p.isFakeBoldText = true; d.p.textAlign = Paint.Align.CENTER; d.p.color = solid(INK); c.drawText("×2", 72f, 84f, d.p) }
            THORN -> { val r = 0x7A3B6E; for (k in 0..9) { c.save(); c.rotate(k * 36f + 8, 50f, 50f); d.poly(r, 43f, 14f, 50f, 0f, 57f, 14f); c.restore() }; d.arc(r, 8f, 50f, 50f, 38f, 0f, 360f); d.line(r, 6f, 24f, 26f, 48f, 40f, 40f, 60f, 74f, 76f) }
            ICE -> { d.p.color = solid(0xBFE8FF); d.p.alpha = 150; c.drawRoundRect(RectF(5f, 5f, 95f, 95f), 20f, 20f, d.p); d.p.alpha = 255; d.p.style = Paint.Style.STROKE; d.p.strokeWidth = 5f; d.p.color = solid(0xEAF8FF); c.drawRoundRect(RectF(7f, 7f, 93f, 93f), 18f, 18f, d.p); d.p.style = Paint.Style.FILL; d.line(white, 5f, 20f, 40f, 40f, 20f); d.line(white, 4f, 62f, 90f, 74f, 66f, 90f, 60f); d.line(white, 4f, 74f, 66f, 66f, 54f) }
            TILE -> { d.p.color = solid(white); c.drawRoundRect(RectF(3f, 3f, 97f, 97f), 17f, 17f, d.p) }
            HALO -> radial(0f to 0xFFFFFFFF.toInt(), .35f to 0x70FFFFFF, 1f to 0x00FFFFFF)
            SHARD -> { d.p.color = solid(white); c.drawPath(burst(4, 46f, 13f), d.p) }
            RING -> { d.p.style = Paint.Style.STROKE; d.p.color = solid(white); for ((wide, a) in listOf(18f to 60, 11f to 120, 5f to 255)) { d.p.strokeWidth = wide; d.p.alpha = a; c.drawCircle(50f, 50f, 38f, d.p) }; d.p.style = Paint.Style.FILL; d.p.alpha = 255 }
            BEAM -> { d.p.shader = android.graphics.LinearGradient(0f, 4f, 0f, 96f, intArrayOf(0x00FFFFFF, 0x80FFFFFF.toInt(), -1, 0x80FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, .36f, .5f, .64f, 1f), android.graphics.Shader.TileMode.CLAMP); c.drawRect(2f, 0f, 98f, 100f, d.p); d.p.shader = null }
            DOT -> d.disc(50f, 50f, 40f, white)
            MARK -> { d.p.style = Paint.Style.STROKE; d.p.strokeWidth = 8f; d.p.color = solid(white); c.drawRoundRect(RectF(6f, 6f, 94f, 94f), 20f, 20f, d.p); d.p.style = Paint.Style.FILL }
            PAPER -> d.box(14f, 30f, 86f, 70f, white)
            // Une empreinte : un coussinet et quatre doigts, cernés, à teinter de la couleur de la créature.
            PAW -> for ((grow, rgb) in listOf(5f to INK, 0f to white)) {
                d.p.color = solid(rgb)
                c.drawPath(Path().apply { moveTo(50f, 46f - grow); cubicTo(66f + grow, 46f - grow, 80f + grow, 64f, 76f + grow, 78f); cubicTo(73f + grow, 90f + grow, 60f, 86f + grow, 50f, 86f + grow); cubicTo(40f, 86f + grow, 27f - grow, 90f + grow, 24f - grow, 78f); cubicTo(20f - grow, 64f, 34f - grow, 46f - grow, 50f, 46f - grow); close() }, d.p)
                for ((x, y, lean) in listOf(Triple(18f, 46f, -24f), Triple(38f, 25f, -8f), Triple(62f, 25f, 8f), Triple(82f, 46f, 24f))) { c.save(); c.rotate(lean, x, y); d.disc(x, y, 9.5f + grow, rgb, 13f + grow); c.restore() }
            }
            CHIP -> d.poly(white, 50f, 10f, 88f, 80f, 16f, 66f)
            MINUS -> letter("-"); PLUS -> letter("+"); TIMES -> letter("×")
            in DIGIT..DIGIT + 9 -> letter("${cell - DIGIT}")
        }
    }

    fun gift(c: Canvas, g: Gift) {
        val d = Pen(c)
        when (g) {
            Gift.PEBBLE -> { d.poly(0x9AA5C4, 12f, 74f, 26f, 44f, 58f, 34f, 86f, 52f, 92f, 78f, 70f, 92f, 28f, 92f); d.poly(0xC9D1FF, 26f, 44f, 58f, 34f, 62f, 58f, 34f, 66f); d.poly(0x7E89AD, 86f, 52f, 92f, 78f, 70f, 92f, 62f, 58f) }
            Gift.LEAF -> { d.poly(0xE8792F, 50f, 6f, 82f, 36f, 74f, 70f, 50f, 84f, 26f, 70f, 18f, 36f); d.poly(0xFFB03B, 50f, 6f, 50f, 84f, 26f, 70f, 18f, 36f); d.line(0x8A4A1E, 4f, 50f, 20f, 50f, 98f); d.line(0x8A4A1E, 3f, 50f, 46f, 68f, 34f); d.line(0x8A4A1E, 3f, 50f, 60f, 32f, 46f) }
            Gift.FEATHER -> { d.poly(0x5AA7D6, 80f, 4f, 88f, 30f, 60f, 70f, 32f, 84f, 34f, 54f, 56f, 20f); d.poly(0x8ECDF2, 80f, 4f, 56f, 20f, 34f, 54f, 32f, 84f); d.line(CREAM, 4f, 78f, 10f, 18f, 96f) }
            Gift.SHELL -> { d.poly(0xFF9FAE, 50f, 16f, 78f, 26f, 94f, 54f, 62f, 90f, 38f, 90f, 6f, 54f, 22f, 26f); d.poly(0xFFD5CC, 50f, 16f, 62f, 90f, 38f, 90f); for (x in listOf(22f, 36f, 64f, 78f)) d.line(0xE8576B, 3f, x, 28f, 50f + (x - 50f) * .3f, 86f) }
            Gift.BUTTON -> { d.disc(50f, 56f, 40f, 0x3E9C8E); d.disc(50f, 52f, 40f, MINT); d.disc(50f, 52f, 29f, 0x6CC3B0); for ((x, y) in listOf(40f to 43f, 60f to 43f, 40f to 62f, 60f to 62f)) d.disc(x, y, 5.5f, INK) }
            Gift.ACORN -> { d.poly(0xC98A4B, 22f, 44f, 78f, 44f, 72f, 74f, 50f, 96f, 28f, 74f); d.poly(0xE8B777, 22f, 44f, 48f, 44f, 48f, 92f, 28f, 74f); d.poly(0x7A4E2B, 14f, 46f, 24f, 24f, 50f, 16f, 76f, 24f, 86f, 46f); d.line(0x7A4E2B, 7f, 50f, 18f, 56f, 4f) }
            Gift.KEY -> { d.arc(0xE5B53F, 11f, 32f, 34f, 20f, 0f, 360f); d.line(0xE5B53F, 11f, 47f, 49f, 86f, 88f); d.line(0xE5B53F, 9f, 72f, 74f, 84f, 62f); d.line(0xE5B53F, 9f, 84f, 86f, 94f, 76f); d.arc(0xFFE08A, 4f, 32f, 34f, 20f, 180f, 90f) }
            Gift.MARBLE -> { d.disc(50f, 58f, 38f, 0x4F63C4); d.poly(CORAL, 24f, 34f, 56f, 44f, 78f, 82f, 46f, 70f); d.poly(SUN, 32f, 28f, 62f, 40f, 84f, 72f, 56f, 48f); d.disc(36f, 42f, 8f, 0xFFFFFF) }
            Gift.SOCK -> { d.poly(CORAL, 32f, 8f, 66f, 8f, 66f, 56f, 90f, 76f, 84f, 94f, 52f, 94f, 32f, 70f); d.box(30f, 6f, 68f, 20f, CREAM, 4f); d.line(CREAM, 7f, 34f, 34f, 64f, 34f); d.line(CREAM, 7f, 34f, 50f, 64f, 50f); d.poly(SUN, 90f, 76f, 84f, 94f, 66f, 94f, 74f, 64f) }
            Gift.SPRING -> { d.line(0x7E89AD, 8f, 26f, 90f, 76f, 78f, 26f, 66f, 76f, 54f, 26f, 42f, 76f, 30f, 26f, 18f); d.line(0xE3E8FF, 3f, 26f, 88f, 76f, 76f); d.line(0xE3E8FF, 3f, 26f, 64f, 76f, 52f); d.line(0xE3E8FF, 3f, 26f, 40f, 76f, 28f) }
        }
    }

    private fun puff(c: Canvas, p: Puff) {
        val d = Pen(c)
        fun letter(t: String, rgb: Int) { d.p.color = solid(rgb); d.p.textSize = 86f; d.p.isFakeBoldText = true; d.p.textAlign = Paint.Align.CENTER; c.drawText(t, 50f, 80f, d.p) }
        when (p) {
            Puff.HEART -> { d.p.color = solid(CORAL); c.drawPath(Path().apply { moveTo(50f, 88f); cubicTo(-14f, 44f, 14f, 0f, 50f, 30f); cubicTo(86f, 0f, 114f, 44f, 50f, 88f) }, d.p); d.disc(32f, 36f, 7f, 0xFFD5CC) }
            Puff.NOTE -> { d.disc(34f, 76f, 16f, CREAM, 12f); d.line(CREAM, 8f, 46f, 74f, 46f, 16f, 74f, 30f) }
            Puff.SLEEP -> d.line(CREAM, 11f, 26f, 24f, 72f, 24f, 28f, 76f, 76f, 76f)
            Puff.STAR -> { d.p.color = solid(SUN); c.drawPath(Path().apply { for (i in 0 until 10) { val w = -PI / 2 + i * PI / 5; val r = if (i % 2 == 1) 20 else 42; val x = 50 + cos(w) * r; val y = 50 + sin(w) * r; if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }, d.p) }
            Puff.CRUMB -> d.poly(SUN, 40f, 34f, 64f, 42f, 60f, 64f, 38f, 60f)
            Puff.DROP -> { d.disc(50f, 62f, 20f, 0x9FDCF5); d.poly(0x9FDCF5, 50f, 14f, 67f, 52f, 33f, 52f) }
            Puff.QUESTION -> letter("?", CREAM)
        }
    }

    /** Un goûter, dans un carré de 100. Sert à la chambre et aux boutons. */
    fun food(c: Canvas, f: Food) {
        val d = Pen(c)
        when (f) {
            Food.BERRY -> { d.poly(0xE8576B, 14f, 40f, 34f, 26f, 66f, 26f, 86f, 40f, 74f, 72f, 50f, 94f, 26f, 72f); d.poly(0xFF7D8E, 14f, 40f, 34f, 26f, 50f, 50f); d.poly(0xC43E58, 86f, 40f, 74f, 72f, 50f, 94f, 50f, 50f); d.poly(0x4FA884, 22f, 28f, 50f, 8f, 78f, 28f, 60f, 26f, 50f, 40f, 40f, 26f); for ((x, y) in listOf(34f to 50f, 52f to 62f, 66f to 46f, 42f to 74f)) d.disc(x, y, 3f, 0xFFE3A1) }
            Food.CARROT -> { d.poly(0x4FA884, 66f, 34f, 62f, 6f, 76f, 22f); d.poly(0x6CC3A0, 68f, 34f, 82f, 6f, 82f, 24f, 96f, 22f, 76f, 40f); d.poly(0xFF9D4D, 56f, 28f, 78f, 46f, 14f, 94f); d.poly(0xE8792F, 78f, 46f, 14f, 94f, 60f, 44f); d.line(0xE8792F, 3f, 48f, 42f, 56f, 50f) }
            Food.COOKIE -> { d.poly(0xD9A05B, 22f, 18f, 60f, 10f, 88f, 34f, 90f, 66f, 64f, 90f, 28f, 86f, 8f, 56f); d.poly(0xE8B777, 22f, 18f, 60f, 10f, 50f, 48f, 8f, 56f); for ((x, y) in listOf(36f to 34f, 62f to 32f, 30f to 62f, 56f to 60f, 74f to 58f, 50f to 78f)) d.poly(0x5B3524, x - 7, y, x, y - 7, x + 7, y, x, y + 6) }
            Food.CHEESE -> { d.poly(0xFFE08A, 6f, 58f, 84f, 20f, 94f, 46f); d.poly(0xFFC048, 6f, 58f, 94f, 46f, 94f, 78f, 6f, 88f); d.disc(34f, 72f, 8f, 0xE59E2C, 6f); d.disc(64f, 64f, 6f, 0xE59E2C, 5f); d.disc(80f, 72f, 5f, 0xE59E2C, 4f) }
            Food.SOUP -> { d.poly(0x5AA7D6, 8f, 46f, 92f, 46f, 74f, 88f, 26f, 88f); d.poly(0x3E88BC, 60f, 46f, 92f, 46f, 74f, 88f, 54f, 88f); d.disc(50f, 46f, 42f, 0x8ECDF2, 12f); d.disc(50f, 47f, 34f, 0xFF9D4D, 8f); d.arc(CREAM, 4f, 38f, 22f, 9f, 90f, 180f); d.arc(CREAM, 4f, 62f, 20f, 9f, 270f, 180f) }
            Food.MELON -> { d.poly(0x4FA884, 4f, 34f, 96f, 34f, 82f, 72f, 50f, 90f, 18f, 72f); d.poly(0xFFFAF0, 12f, 34f, 88f, 34f, 76f, 66f, 50f, 81f, 24f, 66f); d.poly(0xFF6B78, 18f, 34f, 82f, 34f, 72f, 62f, 50f, 74f, 28f, 62f); for ((x, y) in listOf(36f to 46f, 52f to 44f, 66f to 46f, 44f to 60f, 58f to 60f)) d.poly(INK, x, y - 4, x + 3, y + 3, x - 3, y + 3) }
        }
    }
}
