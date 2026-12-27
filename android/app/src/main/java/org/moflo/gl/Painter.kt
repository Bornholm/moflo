package org.moflo.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import org.moflo.core.Face
import org.moflo.core.Growth
import org.moflo.core.Look
import org.moflo.core.Sheet
import org.moflo.core.Talent
import org.moflo.core.Topic
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Pinceau en unités de créature, axe des y vers le haut. */
class Brush(bitmap: Bitmap) {
    val c = Canvas(bitmap)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    /** Place l'origine au centre d'une case carrée ; `extent` : demi-largeur représentée. */
    fun cell(left: Float, top: Float, size: Float, extent: Float) {
        c.setMatrix(null)
        c.translate(left + size / 2, top + size / 2)
        c.scale(size / 2 / extent, -size / 2 / extent)
    }

    fun oval(x: Double, y: Double, a: Double, b: Double, color: Int, mode: PorterDuff.Mode? = null) {
        fill.color = color
        fill.xfermode = mode?.let(::PorterDuffXfermode)
        c.drawOval(RectF((x - a).toFloat(), (y - b).toFloat(), (x + a).toFloat(), (y + b).toFloat()), fill)
        fill.xfermode = null
    }

    fun shape(color: Int, draw: Path.() -> Unit) { fill.color = color; c.drawPath(Path().apply(draw), fill) }
    fun stroke(color: Int, width: Double, draw: Path.() -> Unit) { line.color = color; line.strokeWidth = width.toFloat(); c.drawPath(Path().apply(draw), line) }
    fun arc(x: Double, y: Double, r: Double, from: Double, sweep: Double, color: Int, width: Double) = stroke(color, width) {
        addArc(RectF((x - r).toFloat(), (y - r).toFloat(), (x + r).toFloat(), (y + r).toFloat()), Math.toDegrees(from).toFloat(), Math.toDegrees(sweep).toFloat())
    }
    fun poly(x: Double, y: Double, color: Int, vararg p: Double) = shape(color) { for (i in p.indices step 2) if (i == 0) moveTo(x + p[0], y + p[1]) else lineTo(x + p[i], y + p[i + 1]); close() }
    fun star(x: Double, y: Double, r: Double, color: Int) = shape(color) {
        for (i in 0 until 10) { val w = PI / 2 + i * PI / 5; val q = if (i % 2 == 1) r * .5 else r; if (i == 0) moveTo(x + cos(w) * q, y + sin(w) * q) else lineTo(x + cos(w) * q, y + sin(w) * q) }
        close()
    }
    fun heart(x: Double, y: Double, r: Double, color: Int) = shape(color) {
        moveTo(x, y - r); cubic(x - r * 1.7, y + r * .1, x - r * .8, y + r * 1.3, x, y + r * .45); cubic(x + r * .8, y + r * 1.3, x + r * 1.7, y + r * .1, x, y - r)
    }
}

fun Path.moveTo(x: Double, y: Double) = moveTo(x.toFloat(), y.toFloat())
fun Path.lineTo(x: Double, y: Double) = lineTo(x.toFloat(), y.toFloat())
fun Path.quad(a: Double, b: Double, x: Double, y: Double) = quadTo(a.toFloat(), b.toFloat(), x.toFloat(), y.toFloat())
fun Path.cubic(a: Double, b: Double, c: Double, d: Double, x: Double, y: Double) = cubicTo(a.toFloat(), b.toFloat(), c.toFloat(), d.toFloat(), x.toFloat(), y.toFloat())

fun solid(rgb: Int) = rgb or (0xFF shl 24)
fun blend(a: Int, b: Int, t: Double): Int = Color.rgb(
    (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
)
/** Éclaircit (t > 0) ou assombrit (t < 0). */
fun tint(rgb: Int, t: Double) = blend(rgb, if (t < 0) 0x1A0D33 else 0xFFFFFF, kotlin.math.abs(t))
private fun light(rgb: Int) = (Color.red(rgb) * .299 + Color.green(rgb) * .587 + Color.blue(rgb) * .114) / 255

/** Les dessins posés sur la peau : visages, iris, ventre et flanc. */
class Painter(private val sheet: Sheet, private val growth: Growth, private val emblem: Topic? = null, private val bloom: Int = 0, private val calling: Talent? = null) {
    private val main = solid(sheet.colors.main)
    private val belly = solid(sheet.colors.belly)
    private val accent = solid(sheet.colors.accent)
    private val ink = solid(sheet.colors.ink)
    private val dark = light(main) < .45
    val stroke = if (dark) belly else ink
    val lid = tint(main, -.07)
    private val bare = sheet.eyes == "perles" || sheet.eyes == "points" || sheet.eyes == "reflets"
    private val white = solid(0xFFFAF0)

    val face = Face(sheet, growth)
    private val r = face.radius
    private fun wide(l: Look) = if (l == Look.CURIOUS) 1.14 else 1.0
    fun eyeX(l: Look) = r * wide(l)
    fun eyeY(l: Look) = r * 1.25 * wide(l)

    fun face(size: Int, look: Look): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val b = Brush(bmp)
        b.cell(0f, 0f, size.toFloat(), 1f)
        for (s in intArrayOf(-1, 1)) b.oval(s * (face.x + r * 1.05), face.y - r * 1.5, r * .5, r * .32, accent)
        emblem?.let { b.emblem(it, .0, face.y + r * 2.35, r * .62) }
        val rx = eyeX(look); val ry = eyeY(look)
        for (s in intArrayOf(-1, 1)) {
            val x = s * face.x; val y = face.y
            when (look) {
                Look.HAPPY -> b.arc(x, y - r * .35, r * .8, .35, PI - .7, stroke, r * .34)
                Look.SLEEPY -> b.arc(x, y + r * .35, r * .8, PI + .4, PI - .8, stroke, r * .3)
                else -> {
                    b.oval(x, y, rx, ry, if (bare && !dark) ink else white)
                    if (look == Look.SULKY) {
                        b.c.save()
                        b.c.clipPath(Path().apply { addOval(RectF((x - rx * 1.02).toFloat(), (y - ry * 1.02).toFloat(), (x + rx * 1.02).toFloat(), (y + ry * 1.02).toFloat()), Path.Direction.CW) })
                        b.poly(x, y, tint(main, -.16), -2 * r, ry * .28, 2 * r, ry * .28, 2 * r, 2 * r, -2 * r, 2 * r)
                        b.c.restore()
                        b.stroke(stroke, r * .16) { moveTo(x - rx * .95, y + ry * .28); lineTo(x + rx * .95, y + ry * .28) }
                        b.stroke(stroke, r * .24) { moveTo(x - s * r * .6, y + ry * 1.12); lineTo(x + s * r * .6, y + ry * 1.42) }
                    }
                    if (look == Look.CURIOUS) b.arc(x, y + ry * (if (s > 0) .75 else .5), r * .75, .9, PI - 1.8, stroke, r * .22)
                }
            }
        }
        mouth(b, look)
        return bmp
    }

    private fun mouth(b: Brush, look: Look) {
        val y = face.y - r * 1.25; val w = r * .72; val l = r * .2
        when {
            look == Look.HAPPY -> {
                b.shape(if (dark) solid(0x3A1420) else ink) { moveTo(-w, y + r * .15); quad(.0, y + r * .02, w, y + r * .15); cubic(w, y - r * 1.15, -w, y - r * 1.15, -w, y + r * .15) }
                b.oval(.0, y - r * .55, w * .48, r * .22, solid(0xFF8F9C))
            }
            look == Look.SLEEPY || look == Look.CURIOUS -> b.oval(.0, y - r * .2, r * .2, r * .26, stroke)
            look == Look.SULKY -> b.stroke(stroke, l) { moveTo(-w * .7, y - r * .35); quad(.0, y + r * .3, w * .7, y - r * .35) }
            sheet.mouth == "chat" -> b.stroke(stroke, l) { moveTo(-w, y); quad(-w * .5, y - r * .62, .0, y); quad(w * .5, y - r * .62, w, y) }
            sheet.mouth == "coin" -> b.stroke(stroke, l) { moveTo(-w * .7, y - r * .2); quad(w * .4, y - r * .5, w * .9, y + r * .15) }
            else -> {
                if (sheet.mouth == "croc") b.poly(w * .22, y - r * .24, white, .0, .0, r * .3, .0, r * .15, -r * .38)
                b.stroke(stroke, l) { moveTo(-w, y); quad(.0, y - r * .62, w, y) }
            }
        }
    }

    /** Les iris seuls : le moteur les déplace pour suivre du regard. */
    fun iris(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val b = Brush(bmp)
        b.cell(0f, 0f, size.toFloat(), 1f)
        val a = r; val h = r * 1.25
        val tone = if (light(accent) > .72) tint(accent, -.12) else accent
        for (s in intArrayOf(-1, 1)) {
            val x = s * face.x; val y = face.y
            if (bare && dark) b.oval(x, y, a * .82, h * .84, ink)
            when (sheet.eyes) {
                "reflets" -> { b.oval(x, y - h * .5, a * .62, h * .34, accent); b.oval(x + a * .3, y - h * .05, a * .13, a * .13, Color.WHITE) }
                "ovales" -> { b.oval(x, y, a * .74, h * .8, tone); b.oval(x, y, a * .4, h * .48, ink) }
                "losanges" -> { b.oval(x, y, a * .76, h * .86, tone); b.poly(x, y, ink, .0, h * .5, a * .36, .0, .0, -h * .5, -a * .36, .0) }
                "étoiles" -> { b.star(x, y, a * .78, tone); b.oval(x, y, a * .2, a * .22, ink) }
                "fente" -> { b.oval(x, y, a * .8, h * .86, tone); b.oval(x, y, a * .17, h * .6, ink) }
                "anneaux" -> { b.oval(x, y, a * .74, h * .74, ink); b.oval(x, y, a * .5, h * .5, tone); b.oval(x, y, a * .26, h * .26, ink) }
                "cœurs" -> { b.oval(x, y, a * .8, h * .84, ink); b.heart(x, y - a * .04, a * .55, accent) }
                "bicolores" -> { b.oval(x, y, a * .76, h * .82, if (s > 0) tone else solid(0x5AA7D6)); b.oval(x, y, a * .4, h * .46, ink) }
            }
            val k = if (sheet.eyes == "points") .2 else .29
            b.oval(x - a * .3, y + h * .4, a * k, a * k, Color.WHITE)
        }
        return bmp
    }

    /** À gauche le ventre, à droite le flanc. */
    fun skin(size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size * 2, size, Bitmap.Config.ARGB_8888)
        val b = Brush(bmp)
        b.cell(0f, 0f, size.toFloat(), 1f)
        b.oval(.0, -.08, sheet.build.body[0] * sheet.m.girth * growth.body * .54, sheet.build.body[1] * growth.body * .82, belly)
        if (bloom >= 1) calling?.let { b.calling(it, .0, .02, .17) }
        val wide = sheet.build.body[0] * sheet.m.girth * growth.body * .54; val tall = sheet.build.body[1] * growth.body * .82
        if (bloom >= 3) for (i in 0 until 12) { val a = i * PI / 6; b.oval(cos(a) * wide * .82, -.08 + sin(a) * tall * .84, .032, .032, if (i % 2 == 0) accent else main) }
        if (bloom >= 2) {
            // Des taches, à lui seul, puis des étoiles.
            b.cell(size.toFloat(), 0f, size.toFloat(), .75f); val r = sheet.trait("taches")
            for (i in 0 until 9) { val a = i * 2 * PI / 9 + r.next() * .4; val d = .42 + r.next() * .2; if (bloom >= 4 && i % 2 == 0) b.star(cos(a) * d, sin(a) * d, .1, belly) else (.04 + r.next() * .035).let { q -> b.oval(cos(a) * d, sin(a) * d, q, q, accent) } }
        }
        if (growth.mark > 0) { b.cell(size.toFloat(), 0f, size.toFloat(), .75f); mark(b, .3 * sheet.m.mark * growth.mark) }
        return bmp
    }

    /** Sa vocation, sur le ventre. */
    private fun Brush.calling(t: Talent, x: Double, y: Double, m: Double) {
        when (t) {
            Talent.DRAW -> { stroke(accent, m * .5) { moveTo(x - m * .5, y - m * .5); lineTo(x + m * .6, y + m * .6) }; poly(x - m * .5, y - m * .5, ink, -m * .45, -m * .45, -m * .12, m * .2, m * .2, -m * .12) }
            Talent.SONG -> { oval(x - m * .45, y - m * .6, m * .4, m * .3, accent); oval(x + m * .5, y - m * .4, m * .4, m * .3, accent); stroke(accent, m * .2) { moveTo(x - m * .12, y - m * .6); lineTo(x - m * .12, y + m * .7); lineTo(x + m * .82, y + m * .9); lineTo(x + m * .82, y - m * .4) } }
            Talent.BALL -> { oval(x, y, m * .85, m * .85, accent); stroke(belly, m * .16) { moveTo(x - m * .8, y); quad(x, y + m * .5, x + m * .8, y) }; stroke(belly, m * .16) { moveTo(x, y + m * .85); quad(x - m * .4, y, x, y - m * .85) } }
            Talent.TALK -> { oval(x, y + m * .1, m, m * .72, accent); poly(x, y, accent, -m * .5, -m * .3, -m * .7, -m, .0, -m * .5); for (i in -1..1) oval(x + i * m * .42, y + m * .1, m * .13, m * .13, belly) }
            Talent.FRIENDS -> { heart(x - m * .3, y + m * .1, m * .62, accent); heart(x + m * .55, y - m * .3, m * .42, accent) }
        }
    }

    private fun mark(b: Brush, m: Double) {
        when (sheet.mark) {
            "étoile" -> b.star(.0, .0, m, accent)
            "cœur" -> b.heart(.0, .0, m * .85, accent)
            "lune" -> { b.oval(.0, .0, m * .9, m * .9, accent); b.oval(-m * .38, m * .26, m * .74, m * .74, Color.BLACK, PorterDuff.Mode.DST_OUT) }
            "rayures" -> for (i in -1..1) b.stroke(accent, m * .26) { moveTo(i * m * .72, m * 1.1); quad(i * m * .72 + m * .2, .0, i * m * .72, -m * (if (i != 0) .5 else .8)) }
            "vague" -> b.stroke(accent, m * .34) { moveTo(-.62, .0); for (i in 0 until 4) quad(-.62 + .31 * i + .155, (if (i % 2 == 1) -1 else 1) * m * 1.1, -.62 + .31 * (i + 1), .0) }
            "pois" -> arrayOf(doubleArrayOf(-.3, .15, .3), doubleArrayOf(.05, .28, .22), doubleArrayOf(.02, -.08, .36), doubleArrayOf(.36, .1, .26), doubleArrayOf(-.28, -.22, .2), doubleArrayOf(.32, -.24, .2)).forEach { (x, y, q) -> b.oval(x, y, q * m, q * m, accent) }
            "goutte" -> { b.oval(.0, -m * .35, m * .62, m * .62, accent); b.shape(accent) { moveTo(.0, m); cubic(m * .3, m * .4, m * .7, .0, m * .62, -m * .4); lineTo(-m * .62, -m * .4); cubic(-m * .7, .0, -m * .3, m * .4, .0, m) } }
            "fleur" -> { for (i in 0 until 5) b.oval(sin(i * 1.257) * m * .55, cos(i * 1.257) * m * .55, m * .4, m * .4, accent); b.oval(.0, .0, m * .32, m * .32, belly) }
            "nuage" -> { b.oval(-m * .6, -m * .1, m * .45, m * .4, belly); b.oval(.0, m * .15, m * .6, m * .55, belly); b.oval(m * .65, -m * .1, m * .42, m * .38, belly); b.poly(.0, .0, belly, -m * .6, -m * .5, m * .65, -m * .5, m * .65, -m * .05, -m * .6, -m * .05) }
            "triangles" -> for (i in -1..1) b.poly(i * m * .85, if (i != 0) m * .1 else m * .3, accent, -m * .36, -m * .3, m * .36, -m * .3, .0, m * .4)
            "anneau" -> { b.oval(.0, .0, m * .9, m * .9, accent); b.oval(.0, .0, m * .6, m * .6, main); b.oval(.0, .0, m * .3, m * .3, accent) }
            "losanges" -> for (i in -1..1) b.poly(i * m * .78, .0, if (i != 0) accent else belly, .0, m * .5, m * .3, .0, .0, -m * .5, -m * .3, .0)
            "feuille" -> { b.shape(accent) { moveTo(-m, -m * .5); quad(-m * .5, m * .9, m, m * .6); quad(m * .7, -m * .8, -m, -m * .5) }; b.stroke(belly, m * .1) { moveTo(-m * .7, -m * .35); quad(.0, .0, m * .55, m * .35) } }
            "taches" -> { b.oval(-.2, .16, m * .85, m * .6, accent); b.oval(.3, -.05, m * .6, m * .72, accent); b.oval(-.12, -.28, m * .4, m * .3, accent) }
        }
    }

    /** La marque de l'adulte, sur le front : ce qui l'a le plus passionnée. */
    private fun Brush.emblem(t: Topic, x: Double, y: Double, m: Double) {
        when (t) {
            Topic.SPACE, Topic.SCREEN, Topic.STYLE -> star(x, y, m, accent)
            Topic.FRIENDS, Topic.ANIMALS, Topic.DANCE -> heart(x, y, m * .85, accent)
            Topic.SEA, Topic.FOOD -> { oval(x, y - m * .25, m * .6, m * .6, accent); poly(x, y, accent, .0, m, m * .5, .0, -m * .5, .0) }
            Topic.NATURE, Topic.ART -> { for (i in 0 until 5) oval(x + sin(i * 1.257) * m * .5, y + cos(i * 1.257) * m * .5, m * .36, m * .36, accent); oval(x, y, m * .28, m * .28, belly) }
            Topic.MUSIC -> { oval(x - m * .3, y - m * .5, m * .36, m * .28, accent); stroke(accent, m * .2) { moveTo(x + .0, y - m * .5); lineTo(x, y + m * .7); lineTo(x + m * .5, y + m * .4) } }
            else -> poly(x, y, accent, .0, m, m * .6, .0, .0, -m, -m * .6, .0)
        }
    }
}
