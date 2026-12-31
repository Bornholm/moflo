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
    STEP(gain = .08), HOP(gain = .2), LAND(gain = .3), WHOOSH(gain = .14), BOUNCE(gain = .34), HEADER(gain = .36), KICK(gain = .36),
    KNOCK(gain = .4), SLAP(gain = .42), CHIME(gain = .36), BOING(gain = .34), SLIDE(gain = .24), POP(gain = .26), MUNCH(gain = .26), RUSTLE(gain = .14), CHIRP(gain = .2),
    SING(true, .5), DANCE(true, .48), LAUGH(true, .46), YAWN(true, .4), STRETCH(true, .36), SNIFF(true, .15), GASP(true, .4),
    COO(true, .42), MUTTER(true, .26), WHEE(true, .44), GRUMBLE(true, .4), DIZZY(true, .4), HUM(true, .32), SQUEAK(true, .34), BREATH(true, .1),
}

/** Les voyelles, par leur ouverture : la première résonance de la bouche, en hertz. */
private enum class Vowel(val open: Double) { A(850.0), E(520.0), I(330.0), O(520.0), U(350.0) }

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
    private val pitch = (270 + r.next() * 170) * (1.18 - .18 * young)
    // Un tirage sauté : le retirer changerait la voix de chaque créature.
    init { r.next() }
    private val vibrato = 4.2 + r.next() * 1.6
    private val pace = .12 + r.next() * .05
    private val glide = r.next() * .24 - .08
    /** Une gorge plus ou moins claire. */
    private val throat = 1.0 + r.next() * .2

    /** Son refrain à lui, pour la vie : hauteurs et durées, en temps. */
    val tune = compose("refrain")
    /** Puis ceux qu'il compose en grandissant. */
    private val tunes by lazy { listOf(tune, compose("refrain/2"), compose("refrain/3")) }
    private fun compose(topic: String): List<Pair<Int, Double>> = sheet.trait(topic).let { t ->
        val scale = if (t.next() < .7) intArrayOf(0, 2, 4, 7, 9, 12) else intArrayOf(0, 3, 5, 7, 10, 12)
        val beat = List(4) { if (t.next() < .45) listOf(.5, .5) else if (t.next() < .3) listOf(.75, .25) else listOf(1.0) }.flatten()
        var at = 1 + t.int(3)
        beat.mapIndexed { i, d -> if (i == beat.size - 1) at = if (t.next() < .6) 0 else 5 else if (i > 0) at = (at + t.int(5) - 2).coerceIn(0, 5); scale[at] to d }
    }

    private fun up(semi: Double) = (pitch * 2.0.pow(semi / 12)).let { if (it > HIGH) it / 2 else it }
    /** Les bruits s'accordent à sa voix : une note de sa gamme, dans le registre voulu. */
    private fun tuned(semi: Double, near: Double): Double { var h = pitch * 2.0.pow(semi / 12); while (h > near * 1.42) h /= 2; while (h < near / 1.42) h *= 2; return h }

    // ---- Paroles ----

    /** Chaque syllabe écrite se prononce : on croit presque comprendre. */
    fun speak(text: String, excited: Double = .5): FloatArray {
        val rng = Rng(text)
        val scale = doubleArrayOf(.0, 2.0, 4.0, 7.0, 9.0, 12.0)
        val out = ArrayList<Note>()
        val clean = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).filter { it.code < 0x300 }
        val syllables = Regex("[^aeiouy]{0,3}?[aeiouy]+").findAll(clean).map { it.value }.toList()
        // Une longue phrase saute des syllabes : elle tient en une seconde et demie.
        val keep = if (syllables.size > 8) syllables.filterIndexed { i, _ -> i * 8 / syllables.size != (i - 1) * 8 / syllables.size || i == 0 } else syllables.ifEmpty { listOf("mu") }
        keep.forEachIndexed { i, s ->
            val vowel = when (s.last()) { 'a' -> Vowel.A; 'e' -> Vowel.E; 'i', 'y' -> Vowel.I; 'o' -> Vowel.O; else -> Vowel.U }
            val head = s.firstOrNull { it.isLetter() } ?: 'a'
            val end = i == keep.size - 1
            val asks = clean.trimEnd().endsWith("?") && i >= keep.size - 2
            val semi = scale[rng.int(3 + (3 * excited).toInt())] - 2 + (if (asks) 4 else 0) - if (end && !asks) 1.5 else .0
            out += Note(up(semi), pace * (.85 + .45 * rng.next()) * (if (end) 1.5 else 1.0), if (asks) .2 else glide * (if (end) .4 else 1.0), if (head in "mn") Vowel.U else vowel, vowel, .03, if (i == 0) 1.0 else .8 + .2 * rng.next(), if (' ' in s || ',' in s || '.' in s) .05 else .012, if (head in "ptkcqbdg") .25 else .0)
        }
        return finish(utter(out), .55)
    }

    fun feel(f: Feeling): FloatArray? {
        fun n(semi: Double, d: Double, g: Double, a: Vowel, b: Vowel = a, air: Double = .04) = Note(up(semi), d, g, a, b, air)
        val notes = when (f) {
            Feeling.DELIGHT -> listOf(n(.0, .13, .06, Vowel.O), n(4.0, .13, .06, Vowel.O), n(9.0, .34, .05, Vowel.U, Vowel.A))
            Feeling.PROUD -> listOf(n(.0, .13, .0, Vowel.O), n(4.0, .13, .0, Vowel.O), n(7.0, .13, .0, Vowel.O), n(12.0, .42, .0, Vowel.O, Vowel.A))
            Feeling.PLEASED -> listOf(n(3.0, .24, .3, Vowel.U, Vowel.A))
            Feeling.SURPRISED -> listOf(n(2.0, .22, .4, Vowel.O, Vowel.A, .1))
            Feeling.CURIOUS -> listOf(n(.0, .12, .1, Vowel.O), n(4.0, .28, .25, Vowel.O, Vowel.A))
            Feeling.MEH -> listOf(n(-1.0, .16, -.2, Vowel.E), n(-4.0, .32, -.35, Vowel.E, Vowel.U))
            Feeling.CALM -> listOf(n(-1.0, .34, -.12, Vowel.U, Vowel.O, .1))
            Feeling.SLEEPY -> listOf(n(-5.0, .5, -.15, Vowel.U, Vowel.U, .3))
        }
        return finish(utter(notes), if (f == Feeling.SLEEPY) .3 else .52)
    }

    /** Cinq notes, pour les jeux et le salut : toujours des lames, nettes et douces. */
    fun tone(i: Int) = finish(pluck(tuned(.0, 330.0) * 2.0.pow(doubleArrayOf(.0, 4.0, 7.0, 12.0, 9.0)[i % 5] / 12), .7), .46)

    /** Les réactions en chaîne montent la gamme : plus elle est longue, plus on l'entend. Deux lames, à l'octave, sur un petit choc. */
    fun chain(i: Int, rich: Boolean): FloatArray {
        val semi = doubleArrayOf(.0, 2.0, 4.0, 7.0, 9.0, 12.0, 14.0, 16.0)[i.coerceIn(0, 7)]
        val f = tuned(.0, 392.0) * 2.0.pow(semi / 12); val a = mix(pluck(f, .5), tap(f / 2, .1))
        if (rich) { add(a, pluck(f * 2.0.pow(4 / 12.0), .4), (.05 * RATE).toInt(), .7); add(a, pluck(f * 2.0.pow(7 / 12.0), .4), (.1 * RATE).toInt(), .7) }
        return finish(a, .34)
    }

    // ---- Bruits ----

    /** Un bruit prêt à jouer, déjà à son volume. */
    fun noise(n: Noise, take: Int = 0): FloatArray {
        val v = Rng("${sheet.seed}/${n.name}/$take")
        fun j(a: Double) = 1 + (v.next() - .5) * 2 * a
        fun note(semi: Double, d: Double, g: Double, a: Vowel, b: Vowel = a, air: Double = .04, loud: Double = 1.0, rest: Double = .018) = Note(up(semi), d, g, a, b, air, loud, rest)
        val raw = when (n) {
            Noise.STEP -> tap(tuned(.0, 300.0) * j(.06), .06)
            Noise.HOP -> sweep(tuned(.0, 220.0), tuned(7.0, 420.0), .14, .06)
            Noise.LAND -> tap(tuned(.0, 230.0), .16)
            Noise.WHOOSH -> wind(.4, 380.0, 1000.0, v)
            Noise.BOUNCE -> tap(tuned(7.0, 360.0), .14)
            Noise.HEADER -> mix(tap(tuned(.0, 330.0), .14), pluck(tuned(7.0, 520.0), .3))
            Noise.KICK -> tap(tuned(.0, 270.0), .17)
            Noise.KNOCK -> join(List(3) { tap(tuned(.0, 420.0) * j(.02), .1) }, .19)
            Noise.SLAP -> mix(wind(.09, 1300.0, 700.0, v), tap(tuned(.0, 240.0), .15))
            Noise.CHIME -> join(listOf(.0, 4.0, 7.0, 12.0).map { pluck(tuned(.0, 440.0) * 2.0.pow(it / 12), .9) }, .11)
            Noise.BOING -> spring(.6)
            Noise.SLIDE -> sweep(tuned(7.0, 620.0), tuned(.0, 330.0), .42, .05)
            Noise.POP -> sweep(tuned(.0, 330.0), tuned(7.0, 560.0), .07, .04)
            Noise.MUNCH -> join(List(4) { crunch(v) }, .42)
            Noise.RUSTLE -> join(List(2) { wind(.2, 1200 * j(.15), 800.0, v) }, .16)
            Noise.CHIRP -> (1900 + v.next() * 300).let { b -> join(List(4 + v.int(3)) { sing(b * (.9 + .4 * v.next()), b * (.9 + .4 * v.next()), .08 + .07 * v.next(), 22.0) }, .14) }
            // Un refrain par palier ; au dernier, il se répond à lui-même, une quarte plus bas.
            Noise.SING -> listOf(Vowel.A, Vowel.O, Vowel.A, Vowel.U).let { w -> if (take % 4 < 3) song(2.9, .72, w, tune = tunes[take % 4]) else song(2.9, .72, w).also { a -> add(a, song(2.9, .72, w.reversed(), -5.0), 0, .55) } }
            Noise.DANCE -> song(3.5, .6, listOf(Vowel.U, Vowel.A)).also { s -> for (b in 0 until 6) add(s, tap(tuned(if (b % 2 == 0) .0 else 7.0, if (b % 2 == 0) 220.0 else 330.0), .14), (b * .6 * RATE).toInt(), .45) }
            Noise.LAUGH -> utter(List(5) { i -> note(doubleArrayOf(7.0, 9.0, 7.0, 4.0, 2.0)[i], .11, -.1, Vowel.O, Vowel.A, .1, 1 - i * .1, .05) })
            Noise.YAWN -> utter(listOf(note(2.0, 1.2, -.4, Vowel.U, Vowel.A, .16), note(-5.0, .35, -.15, Vowel.A, Vowel.U, .25, .5, .0)))
            Noise.STRETCH -> utter(listOf(note(-2.0, .8, .3, Vowel.U, Vowel.O, .08), note(.0, .45, -.3, Vowel.A, Vowel.O, .2, .7)))
            Noise.SNIFF -> join(List(3) { wind(.13, 700 * j(.1), 1150.0, v) }, .26)
            Noise.GASP -> utter(listOf(note(4.0, .26, .35, Vowel.O, Vowel.A, .16)))
            Noise.COO -> utter(listOf(note(1.0 + v.next() * 3, .34, .18, Vowel.U, Vowel.O, .08), note(4.0, .42, -.2, Vowel.O, Vowel.U, .1, .8)))
            Noise.MUTTER -> utter(List(2 + v.int(4)) { note(doubleArrayOf(-3.0, .0, 2.0, 4.0, 7.0)[v.int(5)], .13 + v.next() * .1, v.next() * .16 - .08, Vowel.entries[v.int(5)], Vowel.entries[v.int(5)], .08, .7 + v.next() * .3, .03 + v.next() * .07) })
            Noise.WHEE -> utter(listOf(note(.0, .8, .6, Vowel.U, Vowel.A, .06)))
            Noise.GRUMBLE -> utter(listOf(note(-7.0, .5, -.2, Vowel.O, Vowel.U, .12), note(-9.0, .35, .1, Vowel.U, Vowel.U, .12, .7)))
            Noise.DIZZY -> utter(List(5) { i -> note(doubleArrayOf(7.0, 4.0, 2.0, .0, -3.0)[i], .34, if (i % 2 == 0) .16 else -.16, Vowel.O, Vowel.U, .08, 1 - i * .1, .0) })
            Noise.HUM -> song(2.9, 1.0, listOf(Vowel.U, Vowel.U), -5.0)
            Noise.SQUEAK -> utter(List(3) { note(doubleArrayOf(4.0, 7.0, 9.0)[v.int(3)], .1, .18, Vowel.U, Vowel.O, .06, 1.0, .05) })
            Noise.BREATH -> wind(1.7, 420.0, 300.0, v)
        }
        return finish(raw, n.gain, if (n == Noise.BREATH || n == Noise.STEP) .0 else .2)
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
        return level(out, .24)
    }

    /** Le dehors, entendu par la fenêtre. */
    fun outside(night: Boolean, take: Int): FloatArray {
        val v = Rng("${sheet.seed}/dehors/$take")
        if (night) return level(join(List(3 + v.int(3)) { sing(3100.0 + 100 * v.next(), 3100.0, .2, 26.0) }, .34), .014)
        val base = 1700 + v.next() * 500
        return level(join(List(2 + v.int(5)) { sing(base * (.9 + .5 * v.next()), base * (.9 + .5 * v.next()), .07 + .1 * v.next(), 22.0) }, .15 + .06 * v.next()), .035)
    }

    private fun song(seconds: Double, beat: Double, vowels: List<Vowel>, down: Double = .0, tune: List<Pair<Int, Double>> = this.tune): FloatArray {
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

    /** La gorge. Les syllabes se lient ; la hauteur et le timbre glissent, sans jamais sauter. */
    private fun utter(notes: List<Note>): FloatArray {
        val out = FloatArray(notes.sumOf { ((it.seconds + it.rest) * RATE).toInt() } + 8)
        val hiss = Rng("${sheet.seed}/souffle"); val soft = Low(1500.0); val soft2 = Low(2200.0)
        var at = 0; var phase = .0; var hz = notes.firstOrNull()?.hz ?: return out
        val want = DoubleArray(MOST + 1); val amp = DoubleArray(MOST + 1)
        for (n in notes) {
            val len = (n.seconds * RATE).toInt()
            var goal = n.hz
            for (i in 0 until len) {
                val t = i / len.toDouble()
                if (i % 96 == 0) {
                    // Le vibrato n'arrive que sur les notes tenues.
                    val shake = min(1.0, max(.0, i / RATE.toDouble() - .2) * 4)
                    goal = max(60.0, n.hz * (1 + n.glide * t * .6) * (1 + .009 * shake * sin(2 * PI * vibrato * i / RATE)))
                    colour(want, goal, n, t)
                }
                hz += (goal - hz) * .006
                phase += hz / RATE; if (phase >= 1) phase -= 1.0
                var s = .0
                for (k in 1..MOST) { amp[k] += (want[k] - amp[k]) * .008; if (amp[k] > 1e-4) s += amp[k] * wave(phase * k) }
                s = s * (1 - n.air) + soft2.go(soft.go(hiss.next() * 2 - 1)) * (n.air * 1.5 + if (i < 500) n.hit * .5 * (1 - i / 500.0) else .0)
                // Une cloche arrondie des deux côtés : ni claquement au départ, ni coupure à la fin.
                val env = round(i / (RATE * min(if (n.hit > .1) .016 else .03, n.seconds * .3))) * round((len - i) / (RATE * min(.09, n.seconds * .45))) * (1 - .25 * t)
                out[at + i] = (s * env * n.loud).toFloat()
            }
            at += len + (n.rest * RATE).toInt()
        }
        return out
    }

    /** Un ocarina qui parle : une note presque pure, que la voyelle ouvre un peu. */
    private fun colour(to: DoubleArray, hz: Double, n: Note, t: Double) {
        val open = (n.from.open + (n.to.open - n.from.open) * t) * throat / 850
        var total = .0
        for (k in 1..MOST) {
            to[k] = if (k * hz > 4200) .0 else when (k) { 1 -> 1.0; 2 -> .1 + .26 * open; 3 -> .03 + .1 * open; else -> .03 * open }
            total += to[k] * to[k]
        }
        total = 1 / kotlin.math.sqrt(total); for (k in 1..MOST) to[k] *= total
    }

    private fun round(x: Double) = x.coerceIn(.0, 1.0).let { it * it * (3 - 2 * it) }

    /** Une lame de kalimba : une note pure, une étincelle au départ. */
    private fun pluck(hz: Double, seconds: Double) = FloatArray((seconds * RATE).toInt()).also { o ->
        for (i in o.indices) {
            val t = i / RATE.toDouble()
            o[i] = ((sin(2 * PI * hz * t) + .14 * sin(4 * PI * hz * t) * exp(-t * 9) + .1 * sin(2 * PI * min(3600.0, hz * 5.4) * t) * exp(-t * 45)) * exp(-t * 6.5) * round(i / (RATE * .005)) * round((o.size - i) / (RATE * .06))).toFloat()
        }
    }

    /** Un petit choc rond, comme du bois sous un tapis : la hauteur tombe à peine, rien ne crépite. */
    private fun tap(hz: Double, seconds: Double): FloatArray {
        var p = .0
        return FloatArray((seconds * RATE).toInt()).also { o -> for (i in o.indices) {
            val t = i / o.size.toDouble(); p += hz * (1 + .5 * exp(-t * 14)) / RATE
            o[i] = ((wave(p) + .16 * wave(p * 2) * exp(-t * 8)) * exp(-t * 5) * round(i / (RATE * .004)) * round((1 - t) * 5)).toFloat()
        } }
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

    private fun spring(seconds: Double): FloatArray { val base = tuned(.0, 300.0); var p = .0; return FloatArray((seconds * RATE).toInt()).also { o -> for (i in o.indices) { val t = i / RATE.toDouble(); p += base * (1 + .3 * sin(2 * PI * 9 * t) * exp(-t * 5) + .25 * t) / RATE; o[i] = ((wave(p) + .15 * wave(p * 2)) * exp(-t * 6) * round(i / (RATE * .006)) * edge(i, o.size)).toFloat() } } }
    private fun crunch(v: Rng): FloatArray { val low = Low(900.0); val low2 = Low(1300.0); return FloatArray((.15 * RATE).toInt()).also { o -> var g = .0; var e = .0; for (i in o.indices) { val t = i / o.size.toDouble(); if (v.next() < .012) g = .4 + .6 * v.next(); g *= .994; e += (g - e) * .02; o[i] = (low2.go(low.go(v.next() * 2 - 1)) * e * (1 - t) * edge(i, o.size)).toFloat() } } }

    private fun edge(i: Int, n: Int) = min(1.0, min(i / 40.0, (n - 1 - i) / 160.0))
    private fun mix(a: FloatArray, b: FloatArray) = FloatArray(max(a.size, b.size)) { a.getOrElse(it) { 0f } + b.getOrElse(it) { 0f } }
    private fun add(to: FloatArray, what: FloatArray, at: Int, gain: Double) { for (i in what.indices) if (at + i < to.size) to[at + i] += (what[i] * gain).toFloat() }
    /** Des bruits lancés à intervalle régulier, qui peuvent se recouvrir. */
    private fun join(parts: List<FloatArray>, every: Double): FloatArray {
        val gap = (every * RATE).toInt()
        return FloatArray(parts.indices.maxOf { it * gap + parts[it].size }).also { o -> parts.forEachIndexed { i, p -> add(o, p, i * gap, 1.0) } }
    }
    private fun level(a: FloatArray, peak: Double): FloatArray { val m = a.maxOf { abs(it) }; if (m > 1e-6f) { val k = (peak / m).toFloat(); for (i in a.indices) a[i] *= k }; return a }

    /** La chambre répond : un court écho feutré, qui donne au son un endroit où vivre. */
    private fun finish(a: FloatArray, peak: Double, wet: Double = .2): FloatArray {
        if (wet == .0) return level(a, peak)
        val out = FloatArray(a.size + RATE * 35 / 100)
        val dark = Low(3400.0); val room = Low(1700.0)
        val lines = intArrayOf(641, 809, 977, 1163).map { DoubleArray(it) }
        for (i in out.indices) {
            val x = if (i < a.size) dark.go(a[i].toDouble()) else dark.go(.0)
            var y = .0
            for (l in lines) { val k = i % l.size; val b = l[k]; y += b; l[k] = x + b * .72 }
            out[i] = ((x + wet * room.go(y)) * round((out.size - i) / (RATE * .12))).toFloat()
        }
        return level(out, peak)
    }

    /** Un filtre passe-bas du premier ordre. */
    private class Low(hz: Double) { private val k = 1 - exp(-2 * PI * hz / RATE); private var y = .0; fun go(x: Double): Double { y += (x - y) * k; return y } }

    companion object {
        const val RATE = 22050
        private const val MOST = 4
        /** Au-dessus, une voix devient un sifflet. */
        private const val HIGH = 860.0
        private val table = FloatArray(1025) { sin(2 * PI * it / 1024).toFloat() }
        /** Un sinus lu dans une table : la phase est en tours. */
        private fun wave(p: Double) = ((p - kotlin.math.floor(p)) * 1024).let { val i = it.toInt(); table[i] + (table[i + 1] - table[i]) * (it - i) }
    }
}
