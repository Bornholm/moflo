package org.moflo.core

import kotlin.math.max
import kotlin.math.min

/**
 * Interpréteur du langage de règles floues de go-fuzzy
 * (github.com/bornholm/go-fuzzy) : même grammaire, mêmes calculs
 * (min, max, 1 - x, centre de gravité). Il tient en un fichier, là où
 * embarquer le moteur Go coûterait plusieurs Mo par architecture.
 */
class Fuzzy(source: String, private val steps: Int = 60) {
    private fun interface Shape { fun at(x: Double): Double }
    private fun interface Premise { fun truth(input: DoubleArray): Double }
    private class Variable(val name: String, val index: Int) {
        val terms = LinkedHashMap<String, Shape>()
        var low = Double.POSITIVE_INFINITY
        var high = Double.NEGATIVE_INFINITY
    }
    private class Rule(val premise: Premise, val target: Variable, val term: Shape)

    private val variables = LinkedHashMap<String, Variable>()
    private val rules = ArrayList<Rule>()

    /** Les conclusions, avec leurs règles et leurs degrés échantillonnés une fois pour toutes. */
    private class Output(val name: String, val xs: DoubleArray, val rules: List<Pair<Premise, DoubleArray>>)
    private val outputs: List<Output>

    private val tokens = source.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ").replace(Regex("//[^\\n]*"), " ")
        .replace(Regex("[;(),]")) { " ${it.value} " }.trim().split(Regex("\\s+"))
    private var i = 0

    init {
        while (i < tokens.size) if (isNext("DEFINE")) define() else rule()
        outputs = rules.groupBy { it.target }.map { (v, rs) ->
            val step = max(1.0 / steps, (v.high - v.low) / steps)
            val xs = ArrayList<Double>()
            var x = v.low
            while (x <= v.high) { xs += x; x += step }
            Output(v.name, xs.toDoubleArray(), rs.map { r -> r.premise to DoubleArray(xs.size) { r.term.at(xs[it]) } })
        }
    }

    private fun isNext(word: String) = tokens.getOrNull(i).equals(word, ignoreCase = true)
    private fun eat(word: String) { require(isNext(word)) { "« $word » attendu, « ${tokens.getOrNull(i)} » trouvé (mot $i)" }; i++ }
    private fun word() = tokens[i++]

    private fun define() {
        eat("DEFINE")
        val v = Variable(word(), variables.size)
        eat("(")
        do {
            if (isNext(",")) i++
            eat("TERM")
            val term = word()
            val (shape, low, high) = shape()
            v.terms[term] = shape
            v.low = min(v.low, low)
            v.high = max(v.high, high)
        } while (isNext(","))
        eat(")"); eat(";")
        variables[v.name] = v
    }

    private fun shape(): Triple<Shape, Double, Double> {
        val kind = word().uppercase()
        eat("(")
        if (kind == "INVERTED") {
            val (s, low, high) = shape()
            eat(")")
            return Triple(Shape { 1 - s.at(it) }, low, high)
        }
        val p = ArrayList<Double>()
        do { if (isNext(",")) i++; p += word().toDouble() } while (isNext(","))
        eat(")")
        val s = when (kind) {
            "LINEAR" -> { val a = min(p[0], p[1]); val b = max(p[0], p[1]); val up = Shape { if (it < a) .0 else if (a == b || it > b) 1.0 else (it - a) / (b - a) }; if (p[0] > p[1]) Shape { 1 - up.at(it) } else up }
            "TRIANGULAR" -> Shape { if (p[0] < it && it < p[1]) (it - p[0]) / (p[1] - p[0]) else if (p[1] <= it && it <= p[2]) (p[2] - it) / (p[2] - p[1]) else .0 }
            "TRAPEZOID" -> Shape { if (p[0] < it && it < p[1]) (it - p[0]) / (p[1] - p[0]) else if (p[1] <= it && it <= p[2]) 1.0 else if (p[2] < it && it < p[3]) (p[3] - it) / (p[3] - p[2]) else .0 }
            else -> error("forme inconnue : $kind")
        }
        return Triple(s, p.min(), p.max())
    }

    private fun rule() {
        eat("IF")
        val premise = expression()
        eat("THEN")
        val v = variables.getValue(word())
        eat("IS")
        rules += Rule(premise, v, v.terms.getValue(word()))
        eat(";")
    }

    /** Sans priorité entre AND et OR, comme dans go-fuzzy : associatif à droite. Mettre des parenthèses. */
    private fun expression(): Premise {
        val left = atom()
        if (isNext("AND")) { i++; val right = expression(); return Premise { min(left.truth(it), right.truth(it)) } }
        if (isNext("OR")) { i++; val right = expression(); return Premise { max(left.truth(it), right.truth(it)) } }
        return left
    }

    private fun atom(): Premise {
        if (isNext("NOT")) { i++; val e = atom(); return Premise { 1 - e.truth(it) } }
        if (isNext("(")) { i++; val e = expression(); eat(")"); return e }
        val v = variables.getValue(word())
        eat("IS")
        val term = v.terms.getValue(word())
        return Premise { term.at(it[v.index]) }
    }

    /** Valeur de chaque conclusion. Une entrée absente est une erreur. */
    fun infer(input: Map<String, Double>): Map<String, Double> {
        val values = DoubleArray(variables.size) { Double.NaN }
        for ((k, v) in input) values[variables.getValue(k).index] = v
        return outputs.associate { o ->
            val degrees = o.rules.map { it.first.truth(values).also { d -> check(!d.isNaN()) { "entrée manquante pour ${o.name}" } } }
            var num = .0
            var den = .0
            for (k in o.xs.indices) {
                var y = .0
                for (r in degrees.indices) if (degrees[r] > 0) y = max(y, min(degrees[r], o.rules[r].second[k]))
                num += y * o.xs[k]
                den += y
            }
            o.name to if (den == .0) (o.xs.first() + o.xs.last()) / 2 else num / den
        }
    }

    companion object {
        /** Les règles du cerveau, partagées : les lire une fois suffit. */
        val brain by lazy { Fuzzy(Fuzzy::class.java.getResource("/brain.fuzzy")!!.readText()) }
    }
}
