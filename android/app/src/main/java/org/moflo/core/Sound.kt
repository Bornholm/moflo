package org.moflo.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Tout ce qui s'entend, hors paroles. */
enum class Noise(
    /** Sort de sa bouche : une seule voix à la fois. */
    val mouth: Boolean = false,
    val gain: Double = .5,
) {
    STEP(gain = .1), HOP(gain = .3), LAND(gain = .42), WHOOSH(gain = .3), BOUNCE(gain = .42), HEADER(gain = .5), KICK(gain = .5),
    KNOCK(gain = .5), SLAP(gain = .7), CHIME(gain = .5), BOING(gain = .5), SLIDE(gain = .35), POP(gain = .3), MUNCH(gain = .4), RUSTLE(gain = .3),
    SING(true, .75), DANCE(true, .7), LAUGH(true, .75), YAWN(true, .6), STRETCH(true, .55), SNIFF(true, .35), GASP(true, .6),
    COO(true, .55), MUTTER(true, .4), WHEE(true, .7), GRUMBLE(true, .55), DIZZY(true, .6), HUM(true, .4), SQUEAK(true, .6), BREATH(true, .16),
}

/** Les voyelles, par leurs trois résonances. */
private enum class Vowel(val a: Double, val b: Double, val c: Double) {
    A(850.0, 1400.0, 2800.0), E(520.0, 1900.0, 2700.0), I(330.0, 2450.0, 3200.0), O(520.0, 920.0, 2600.0), U(350.0, 760.0, 2400.0)
}

private class Note(
    val hz: Double, val seconds: Double, val glide: Double = .0, val from: Vowel = Vowel.A, val to: Vowel = from,
    /** Part de souffle. */
    val air: Double = .04, val loud: Double = 1.0, val rest: Double = .018,
    /** Attaque : 0 douce, 1 percutante. */
    val hit: Double = .0,
)

/**
 * Le studio : la voix et les bruits d'une créature, calculés échantillon par
 * échantillon. Aucun fichier son. Hauteur, timbre, débit et refrain viennent
 * de la graine ; la voix descend en grandissant.
 */
class Studio(private val sheet: Sheet, private val young: Double) {
    private val r = sheet.trait("voix")
    private val pitch = (300 + r.next() * 330) * (1.28 - .28 * young)
    private val rough = r.next() * .5
    private val vibrato = 5 + r.next() * 4
    private val pace = .085 + r.next() * .05
    private val glide = r.next() * .5 - .15
    /** Plus la créature est petite, plus sa gorge résonne haut. */
    private val throat = 1.2 + r.next() * .45
    private val nose = r.next()

    /** Son refrain à lui, pour la vie : hauteurs et durées, en temps. */
    val tune: List<Pair<Int, Double>> = sheet.trait("refrain").let { t ->
        val scale = if (t.next() < .7) intArrayOf(0, 2, 4, 7, 9, 12) else intArrayOf(0, 3, 5, 7, 10, 12)
        val beat = List(4) { if (t.next() < .45) listOf(.5, .5) else if (t.next() < .3) listOf(.75, .25) else listOf(1.0) }.flatten()
        var at = 1 + t.int(3)
        beat.mapIndexed { i, d -> if (i == beat.size - 1) at = if (t.next() < .6) 0 else 5 else if (i > 0) at = (at + t.int(5) - 2).coerceIn(0, 5); scale[at] to d }
    }

    private fun up(semi: Double) = pitch * 2.0.pow(semi / 12)

    // ---- Paroles ----

    /** Chaque syllabe écrite se prononce : on croit presque comprendre. */
    fun speak(text: String, excited: Double = .5): FloatArray {
        val rng = Rng(text)
        val scale = doubleArrayOf(.0, 2.0, 4.0, 7.0, 9.0, 12.0)
        val out = ArrayList<Note>()
        val clean = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).filter { it.code < 0x300 }
        val syllables = Regex("[^aeiouy]{0,3}?[aeiouy]+").findAll(clean).map { it.value }.toList()
        // Une longue phrase saute des syllabes : elle tient en deux secondes.
        val keep = if (syllables.size > 13) syllables.filterIndexed { i, _ -> i * 13 / syllables.size != (i - 1) * 13 / syllables.size || i == 0 } else syllables.ifEmpty { listOf("mu") }
        keep.forEachIndexed { i, s ->
            val vowel = when (s.last()) { 'a' -> Vowel.A; 'e' -> Vowel.E; 'i', 'y' -> Vowel.I; 'o' -> Vowel.O; else -> Vowel.U }
            val head = s.firstOrNull { it.isLetter() } ?: 'a'
            val end = i == keep.size - 1
            val asks = clean.trimEnd().endsWith("?") && i >= keep.size - 2
            val semi = scale[rng.int(3 + (3 * excited).toInt())] - 2 + (if (asks) 5 else 0) - if (end && !asks) 1.5 else .0
            out += Note(up(semi), pace * (.85 + .45 * rng.next()) * (if (end) 1.5 else 1.0), if (asks) .35 else glide * (if (end) .4 else 1.0), if (head in "mn") Vowel.U else vowel, vowel, .03, if (i == 0) 1.0 else .8 + .2 * rng.next(), if (' ' in s || ',' in s || '.' in s) .05 else .012, if (head in "ptkcqbdg") .8 else if (head in "sfjzvh") .4 else .0)
        }
        return level(utter(out), .75)
    }

    fun feel(f: Feeling): FloatArray? {
        fun n(semi: Double, d: Double, g: Double, a: Vowel, b: Vowel = a, air: Double = .04) = Note(up(semi), d, g, a, b, air)
        val notes = when (f) {
            Feeling.DELIGHT -> listOf(n(4.0, .1, .3, Vowel.I), n(8.0, .1, .3, Vowel.I), n(13.0, .26, .3, Vowel.U, Vowel.I))
            Feeling.PROUD -> listOf(n(4.0, .11, .0, Vowel.A), n(7.0, .11, .0, Vowel.A), n(11.0, .11, .0, Vowel.A), n(16.0, .36, .1, Vowel.A, Vowel.I))
            Feeling.PLEASED -> listOf(n(3.0, .24, .3, Vowel.U, Vowel.A))
            Feeling.SURPRISED -> listOf(n(3.0, .2, .8, Vowel.O, Vowel.A, .15))
            Feeling.CURIOUS -> listOf(n(.0, .12, .1, Vowel.O), n(4.0, .24, .5, Vowel.O, Vowel.I))
            Feeling.MEH -> listOf(n(-1.0, .16, -.2, Vowel.E), n(-4.0, .32, -.35, Vowel.E, Vowel.U))
            Feeling.CALM -> listOf(n(-1.0, .34, -.12, Vowel.U, Vowel.O, .1))
            Feeling.SLEEPY -> listOf(n(-5.0, .5, -.15, Vowel.U, Vowel.U, .3))
        }
        return level(utter(notes), if (f == Feeling.SLEEPY) .3 else .75)
    }

    /** Cinq notes, pour les jeux et le salut. */
    fun tone(i: Int) = level(utter(listOf(Note(up(doubleArrayOf(.0, 4.0, 7.0, 12.0, 9.0)[i % 5]), .3, .03, Vowel.entries[i % 5], Vowel.entries[i % 5], .02, 1.0, .01, .5))), .7)

    // ---- Bruits ----

    /** Un bruit prêt à jouer, déjà à son volume. */
    fun noise(n: Noise, take: Int = 0): FloatArray {
        val v = Rng("${sheet.seed}/${n.name}/$take")
        fun j(a: Double) = 1 + (v.next() - .5) * 2 * a
        fun note(semi: Double, d: Double, g: Double, a: Vowel, b: Vowel = a, air: Double = .04, loud: Double = 1.0, rest: Double = .018) = Note(up(semi), d, g, a, b, air, loud, rest)
        val raw = when (n) {
            Noise.STEP -> knock(260 * j(.2), .6, .045, .5, v)
            Noise.HOP -> sweep(240 * j(.1), 640 * j(.1), .13, .15)
            Noise.LAND -> knock(170 * j(.12), .55, .16, .35, v)
            Noise.WHOOSH -> wind(.34, 500.0, 1900.0, v)
            Noise.BOUNCE -> knock(330 * j(.08), .6, .11, .12, v)
            Noise.HEADER -> mix(knock(560 * j(.08), .7, .1, .15, v), sweep(900.0, 1300.0, .05, .1))
            Noise.KICK -> knock(230 * j(.1), .45, .13, .5, v)
            Noise.KNOCK -> join(List(3) { glass(j(.03), v) }, .17)
            Noise.SLAP -> mix(wind(.07, 2600.0, 1200.0, v), knock(300.0, .5, .1, .8, v))
            Noise.CHIME -> join(listOf(.0, 4.0, 7.0, 12.0).map { bell(up(it + 12).coerceIn(600.0, 1800.0)) }, .085)
            Noise.BOING -> spring(.55)
            Noise.SLIDE -> sweep(1100 * j(.1), 620 * j(.1), .34, .5)
            Noise.POP -> sweep(420 * j(.06), 900.0, .05, .1)
            Noise.MUNCH -> join(List(6) { crunch(v) }, .4)
            Noise.RUSTLE -> join(List(3) { wind(.12, 2200 * j(.2), 1500.0, v) }, .1)
            Noise.SING -> song(2.9, .72, listOf(Vowel.A, Vowel.O, Vowel.A, Vowel.U))
            Noise.DANCE -> song(3.5, .6, listOf(Vowel.U, Vowel.A)).also { s -> for (b in 0 until 6) add(s, knock(if (b % 2 == 0) 170.0 else 420.0, .6, .1, if (b % 2 == 0) .25 else .9, v), (b * .6 * RATE).toInt(), .5) }
            Noise.LAUGH -> utter(List(6) { i -> note(7 - i * .9 + v.next(), .1, -.25, Vowel.I, Vowel.E, .12, 1 - i * .08, .045) })
            Noise.YAWN -> utter(listOf(note(2.0, 1.35, -.5, Vowel.U, Vowel.A, .28), note(-6.0, .3, -.2, Vowel.A, Vowel.U, .5, .5, .0)))
            Noise.STRETCH -> utter(listOf(note(-2.0, .95, .55, Vowel.I, Vowel.I, .1), note(-3.0, .4, -.4, Vowel.A, Vowel.O, .4, .7)))
            Noise.SNIFF -> join(List(4) { wind(.1, 1500 * j(.1), 2700.0, v) }, .24)
            Noise.GASP -> utter(listOf(note(6.0, .24, .7, Vowel.O, Vowel.I, .3)))
            Noise.COO -> utter(listOf(note(1.0 + v.next() * 3, .34, .18, Vowel.U, Vowel.O, .08), note(4.0, .42, -.2, Vowel.O, Vowel.U, .1, .8)))
            Noise.MUTTER -> utter(List(2 + v.int(4)) { note(-3 + v.next() * 7, .08 + v.next() * .1, v.next() * .5 - .2, Vowel.entries[v.int(5)], Vowel.entries[v.int(5)], .08, .7 + v.next() * .3, .02 + v.next() * .07) })
            Noise.WHEE -> utter(listOf(note(3.0, .85, .75, Vowel.U, Vowel.I, .06)))
            Noise.GRUMBLE -> utter(listOf(note(-7.0, .5, -.2, Vowel.O, Vowel.U, .12), note(-9.0, .35, .1, Vowel.U, Vowel.U, .12, .7)))
            Noise.DIZZY -> utter(List(5) { i -> note(7.0 - i * 2.5, .34, if (i % 2 == 0) .3 else -.3, Vowel.O, Vowel.U, .08, 1 - i * .1, .0) })
            Noise.HUM -> song(2.9, 1.0, listOf(Vowel.U, Vowel.U), -5.0)
            Noise.SQUEAK -> utter(List(3) { note(12 + v.next() * 4, .09, .4, Vowel.I, Vowel.I, .08, 1.0, .05) })
            Noise.BREATH -> wind(1.7, 420.0, 300.0, v)
        }
        return level(raw, n.gain)
    }

    /** Un ronronnement de quelques secondes, dont la fin rejoint le début. */
    fun purr(): FloatArray {
        val beats = 66; val size = beats * (RATE / 24)
        val v = Rng("${sheet.seed}/ronron"); val out = FloatArray(size)
        val low = Low(520.0); val low2 = Low(900.0); var phase = .0
        // Un tour à vide : les filtres finissent dans l'état où ils commencent, ou presque.
        for (turn in 0..1) for (i in 0 until size) {
            val beat = (i % (RATE / 24)) / (RATE / 24.0)
            val breath = .62 + .38 * sin(2 * PI * i / size)
            phase += 2 * PI * (pitch * .42) / RATE
            val s = low2.go(low.go(v.next() * 2 - 1) * 3.2 + .22 * sin(phase) + .16 * sin(2 * phase))
            if (turn == 1) out[i] = (s * breath * min(1.0, beat * 9) * exp(-beat * 3.2)).toFloat()
        }
        val fade = RATE / 50
        for (i in 0 until fade) { val k = i / fade.toFloat(); out[i] *= k; out[size - 1 - i] *= k }
        return level(out, .3)
    }

    /** Le dehors, entendu par la fenêtre. */
    fun outside(night: Boolean, take: Int): FloatArray {
        val v = Rng("${sheet.seed}/dehors/$take")
        if (night) return level(join(List(3 + v.int(3)) { sing(4300.0 + 200 * v.next(), 4300.0, .16, 34.0) }, .3), .035)
        val base = 2300 + v.next() * 900
        return level(join(List(2 + v.int(5)) { sing(base * (.9 + .5 * v.next()), base * (.9 + .5 * v.next()), .07 + .1 * v.next(), 22.0) }, .13 + .06 * v.next()), .06)
    }

    private fun song(seconds: Double, beat: Double, vowels: List<Vowel>, down: Double = .0): FloatArray {
        val out = ArrayList<Note>(); var t = .0; var i = 0
        // Petit, il chante un peu à côté ; il s'accorde en grandissant.
        val off = Rng("${sheet.seed}/justesse")
        while (true) {
            val (semi, d) = tune[i % tune.size]; val s = d * beat
            if (t + s > seconds + .05) break
            out += Note(up(semi + down + (off.next() - .5) * 1.6 * (1 - young)), s - .03, .0, vowels[i % vowels.size], vowels[(i + 1) % vowels.size], .05, if (i % 2 == 0) 1.0 else .85, .03)
            t += s; i++
        }
        return utter(out)
    }

    // ---- Fabrication ----

    /** La gorge : des harmoniques, pesées par les résonances de la voyelle, plus un peu de souffle. */
    private fun utter(notes: List<Note>): FloatArray {
        val out = FloatArray(notes.sumOf { ((it.seconds + it.rest) * RATE).toInt() } + 8)
        val hiss = Rng("${sheet.seed}/souffle"); val soft = Low(3800.0)
        var at = 0; var phase = .0
        val amp = DoubleArray(MOST + 1)
        for (n in notes) {
            val len = (n.seconds * RATE).toInt()
            var count = 1; var hz = n.hz; var total = 1.0
            for (i in 0 until len) {
                val t = i / len.toDouble()
                if (i % 96 == 0) {
                    // Le vibrato n'arrive que sur les notes tenues.
                    val shake = min(1.0, max(.0, i / RATE.toDouble() - .12) * 6)
                    hz = max(60.0, n.hz * (1 + n.glide * t * .6) * (1 + .016 * shake * sin(2 * PI * vibrato * i / RATE)))
                    count = min(MOST, (7500 / hz).toInt().coerceAtLeast(1)); total = .0
                    fun f(a: Double, b: Double) = (a + (b - a) * t) * throat
                    val f1 = f(n.from.a, n.to.a); val f2 = f(n.from.b, n.to.b); val f3 = f(n.from.c, n.to.c)
                    for (k in 1..count) {
                        val h = k * hz
                        fun near(c: Double, w: Double) = 1 / (1 + ((h - c) / w).let { it * it })
                        amp[k] = (near(f1, 190.0) + .62 * near(f2, 240.0) + .3 * near(f3, 340.0) + .05 + (if (k == 1) .3 * nose else .0)) * k.toDouble().pow(-.55 + rough * .5)
                        total += amp[k] * amp[k]
                    }
                    total = 1 / kotlin.math.sqrt(total)
                }
                phase += hz / RATE; if (phase >= 1) phase -= 1.0
                var s = .0
                for (k in 1..count) s += amp[k] * wave(phase * k)
                s = s * total * (1 - n.air) + soft.go(hiss.next() * 2 - 1) * (n.air * 1.6 + if (i < 260) n.hit * .7 * (1 - i / 260.0) else .0)
                val env = min(1.0, i / (RATE * if (n.hit > .3) .004 else .014)) * min(1.0, (len - i) / (RATE * min(.05, n.seconds * .35))) * (1 - .35 * t)
                out[at + i] = (s * env * n.loud).toFloat()
            }
            at += len + (n.rest * RATE).toInt()
        }
        return out
    }

    /** Un choc : une hauteur qui tombe, un peu de matière. */
    private fun knock(hz: Double, drop: Double, seconds: Double, grit: Double, v: Rng): FloatArray {
        val low = Low(1800.0); var p = .0
        return FloatArray((seconds * RATE).toInt()).also { o -> for (i in o.indices) { val t = i / o.size.toDouble(); p += hz * (1 - drop * t) / RATE; o[i] = ((wave(p) + .35 * wave(p * 2) + .15 * wave(p * 3) + grit * low.go(v.next() * 2 - 1) * exp(-t * 9)) * exp(-t * 5) * edge(i, o.size)).toFloat() } }
    }

    private fun sweep(from: Double, to: Double, seconds: Double, rich: Double): FloatArray {
        var p = .0
        return FloatArray((seconds * RATE).toInt()).also { o -> for (i in o.indices) { val t = i / o.size.toDouble(); p += (from + (to - from) * t) / RATE; o[i] = ((wave(p) + rich * wave(p * 2) + rich * .5 * wave(p * 3)) * sin(PI * t.pow(.6)) * edge(i, o.size)).toFloat() } }
    }

    private fun sing(from: Double, to: Double, seconds: Double, flutter: Double): FloatArray {
        var p = .0
        return FloatArray((seconds * RATE).toInt()).also { o -> for (i in o.indices) { val t = i / o.size.toDouble(); p += (from + (to - from) * t) / RATE; o[i] = (wave(p) * sin(PI * t) * (.6 + .4 * sin(2 * PI * flutter * i / RATE)) * edge(i, o.size)).toFloat() } }
    }

    /** De l'air dans une bande de fréquences qui glisse. */
    private fun wind(seconds: Double, from: Double, to: Double, v: Rng): FloatArray {
        var a = .0; var b = .0
        return FloatArray((seconds * RATE).toInt()).also { o -> for (i in o.indices) {
            val t = i / o.size.toDouble(); val f = 2 * sin(PI * (from + (to - from) * t) / RATE)
            a += f * b; b += f * ((v.next() * 2 - 1) - a - .6 * b)
            o[i] = (b * sin(PI * t).pow(1.3) * edge(i, o.size)).toFloat()
        } }
    }

    private fun glass(k: Double, v: Rng) = FloatArray((.12 * RATE).toInt()).also { o -> for (i in o.indices) { val t = i / RATE.toDouble(); o[i] = ((.8 * sin(2 * PI * 780 * k * t) * exp(-t * 45) + .5 * sin(2 * PI * 2150 * k * t) * exp(-t * 60) + .25 * sin(2 * PI * 3400 * k * t) * exp(-t * 90) + .2 * (v.next() - .5) * exp(-t * 400)) * edge(i, o.size)).toFloat() } }
    private fun bell(hz: Double) = FloatArray((.5 * RATE).toInt()).also { o -> for (i in o.indices) { val t = i / RATE.toDouble(); o[i] = ((sin(2 * PI * hz * t) + .4 * sin(2 * PI * hz * 2.76 * t) * exp(-t * 14) + .2 * sin(2 * PI * hz * 2 * t)) * exp(-t * 7) * edge(i, o.size)).toFloat() } }
    private fun spring(seconds: Double): FloatArray { var p = .0; return FloatArray((seconds * RATE).toInt()).also { o -> for (i in o.indices) { val t = i / RATE.toDouble(); p += (260 + 170 * sin(2 * PI * 13 * t) * exp(-t * 4) + 160 * t) / RATE; o[i] = ((wave(p) + .5 * wave(p * 2) + .25 * wave(p * 3)) * exp(-t * 6) * edge(i, o.size)).toFloat() } } }
    private fun crunch(v: Rng): FloatArray { val low = Low(2400.0); return FloatArray((.13 * RATE).toInt()).also { o -> var g = .0; for (i in o.indices) { val t = i / o.size.toDouble(); if (v.next() < .02) g = .4 + .6 * v.next(); g *= .994; o[i] = (low.go(v.next() * 2 - 1) * g * (1 - t) * edge(i, o.size)).toFloat() } } }

    private fun edge(i: Int, n: Int) = min(1.0, min(i / 40.0, (n - 1 - i) / 160.0))
    private fun mix(a: FloatArray, b: FloatArray) = FloatArray(max(a.size, b.size)) { a.getOrElse(it) { 0f } + b.getOrElse(it) { 0f } }
    private fun add(to: FloatArray, what: FloatArray, at: Int, gain: Double) { for (i in what.indices) if (at + i < to.size) to[at + i] += (what[i] * gain).toFloat() }
    /** Des bruits lancés à intervalle régulier, qui peuvent se recouvrir. */
    private fun join(parts: List<FloatArray>, every: Double): FloatArray {
        val gap = (every * RATE).toInt()
        return FloatArray(parts.indices.maxOf { it * gap + parts[it].size }).also { o -> parts.forEachIndexed { i, p -> add(o, p, i * gap, 1.0) } }
    }
    private fun level(a: FloatArray, peak: Double): FloatArray { val m = a.maxOf { abs(it) }; if (m > 1e-6f) { val k = (peak / m).toFloat(); for (i in a.indices) a[i] *= k }; return a }

    /** Un filtre passe-bas du premier ordre. */
    private class Low(hz: Double) { private val k = 1 - exp(-2 * PI * hz / RATE); private var y = .0; fun go(x: Double): Double { y += (x - y) * k; return y } }

    companion object {
        const val RATE = 22050
        private const val MOST = 18
        private val table = FloatArray(1025) { sin(2 * PI * it / 1024).toFloat() }
        /** Un sinus lu dans une table : la phase est en tours. */
        private fun wave(p: Double) = table[((p - kotlin.math.floor(p)) * 1024).toInt()].toDouble()
    }
}
