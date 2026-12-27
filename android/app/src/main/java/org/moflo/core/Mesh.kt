package org.moflo.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Les morceaux qui bougent séparément. */
enum class Part { BODY, HEAD, EAR_LEFT, EAR_RIGHT, TAIL, LEG_FL, LEG_FR, LEG_BL, LEG_BR }

enum class Accessory { HAT, GLASSES, SCARF }

private typealias V = DoubleArray

private fun v(x: Double, y: Double, z: Double): V = doubleArrayOf(x, y, z)
private fun add(a: V, b: V, s: Double = 1.0) = v(a[0] + b[0] * s, a[1] + b[1] * s, a[2] + b[2] * s)
private fun mul(a: V, s: Double) = v(a[0] * s, a[1] * s, a[2] * s)
private fun dot(a: V, b: V) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
private fun cross(a: V, b: V) = v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
private fun len(a: V) = sqrt(dot(a, a))
private fun norm(a: V): V { val l = len(a); return mul(a, 1 / if (l == 0.0) 1.0 else l) }
private fun rgb(c: Int) = v((c shr 16 and 255) / 255.0, (c shr 8 and 255) / 255.0, (c and 255) / 255.0)
private fun mix(a: V, b: V, t: Double) = v(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t)

/** Sphère géodésique ; les sommets partagés gardent les irrégularités raccordées. */
private class Geo(n: Int) {
    val points = ArrayList<V>()
    val faces = ArrayList<IntArray>()

    init {
        val g = (1 + sqrt(5.0)) / 2
        val b = arrayOf(v(-1.0, g, .0), v(1.0, g, .0), v(-1.0, -g, .0), v(1.0, -g, .0), v(.0, -1.0, g), v(.0, 1.0, g), v(.0, -1.0, -g), v(.0, 1.0, -g), v(g, .0, -1.0), v(g, .0, 1.0), v(-g, .0, -1.0), v(-g, .0, 1.0))
        val f = intArrayOf(0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11, 1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8, 3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9, 4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1)
        val keys = HashMap<Triple<Long, Long, Long>, Int>()
        fun id(q: V): Int {
            val p = norm(q)
            val k = Triple(Math.round(p[0] * 1e4), Math.round(p[1] * 1e4), Math.round(p[2] * 1e4))
            return keys.getOrPut(k) { points.add(p); points.size - 1 }
        }
        for (t in 0 until 20) {
            val a = b[f[t * 3]]; val c = b[f[t * 3 + 1]]; val d = b[f[t * 3 + 2]]
            fun at(i: Int, j: Int) = id(add(add(mul(a, (n - i - j).toDouble()), c, i.toDouble()), d, j.toDouble()))
            for (i in 0 until n) for (j in 0 until n - i) {
                faces.add(intArrayOf(at(i, j), at(i + 1, j), at(i, j + 1)))
                if (i + j < n - 1) faces.add(intArrayOf(at(i + 1, j), at(i + 1, j + 1), at(i, j + 1)))
            }
        }
    }

    companion object {
        private val cache = arrayOfNulls<Geo>(6)

        @Synchronized
        fun of(n: Int) = cache[n] ?: Geo(n).also { cache[n] = it }
    }
}

/** Place des yeux, dans le repère de la tête. */
class Face(sheet: Sheet, growth: Growth = Growth.ADULT) {
    private val headHeight = sheet.build.head[1] * sheet.m.height
    val radius = min(.2 * sheet.m.eyes * growth.eyes, headHeight * .34)
    val x = max(sheet.build.head[0] * sheet.m.width * sheet.m.gap, radius * 1.35)
    val y = sheet.m.gaze * headHeight
}

/** Les proportions d'un âge : 0 à la naissance, 1 adulte. */
class Growth(val age: Double) {
    private fun ramp(from: Double) = from + (1 - from) * age.coerceIn(.0, 1.0)
    val size = ramp(.68)
    val ears = ramp(.42)
    val tail = ramp(.36)
    val body = ramp(.8)
    val eyes = 2 - ramp(.82)
    val mark = if (age < .12) .0 else ramp(.4)

    companion object {
        val ADULT = Growth(1.0)
    }
}

/**
 * Le maillage d'une créature, en triangles, morceau par morceau.
 *
 * Un sommet : position 3, normale 3, couleur 3, dessin de face 3 (u, v, zone :
 * 0 visage, 1 ventre, -1 rien), dessin de flanc 2.
 */
class Mesh private constructor(val vertices: FloatArray, val ranges: Map<Part, IntRange>, val pivots: Map<Part, FloatArray>, val headTop: Float) {
    val count get() = vertices.size / STRIDE

    companion object {
        const val STRIDE = 14

        fun of(sheet: Sheet, growth: Growth = Growth.ADULT, worn: Set<Accessory> = emptySet()): Mesh = Builder(sheet, growth, worn).run()

        /** Une bille à facettes d'une seule couleur (goûter, balle), sans dessin. */
        fun ball(colors: IntArray, r: Double = 1.0, detail: Int = 2): FloatArray {
            val out = Floats()
            val s = Geo.of(detail)
            s.faces.forEachIndexed { i, t -> out.tri(mul(s.points[t[0]], r), mul(s.points[t[1]], r), mul(s.points[t[2]], r), rgb(colors[i % colors.size])) }
            return out.array()
        }

        /** La couette : un galet de carrés cousus, bombé au-dessus de lui. */
        fun quilt(tones: IntArray, seed: String): FloatArray {
            val r = Rng("$seed/couette"); val v = ball(IntArray(320) { tones[r.int(tones.size)] }, 1.0, 2)
            for (i in v.indices step STRIDE) { v[i] *= .98f; v[i + 1] *= if (v[i + 1] > 0) .5f else .34f; v[i + 2] *= .62f }
            return v
        }

        /** Un carton posé sur le sol, plus sombre sur les côtés, avec sa bande adhésive. */
        fun box(w: Double, h: Double, d: Double, card: Int, tape: Int): FloatArray {
            val out = Floats(); val x = w / 2; val z = d / 2
            fun quad(a: V, b: V, c: V, e: V, col: Int) { out.tri(a, b, c, rgb(col)); out.tri(a, c, e, rgb(col)) }
            fun face(l: Double, r: Double, lo: Double, hi: Double, at: Double, col: Int) = quad(v(l, lo, at), v(r, lo, at), v(r, hi, at), v(l, hi, at), col)
            face(-x, x, .0, h, z, card); face(-w * .09, w * .09, h * .55, h, z + .004, tape)
            quad(v(x, .0, z), v(x, .0, -z), v(x, h, -z), v(x, h, z), card); quad(v(-x, .0, -z), v(-x, .0, z), v(-x, h, z), v(-x, h, -z), card)
            quad(v(-x, h, z), v(x, h, z), v(x, h, -z), v(-x, h, -z), card); quad(v(-w * .09, h + .004, z), v(w * .09, h + .004, z), v(w * .09, h + .004, -z), v(-w * .09, h + .004, -z), tape)
            return out.array()
        }
    }

    private class Floats {
        var a = FloatArray(1 shl 16)
        var n = 0
        private fun put(p: V) { a[n++] = p[0].toFloat(); a[n++] = p[1].toFloat(); a[n++] = p[2].toFloat() }
        fun tri(p: V, q: V, r: V, c: V, front: Array<V>? = null, side: Array<V>? = null) {
            if (n + 3 * STRIDE > a.size) a = a.copyOf(a.size * 2)
            val nn = norm(cross(add(q, p, -1.0), add(r, p, -1.0)))
            var i = 0
            for (s in arrayOf(p, q, r)) {
                put(s); put(nn); put(c)
                put(front?.get(i) ?: NONE)
                val w = side?.get(i)
                a[n++] = w?.get(0)?.toFloat() ?: -9f
                a[n++] = w?.get(1)?.toFloat() ?: -9f
                i++
            }
        }
        fun array() = a.copyOf(n)
        private companion object { val NONE = v(.0, .0, -1.0) }
    }

    private class Builder(val f: Sheet, val g: Growth, val worn: Set<Accessory>) {
        val VIEW = norm(v(.48, .1, .88))
        val UP = v(.0, 1.0, .0)
        val AHEAD = v(.0, .05, 1.0)
        val out = Floats()
        val ranges = LinkedHashMap<Part, IntRange>()
        val pivots = LinkedHashMap<Part, FloatArray>()
        val b = f.build
        val m = f.m
        val rng = Rng(f.facets)
        val main = rgb(f.colors.main); val belly = rgb(f.colors.belly); val accent = rgb(f.colors.accent)
        val dark = mix(main, v(.12, .06, .25), .2)
        val headR = v(b.head[0] * m.width, b.head[1] * m.height, b.head[2])
        val bodyR = v(b.body[0] * m.girth * g.body, b.body[1] * g.body, b.body[2] * m.girth * g.body)
        val bodyY = bodyR[1] + .13
        val headY = bodyY + bodyR[1] * b.gap + headR[1] * .62
        val headC = v(.0, headY, .1)
        val bodyC = v(.0, bodyY, -.06)
        val solids = ArrayList<Array<V>>()

        fun part(p: Part, pivot: V, draw: () -> Unit) {
            val from = out.n / STRIDE
            draw()
            ranges[p] = from until out.n / STRIDE
            pivots[p] = floatArrayOf(pivot[0].toFloat(), pivot[1].toFloat(), pivot[2].toFloat())
        }

        /** Déformation commune à la tête, au corps et au bonnet. */
        fun shape(d: V, r: V, c: V, e: Double, p: Double, k: Double): V {
            val q = (abs(d[0]).pow(k) + abs(d[1]).pow(k) + abs(d[2]).pow(k)).pow(1 / k)
            var x = d[0] / q; var y = d[1] / q; var z = d[2] / q
            val s = 1 - e * y
            if (y > 0) { val w = 1 - p * .55 * y; x *= w; z *= w; y += p * y.pow(4) }
            return v(c[0] + x * s * r[0], c[1] + y * r[1], c[2] + z * s * r[2])
        }

        fun head(d: V) = shape(norm(d), headR, headC, b.flare, b.point, b.round)

        fun mass(r: V, c: V, e: Double, p: Double, k: Double, region: Int) {
            val s = Geo.of(3)
            val pts = s.points.map { d -> shape(d, v(r[0] * jitter(), r[1] * jitter(), r[2] * jitter()), c, e, p, k) }
            for (t in s.faces) {
                val q = arrayOf(pts[t[0]], pts[t[1]], pts[t[2]])
                solids.add(q)
                val d = norm(add(mul(add(add(q[0], q[1]), q[2]), 1.0 / 3), c, -1.0))
                val front = if (d[2] > .08) Array(3) { v(.5 + (q[it][0] - c[0]) / 2, .5 - (q[it][1] - c[1]) / 2, region.toDouble()) } else null
                val side = if (region == 1 && abs(d[0]) > .22 && d[2] < .85) Array(3) { v(.5 - (q[it][2] - c[2] - .06) / 1.5, .5 - (q[it][1] - c[1] - .06) / 1.5, .0) } else null
                out.tri(q[0], q[1], q[2], main, front, side)
            }
        }

        fun jitter() = 1 + (rng.next() - .5) * .07

        fun ball(c: V, r: V, col: V, n: Int = 2) {
            val s = Geo.of(n)
            fun p(i: Int) = s.points[i].let { v(c[0] + it[0] * r[0], c[1] + it[1] * r[1], c[2] + it[2] * r[2]) }
            for (t in s.faces) out.tri(p(t[0]), p(t[1]), p(t[2]), col)
        }

        fun cube(r: Double) = v(r, r, r)

        /** Tube à section elliptique : cornes, feuilles, tiges, écharpes. */
        fun tube(path: List<V>, wide: DoubleArray, thick: DoubleArray, facing: V = VIEW, n: Int = 6, col: (Int) -> V) {
            val l = path.size
            val rings = List(l) { i ->
                val t = norm(add(path[min(i + 1, l - 1)], path[max(i - 1, 0)], -1.0))
                var a = add(facing, t, -dot(facing, t))
                if (len(a) < .05) a = cross(t, v(1.0, .2, .0))
                a = norm(a)
                val w = cross(t, a)
                Array(n) { j -> val x = j.toDouble() / n * PI * 2; add(add(path[i], w, cos(x) * wide[i]), a, sin(x) * thick[i]) }
            }
            for (i in 0 until l - 1) for (j in 0 until n) {
                val k = (j + 1) % n
                if (wide[i] > 0) out.tri(rings[i][j], rings[i][k], rings[i + 1][j], col(i))
                if (wide[i + 1] > 0) out.tri(rings[i][k], rings[i + 1][k], rings[i + 1][j], col(i))
            }
            for (i in intArrayOf(0, l - 1)) if (wide[i] > 0) for (j in 0 until n) out.tri(path[i], rings[i][j], rings[i][(j + 1) % n], col(if (i > 0) i - 1 else 0))
        }

        fun even(n: Int, r: Double) = DoubleArray(n) { r }
        val profile = doubleArrayOf(.42, .92, 1.0, .66, .0)

        fun leaf(p: V, direction: V, l: Double, w: Double, col: V, inside: V?, facing: V = VIEW, bend: V = v(.0, .0, .0)) {
            val dir = norm(direction)
            fun path(q: V, k: Double) = List(5) { val t = it / 4.0 * k; add(add(q, dir, l * t), bend, t * t * l) }
            tube(path(p, 1.0), profile.map { it * w }.toDoubleArray(), profile.map { it * w * .32 }.toDoubleArray(), facing) { col }
            if (inside != null) tube(path(add(add(p, dir, l * .06), facing, w * .17), .8), profile.map { it * w * .6 }.toDoubleArray(), profile.map { it * w * .2 }.toDoubleArray(), facing) { inside }
        }

        fun curve(n: Int, fn: (Double) -> V) = List(n) { fn(it.toDouble() / (n - 1)) }

        fun run(): Mesh {
            part(Part.BODY, v(.0, .1, .0)) { mass(bodyR, bodyC, .06, .0, 2.2, 1) }
            val neck = v(.0, headY - headR[1] * .72, .04)
            part(Part.HEAD, neck) {
                mass(headR, headC, b.flare, b.point, b.round, 0)
                if (Accessory.HAT in worn) hat()
                if (Accessory.GLASSES in worn) glasses()
            }
            // Le foulard entoure le cou : il suit le corps.
            if (Accessory.SCARF in worn) part(Part.BODY.also { bodyRange = ranges[it] }, v(.0, .1, .0)) { scarf() }
            for (x in intArrayOf(-1, 1)) for (z in intArrayOf(-1, 1)) {
                val c = v(x * bodyR[0] * .54, .17, bodyC[2] + z * bodyR[2] * .52)
                part(if (z > 0) (if (x < 0) Part.LEG_FL else Part.LEG_FR) else if (x < 0) Part.LEG_BL else Part.LEG_BR, v(c[0], .34, c[2])) {
                    val s = Geo.of(2)
                    fun p(i: Int) = s.points[i].let { v(c[0] + it[0] * .2, max(.0, c[1] + it[1] * .23), c[2] + it[2] * .21) }
                    for (t in s.faces) out.tri(p(t[0]), p(t[1]), p(t[2]), if (z > 0) main else dark)
                }
            }
            for (x in intArrayOf(-1, 1)) part(if (x < 0) Part.EAR_LEFT else Part.EAR_RIGHT, base(x, .45, .8)) { ear(x) }
            part(Part.TAIL, tailBase) { tail() }
            bodyRange?.let { extra = ranges[Part.BODY]; ranges[Part.BODY] = it }
            return Mesh(out.array(), ranges, pivots, (headY + headR[1] * (1 + b.point)).toFloat()).also { it.scarf = extra }
        }

        var bodyRange: IntRange? = null
        var extra: IntRange? = null

        fun base(x: Int, h: Double = .2 + m.angle, q: Double = .9): V {
            val p = head(v(cos(h), sin(h), .0))
            return v(x * p[0] * q, headC[1] + (p[1] - headC[1]) * q, headC[2] - .02)
        }

        /** Oreilles : sur les côtés, sous la zone du bonnet. */
        fun ear(x: Int) {
            val e = m.ears * g.ears
            fun d(a: Double, c: Double) = v(x * a, c + m.angle, .0)
            when (f.ears) {
                "feuilles" -> leaf(base(x), d(1.0, .05), .62 * e, .2 * e, main, belly, AHEAD, v(.0, -.25, .0))
                "tombantes" -> leaf(base(x, .42), d(1.0, .1), .86 * e, .22 * e, main, accent, AHEAD, v(-x * .45, -1.0, .0))
                "chat" -> leaf(base(x, .72), d(.62, 1.0), .5 * e, .27 * e, main, accent, AHEAD)
                "rondes" -> {
                    val p = add(base(x, .62), d(.24 * e, .16 * e))
                    ball(p, v(.3 * e, .3 * e, .12), main)
                    ball(add(p, v(.0, .0, .08)), v(.19 * e, .19 * e, .08), belly)
                }
                "lapin" -> leaf(base(x, .78), d(.42, 1.0), 1.02 * e, .17 * e, main, belly, AHEAD, v(x * .3, -.12, .0))
                "cornes" -> {
                    val r = doubleArrayOf(.15, .125, .095, .055, .0)
                    tube(curve(5) { t -> add(base(x, .62), v(x * (.34 * t - .1 * t * t) * e, .46 * t * t * e + .1 * t, .0)) }, r, r, AHEAD) { if (it % 2 == 1) belly else accent }
                }
                "antennes" -> {
                    val path = curve(5) { t -> add(base(x, .8), v(x * .42 * t * e, (.62 * t - .2 * t * t) * e, .05 * t)) }
                    tube(path, even(5, .045), even(5, .045), AHEAD) { dark }
                    ball(path[4], cube(.14 * e), accent)
                }
                "nageoires" -> doubleArrayOf(.62, .12, -.38).forEachIndexed { i, h -> leaf(base(x, .18, .88), d(1.0, h), doubleArrayOf(.52, .62, .42)[i] * e, .12 * e, if (i == 1) accent else main, null, AHEAD) }
                "axolotl" -> doubleArrayOf(.75, .2, -.3).forEach { h ->
                    val p = base(x, .15 + h * .4)
                    val q = add(p, d(.36 * e, h * .34 * e))
                    tube(listOf(p, q), doubleArrayOf(.07, .05), doubleArrayOf(.07, .05), AHEAD, 5) { main }
                    ball(q, v(.12 * e, .12 * e, .1 * e), accent, 1)
                }
                "demi-lunes" -> tube(
                    curve(7) { t -> val w = -1.1 + 2.5 * t; add(base(x, .3), v(x * (cos(w) * .36 - .06) * e, sin(w) * .36 * e, .0)) },
                    doubleArrayOf(.0, .08, .13, .15, .13, .08, .0).map { it * e }.toDoubleArray(), doubleArrayOf(.0, .05, .07, .08, .07, .05, .0), AHEAD,
                ) { accent }
                "plumes" -> {
                    leaf(base(x, .4), d(.9, .75), .7 * e, .13 * e, main, belly, AHEAD, v(.0, -.2, .0))
                    leaf(base(x, .4), d(1.0, .15), .52 * e, .13 * e, accent, null, AHEAD, v(.0, -.2, .0))
                }
                "boutons" -> ball(add(base(x, .55), d(.06, .04)), v(.2 * e, .2 * e, .17), accent, 1)
            }
        }

        val tailBase = v(bodyR[0] * .42, bodyY + .06, bodyC[2] - bodyR[2] * .72)

        /** Queue : part du dos, déportée pour rester visible de trois quarts. */
        fun tail() {
            val q = m.tail * 1.12 * g.tail
            val p0 = tailBase
            val d = norm(v(.78, .42, -.5))
            val w = norm(cross(UP, VIEW))
            fun stem(l: Double, r: Double): V {
                val path = curve(5) { t -> add(add(p0, d, l * t), UP, .28 * l * t * t) }
                tube(path, even(5, r), even(5, r)) { main }
                return path[4]
            }
            fun scaled(vararg r: Double) = r.map { it * q }.toDoubleArray()
            when (f.tail) {
                "feuille" -> leaf(p0, add(d, UP, .35), .95 * q, .24 * q, main, accent)
                "double feuille" -> {
                    leaf(p0, add(d, UP, 1.0), .8 * q, .2 * q, accent, belly)
                    leaf(p0, add(d, UP, -.1), .8 * q, .2 * q, accent, belly)
                }
                "pompon" -> ball(stem(.5 * q, .06), cube(.25 * q), accent)
                "spirale" -> {
                    val n = 15
                    val path = listOf(p0) + curve(n) { t ->
                        val a = t * 8.2 - 1.2; val r = (.34 - .25 * t) * q
                        add(add(add(p0, d, .5 * q), w, -cos(a) * r), UP, .12 * q + sin(a) * r)
                    }
                    val r = DoubleArray(n + 1) { .1 - .05 * it / n }
                    tube(path, r, r) { if (it > n - 5) accent else main }
                }
                "panache" -> {
                    val r = scaled(.1, .22, .29, .27, .16, .0)
                    tube(curve(6) { t -> add(add(p0, d, .8 * q * t), UP, .62 * q * t * t) }, r, r) { if (it > 2) belly else main }
                }
                "perle" -> ball(stem(.78 * q, .05), cube(.13 * q), accent, 1)
                "nageoire" -> {
                    val p = add(stem(.34 * q, .11), d, -.06)
                    leaf(p, add(d, UP, 1.3), .56 * q, .17 * q, accent, null)
                    leaf(p, add(d, UP, -.9), .56 * q, .17 * q, accent, null)
                }
                "boule" -> ball(add(p0, d, .14), cube(.24 * q), belly)
                "étoile" -> {
                    val p = add(stem(.5 * q, .06), d, .12)
                    for (i in 0 until 5) { val a = i / 5.0 * PI * 2 + 1.57; leaf(p, add(mul(w, -cos(a)), UP, sin(a)), .32 * q, .12 * q, accent, null) }
                }
                "fleur" -> {
                    val p = add(stem(.5 * q, .05), d, .1)
                    for (i in 0 until 5) { val a = i / 5.0 * PI * 2 + 1.57; ball(add(add(p, w, -cos(a) * .17 * q), UP, sin(a) * .17 * q), v(.12 * q, .12 * q, .08 * q), accent, 1) }
                    ball(add(p, VIEW, .07), cube(.1 * q), belly, 1)
                }
                "goutte" -> {
                    val p = stem(.32 * q, .07)
                    val r = scaled(.08, .22, .24, .14, .0)
                    tube(curve(5) { t -> add(add(p, d, .5 * q * t - .05), UP, .3 * q * t) }, r, r) { accent }
                }
                "annelée" -> {
                    val r = DoubleArray(8) { if (it == 7) .0 else (.15 - .06 * it / 7.0) * q }
                    tube(curve(8) { t -> add(add(p0, d, .85 * q * t), UP, .5 * q * sin(t * 2.4)) }, r, r) { if (it % 2 == 1) accent else main }
                }
            }
        }

        /** Distance de l'axe à la surface, à la hauteur y, dans la direction a. */
        fun radius(y: Double, a: Double): Double {
            val d = v(sin(a), .0, cos(a)); val o = v(.0, y, .02)
            val r = solids.maxOf { hit(o, d, it) }
            return if (r > 0) r else .5
        }

        fun ring(n: Int, fn: (Double) -> V) = curve(n) { fn(it * PI * 2) }

        fun hat() {
            val cut = .42
            val s = Geo.of(4)
            val pts = s.points.map { add(headC, add(head(it), headC, -1.0), 1.07) }
            for (t in s.faces) if (t.all { s.points[it][1] > cut - .12 }) out.tri(pts[t[0]], pts[t[1]], pts[t[2]], accent)
            val r = sqrt(1 - cut * cut)
            tube(ring(17) { a -> add(headC, add(head(v(sin(a) * r, cut, cos(a) * r)), headC, -1.0), 1.06) }, even(17, .1), even(17, .07), v(.0, 1.0, .001)) { belly }
            ball(add(headC, v(.0, headR[1] * (1.07 + b.point * 1.07) + .1, .0)), cube(.17), belly)
        }

        fun glasses() {
            val face = Face(f, g)
            val r = face.radius * 1.32
            val y = headY + face.y
            val o = v(face.x, y, -3.0)
            val z = solids.maxOf { h -> hit(o, v(.0, .0, 1.0), h).let { if (it > 0) it else -9.0 } } - 3 + .1
            val black = v(.2, .14, .2)
            for (x in intArrayOf(-1, 1)) {
                tube(ring(15) { a -> v(x * face.x + cos(a) * r, y + sin(a) * r, z) }, even(15, .032), even(15, .032), v(.0, .0, 1.0), 5) { black }
                val p = head(v(.98, face.y / headR[1] * .9, .1))
                tube(listOf(v(x * (face.x + r), y, z), v(x * p[0] * 1.03, y, p[2])), even(2, .028), even(2, .028), UP, 5) { black }
            }
            tube(listOf(v(-(face.x - r), y, z), v(face.x - r, y, z)), even(2, .03), even(2, .03), UP, 5) { black }
        }

        fun scarf() {
            // Le cou est la hauteur la plus étroite entre le corps et la tête.
            val low = bodyY + bodyR[1] * .35
            val high = headY - headR[1] * .35
            val y = (0..10).map { low + (high - low) * it / 10 }.minByOrNull { radius(it, .4) }!!
            tube(ring(19) { a -> val r = radius(y, a) + .03; v(sin(a) * r, y - .04 * cos(a), .02 + cos(a) * r) }, even(19, .1), even(19, .12), UP) { if (it % 4 < 2) accent else belly }
            val a = -.35; val r = radius(y, a) + .1
            val p = v(sin(a) * r, y - .04, .02 + cos(a) * r)
            tube(listOf(p, add(p, v(-.03, -.2, .07)), add(p, v(-.05, -.4, .06))), doubleArrayOf(.09, .12, .13), doubleArrayOf(.05, .04, .03), v(.0, .1, 1.0)) { if (it > 0) belly else accent }
        }

        fun hit(o: V, d: V, t: Array<V>): Double {
            val u = add(t[1], t[0], -1.0); val w = add(t[2], t[0], -1.0)
            val h = cross(d, w); val k = dot(u, h)
            if (abs(k) < 1e-7) return .0
            val s = add(o, t[0], -1.0); val x = dot(s, h) / k
            if (x < 0 || x > 1) return .0
            val q = cross(s, u); val y = dot(d, q) / k
            return if (y < 0 || x + y > 1) .0 else dot(w, q) / k
        }
    }

    /** Le foulard : tracé avec le corps, dans son propre intervalle. */
    var scarf: IntRange? = null
        private set
}
