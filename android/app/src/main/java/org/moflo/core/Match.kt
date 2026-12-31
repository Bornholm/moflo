package org.moflo.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Ce qu'une pièce porte en plus de sa forme. Les quatre premières éclatent, les trois autres pimentent. */
enum class Extra { NONE, ROW, COLUMN, BOMB, RAINBOW, TWICE, THORN, ICE;
    val blast get() = this == ROW || this == COLUMN || this == BOMB
}

/** Une case tient dans un entier : la forme, puis le reste. */
const val HOLE = -1
private const val MANY = 7
fun piece(kind: Int, extra: Extra = Extra.NONE) = kind + 8 * extra.ordinal
fun kindOf(p: Int) = if (p < 0) HOLE else p and 7
private val EXTRAS = Extra.entries.toTypedArray()
fun extraOf(p: Int) = if (p < 0) Extra.NONE else EXTRAS[p shr 3]

/** Une explosion à montrer : d'où elle part, laquelle, et la forme visée par un arc-en-ciel. */
class Blast(val cell: Int, val extra: Extra, val kind: Int)

/** Une étape : ce qui part, ce qui naît, d'où tombe chaque pièce de la grille d'après. */
class Step(
    /** Les cases vidées et ce qu'elles contenaient. */
    val cleared: IntArray, val before: IntArray, val blasts: List<Blast>, val born: Map<Int, Int>,
    /** Pour chaque case : la case d'où vient sa pièce, ou -n si elle entre par le haut, n rangs au-dessus. */
    val from: IntArray, val after: IntArray,
    /** Tout a été mélangé, rien n'est tombé. */
    val mixed: Boolean = false,
) {
    /** Combien de points elle rapporte à qui joue ; rempli par la partie. */
    var gain = 0
    /** À qui sont les cases peintes, après elle. */
    var owners: IntArray? = null
}

/** La grille et ses règles. Sans hasard, les trous restent vides : c'est ainsi que la créature réfléchit, sans tricher. */
class Board(val kinds: Int, val cells: IntArray, private val spice: (java.util.Random) -> Extra = { Extra.NONE }) {
    fun copy() = Board(kinds, cells.copyOf(), spice)

    fun swappable(a: Int, b: Int) = adjacent(a, b) && cells[a] >= 0 && cells[b] >= 0 && extraOf(cells[a]) != Extra.ICE && extraOf(cells[b]) != Extra.ICE

    /** L'échange fait-il quelque chose ? */
    fun works(a: Int, b: Int): Boolean {
        if (!swappable(a, b)) return false
        val x = extraOf(cells[a]); val y = extraOf(cells[b])
        if (x == Extra.RAINBOW || y == Extra.RAINBOW || x.blast && y.blast) return true
        swap(a, b); val ok = lined(a) || lined(b); swap(a, b)
        return ok
    }

    fun moves(): List<Pair<Int, Int>> = buildList {
        for (i in 0 until N) { if (i % SIDE < SIDE - 1 && works(i, i + 1)) add(i to i + 1); if (i + SIDE < N && works(i, i + SIDE)) add(i to i + SIDE) }
    }

    private fun swap(a: Int, b: Int) { val t = cells[a]; cells[a] = cells[b]; cells[b] = t }

    private fun run(i: Int, dx: Int, dy: Int): Int {
        val k = kindOf(cells[i]); var x = i % SIDE + dx; var y = i / SIDE + dy; var n = 0
        while (x in 0 until SIDE && y in 0 until SIDE && kindOf(cells[y * SIDE + x]) == k) { n++; x += dx; y += dy }
        return n
    }
    private fun lined(i: Int) = kindOf(cells[i]) in 0 until MANY && (run(i, 1, 0) + run(i, -1, 0) >= 2 || run(i, 0, 1) + run(i, 0, -1) >= 2)

    /** Échange, puis laisse tout retomber. Nul si l'échange ne fait rien. */
    fun play(a: Int, b: Int, random: java.util.Random?): List<Step>? {
        if (!works(a, b)) return null
        swap(a, b)
        val x = extraOf(cells[a]); val y = extraOf(cells[b])
        val lit = LinkedHashSet<Int>(); val blasts = ArrayList<Blast>()
        if (x == Extra.RAINBOW || y == Extra.RAINBOW) {
            val r = if (x == Extra.RAINBOW) a else b; val o = if (r == a) b else a
            lit += r
            val k = kindOf(cells[o]); blasts += Blast(r, Extra.RAINBOW, k)
            for (i in 0 until N) if (k == MANY || kindOf(cells[i]) == k) lit += i
            // Celui-là est déjà parti : il ne doit pas éclater une seconde fois.
            cells[r] = piece(MANY)
        } else if (x.blast && y.blast) { lit += a; lit += b }
        return settle(random, lit, blasts, b, a)
    }

    /** Un coup de marteau : tout ce qui entoure la case. */
    fun hit(i: Int, random: java.util.Random?): List<Step> = settle(random, LinkedHashSet(around(i)), arrayListOf(Blast(i, Extra.BOMB, 0)), i, i)

    private fun settle(random: java.util.Random?, first: LinkedHashSet<Int>, blasts: ArrayList<Blast>, a: Int, b: Int): List<Step> {
        val steps = ArrayList<Step>(); var lit = first; var boom = blasts
        while (true) {
            val born = HashMap<Int, Int>()
            lines(lit, born, if (steps.isEmpty()) a else -1, b)
            if (lit.isEmpty()) break
            // Une explosion en réveille d'autres.
            val wave = ArrayDeque(lit)
            while (wave.isNotEmpty()) {
                val i = wave.removeFirst(); val e = extraOf(cells[i])
                if (!e.blast && e != Extra.RAINBOW) continue
                val k = if (e == Extra.RAINBOW) common() else kindOf(cells[i])
                boom.add(Blast(i, e, k))
                val more = when (e) { Extra.ROW -> List(SIDE) { i / SIDE * SIDE + it }; Extra.COLUMN -> List(SIDE) { it * SIDE + i % SIDE }; Extra.BOMB -> around(i); else -> (0 until N).filter { kindOf(cells[it]) == k } }
                for (j in more) if (cells[j] >= 0 && lit.add(j)) wave.addLast(j)
            }
            val gone = lit.filter { cells[it] >= 0 }.toIntArray(); val was = IntArray(gone.size) { cells[gone[it]] }
            for (i in gone) cells[i] = HOLE
            for ((i, p) in born) cells[i] = p
            val from = fall(random)
            steps += Step(gone, was, boom, born, from, cells.copyOf())
            lit = LinkedHashSet(); boom = ArrayList()
        }
        if (random != null && moves().isEmpty()) steps += mix(random)
        return steps
    }

    private fun around(i: Int) = buildList { for (y in -1..1) for (x in -1..1) { val c = i % SIDE + x; val r = i / SIDE + y; if (c in 0 until SIDE && r in 0 until SIDE && cells[r * SIDE + c] >= 0) add(r * SIDE + c) } }
    private fun common() = (0 until kinds).maxByOrNull { k -> cells.count { kindOf(it) == k } } ?: 0

    /** Les lignes toutes faites, et la pièce spéciale que laissent les plus longues. */
    private fun lines(lit: MutableSet<Int>, born: MutableMap<Int, Int>, a: Int, b: Int) {
        val across = IntArray(N); val down = IntArray(N)
        for (i in 0 until N) {
            if (kindOf(cells[i]) !in 0 until MANY) continue
            val h = 1 + run(i, 1, 0) + run(i, -1, 0); val v = 1 + run(i, 0, 1) + run(i, 0, -1)
            if (h >= 3) across[i] = h; if (v >= 3) down[i] = v
            if (h >= 3 || v >= 3) lit += i
        }
        fun leave(i: Int, e: Extra) { born[i] = if (e == Extra.RAINBOW) piece(MANY, e) else piece(kindOf(cells[i]), e) }
        // Un groupe à la fois : on part d'une case et on suit ses lignes.
        val seen = BooleanArray(N)
        for (s in 0 until N) {
            if (seen[s] || across[s] + down[s] == 0) continue
            val group = ArrayList<Int>(); val wave = ArrayDeque(listOf(s)); seen[s] = true
            while (wave.isNotEmpty()) {
                val i = wave.removeFirst(); group += i
                for ((d, on) in listOf(1 to across, -1 to across, SIDE to down, -SIDE to down)) {
                    val j = i + d
                    if (on[i] > 0 && j in 0 until N && adjacent(i, j) && !seen[j] && on[j] > 0 && kindOf(cells[j]) == kindOf(cells[i])) { seen[j] = true; wave.addLast(j) }
                }
            }
            val long = group.maxOf { max(across[it], down[it]) }; val knot = group.firstOrNull { across[it] > 0 && down[it] > 0 }
            val at = if (a in group) a else if (b in group) b else knot ?: group[group.size / 2]
            when { long >= 5 -> leave(at, Extra.RAINBOW); knot != null -> leave(if (a in group || b in group) at else knot, Extra.BOMB); long == 4 -> leave(at, if (across[at] >= 4) Extra.ROW else Extra.COLUMN) }
        }
    }

    private fun fall(random: java.util.Random?): IntArray {
        val from = IntArray(N) { it }
        for (c in 0 until SIDE) {
            var to = SIDE - 1
            for (r in SIDE - 1 downTo 0) { val i = r * SIDE + c; if (cells[i] >= 0) { val j = to * SIDE + c; if (i != j) { cells[j] = cells[i]; cells[i] = HOLE }; from[j] = i; to-- } }
            val empty = to + 1
            for (r in to downTo 0) { val i = r * SIDE + c; from[i] = r - empty; if (random != null) cells[i] = fresh(random) }
        }
        return from
    }

    private fun fresh(random: java.util.Random) = piece(random.nextInt(kinds), spice(random))

    /** Plus rien à faire, ou un tourbillon : on mélange. [gifts] pièces deviennent explosives. */
    fun mix(random: java.util.Random, gifts: Int = 0): Step {
        val was = cells.copyOf(); var order = IntArray(N) { it }
        for (attempt in 0 until 200) {
            order = (0 until N).shuffled(random).toIntArray()
            for (i in 0 until N) cells[i] = was[order[i]]
            if ((0 until N).none(::lined) && moves().isNotEmpty()) break
            // Des formes trop mal réparties : on en retire de nouvelles.
            if (attempt > 60) for (i in 0 until N) if (lined(i) || attempt > 120) was[order[i]] = piece(random.nextInt(kinds))
        }
        repeat(gifts) { n -> val i = random.nextInt(N); if (kindOf(cells[i]) < MANY) cells[i] = piece(kindOf(cells[i]), if (n % 2 == 0) Extra.BOMB else if (random.nextBoolean()) Extra.ROW else Extra.COLUMN) }
        return Step(IntArray(0), IntArray(0), emptyList(), emptyMap(), order, cells.copyOf(), true)
    }

    companion object {
        const val SIDE = 7
        const val N = SIDE * SIDE
        fun adjacent(a: Int, b: Int) = a in 0 until N && b in 0 until N && (abs(a - b) == SIDE || abs(a - b) == 1 && a / SIDE == b / SIDE)

        fun deal(kinds: Int, random: java.util.Random, spice: (java.util.Random) -> Extra = { Extra.NONE }): Board {
            while (true) {
                val b = Board(kinds, IntArray(N) { HOLE }, spice)
                for (i in 0 until N) do b.cells[i] = piece(random.nextInt(kinds)) while (b.lined(i))
                if (b.moves().size >= 4) return b
            }
        }
    }
}

// ---------- La partie ----------

/** Ce qu'il faut faire pour gagner. */
enum class Goal { POINTS, COLLECT, PAINT }

/** Ce que l'on peut faire, une fois la jauge pleine, sans perdre son tour. */
enum class Power { HAMMER, SWIRL, TICKLE }

/** Une partie : l'objectif et ce qui tombe du ciel. */
class Rules(val goal: Goal, val kinds: Int = 6, val rounds: Int = 8, val twice: Double = .0, val thorn: Double = .0, val ice: Double = .0, val powers: List<Power> = listOf(Power.HAMMER), val sly: Boolean = true) {
    /** Qui commence. Quand on peint, le dernier coup compte beaucoup : c'est l'enfant qui l'a. */
    val first = if (goal == Goal.PAINT) 1 else 0

    fun spice(r: java.util.Random): Extra { val v = r.nextDouble(); return when { v < twice -> Extra.TWICE; v < twice + thorn -> Extra.THORN; v < twice + thorn + ice -> Extra.ICE; else -> Extra.NONE } }
}

/** Un duel sur une même grille, chacun son tour. Le joueur est 0, la créature 1. */
class Duel(val rules: Rules, private val random: java.util.Random, val board: Board = Board.deal(rules.kinds, random, rules::spice)) {
    val score = IntArray(2)
    val charge = IntArray(2)
    /** Chatouillé : ce tour-ci, il ne marque que la moitié. */
    val tickled = BooleanArray(2)
    /** À qui est chaque case, -1 si à personne. */
    val owners = IntArray(Board.N) { -1 }
    var turn = rules.first
        private set
    var round = 1
        private set
    var over = false
        private set
    /** Vient-on de gagner un tour de plus ? */
    var again = false
        private set
    /** Déjà rejoué : pas deux fois de suite. */
    private var bonus = false

    val full get() = charge[turn] >= FULL
    fun can(p: Power) = !over && full && p in rules.powers

    /** Un coup. Nul s'il ne fait rien, et le tour n'est pas perdu. */
    fun play(a: Int, b: Int): List<Step>? {
        if (over) return null
        val steps = board.play(a, b, random) ?: return null
        val deep = count(steps)
        val lucky = !bonus && (steps.first().born.values.any { extraOf(it) == Extra.RAINBOW } || deep >= LONG)
        again = lucky; bonus = lucky
        if (!lucky) pass()
        return steps
    }

    private fun pass() {
        tickled[turn] = false
        turn = 1 - turn
        if (turn == rules.first) { if (round >= rules.rounds || rules.goal == Goal.COLLECT && score.any { it >= HARVEST }) over = true else round++ }
    }

    fun use(p: Power, cell: Int = 0): List<Step> {
        if (!can(p)) return emptyList()
        charge[turn] = 0; again = false
        return when (p) {
            Power.HAMMER -> board.hit(cell, random).also { count(it) }
            Power.SWIRL -> listOf(board.mix(random, 3).also { it.owners = owners.copyOf() })
            Power.TICKLE -> { tickled[1 - turn] = true; emptyList() }
        }
    }

    private fun count(steps: List<Step>): Int {
        var chain = 0
        for (s in steps) {
            if (s.mixed) { s.owners = owners.copyOf(); continue }
            s.gain = gain(rules.goal, s, chain++, turn, owners, tickled[turn])
            score[turn] = if (rules.goal == Goal.PAINT) owners.count { it == turn } else max(0, score[turn] + s.gain)
            if (rules.goal == Goal.PAINT) { score[1 - turn] = owners.count { it == 1 - turn }; s.owners = owners.copyOf() }
            charge[turn] = min(FULL, charge[turn] + s.cleared.size)
        }
        return chain
    }

    /** 1 si le joueur gagne, 0 s'il perd, une moitié à égalité. */
    val result get() = if (score[0] > score[1]) 1.0 else if (score[0] == score[1]) .5 else .0

    companion object {
        const val FULL = 24
        /** Des réactions en chaîne assez longues pour rejouer. */
        const val LONG = 4
        const val HARVEST = 14
        /** Ce que chacun récolte. */
        val CROP = intArrayOf(0, 1)

        /** Ce que vaut une étape pour [side]. Modifie [owners] quand on peint. */
        fun gain(goal: Goal, s: Step, chain: Int, side: Int, owners: IntArray, half: Boolean): Int {
            val twice = s.before.count { extraOf(it) == Extra.TWICE }; val thorns = s.before.count { extraOf(it) == Extra.THORN }
            fun cut(v: Int) = if (half) (v + 1) / 2 else v
            return when (goal) {
                Goal.POINTS -> cut(s.cleared.size * (chain + 1) * (if (twice > 0) 2 else 1)) - 3 * thorns
                Goal.COLLECT -> cut(s.before.count { kindOf(it) == CROP[side] } * (if (twice > 0) 2 else 1)) - 2 * thorns
                Goal.PAINT -> {
                    val had = owners.count { it == side }
                    s.cleared.forEachIndexed { n, i ->
                        val e = extraOf(s.before[n])
                        if (e != Extra.THORN && (!half || n % 2 == 0)) { owners[i] = side; if (e == Extra.TWICE) for (j in near(i)) owners[j] = side }
                    }
                    s.cleared.forEachIndexed { n, i -> if (extraOf(s.before[n]) == Extra.THORN) { owners[i] = 1 - side; for (j in intArrayOf(i - 1, i + 1, i - Board.SIDE, i + Board.SIDE)) if (Board.adjacent(i, j)) owners[j] = 1 - side } }
                    owners.count { it == side } - had
                }
            }
        }

        private fun near(i: Int) = buildList { for (y in -1..1) for (x in -1..1) { val c = i % Board.SIDE + x; val r = i / Board.SIDE + y; if (c in 0 until Board.SIDE && r in 0 until Board.SIDE) add(r * Board.SIDE + c) } }
    }
}

// ---------- La créature réfléchit ----------

/** Son choix : un pouvoir d'abord, peut-être, ou un échange. */
class Choice(val a: Int, val b: Int, val power: Power? = null)

/**
 * Comment elle joue. Elle ne voit jamais ce qui va tomber. Moins forte, elle
 * remarque moins de coups et se trompe sur leur valeur ; plus forte, elle pense
 * à ce qu'elle te laisse.
 */
class Mind(private val strength: Double, private val random: java.util.Random) {
    private val notice = .2 + .8 * strength.coerceIn(.0, 1.0)
    private val blur = 7 * (1 - strength.coerceIn(.0, 1.0)).pow(1.2)
    private val ahead = if (strength > .5) .7 * min(1.0, (strength - .5) * 2) else .0

    fun choose(d: Duel): Choice {
        val moves = d.board.moves()
        val seen = moves.filter { random.nextDouble() < notice }.ifEmpty { listOf(moves[random.nextInt(moves.size)]) }
        val rated = seen.map { it to worth(d, it.first, it.second) }
        // Tout petit niveau : il prend parfois le premier coup venu, même le plus maigre.
        if (random.nextDouble() < -strength * 3) return rated.minByOrNull { it.second }!!.first.let { Choice(it.first, it.second) }
        val best = rated.maxByOrNull { it.second + random.nextGaussian() * blur }!!
        if (d.full && d.rules.sly && random.nextDouble() < .25 + .75 * strength.coerceAtLeast(.0)) power(d, best.second)?.let { return it }
        return Choice(best.first.first, best.first.second)
    }

    private fun power(d: Duel, best: Double): Choice? {
        val p = d.rules.powers
        if (Power.HAMMER in p) {
            val at = (0 until Board.N).filter { strength > .4 || random.nextInt(8) == 0 }.maxByOrNull { i -> val b = d.board.copy(); value(d, b.hit(i, null), d.turn) + random.nextGaussian() * blur * .5 }
            if (at != null && (Power.TICKLE !in p || random.nextBoolean())) return Choice(at, at, Power.HAMMER)
        }
        if (Power.TICKLE in p && !d.tickled[1 - d.turn]) return Choice(0, 0, Power.TICKLE)
        return if (Power.SWIRL in p && best < 4) Choice(0, 0, Power.SWIRL) else null
    }

    private fun worth(d: Duel, a: Int, b: Int): Double {
        val after = d.board.copy(); val steps = after.play(a, b, null) ?: return .0
        var v = value(d, steps, d.turn)
        // Une pièce spéciale laissée sur la grille servira surtout à l'autre.
        if (ahead > 0) v -= ahead * (after.moves().maxOfOrNull { (x, y) -> after.copy().play(x, y, null)?.let { value(d, it, 1 - d.turn) } ?: .0 } ?: .0)
        return v
    }

    private fun value(d: Duel, steps: List<Step>, side: Int): Double {
        val owners = d.owners.copyOf(); var v = .0
        steps.forEachIndexed { i, s ->
            v += Duel.gain(d.rules.goal, s, i, side, owners, false)
            // Priver l'autre de ce qu'il cherche compte aussi, quand on y pense.
            if (d.rules.goal == Goal.COLLECT) { v += strength.coerceAtLeast(.0) * .5 * s.before.count { kindOf(it) == Duel.CROP[1 - side] } + .1 * s.cleared.size }
        }
        if (d.rules.goal == Goal.PAINT) v += strength.coerceAtLeast(.0) * (d.owners.count { it == 1 - side } - owners.count { it == 1 - side })
        return v
    }
}

// ---------- Le classement ----------

/** Les rangs de l'enfant : son niveau et ses victoires. On ne redescend jamais ; seule la force de l'adversaire s'ajuste. */
enum class Rank(val from: Double) { SEED(.0), SPROUT(30.0), LEAF(90.0), BUD(180.0), FLOWER(300.0), FRUIT(450.0), TREE(650.0);
    val next get() = entries.getOrNull(ordinal + 1)
    companion object { fun of(honour: Double) = entries.last { honour >= it.from } }
}

/** Le palmarès, et le niveau du joueur tel que les parties le révèlent. */
class Duels {
    var rating = START
    var peak = START
    var wins = 0
    var games = 0
    /** Défaites de suite : il lève un peu la patte. */
    var slump = 0
    /** Ce qui fait monter de rang : le meilleur niveau atteint, et chaque victoire. */
    val honour get() = peak - START + 5 * wins
    val rank get() = Rank.of(honour)
    /** De 0 à 1, le chemin vers le rang suivant. */
    val climb get() = rank.next?.let { ((honour - rank.from) / (it.from - rank.from)).coerceIn(.0, 1.0) } ?: 1.0

    /** La force de la créature : un peu sous le joueur, de moins en moins à mesure qu'elle grandit, dans la limite de ce que son âge et vos victoires lui ont appris. */
    fun foe(age: Double) = min(rating - (110 - 60 * age) - 60 * max(0, slump - 1), ceiling(age)).coerceAtLeast(FLOOR)
    fun ceiling(age: Double) = min(TOP, 620 + 330 * age + 8 * wins)

    /** Ce qui s'ajoute avec les victoires : une chose à la fois. */
    fun rules(age: Double): Rules {
        val goals = Goal.entries.take(if (wins < 1) 1 else if (wins < 3) 2 else 3)
        val w = wins
        return Rules(goals[games % goals.size], twice = if (w >= 1) .035 else .0, ice = if (w >= 4) .03 else .0, thorn = if (w >= 6) .03 else .0,
            powers = Power.entries.take(if (w < 2) 1 else if (w < 5) 2 else 3), sly = age >= .22)
    }

    /** Après une partie contre une créature de force [foe]. Rend le nouveau rang, s'il y en a un. */
    fun record(result: Double, foe: Double): Rank? {
        val was = rank
        val expected = 1 / (1 + 10.0.pow((foe - rating) / 400))
        rating = (rating + max(26.0, 80 - 6.0 * games) * (result - expected)).coerceIn(FLOOR, 1600.0)
        games++; if (result == 1.0) wins++
        slump = if (result == .0) slump + 1 else 0
        peak = max(peak, rating)
        return rank.takeIf { it != was }
    }

    companion object {
        const val START = 620.0
        const val FLOOR = 400.0
        /** Au-delà, il ne peut pas mieux jouer. */
        const val TOP = 1050.0
        /** Force jouée pour chaque niveau, mesurée en faisant jouer les créatures entre elles. */
        fun strength(rating: Double) = ((rating - 500) / 500).coerceIn(-.2, 1.0)
    }
}
