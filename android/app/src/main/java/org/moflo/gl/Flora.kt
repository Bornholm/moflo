package org.moflo.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import org.moflo.core.Party
import org.moflo.core.Plant
import org.moflo.core.Season
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Le jardin : ses plantes à chaque âge, ses petits morceaux, et les gâteaux d'anniversaire. */
object Flora {
    const val CELLS = 200
    const val GRID = 6
    private const val INK = 0x222A5C
    private const val LEAF = 0x5DB88F
    private const val STEM = 0x3F9C78

    /** Une plante, du stade 2 (feuilles) au stade 4 (mûre). La graine et la pousse se ressemblent toutes. */
    fun cell(p: Plant, stage: Int = Plant.RIPE) = when (stage) { 0 -> SEED; 1 -> SPROUT; else -> CELLS + p.ordinal * 3 + stage - 2 }
    const val SEED = CELLS + 24
    const val SPROUT = CELLS + 25
    const val SOIL = CELLS + 26
    const val PETAL = CELLS + 27
    const val PACKET = CELLS + 28
    const val CAN = CELLS + 29
    const val DROP = CELLS + 30
    const val SMALL = CELLS + 31
    const val TALL = CELLS + 32
    const val CANDLE = CELLS + 33
    const val FLAME = CELLS + 34
    const val SMOKE = CELLS + 35

    fun sheet(size: Int): Bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b); val s = size / GRID.toFloat()
        for (i in 0 until GRID * GRID) { c.save(); c.translate(i % GRID * s, i / GRID * s); c.clipRect(0f, 0f, s, s); c.scale(s / 100, s / 100); c.translate(3f, 3f); c.scale(.94f, .94f); one(c, CELLS + i); c.restore() }
    }

    /** Une vignette, dans un carré de cent. Les plantes ont le pied en bas, au milieu. */
    fun one(c: Canvas, cell: Int) {
        val d = Decor.Pen(c); val white = 0xFFFFFF
        when (cell) {
            SEED -> { d.disc(50f, 92f, 20f, 0x8A5A3C, 8f); d.disc(46f, 88f, 9f, 0xA87350, 3.5f) }
            SPROUT -> { d.line(STEM, 6f, 50f, 96f, 50f, 74f); d.poly(0x7FD0A6, 50f, 78f, 26f, 72f, 24f, 56f, 42f, 60f); d.poly(LEAF, 50f, 78f, 74f, 70f, 78f, 54f, 58f, 58f) }
            SOIL -> { d.disc(50f, 54f, 49f, 0xB9B0AC, 30f); d.disc(50f, 50f, 47f, white, 28f); for ((x, y) in listOf(22f to 46f, 38f to 60f, 56f to 42f, 72f to 56f, 48f to 34f, 80f to 44f)) d.disc(x, y, 5f, 0xDAD2CE, 2.4f) }
            PETAL -> { d.poly(white, 50f, 8f, 78f, 40f, 66f, 78f, 50f, 92f, 34f, 78f, 22f, 40f) }
            PACKET -> { d.box(18f, 8f, 82f, 94f, 0xFFF3D6, 6f); d.box(18f, 8f, 82f, 24f, 0xFF7D6B, 6f); d.disc(50f, 58f, 22f, 0xFFE3A1); d.disc(50f, 60f, 8f, 0x8A5A3C, 11f) }
            CAN -> { d.arc(0x3E88BC, 7f, 66f, 40f, 20f, 180f, 220f); d.poly(0x5AA7D6, 38f, 40f, 86f, 40f, 82f, 88f, 42f, 88f); d.poly(0x3E88BC, 66f, 40f, 86f, 40f, 82f, 88f, 66f, 88f); d.line(0x5AA7D6, 9f, 42f, 72f, 14f, 38f); d.poly(0x8ECDF2, 4f, 38f, 20f, 26f, 22f, 40f, 10f, 48f) }
            DROP -> { d.disc(50f, 64f, 24f, 0x5DB8F5); d.poly(0x5DB8F5, 50f, 8f, 71f, 53f, 29f, 53f); d.disc(42f, 66f, 6f, white) }
            SMALL -> cake(d, 34f, 96f, 34f)
            TALL -> { cake(d, 42f, 97f, 34f); cake(d, 27f, 66f, 30f) }
            CANDLE -> { d.box(38f, 14f, 62f, 100f, 0xFFFAF0, 5f); for (y in listOf(30f, 54f, 78f)) d.poly(0xFF7D6B, 38f, y + 10, 62f, y - 6, 62f, y + 4, 38f, y + 20); d.line(INK, 5f, 50f, 14f, 50f, 2f) }
            FLAME -> { d.disc(50f, 64f, 26f, 0xFFB03B, 30f); d.poly(0xFFB03B, 50f, 2f, 74f, 54f, 26f, 54f); d.disc(50f, 70f, 15f, 0xFFF1A8, 20f); d.poly(0xFFF1A8, 50f, 30f, 63f, 62f, 37f, 62f) }
            SMOKE -> { d.disc(42f, 62f, 24f, 0xDDE3F5); d.disc(60f, 48f, 26f, 0xEDF1FF); d.disc(56f, 68f, 18f, 0xDDE3F5) }
            else -> { val i = cell - CELLS; if (i in 0 until 24) plant(d, Plant.entries[i / 3], i % 3 + 2) { it } }
        }
    }

    /** Un étage : génoise, crème qui coule, fraises. */
    private fun cake(d: Decor.Pen, half: Float, foot: Float, high: Float) {
        val top = foot - high
        d.disc(50f, foot - 5, half + 3, 0xE3E8FF, 5f)
        d.box(50 - half, top, 50 + half, foot - 6, 0xE8B777, 4f); d.box(50 - half, foot - high * .5f, 50 + half, foot - high * .5f + 4, 0xFF9FAE)
        d.disc(50f, top, half, 0xFFFAF0, 7f)
        val n = 5; for (i in 0 until n) { val x = 50 - half + half * 2 * (i + .5f) / n; d.disc(x, top + 4 + if (i % 2 == 0) 6f else 2f, half / n + 1, 0xFFFAF0, 8f) }
        for (k in listOf(-.72f, .72f)) d.disc(50 + half * k, top - 3, 5.5f, 0xE8576B)
    }

    /** Une plante, à teinter par [s] selon l'heure. */
    internal fun plant(d: Decor.Pen, p: Plant, stage: Int, s: (Int) -> Int) {
        val ripe = stage == Plant.RIPE; val bud = stage == 3
        val stem = s(STEM); val leaf = s(LEAF); val pale = s(0x7FD0A6)
        fun petals(x: Float, y: Float, n: Int, at: Float, r: Float, rgb: Int, half: Float = 0f) { for (i in 0 until n) { val a = 2 * PI * (i + half) / n; d.disc(x + at * cos(a).toFloat(), y + at * sin(a).toFloat(), r, s(rgb)) } }
        fun pair(y: Float, w: Float) { d.poly(pale, 50f, y, 50 - w, y - 12, 50 - w * .8f, y - 26, 50 - w * .3f, y - 18); d.poly(leaf, 50f, y, 50 + w, y - 14, 50 + w * .8f, y - 28, 50 + w * .3f, y - 18) }
        /** Une rosette basse, pour ce qui pousse par terre. */
        fun mat() { d.disc(26f, 82f, 18f, leaf, 12f); d.disc(74f, 82f, 18f, leaf, 12f); d.disc(50f, 76f, 24f, pale, 15f); d.disc(36f, 86f, 14f, s(STEM), 8f); d.disc(66f, 88f, 14f, s(STEM), 7f) }
        when (p) {
            Plant.CARROT -> {
                if (ripe) { d.disc(50f, 92f, 15f, s(0xFF9D4D), 13f); d.disc(45f, 88f, 5f, s(0xFFB97A), 5f); d.line(s(0xE8792F), 2.6f, 50f, 98f, 60f, 97f) }
                val top = if (ripe) 18f else if (bud) 30f else 50f
                for ((dx, k) in listOf(-26f to .25f, -13f to .08f, 0f to 0f, 13f to .06f, 26f to .22f)) { val y = top + (84 - top) * k; d.line(stem, 4.5f, 50f + dx * .15f, 84f, 50 + dx, y); for (j in 1..3) { val t = j / 3.4f; val x = 50f + dx * (.15f + .85f * t); val yy = 84 + (y - 84) * t; d.disc(x - 5, yy - 3, 6f, leaf, 4.5f); d.disc(x + 5, yy - 5, 6f, pale, 4.5f) }; d.disc(50 + dx, y, 6.5f, pale) }
            }
            Plant.TULIP -> {
                val top = if (stage == 2) 56f else 34f
                d.line(stem, 6f, 50f, 96f, 50f, top); d.poly(leaf, 48f, 96f, 22f, 70f, 20f, 40f, 36f, 62f); d.poly(pale, 52f, 96f, 78f, 72f, 82f, 44f, 64f, 66f)
                if (bud) d.poly(s(0x9CCF7A), 50f, 12f, 61f, 26f, 57f, 40f, 43f, 40f, 39f, 26f)
                if (ripe) { d.poly(s(0xE8576B), 24f, 8f, 38f, 18f, 50f, 4f, 62f, 18f, 76f, 8f, 74f, 34f, 60f, 46f, 40f, 46f, 26f, 34f); d.poly(s(0xFF7D8E), 38f, 18f, 50f, 4f, 62f, 18f, 60f, 40f, 50f, 46f, 40f, 40f) }
            }
            Plant.BERRY -> {
                mat()
                if (bud) for ((x, y) in listOf(34f to 66f, 62f to 62f)) { petals(x, y, 5, 6f, 4.6f, 0xFFFFFF); d.disc(x, y, 4f, s(0xFFD166)) }
                if (ripe) for ((x, y, k) in listOf(Triple(28f, 82f, 1f), Triple(54f, 70f, 1.15f), Triple(74f, 84f, .95f))) { d.poly(s(0xE8413F), x - 13 * k, y - 8 * k, x, y - 13 * k, x + 13 * k, y - 8 * k, x + 8 * k, y + 8 * k, x, y + 15 * k, x - 8 * k, y + 8 * k); d.poly(s(0xFF7D6B), x - 13 * k, y - 8 * k, x, y - 13 * k, x - 2 * k, y + 4 * k); d.poly(stem, x - 9 * k, y - 11 * k, x, y - 19 * k, x + 9 * k, y - 11 * k, x, y - 7 * k); for ((a, b) in listOf(-4f to 0f, 4f to -2f, 0f to 6f)) d.disc(x + a * k, y + b * k, 1.5f, s(0xFFE3A1)) }
            }
            Plant.SUNFLOWER -> {
                val top = if (stage == 2) 50f else 30f
                d.line(stem, 7f, 50f, 96f, 50f, top); pair(84f, 32f); if (stage > 2) pair(64f, 28f)
                if (bud) { petals(50f, 26f, 8, 9f, 6f, 0x9CCF7A); d.disc(50f, 26f, 9f, s(0xFFD166)) }
                if (ripe) { petals(50f, 27f, 12, 19f, 7.5f, 0xFFB03B); petals(50f, 27f, 12, 16f, 7f, 0xFFD166, .5f); d.disc(50f, 27f, 14f, s(0x7A4E2B)); d.disc(47f, 24f, 7f, s(0x9A6A3C)) }
            }
            Plant.MELON -> {
                mat(); if (bud) { petals(60f, 64f, 5, 7f, 5.4f, 0xFFD166); d.disc(60f, 64f, 4f, s(0xFFB03B)) }
                if (ripe) { d.disc(52f, 74f, 32f, s(0x2F8A63), 23f); d.disc(50f, 71f, 29f, s(0x4FA884), 20f); for (k in listOf(-18f, -4f, 11f)) d.line(s(0x2F8A63), 5f, 51 + k * .7f, 53f, 51 + k * 1.25f, 72f, 51 + k * .8f, 92f); d.disc(38f, 62f, 6f, s(0x9FDCBF), 3.6f); d.line(stem, 5f, 54f, 52f, 60f, 42f) }
            }
            Plant.LAVENDER -> {
                val tall = if (stage == 2) 26f else 0f
                for ((dx, k) in listOf(-28f to 14f, -14f to 4f, 0f to 0f, 14f to 6f, 28f to 16f)) {
                    val y = 18 + k + tall; d.line(stem, 3.6f, 50 + dx * .3f, 96f, 50 + dx, y)
                    if (stage > 2) for (j in 0..4) { val x = 50 + dx * (1 - j * .07f); d.disc(x, y + j * 7.5f, if (j == 0) 4f else 6f, s(if (bud) 0xA9C79A else if (j % 2 == 0) 0x9C7BE8 else 0xB98CF0), 5f) }
                }
                d.disc(38f, 88f, 14f, pale, 9f); d.disc(62f, 90f, 14f, leaf, 8f)
            }
            Plant.PUMPKIN -> {
                mat(); if (bud) { petals(44f, 62f, 5, 8f, 6.4f, 0xFFB03B); d.disc(44f, 62f, 5f, s(0xFFE3A1)) }
                if (ripe) { d.disc(28f, 74f, 20f, s(0xE8792F), 21f); d.disc(72f, 74f, 20f, s(0xD9661F), 21f); d.disc(38f, 72f, 18f, s(0xFF9D4D), 23f); d.disc(62f, 72f, 18f, s(0xE8792F), 23f); d.disc(50f, 72f, 15f, s(0xFFAE62), 24f); d.poly(stem, 45f, 52f, 47f, 34f, 60f, 32f, 55f, 52f); d.disc(36f, 60f, 4f, s(0xFFD0A0), 6f) }
            }
            Plant.SNOWDROP -> {
                for ((dx, h) in if (stage == 2) emptyList() else listOf(-20f to 34f, 2f to 18f, 22f to 38f)) {
                    d.line(stem, 4f, 50 + dx * .3f, 96f, 50 + dx, h, 50 + dx + 9, h + 2)
                    val x = 50 + dx + 10; val y = h + 4
                    if (bud) d.disc(x, y + 6, 5f, s(0xE9F6E4), 8f)
                    if (ripe) { d.disc(x, y, 5f, stem, 4f); d.poly(s(0xDDE8FF), x, y, x + 13, y + 14, x + 8, y + 24, x, y + 12); d.poly(s(0xFFFFFF), x, y, x - 13, y + 14, x - 8, y + 24, x, y + 14); d.poly(s(0xF4F8FF), x - 6, y + 4, x + 6, y + 4, x + 5, y + 24, x, y + 28, x - 5, y + 24) }
                }
                d.poly(leaf, 48f, 96f, 30f, 74f, 26f, 48f, 42f, 70f); d.poly(pale, 52f, 96f, 70f, 78f, 76f, 52f, 60f, 72f)
            }
        }
    }

    /** Le jardin, sans ses plantes : ciel, collines, arbre, palissade, herbe. */
    fun garden(f: Frame, hour: Double, o: Outside): Bitmap {
        val (bmp, d) = Decor.canvas(f.w, f.h); val l = Decor.Light(hour); val w = f.w.toFloat(); val h = f.h.toFloat(); val k = w / 400f
        val clear = o.weather == org.moflo.core.Weather.CLEAR; val winter = o.season == Season.WINTER
        val sky = if (clear) l.sky else blend(l.sky, 0x8C97B8, .5)
        d.box(0f, 0f, w, h, sky)
        val base = h * HORIZON
        if (clear && l.stars > .3) for (i in 0..26) d.disc(w * (i * .618f % 1f), base * (.04f + .8f * (i * .414f % 1f)), (1.4f + i % 3 * .7f) * k, blend(sky, 0xFFFFFF, l.stars * .9))
        val a = PI * (1 - l.course); val sx = w / 2 + (cos(a) * w * .38).toFloat(); val sy = base * .92f - (sin(a) * base * .62).toFloat()
        if (clear) { d.disc(sx, sy, 40 * k, blend(sky, l.orb, .3)); d.disc(sx, sy, 27 * k, l.orb) }
        for ((x, y, r) in if (clear) listOf(Triple(.2f, .3f, 22f), Triple(.78f, .2f, 18f)) else listOf(Triple(.1f, .2f, 34f), Triple(.4f, .13f, 42f), Triple(.72f, .2f, 38f), Triple(.98f, .12f, 34f))) { val t = blend(sky, 0xFFFFFF, if (l.stars > .5) .12 else .5); d.disc(w * x - r * k, base * y + 4 * k, r * k, t, r * .6f * k); d.disc(w * x, base * y, r * 1.2f * k, t, r * .85f * k); d.disc(w * x + r * 1.1f * k, base * y + 5 * k, r * k, t, r * .55f * k) }
        val land = l.land(o.season)
        d.disc(w * .22f, base + 40 * k, w * .5f, blend(land, sky, .35), 100 * k); d.disc(w * .85f, base + 40 * k, w * .5f, blend(land, sky, .2), 84 * k)
        Decor.tree(d, w * .15f, base + 12 * k, 1.75f * k, o.season) { l.out(it) }
        // La palissade.
        val plank = l.out(0xF3E3C8); val shade = l.out(0xD9BF98); val ph = 58 * k
        d.box(0f, base - 32 * k, w, base - 25 * k, shade); d.box(0f, base - 14 * k, w, base - 7 * k, shade)
        val n = 13; for (i in 0 until n) { val x = w * (i + .5f) / n; val b = w / n * .36f; d.poly(if (i % 2 == 0) plank else blend(plank, shade, .35), x - b, base + 4 * k, x - b, base - ph + 11 * k, x, base - ph, x + b, base - ph + 11 * k, x + b, base + 4 * k); if (winter) d.disc(x, base - ph + 5 * k, b * .95f, l.out(0xFFFFFF), 5 * k) }
        val grass = l.out(when (o.season) { Season.WINTER -> 0xDCE8FA; Season.AUTUMN -> 0xB9B45E; Season.SPRING -> 0x86CC83; else -> 0x6FC08A }); val deep = blend(grass, l.out(if (winter) 0x9FB4DA else 0x2F8A63), .3)
        d.box(0f, base, w, h, grass)
        for (i in 0..2) d.disc(w * (.2f + .3f * i), base + (h - base) * (.3f + .28f * i), w * .6f, blend(grass, deep, .22), (h - base) * .1f)
        for (i in 0 until 34) { val x = w * (i * .618f % 1f); val y = base + (h - base) * (.06f + .92f * (i * .271f % 1f)); val s = (3 + i % 3) * k; if (winter) d.disc(x, y, s * 1.6f, l.out(0xFFFFFF), s * .5f) else d.line(deep, 1.8f * k, x - s, y - s * 1.6f, x, y, x + s, y - s * 1.9f) }
        if (o.season == Season.SPRING) for (i in 0 until 16) { val x = w * ((i * .414f + .1f) % 1f); val y = base + (h - base) * (.08f + .88f * (i * .618f % 1f)); d.disc(x, y, 3.4f * k, l.out(if (i % 2 == 0) 0xFFFFFF else 0xFFB9CC)); d.disc(x, y, 1.4f * k, l.out(0xFFD166)) }
        if (o.season == Season.AUTUMN) for (i in 0 until 22) { val x = w * ((i * .414f + .1f) % 1f); val y = base + (h - base) * (.05f + .9f * (i * .618f % 1f)); val s = 5 * k; d.poly(l.out(listOf(0xE8792F, 0xFFB03B, 0xE8576B)[i % 3]), x, y - s, x + s * 1.3f, y, x, y + s * .7f, x - s * 1.3f, y) }
        return bmp
    }
    const val HORIZON = .4f
}
