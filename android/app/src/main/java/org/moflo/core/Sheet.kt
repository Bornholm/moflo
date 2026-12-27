package org.moflo.core

import java.math.BigDecimal
import java.math.RoundingMode

/** Empreinte 32 bits d'un texte (FNV-1a puis mélange), identique au prototype web. */
fun hash(text: String): Int {
    var h = 0x811C9DC5.toInt()
    for (c in text) h = (h xor c.code) * 16777619
    h = h xor (h ushr 16)
    h *= 0x85EBCA6B.toInt()
    h = h xor (h ushr 13)
    h *= 0xC2B2AE35.toInt()
    return h xor (h ushr 16)
}

/** Hasard reproductible (mulberry32) : la même graine donne la même suite, partout. */
class Rng(private var n: Int) {
    constructor(text: String) : this(hash(text))

    fun next(): Double {
        n += 0x6D2B79F5
        var t = (n xor (n ushr 15)) * (1 or n)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0
    }

    fun int(until: Int) = (next() * until).toInt()
    fun between(a: Double, b: Double) = round3(a + (b - a) * next())
    fun <T> pick(list: List<T>): T = list[int(list.size)]
}

/** Arrondi au millième, comme toFixed(3) en JavaScript. */
fun round3(v: Double): Double = BigDecimal(v).setScale(3, RoundingMode.HALF_UP).toDouble()

/** Forme d'un corps : rayons de la tête et du corps, rondeur, évasement, pointe, distance tête-corps. */
class Build(val head: DoubleArray, val body: DoubleArray, val round: Double, val flare: Double, val point: Double, val gap: Double)

private fun build(h: List<Double>, b: List<Double>, k: Double, e: Double, p: Double, d: Double) =
    Build(h.toDoubleArray(), b.toDoubleArray(), k, e, p, d)

/** Couleurs choisies à la main : corps, ventre, accent, trait (0xRRGGBB). */
class Palette4(val main: Int, val belly: Int, val accent: Int, val ink: Int)

/**
 * Les catalogues du générateur. Leur ordre fait partie du format : une graine
 * désigne un rang. Pour ajouter un trait, augmenter [Sheet.VERSION] et garder
 * les anciennes listes pour les créatures déjà nées.
 */
object Catalog {
    val bodies = linkedMapOf(
        "boule" to build(listOf(.86, .78, .76), listOf(.70, .55, .70), 2.1, .04, .0, .62),
        "galet" to build(listOf(1.05, .62, .80), listOf(.80, .44, .74), 2.3, .05, .0, .62),
        "poire" to build(listOf(.70, .70, .66), listOf(.88, .64, .80), 2.0, .16, .0, .60),
        "goutte" to build(listOf(.84, .80, .74), listOf(.68, .52, .68), 2.0, .22, .34, .60),
        "haricot" to build(listOf(.68, .86, .66), listOf(.62, .62, .64), 2.3, .02, .0, .66),
        "daifuku" to build(listOf(1.0, .70, .84), listOf(.98, .42, .84), 2.4, .16, .0, .40),
        "caramel" to build(listOf(.82, .72, .72), listOf(.66, .52, .68), 4.2, .02, .0, .68),
        "champignon" to build(listOf(1.02, .66, .86), listOf(.54, .56, .58), 2.2, .20, .06, .70),
    )
    val ears = listOf("feuilles", "tombantes", "chat", "rondes", "lapin", "cornes", "antennes", "nageoires", "axolotl", "demi-lunes", "plumes", "boutons")
    val tails = listOf("feuille", "double feuille", "pompon", "spirale", "panache", "perle", "nageoire", "boule", "étoile", "fleur", "goutte", "annelée")
    val eyes = listOf("perles", "ovales", "losanges", "étoiles", "fente", "anneaux", "cœurs", "points", "reflets", "bicolores")
    val mouths = listOf("sourire", "chat", "croc", "coin")
    val marks = listOf("uni", "étoile", "lune", "cœur", "rayures", "vague", "pois", "goutte", "fleur", "nuage", "triangles", "anneau", "losanges", "feuille", "taches")
    val palettes = linkedMapOf(
        "menthe corail" to Palette4(0x97d5a2, 0xf8e3c1, 0xfa7a66, 0x6b2b2b),
        "nuit citron" to Palette4(0x4a5296, 0xf8e3c1, 0xffd34a, 0x23264f),
        "lilas" to Palette4(0xbda4e6, 0xf6ecff, 0xff8fb8, 0x4a2f75),
        "cacao vanille" to Palette4(0x96674f, 0xfbe6c0, 0xff9fae, 0x3f231a),
        "pêche" to Palette4(0xffb48f, 0xfff0dc, 0xe8576b, 0x6d2c2f),
        "ciel" to Palette4(0x8ecdf2, 0xfdf5e3, 0xffb03b, 0x234a70),
        "fraise" to Palette4(0xff8c9d, 0xfff0ea, 0xb93360, 0x6a1836),
        "citron vert" to Palette4(0xcfe07a, 0xfffbe0, 0x3f9c6d, 0x3c4a1c),
        "lavande nuit" to Palette4(0x6a558f, 0xeadcf5, 0x8fe3cf, 0x2c2047),
        "sable lagon" to Palette4(0xecd2a0, 0xfff8e6, 0x2fa9ad, 0x5b4221),
        "brume" to Palette4(0xb9c3cf, 0xfbfbf7, 0xf47c6a, 0x36414f),
        "mandarine" to Palette4(0xff9d4d, 0xffeccb, 0x3e7cc0, 0x66300d),
        "lagon" to Palette4(0x4fbdb6, 0xe9fbf0, 0xff8a7a, 0x124a4e),
        "myrtille" to Palette4(0x586fc9, 0xe6ebff, 0xff9fc8, 0x212c66),
        "crème rosée" to Palette4(0xfae3d3, 0xfffaf4, 0xf08aa0, 0x74414a),
        "réglisse" to Palette4(0x54505f, 0xd9d3e2, 0xff7f8f, 0x1f1c28),
        "moutarde" to Palette4(0xe5b53f, 0xfff2c7, 0x7c4d9e, 0x573d0b),
        "forêt" to Palette4(0x4f8d6b, 0xecf1cf, 0xffc05c, 0x17402c),
        "dragée" to Palette4(0xffbcd9, 0xfff6fb, 0x6fb7e8, 0x7a2f58),
        "brique" to Palette4(0xc7624f, 0xfde0c6, 0xffd069, 0x4c1a15),
    )
    val tempers = listOf("taquin", "rêveur", "gourmand", "timide", "curieux", "grognon")
}

/** Les mesures continues d'une créature. */
data class Measures(
    val width: Double, val height: Double, val girth: Double, val ears: Double, val angle: Double,
    val tail: Double, val eyes: Double, val gap: Double, val gaze: Double, val mark: Double,
)

/** La fiche d'une créature : tout ce que la graine décide à la naissance. */
data class Sheet(
    val seed: String, val name: String, val temper: String, val dominant: String,
    val body: String, val ears: String, val tail: String, val eyes: String, val mouth: String,
    val mark: String, val palette: String, val facets: Int, val m: Measures,
) {
    val build get() = Catalog.bodies.getValue(body)
    val colors get() = Catalog.palettes.getValue(palette)

    /** Un tirage stable, propre à cette créature et à ce sujet (voix, goûts, tempérament). */
    fun trait(topic: String) = Rng("$seed/$topic")

    companion object {
        const val VERSION = 1

        fun of(seed: String): Sheet {
            fun die(topic: String) = Rng("$seed/$topic")
            fun <T> choose(topic: String, list: List<T>) = die(topic).pick(list)
            val dominant = choose("dominant", listOf("oreilles", "queue", "yeux", "motif"))
            var mark = choose("motif", Catalog.marks)
            if (dominant == "motif" && mark == "uni") mark = "étoile"
            val r = die("mesures")
            fun strong(t: String) = if (dominant == t) 1.32 else .92
            val width = r.between(.92, 1.1)
            val height = r.between(.92, 1.1)
            val girth = r.between(.9, 1.12)
            val ears = round3(r.between(.88, 1.12) * strong("oreilles"))
            val angle = r.between(-.16, .22)
            val tail = round3(r.between(.88, 1.12) * strong("queue"))
            val eyes = round3(r.between(.9, 1.1) * (if (dominant == "yeux") 1.22 else .95))
            val gap = r.between(.4, .52)
            val gaze = r.between(-.12, .06)
            val markSize = round3(r.between(.9, 1.1) * strong("motif"))
            return Sheet(
                seed, name(die("nom")), choose("caractere", Catalog.tempers), dominant,
                choose("corps", Catalog.bodies.keys.toList()), choose("oreilles", Catalog.ears), choose("queue", Catalog.tails),
                choose("yeux", Catalog.eyes), choose("bouche", Catalog.mouths), mark,
                choose("palette", Catalog.palettes.keys.toList()), hash("$seed/facettes"),
                Measures(width, height, girth, ears, angle, tail, eyes, gap, gaze, markSize),
            )
        }

        private val first = listOf("Mo", "Pi", "Lu", "Ko", "Na", "Bi", "Yu", "To", "Mi", "Ba", "Ni", "Fu", "Pa", "Chi", "Do", "Zu", "Ma", "Ri")
        private val second = listOf("chi", "mo", "lo", "ka", "pou", "na", "ri", "bo", "mi", "to", "nou", "ko", "li", "zu", "ya", "pi")

        private fun name(r: Rng): String {
            val n = r.pick(first) + r.pick(second) + if (r.next() < .3) r.pick(second) else ""
            // Noms déjà pris ailleurs.
            return if (n.startsWith("Pika") || n.startsWith("Pichu")) name(r) else n
        }

        const val SEED_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"
        const val SEED_LENGTH = 10

        fun freshSeed(random: java.util.Random = java.security.SecureRandom()) =
            String(CharArray(SEED_LENGTH) { SEED_ALPHABET[random.nextInt(SEED_ALPHABET.length)] })
    }
}
