package org.moflo.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.json.JSONArray
import org.json.JSONObject

/** Un trait de crayon. Points x, y alternés, sur une feuille de 1000 sur 750. */
class Trace(val color: Int, val width: Int, val points: IntArray, val his: Boolean = false) {
    val size get() = points.size / 2
    fun x(i: Int) = points[i * 2]
    fun y(i: Int) = points[i * 2 + 1]
    val left get() = (0 until size).minOf(::x)
    val right get() = (0 until size).maxOf(::x)
    val top get() = (0 until size).minOf(::y)
    val bottom get() = (0 until size).maxOf(::y)
    val length by lazy { (1 until size).sumOf { hypot((x(it) - x(it - 1)).toDouble(), (y(it) - y(it - 1)).toDouble()) } }
    val dot get() = length < 30

    /** Un contour refermé, assez grand pour qu'on y loge un visage. */
    val closed: Boolean get() {
        if (size < 8 || minOf(right - left, bottom - top) < 90) return false
        if (hypot((x(0) - x(size - 1)).toDouble(), (y(0) - y(size - 1)).toDouble()) > length * .2) return false
        var area = .0
        for (i in 0 until size) { val j = (i + 1) % size; area += x(i).toDouble() * y(j) - x(j).toDouble() * y(i) }
        // Un gribouillage dense a beaucoup de trait pour peu de surface.
        return abs(area) / 2 > length * length * .03
    }
}

/** Un dessin fait à deux. */
class Drawing(val traces: List<Trace>) {
    fun toJson(): String = JSONObject().put("v", 1).put("traces", JSONArray(traces.map { t ->
        JSONObject().put("c", t.color).put("w", t.width).put("h", t.his).put("p", JSONArray(t.points.toList()))
    })).toString()

    companion object {
        const val W = 1000
        const val H = 750
        fun fromJson(text: String): Drawing {
            val a = JSONObject(text).getJSONArray("traces")
            return Drawing(List(a.length()) { i ->
                val o = a.getJSONObject(i); val p = o.getJSONArray("p")
                Trace(o.getInt("c"), o.getInt("w"), IntArray(p.length()) { p.getInt(it) }, o.getBoolean("h"))
            })
        }
    }
}

/**
 * Il dessine à son tour, d'après ce que tu viens de tracer : un rond reçoit un
 * visage, une tige devient une fleur, des points se relient. Petit, il tremble
 * beaucoup ; grand, presque plus.
 */
class Artist(private val sheet: Sheet, age: Double, private val topics: List<Topic>, private val rank: Int = 0) {
    enum class Kind { FACE, JOIN, WALKER, FLOWER, MOTIF }
    class Reply(val kind: Kind, val traces: List<Trace>)

    private val shake = (.11 - .09 * age.coerceIn(.0, 1.0)) * (1 - .25 * rank)
    /** Son crayon à lui. Une couleur trop pâle ne se verrait pas sur le papier. */
    val color = listOf(sheet.colors.main, sheet.colors.accent).map { it and 0xFFFFFF }.firstOrNull { light(it) < .72 } ?: 0x222A5C
    private var last: Kind? = null
    private var turn = 0

    private fun light(c: Int) = ((c shr 16 and 255) * .3 + (c shr 8 and 255) * .59 + (c and 255) * .11) / 255

    /** [fresh] : ce que tu as tracé depuis son dernier tour. */
    fun reply(all: List<Trace>, fresh: List<Trace>): Reply {
        val r = Rng("${sheet.seed}/dessin/${turn++}/${fresh.sumOf { it.size }}")
        val ring = fresh.lastOrNull { it.closed }
        val dots = fresh.filter { it.dot }
        val line = fresh.lastOrNull { !it.closed && it.length > 220 }
        val reply = when {
            ring != null -> Reply(Kind.FACE, face(ring, r))
            dots.size >= 3 -> Reply(Kind.JOIN, listOf(straight(dots.flatMap { listOf(it.x(0).toDouble(), it.y(0).toDouble()) } + listOf(dots[0].x(0).toDouble(), dots[0].y(0).toDouble()), 12)))
            line != null && line.right - line.left > 2 * (line.bottom - line.top) && line.top > 190 && last != Kind.WALKER -> Reply(Kind.WALKER, walker(line, r))
            line != null && line.bottom - line.top > 1.6 * (line.right - line.left) && line.top > 60 && last != Kind.FLOWER -> Reply(Kind.FLOWER, flower(line, r))
            else -> Reply(Kind.MOTIF, motif(all, r))
        }
        last = reply.kind
        // Avec l'habitude, il ajoute un détail de son cru.
        if (rank >= 1 && reply.kind != Kind.MOTIF && r.next() < .3 + .2 * rank) return Reply(reply.kind, reply.traces + motif(all + reply.traces, r))
        return reply
    }

    /** Un dessin fait sans toi : une promenade, puis de vrais tableaux. [friend] y a sa place. */
    fun alone(night: Long, friend: Sheet? = null): Drawing {
        val r = Rng("${sheet.seed}/seul/$night"); val out = ArrayList<Trace>()
        val low = 560 + r.int(60); val bend = 20 + r.int(50)
        val ground = pen((0..30).flatMap { listOf(30 + it * 31.0, low + sin(it / 30.0 * PI * 2 + r.int(2) * PI) * bend) }, 13, LEAF)
        out += ground
        val slot = if (friend == null) 14 else 9
        fun at(i: Int) = Trace(LEAF, 13, intArrayOf(ground.x(i), ground.y(i), ground.x(i), ground.y(i)))
        out += walker(at(slot), r)
        if (friend != null) out += Artist(friend, 1.0, emptyList()).walker(at(20), r)
        for (i in if (rank >= 3) listOf(3, 26, 29) else listOf(4)) { val x = ground.x(i).toDouble(); val y = ground.y(i).toDouble(); val stem = pen((0..8).flatMap { k -> listOf(x + sin(k * .5) * 6, y - k * (12 + r.int(5))) }, 10, LEAF); out += stem; out += flower(stem, r) }
        if (rank >= 3) {
            out += ring(150.0, 130.0, 52.0, 52.0, r, c = SUN, width = 16); for (k in 0 until 8) { val a = k * PI / 4; out += pen(listOf(150 + cos(a) * 74, 130 + sin(a) * 74, 150 + cos(a) * 104, 130 + sin(a) * 104), 12, SUN) }
            out += pen((0..20).flatMap { listOf(560 + it * 21.0, 330 - 110 * sin(it / 20.0 * PI)) }, 11, 0x9AA5E8)
        }
        out += motif(out, r); if (friend != null) out += pen((0..24).flatMap { k -> val a = k * 2 * PI / 24; val s = sin(a); val x = (ground.x(slot) + ground.x(20)) / 2.0; listOf(x + 46 * s * s * s, 330 - 3 * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a))) }, 12, HEART)
        return Drawing(out + sign())
    }

    /** Sa patte, en bas à droite : c'est signé. */
    fun sign(): List<Trace> = listOf(spot(930.0, 700.0, 30), spot(903.0, 672.0, 15), spot(922.0, 658.0, 15), spot(944.0, 660.0, 15), spot(960.0, 677.0, 15))

    private fun pen(p: List<Double>, width: Int, c: Int = color) =
        Trace(c, width, IntArray(p.size) { p[it].toInt().coerceIn(12, (if (it % 2 == 0) Drawing.W else Drawing.H) - 12) }, true)
    /** Des segments bien droits : sans points intermédiaires, l'adoucissement du trait raboterait les coins. */
    private fun straight(p: List<Double>, width: Int, c: Int = color) = pen((0 until p.size / 2 - 1).flatMap { i ->
        val (x, y) = p[i * 2] to p[i * 2 + 1]; val (u, v) = p[i * 2 + 2] to p[i * 2 + 3]
        (0..8).flatMap { listOf(x + (u - x) * it / 8, y + (v - y) * it / 8) }
    }, width, c)
    private fun spot(x: Double, y: Double, width: Int, c: Int = color) = pen(listOf(x, y, x + 1, y), width, c)

    private fun ring(cx: Double, cy: Double, rx: Double, ry: Double, r: Rng, from: Double = .0, sweep: Double = 2 * PI, width: Int = 12, c: Int = color): Trace {
        val a = r.next() * 6; val b = r.next() * 6; val n = 26
        return pen((0..n).flatMap { i ->
            val w = from + sweep * i / n
            val k = 1 + shake * (sin(w * 2 + a) + .6 * sin(w * 5 + b))
            listOf(cx + cos(w) * rx * k, cy + sin(w) * ry * k)
        }, width, c)
    }

    private fun face(t: Trace, r: Rng): List<Trace> {
        val cx = (t.left + t.right) / 2.0; val cy = (t.top + t.bottom) / 2.0
        val s = minOf(t.right - t.left, t.bottom - t.top).toDouble()
        val eye = (s * .1).toInt().coerceIn(10, 46); val pen = (s * .045).toInt().coerceIn(8, 16)
        val off = { s * shake * .4 * (r.next() - .5) }
        val out = arrayListOf(
            spot(cx - s * .17 + off(), cy - s * .06 + off(), eye), spot(cx + s * .17 + off(), cy - s * .06 + off(), eye),
            ring(cx, cy + s * .06, s * .13, s * .12, r, .2, PI - .4, pen),
            spot(cx - s * .29, cy + s * .08, eye, BLUSH), spot(cx + s * .29, cy + s * .08, eye, BLUSH),
        )
        // S'il reste de la place au-dessus : ses propres antennes.
        if (t.top > s * .3) for (k in listOf(-1, 1)) {
            val x = cx + k * (t.right - t.left) * .17; val end = x + k * s * .1
            out += pen(listOf(x, t.top + s * .03, (x + end) / 2 - k * s * .02, t.top - s * .12, end, t.top - s * .22), pen)
            out += spot(end, t.top - s * .24, (eye * 1.2).toInt())
        }
        return out
    }

    /** Lui, en promenade sur ton trait. */
    private fun walker(t: Trace, r: Rng): List<Trace> {
        val i = (t.size * (.3 + .4 * r.next())).toInt().coerceIn(0, t.size - 1)
        val x = t.x(i).toDouble().coerceIn(90.0, 910.0); val foot = t.y(i) - 10.0; val y = foot - 92
        return listOf(
            ring(x, y, 56.0, 50.0, r), pen(listOf(x - 22, y + 48, x - 26, foot), 12), pen(listOf(x + 20, y + 48, x + 28, foot), 12),
            pen(listOf(x - 20, y - 48, x - 34, y - 84), 9), pen(listOf(x + 20, y - 48, x + 34, y - 84), 9), spot(x - 35, y - 88, 18), spot(x + 35, y - 88, 18),
            spot(x - 6, y - 6, 14), spot(x + 28, y - 6, 14), ring(x + 11, y + 8, 12.0, 10.0, r, .2, PI - .4, 8),
        )
    }

    private fun flower(t: Trace, r: Rng): List<Trace> {
        val up = (0 until t.size).minByOrNull(t::y)!!
        val x = t.x(up).toDouble(); val y = t.y(up).toDouble()
        val mid = (t.top + t.bottom) / 2; val m = (0 until t.size).minByOrNull { abs(t.y(it) - mid) }!!
        val lx = t.x(m).toDouble(); val ly = t.y(m).toDouble()
        return (0 until 5).map { k -> val a = -PI / 2 + k * 2 * PI / 5; ring(x + cos(a) * 42, y + sin(a) * 42, 25.0, 25.0, r, a, width = 11) } +
            spot(x, y, 40, SUN) + pen(listOf(lx, ly, lx + 40, ly - 34, lx + 84, ly - 30, lx + 50, ly + 2, lx, ly), 10, LEAF)
    }

    /** Un petit quelque chose de ses goûts, là où la feuille est vide. */
    private fun motif(all: List<Trace>, r: Rng): List<Trace> {
        val load = Array(12) { r.next() * .5 }
        for (t in all) for (i in 0 until t.size) load[(t.x(i) * 4 / Drawing.W).coerceIn(0, 3) + 4 * (t.y(i) * 3 / Drawing.H).coerceIn(0, 2)] += 1.0
        val cell = load.indices.minByOrNull { load[it] }!!
        val x = (cell % 4 + .5) * 250 + (r.next() - .5) * 40; val y = (cell / 4 + .5) * 250 + (r.next() - .5) * 30
        val t = topics.take(3).ifEmpty { null }?.let { it[r.int(it.size)] }
        fun shape(vararg v: Double) = straight(v.mapIndexed { i, a -> if (i % 2 == 0) x + a * 78 * (1 + shake * (r.next() - .5)) else y + a * 78 * (1 + shake * (r.next() - .5)) }, 12)
        return when (t) {
            Topic.MUSIC, Topic.DANCE -> listOf(spot(x - 30, y + 48, 44), spot(x + 44, y + 34, 44), shape(-.14, .6, -.14, -.7, .8, -.88, .8, .42))
            Topic.SPACE, Topic.SCIENCE -> listOf(straight((0..5).flatMap { k -> val a = -PI / 2 + k * 4 * PI / 5; listOf(x + cos(a) * 80, y + sin(a) * 80) }, 12))
            Topic.SEA, Topic.ANIMALS -> listOf(ring(x - 14, y, 62.0, 38.0, r), shape(.55, .0, 1.05, -.5, 1.05, .5, .55, .0), spot(x - 46, y - 8, 14), ring(x - 84, y - 52, 9.0, 9.0, r, width = 6))
            Topic.NATURE, Topic.SCHOOL, Topic.ART -> listOf(ring(x, y, 40.0, 40.0, r, c = SUN, width = 14)) + (0 until 8).map { k -> val a = k * PI / 4; pen(listOf(x + cos(a) * 58, y + sin(a) * 58, x + cos(a) * 88, y + sin(a) * 88), 11, SUN) }
            Topic.SPORT, Topic.GAMES -> listOf(ring(x, y, 62.0, 62.0, r), ring(x - 62, y, 44.0, 52.0, r, -.9, 1.8), ring(x + 62, y, 44.0, 52.0, r, PI - .9, 1.8))
            Topic.FOOD -> listOf(shape(-.6, -.4, .6, -.4, .0, 1.0, -.6, -.4), ring(x, y - 34, 48.0, 36.0, r, PI, PI), spot(x, y - 78, 20, BLUSH))
            else -> listOf(pen((0..24).flatMap { k -> val a = k * 2 * PI / 24; val s = sin(a); listOf(x + 76 * s * s * s, y - 5 * (13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a))) }, 13, HEART))
        }
    }

    private companion object { const val BLUSH = 0xFFB3A6; const val SUN = 0xFFC048; const val LEAF = 0x4FA884; const val HEART = 0xFF7D6B }
}
