package org.moflo.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import org.moflo.app.Debug
import org.moflo.app.Home
import org.moflo.core.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Ce que le duel raconte à l'interface. */
sealed interface Bout {
    /** Où en est la partie, telle qu'on la voit à cet instant. */
    data class Tally(val you: Int, val him: Int, val charge: Int, val his: Int, val yours: Boolean, val turn: Int, val round: Int, val ticklish: Boolean, val teased: Boolean) : Bout
    /** Des pièces éclatent, à ce rang de la réaction en chaîne. */
    data class Burst(val chain: Int, val rich: Boolean, val blast: Boolean) : Bout
    /** Un beau coup, de 1 à 3 ; 0 : on rejoue. */
    data class Shout(val level: Int, val yours: Boolean) : Bout
    data class Talk(val retort: Retort) : Bout
    data object Slide : Bout
    data object Wrong : Bout
    data object Land : Bout
    data object Mixed : Bout
    data object Tickle : Bout
    /** La fin : 1 gagné, une moitié à égalité, 0 perdu. */
    data class End(val result: Double) : Bout
}

/**
 * Le duel : la créature derrière la table, la grille devant. Les règles sont
 * dans [Duel], calculées d'un bloc ; ici on les rejoue étape par étape, avec
 * de quoi se régaler. Tout tourne sur le fil du rendu.
 */
class Contest(private val home: Home, cue: (Cue) -> Unit) : Scene(cue) {
    private class Self(val sheet: Sheet, val growth: Growth, val worn: Set<Accessory>, val emblem: Topic?, val bloom: Int, val calling: Talent?, val mood: Double, val topics: List<Topic>, val found: List<Gift>)
    private class Tile(var p: Int, var x: Float, var y: Float) { var vy = 0f; var wait = 0f; var squash = 0f; var pop = 1f; var wobble = 0f; var toX = x; var toY = y; var fromX = x; var fromY = y; var down = true }

    private val self = home.ask { begin(System.currentTimeMillis()); Self(life.sheet, life.growth, life.worn.toSet(), life.interests.firstOrNull().takeIf { life.stage == Stage.GROWN }, life.path.bloom, life.path.calling, mood, life.interests, life.found) }!!
    private var actor = Actor(self.sheet)
    private var body: Gl.Body? = null
    private var batch: Gl.Batch? = null

    @Volatile var rules = Rules(Goal.POINTS)
        private set
    private var foe = Duels.START
    private var duel = Duel(rules, random)
    private var mind = Mind(.3, random)

    /** La grille à l'écran, en fractions : gauche, haut, côté (de la largeur). Écrit par l'interface. */
    @Volatile var table = floatArrayOf(.03f, .45f, .94f)
    private var left = 0f; private var top = 0f; private var cell = 1f

    // ---- Ce qu'on voit, en retard sur les règles ----

    private var tiles = Array<Tile?>(Board.N) { null }
    private val owners = IntArray(Board.N) { -1 }
    private val tinted = FloatArray(Board.N)
    private val score = IntArray(2)
    private val charge = IntArray(2)

    private enum class Phase { INTRO, IDLE, SWAP, BACK, BURST, FALL, MIX, THINK, PAW, END }
    private var phase = Phase.INTRO
    private var at = .0
    private val steps = ArrayDeque<Step>()
    private var chain = 0
    private var gained = 0
    private var mover = 0
    private var pair = 0 to 0
    private var chosen = -1
    private var armed: Power? = null
    private var idle = .0
    private var hint: Pair<Int, Int>? = null
    private var burstFor = .24

    @Volatile private var choice: Choice? = null
    private var pawX = 0f; private var pawY = 0f; private var pawIn = 0f; private var pawPress = 0f
    private var shake = 0f
    private var flash = 0f
    /** De 0 (à toi) à 1 (à lui) : la couleur du bord de la table. */
    private var side = 0f

    private var modest = home.modest
    override val rate get() = if (modest) 30 else if (sparks > 0 || phase != Phase.IDLE) 60 else 30

    override fun start(gl: Gl) {
        body = gl.Body(self.sheet, self.growth, self.worn, self.emblem, self.bloom, self.calling)
        // Un bébé se hisse sur un tabouret : on doit voir sa tête.
        zoom = (1.75f / body!!.height).coerceIn(1f, 1.35f)
        batch = gl.Batch(Decor.duel(if (gl.detail > 512) 1024 else 512), Decor.DUEL_GRID, 4 * Board.N + MOST + 180)
        if (tiles[0] == null) set()
    }

    override fun resize(gl: Gl, w: Int, h: Int) {
        high = h.toFloat(); measure(w)
        // La table cache ses pattes : la chambre finit juste derrière.
        val room = (top + min(w / 3.5f, top / 4.1f) * .3f) / .7405f
        frame = Frame(w, min(room, h * 1.4f).toInt().coerceAtLeast(1))
        val hour = Clock.LOCAL.hour(System.currentTimeMillis())
        val back = Decor.room(frame, hour, self.topics, self.found)
        gl.background(Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565).also { b -> Canvas(b).run { drawColor(back.getPixel(1, back.height - 2)); drawBitmap(back, 0f, 0f, null) }; back.recycle() })
    }

    private var laid: FloatArray? = null
    private fun measure(w: Int) { val t = table; laid = t; left = t[0] * w; cell = t[2] * w / Board.SIDE; top = t[1] * high }
    private var high = 1f
    override val screen get() = high

    override fun stop() { body = null; batch = null }

    init { plan() }

    /** L'objectif et la force de la prochaine partie : lus d'avance, pour pouvoir l'annoncer. */
    fun plan() {
        home.ask { val d = life.duels; val age = life.age; d.rules(age) to d.foe(age) }?.let { (r, f) -> rules = Debug.goal?.let { g -> Rules(g, twice = .05, thorn = .05, ice = .05, powers = Power.entries) } ?: r; foe = f }
    }

    /** La grille attend derrière l'annonce de l'objectif. */
    fun set() {
        duel = Duel(rules, random); mind = Mind(Duels.strength(foe), random)
        steps.clear(); bitsClear(); score.fill(0); charge.fill(0); owners.fill(-1); tinted.fill(0f); chosen = -1; armed = null; hint = null; choice = null; pawIn = 0f
        opening = true; opened = false; side = rules.first.toFloat(); mover = rules.first; duel.charge[0] = Debug.energy; charge[0] = Debug.energy
        for (i in 0 until Board.N) tiles[i] = Tile(duel.board.cells[i], (i % Board.SIDE).toFloat(), i / Board.SIDE - 9f).also { it.toY = (i / Board.SIDE).toFloat(); it.toX = it.x; it.down = false; it.wait = (Board.SIDE - 1 - i / Board.SIDE) * .05f + (i % Board.SIDE) * .03f }
        val a = Actor(self.sheet, random); actor = a
        a.place(.0, .3); a.facing = -.15; a.mood = self.mood.coerceAtLeast(.4); a.reach = .6; a.strafe = true
        a.emit = { p -> body?.let { val (x, y) = over(a, it); puff(p, x, y) } }
        repeat(20) { a.update(.033) }
        a.noise = { tell(Cue.Heard(it)) }
        go(Phase.INTRO); tally()
    }

    fun begin() { if (phase == Phase.INTRO && !opened) { opened = true; actor.play(Clip.NOD); say(Retort.START); go(Phase.FALL) } }
    private var opened = false

    private fun go(p: Phase) { phase = p; at = .0 }
    /** Qui joue à l'écran : les règles, elles, sont déjà passées au tour suivant. */
    private val now get() = if (phase == Phase.IDLE || phase == Phase.THINK || phase == Phase.PAW) duel.turn else mover
    private fun say(r: Retort) = tell(Cue.Duelled(Bout.Talk(r)))
    private fun tally() { val you = duel.turn == 0 && !duel.over; tell(Cue.Duelled(Bout.Tally(score[0], score[1], charge[0], charge[1], you && phase == Phase.IDLE, now, duel.round, duel.tickled[1], duel.tickled[0]))) }

    // ---- Le déroulement ----

    private fun attempt(a: Int, b: Int) {
        if (!Board.adjacent(a, b)) return
        chosen = -1; hint = null; idle = .0; pair = a to b
        if (!duel.board.swappable(a, b)) { for (i in listOf(a, b)) if (extraOf(duel.board.cells[i]) == Extra.ICE) { tiles[i]?.wobble = 1f; spray(i, Decor.SHARD, 0xBFE8FF, 4, .6f) }; tell(Cue.Duelled(Bout.Wrong)); return }
        slide(a, b); go(Phase.SWAP); tell(Cue.Duelled(Bout.Slide))
    }

    private fun slide(a: Int, b: Int) { for ((i, j) in listOf(a to b, b to a)) tiles[i]?.let { it.fromX = it.x; it.fromY = it.y; it.toX = (j % Board.SIDE).toFloat(); it.toY = (j / Board.SIDE).toFloat() } }

    private fun swapped() {
        val (a, b) = pair
        mover = duel.turn
        val s = duel.play(a, b)
        val t = tiles[a]; tiles[a] = tiles[b]; tiles[b] = t
        if (s == null) { slide(a, b); val u = tiles[a]; tiles[a] = tiles[b]; tiles[b] = u; for (i in listOf(a, b)) tiles[i]!!.let { it.toX = (i % Board.SIDE).toFloat(); it.toY = (i / Board.SIDE).toFloat() }; tell(Cue.Duelled(Bout.Wrong)); go(Phase.BACK); return }
        unroll(s)
    }

    private fun unroll(s: List<Step>) { steps.clear(); steps.addAll(s); chain = 0; gained = 0; next() }

    private fun next() {
        val s = steps.firstOrNull()
        if (s == null) { settle(); return }
        if (s.mixed) mix(s) else burst(s)
    }

    private fun mix(s: Step) {
        val old = tiles; tiles = Array(Board.N) { i -> old[s.from[i]]!!.also { it.p = s.after[i]; it.fromX = it.x; it.fromY = it.y; it.toX = (i % Board.SIDE).toFloat(); it.toY = (i / Board.SIDE).toFloat() } }
        steps.removeFirst(); go(Phase.MIX); tell(Cue.Duelled(Bout.Mixed)); tally()
        repeat(few(26)) { spark(Decor.DOT, left + cell * 3.5f, top + cell * 3.5f, random.nextFloat() * 6.28f, cell * (4 + 5 * random.nextFloat()), cell * .16f, .8f, Decor.GEMS[random.nextInt(6)], glow = .8f) }
    }

    private fun burst(s: Step) {
        chain++
        gained += max(0, s.gain)
        val rich = s.cleared.size >= 5 || s.blasts.isNotEmpty()
        burstFor = .22
        var mx = 0f; var my = 0f
        val crowd = if (s.cleared.size > 14) 4 else if (rich || chain > 1) 8 else 6
        for ((n, i) in s.cleared.withIndex()) {
            val x = cx(i); val y = cy(i); mx += x; my += y
            val k = kindOf(s.before[n]); val c = Decor.GEMS[k.coerceIn(0, 7)]; val e = extraOf(s.before[n])
            spark(Decor.HALO, x, y, 0f, 0f, cell * 2f, .34f, c, glow = .9f)
            repeat(few(crowd)) { spark(if (it % 3 == 0) Decor.SHARD else if (it % 3 == 1) Decor.CHIP else Decor.DOT, x, y, random.nextFloat() * 6.28f, cell * (2.2f + 4.5f * random.nextFloat()), cell * (.12f + .16f * random.nextFloat()), .5f + .4f * random.nextFloat(), if (it % 4 == 0) 0xFFFFFF else c, fall = 14f) }
            when (e) {
                Extra.ICE -> repeat(few(6)) { spark(Decor.CHIP, x, y, random.nextFloat() * 6.28f, cell * (2 + 3 * random.nextFloat()), cell * .22f, .7f, 0xD8F2FF, fall = 18f) }
                Extra.THORN -> { ring(x, y, 1.8f, 0xC46BB0); pop(x, y - cell * .3f, -(if (rules.goal == Goal.POINTS) 30 else if (rules.goal == Goal.COLLECT) 2 else 0), 0xFF9BC8, .8f); actor.now(if (mover == 1) Clip.STARTLE else Clip.LAUGH) }
                Extra.TWICE -> { ring(x, y, 2.2f, 0xFFD166); repeat(few(8)) { spark(Decor.SHARD, x, y, it * .785f, cell * 5, cell * .3f, .6f, 0xFFD166, glow = .6f) } }
                else -> {}
            }
            // Ce qu'il récolte s'envole vers lui ; en points, un éclat par pièce suffit.
            if (rules.goal != Goal.PAINT && (rules.goal == Goal.POINTS && n % 2 == 0 || rules.goal == Goal.COLLECT && k == Duel.CROP[mover])) comet(x, y, if (rules.goal == Goal.COLLECT) k else Decor.SHARD, c)
        }
        for (b in s.blasts) blast(b, s)
        val was = score[mover]
        s.owners?.let { o -> for (i in 0 until Board.N) if (o[i] != owners[i]) { owners[i] = o[i]; tinted[i] = 0f; ring(cx(i), cy(i), 1.1f, TEAM[o[i]]) }; for (k in 0..1) score[k] = o.count { it == k } }
        if (rules.goal != Goal.PAINT) score[mover] = max(0, score[mover] + s.gain)
        charge[mover] = min(Duel.FULL, charge[mover] + s.cleared.size)
        val worth = if (rules.goal == Goal.PAINT) score[mover] - was else s.gain
        if (worth > 0 && s.cleared.isNotEmpty()) pop((mx / s.cleared.size).coerceIn(left + cell * 1.4f, left + cell * 5.6f), (my / s.cleared.size).coerceIn(top + cell * .8f, top + cell * 6.2f), if (rules.goal == Goal.POINTS) worth * 10 else worth, if (mover == 0) 0xFFE08A else 0xA6F2E2, min(1.7f, .85f + s.cleared.size * .03f + chain * .12f))
        // Il réagit à ce qu'il voit, avant même que tout soit retombé.
        if (chain == 2 && mover == 0) actor.watch = .0 to -.5
        tell(Cue.Duelled(Bout.Burst(chain - 1, rich, s.blasts.isNotEmpty())))
        for (i in s.cleared) tiles[i]?.pop = 0f
        go(Phase.BURST); tally()
    }

    private fun blast(b: Blast, s: Step) {
        val x = cx(b.cell); val y = cy(b.cell); val c = Decor.GEMS[b.kind.coerceIn(0, 7)]
        burstFor = .34
        when (b.extra) {
            Extra.ROW, Extra.COLUMN -> {
                val across = b.extra == Extra.ROW
                val o = bit() ?: return
                o.cell = Decor.BEAM; o.x = if (across) left + cell * 3.5f else x; o.y = if (across) y else top + cell * 3.5f; o.life = .42f; o.size = cell * 1.5f; o.long = cell * 8f; o.turn = if (across) 0f else (PI / 2).toFloat(); o.rgb = blendWhite(c); o.glow = 1f; o.beam = true
                for (m in intArrayOf(-1, 1)) repeat(few(9)) { val sp = cell * (8 + 14 * random.nextFloat()); spark(Decor.SHARD, x, y, (if (across) 0f else 1.571f) + (if (m < 0) 3.1416f else 0f) + (random.nextFloat() - .5f) * .16f, sp, cell * .3f, .5f, blendWhite(c), glow = .8f, drag = 2f) }
                shake = max(shake, .5f)
            }
            Extra.BOMB -> {
                ring(x, y, 4.6f, blendWhite(c)); ring(x, y, 3.2f, 0xFFFFFF); spark(Decor.HALO, x, y, 0f, 0f, cell * 6f, .4f, blendWhite(c), glow = 1f)
                repeat(few(26)) { spark(if (it % 2 == 0) Decor.CHIP else Decor.SHARD, x, y, random.nextFloat() * 6.28f, cell * (4 + 9 * random.nextFloat()), cell * (.16f + .2f * random.nextFloat()), .8f, if (it % 3 == 0) 0xFFFFFF else c, fall = 12f) }
                shake = 1f
            }
            Extra.RAINBOW -> {
                flash = .5f; burstFor = .5; shake = max(shake, .7f)
                ring(x, y, 6f, 0xFFFFFF)
                // Un trait de lumière vers chacune des pièces emportées.
                for ((n, i) in s.cleared.withIndex()) if (kindOf(s.before[n]) == b.kind) {
                    val tx = cx(i) - x; val ty = cy(i) - y; val far = kotlin.math.hypot(tx, ty); if (far < 1) continue
                    bit()?.let { o -> o.cell = Decor.BEAM; o.x = x + tx / 2; o.y = y + ty / 2; o.life = .5f; o.size = cell * .5f; o.long = far; o.turn = kotlin.math.atan2(ty, tx); o.rgb = RAINBOW[n % RAINBOW.size]; o.glow = 1f; o.beam = true }
                }
                repeat(few(30)) { spark(Decor.SHARD, x, y, it * .21f, cell * (5 + 5 * random.nextFloat()), cell * .3f, .9f, RAINBOW[it % RAINBOW.size], glow = .5f) }
            }
            else -> {}
        }
        if (b.extra.blast || b.extra == Extra.RAINBOW) actor.bump(1.4)
    }

    /** Les trous se comblent. */
    private fun drop() {
        val s = steps.removeFirst(); val old = tiles
        tiles = Array(Board.N) { i ->
            val f = s.from[i]; val col = (i % Board.SIDE).toFloat()
            val t = if (f >= 0) (if (f in s.born) Tile(s.after[i], (f % Board.SIDE).toFloat(), (f / Board.SIDE).toFloat()).also { it.wobble = 1f; it.squash = -.5f; ring(cx(f), cy(f), 1.7f, Decor.GEMS[kindOf(s.after[i])]) } else old[f]!!) else Tile(s.after[i], col, f.toFloat() - .4f)
            t.p = s.after[i]; t.pop = 1f; t.toX = col; t.toY = (i / Board.SIDE).toFloat(); t.down = abs(t.y - t.toY) < .01f; t.vy = 0f
            t.wait = if (t.down) 0f else (Board.SIDE - 1 - i / Board.SIDE) * .012f + (i % Board.SIDE) * .006f
            t
        }
        go(Phase.FALL)
    }

    /** Tout est calme : à qui le tour ? */
    private fun settle() {
        if (!opening) react()
        opening = false; steps.clear()
        if (duel.over) { finish(); return }
        go(if (duel.turn == 0) Phase.IDLE else Phase.THINK)
        idle = .0; hint = null; tally()
        if (duel.turn == 1) think()
    }
    private var opening = true

    private fun react() {
        val big = if (rules.goal == Goal.POINTS) gained / 4 else gained
        val level = if (big >= 11 || chain >= 5) 3 else if (big >= 7 || chain >= 4) 2 else if (big >= 5 || chain >= 3) 1 else 0
        val more = duel.again && duel.turn == mover && !duel.over && chain > 0
        if (more) { tell(Cue.Duelled(Bout.Shout(0, mover == 0))); if (mover == 0) { actor.now(Clip.STARTLE); say(Retort.LUCKY) } else actor.now(Clip.SPIN); return }
        if (level > 0) tell(Cue.Duelled(Bout.Shout(level, mover == 0)))
        if (level >= 2) { if (mover == 1) { actor.now(if (level == 3) Clip.DANCE else Clip.JUMP); say(Retort.MINE) } else { actor.now(if (random.nextBoolean()) Clip.STARTLE else if (self.sheet.temper == "grognon") Clip.SHAKE else Clip.JUMP); if (level == 3 || random.nextBoolean()) say(Retort.YOURS) } }
        else if (level == 1 && mover == 1) actor.now(Clip.NOD)
    }

    private fun think() {
        actor.facing = .1; choice = null
        val d = duel; val m = mind
        // Il réfléchit ailleurs : l'image ne doit jamais attendre.
        Thread({ choice = try { m.choose(d) } catch (_: RuntimeException) { d.board.moves().first().let { Choice(it.first, it.second) } } }, "moflo-pense").start()
        ponder = .9 + random.nextDouble() * .8
        if (random.nextInt(4) == 0) actor.play(if (random.nextBoolean()) Clip.TILT else Clip.SNIFF)
    }
    private var ponder = 1.0

    private fun act(c: Choice) {
        when (c.power) {
            null -> attempt(c.a, c.b)
            else -> power(c.power, c.a)
        }
    }

    private fun power(p: Power, i: Int) {
        mover = duel.turn; mover0 = 0
        if (!duel.can(p)) { armed = null; return }
        val s = duel.use(p, i); charge[mover] = 0; armed = null; hint = null; idle = .0
        when (p) {
            Power.TICKLE -> {
                val target = 1 - mover
                tell(Cue.Duelled(Bout.Tickle))
                if (target == 1) { actor.now(Clip.LAUGH); actor.play(Clip.ROLL); say(Retort.TICKLED); body?.let { val (x, y) = over(actor, it); repeat(few(16)) { spark(Decor.DOT, x, y + frame.unit * .6f, random.nextFloat() * 6.28f, frame.unit * 2, frame.unit * .1f, .9f, 0xFFB3D9, glow = .3f) } } }
                else { actor.now(Clip.LAUGH); for (k in 0 until Board.N) tiles[k]?.let { it.wobble = 1f } }
                if (duel.turn == 1) { go(Phase.THINK); think() } else go(Phase.IDLE)
                tally()
            }
            Power.HAMMER -> { chain = 0; gained = 0; unroll(s) }
            Power.SWIRL -> unroll(s)
        }
    }

    private fun finish() {
        val r = duel.result
        go(Phase.END)
        if (r == 1.0) { actor.now(Clip.JUMP); actor.play(Clip.WAVE); say(Retort.LOST) } else if (r == .0) { actor.now(Clip.DANCE); say(Retort.WON) } else { actor.now(Clip.NOD); actor.play(Clip.LAUGH); say(Retort.EVEN) }
        val rich = r > 0
        if (rich) { flash = .4f; for (k in 0..4) confetti(k * .16f) }
        val f = foe
        tell(Cue.Duelled(Bout.End(r))); fought = f
    }
    /** La force qu'il avait, pour le classement. */
    @Volatile var fought = Duels.START
        private set

    // ---- La main de l'enfant ----

    fun arm(p: Power) {
        if (phase != Phase.IDLE || !duel.can(p)) return
        if (p == Power.HAMMER) { armed = if (armed == p) null else p; chosen = -1 } else power(p, 0)
    }

    fun touch(what: Touch, fx: Double, fy: Double) {
        val x = (fx * frame.w).toFloat(); val y = (fy * high).toFloat()
        val c = ((x - left) / cell).let { if (it < 0 || it >= Board.SIDE) -1 else it.toInt() }; val r = ((y - top) / cell).let { if (it < 0 || it >= Board.SIDE) -1 else it.toInt() }
        actor.watch = ((x / frame.w - .5) * 1.6).coerceIn(-1.0, 1.0) to (if (y > top) -.8 else .1)
        if (phase == Phase.INTRO || phase == Phase.END) return
        if (what == Touch.DOWN && c < 0 || r < 0) {
            // Le toucher lui, pas la grille : il aime toujours ça.
            if (what == Touch.DOWN && y < top && abs(x - frame.x(actor.pose.x)) < frame.unit && actor.idle) { actor.play(Clip.CUDDLE); return }
        }
        if (phase != Phase.IDLE || duel.turn != 0) return
        val i = if (c < 0 || r < 0) -1 else r * Board.SIDE + c
        when (what) {
            Touch.DOWN -> {
                idle = .0; hint = null; downX = x; downY = y; dragged = false
                if (i < 0) { chosen = -1; return }
                if (armed == Power.HAMMER) { dragged = true; strike(i); return }
                if (chosen >= 0 && Board.adjacent(chosen, i)) { dragged = true; attempt(chosen, i) } else if (chosen == i) { chosen = -1; dragged = true } else { chosen = i; tiles[i]?.squash = .25f }
            }
            Touch.MOVE -> if (!dragged && chosen >= 0) {
                val dx = x - downX; val dy = y - downY
                if (max(abs(dx), abs(dy)) > cell * .42f) {
                    dragged = true
                    val j = if (abs(dx) > abs(dy)) (if (dx > 0) (if (chosen % Board.SIDE < Board.SIDE - 1) chosen + 1 else -1) else if (chosen % Board.SIDE > 0) chosen - 1 else -1) else chosen + (if (dy > 0) Board.SIDE else -Board.SIDE)
                    if (j in 0 until Board.N) attempt(chosen, j)
                }
            }
            Touch.UP -> {}
        }
    }
    private var downX = 0f; private var downY = 0f; private var dragged = false

    private fun strike(i: Int) { power(Power.HAMMER, i) }

    // ---- Une image ----

    override fun frame(gl: Gl, dt: Double) {
        time += dt; at += dt; modest = home.modest
        val d = dt.toFloat()
        // La mise en page se précise parfois après la première image.
        table.let { t -> if (laid?.contentEquals(t) != true) resize(gl, frame.w, high.toInt()) }
        update(d)
        gl.begin()
        val a = actor; val b = body ?: return; val g = batch ?: return
        // Il se tient derrière la table ; une secousse le fait tressauter aussi.
        actor(gl, a, b, dt, 0f)
        bits(gl, dt)
        val sx = if (shake > .01f) sin(time * 61).toFloat() * shake * cell * .12f else 0f; val sy = if (shake > .01f) cos(time * 53).toFloat() * shake * cell * .1f else 0f
        left += sx; top += sy
        board(g); paw(g); sparks(g, d); g.draw()
        left -= sx; top -= sy
    }

    private fun update(d: Float) {
        shake *= exp(-d * 7); flash = max(0f, flash - d * 1.6f)
        val his = phase != Phase.END && now == 1
        side += ((if (his) 1f else 0f) - side) * (1 - exp(-d * 8))
        for (i in 0 until Board.N) tinted[i] = min(1f, tinted[i] + d * 4)
        for (t in tiles) if (t != null) { t.squash *= exp(-d * 9); t.wobble = max(0f, t.wobble - d * 2.2f) }
        if (!(phase == Phase.PAW || phase == Phase.SWAP && mover0 == 1)) pawIn = max(0f, pawIn - d * 5)
        when (phase) {
            Phase.INTRO, Phase.END -> { actor.watch = .0 to .15; if (phase == Phase.END && duel.result > 0 && at > .6 && at < 4 && random.nextFloat() < d * 5) confetti(0f) }
            Phase.IDLE -> {
                idle += d
                if (idle > 8 && hint == null && armed == null) hint = duel.board.moves().let { it[random.nextInt(it.size)] }
                if (actor.idle && idle > 2 && !Debug.auto) actor.watch = sin(time * .7) * .5 to -.6
                if (Debug.auto && at > .5) { if (choice == null && !asked) { asked = true; val c = duel; Thread { choice = Mind(1.0, java.util.Random()).choose(c) }.start() }; choice?.let { choice = null; asked = false; act(it) } }
            }
            Phase.THINK -> {
                actor.watch = sin(at * 3.1) * .7 to -.75
                val c = choice
                if (c != null && at > ponder) {
                    if (c.power == Power.TICKLE || c.power == Power.SWIRL) { choice = null; act(c) } else { go(Phase.PAW); pawPress = 0f; pawX = frame.x(actor.pose.x); pawY = top - cell * .3f; wasX = pawX; wasY = pawY }
                }
            }
            Phase.PAW -> {
                val c = choice ?: return
                val k = (at / .75).coerceIn(.0, 1.0).let { it * it * (3 - 2 * it) }.toFloat()
                val x0 = frame.x(actor.pose.x); val y0 = top - cell * .3f
                pawX = x0 + (cx(c.a) - x0) * k; pawY = y0 + (cy(c.a) - y0) * k - sin(k * PI).toFloat() * cell * .8f; pawIn = min(1f, pawIn + d * 6)
                actor.watch = ((pawX / frame.w - .5) * 1.7).coerceIn(-1.0, 1.0) to -.8
                tilt = ((cx(c.a) - x0) / frame.w * sin(k * PI).toFloat() * 1.1f).coerceIn(-.5f, .5f)
                val was = pawPress; pawPress = ((at - .76) / .1).coerceIn(.0, 1.0).toFloat()
                if (was < 1f && pawPress >= 1f) ring(cx(c.a), cy(c.a), 1.6f, fur)
                trail(d)
                if (at > .92) { choice = null; mover0 = 1; act(c) }
            }
            Phase.SWAP, Phase.BACK -> {
                val k = (at / .16).coerceIn(.0, 1.0).let { it * it * (3 - 2 * it) }.toFloat()
                for (i in listOf(pair.first, pair.second)) tiles[i]?.let { it.x = it.fromX + (it.toX - it.fromX) * k; it.y = it.fromY + (it.toY - it.fromY) * k }
                if (mover0 == 1) { val (p, q) = pair; pawX = cx(p) + (cx(q) - cx(p)) * k; pawY = cy(p) + (cy(q) - cy(p)) * k; trail(d) }
                if (k >= 1f) if (phase == Phase.SWAP) { mover0 = 0; swapped() } else settleBack()
            }
            Phase.BURST -> if (at > burstFor) drop()
            Phase.MIX -> {
                val k = (at / .6).coerceIn(.0, 1.0).let { it * it * (3 - 2 * it) }.toFloat(); val turn = (1 - k) * 2.6f * sin(k * PI).toFloat()
                for (t in tiles) if (t != null) { val x = t.fromX + (t.toX - t.fromX) * k - 3; val y = t.fromY + (t.toY - t.fromY) * k - 3; val c = cos(turn); val s = sin(turn); val near = 1 - .45f * sin(k * PI).toFloat(); t.x = 3 + (x * c - y * s) * near; t.y = 3 + (x * s + y * c) * near }
                if (k >= 1f) { for (t in tiles) if (t != null) { t.x = t.toX; t.y = t.toY }; next() }
            }
            Phase.FALL -> {
                var still = true; var landed = false
                for (t in tiles) {
                    if (t == null || t.down) continue
                    still = false
                    if (t.wait > 0) { t.wait -= d; continue }
                    t.vy = min(26f, t.vy + 62 * d); t.y += t.vy * d
                    if (t.y >= t.toY) { t.y = t.toY; t.down = true; t.squash = min(.34f, t.vy * .022f); landed = true }
                }
                if (landed && at - thud > .07) { thud = at; tell(Cue.Duelled(Bout.Land)) }
                if (still) { thud = .0; next() }
            }
        }
    }
    private var thud = .0
    private var asked = false
    /** Est-ce sa patte qui fait glisser la pièce ? */
    private var mover0 = 0
    private fun settleBack() { mover0 = 0; go(if (duel.turn == 0) Phase.IDLE else Phase.THINK); if (duel.turn == 1) think(); tally() }

    private fun cx(i: Int) = left + (i % Board.SIDE + .5f) * cell
    private fun cy(i: Int) = top + (i / Board.SIDE + .5f) * cell

    private fun board(g: Gl.Batch) {
        val full = cell * Board.SIDE
        val mx = left + full / 2; val my = top + full / 2
        val edge = mix(TEAM[0], TEAM[1], side); val beat = .5f + .5f * sin(time * 3).toFloat()
        slab(g, mx, my + cell * .1f, full + cell * .42f, 0x101436); slab(g, mx, my, full + cell * .4f, edge); slab(g, mx, my, full + cell * .2f, 0x222A5C)
        for (i in 0 until Board.N) {
            val o = owners[i]; val base = if ((i % Board.SIDE + i / Board.SIDE) % 2 == 0) 0x2E3772 else 0x343E7E
            val t = tinted[i]; val s = cell * (if (o >= 0 && t < 1) .7f + .3f * t + .12f * sin(t * PI).toFloat() else 1f)
            if (o >= 0) { g.put(Decor.TILE, cx(i), cy(i), cell, rgb = base); g.put(Decor.TILE, cx(i), cy(i), s, rgb = mix(base, TEAM[o], .62f)) } else g.put(Decor.TILE, cx(i), cy(i), cell, rgb = base)
        }
        if (armed == Power.HAMMER) for (i in 0 until Board.N) g.put(Decor.MARK, cx(i), cy(i), cell * .96f, alpha = .25f + .35f * beat, rgb = 0xFFD166)
        for ((i, t) in tiles.withIndex()) {
            if (t == null || t.y < -.55f && phase != Phase.MIX) continue
            var x = left + (t.x + .5f) * cell; val y = top + (t.y + .5f) * cell
            var s = cell * .86f; var alpha = if (t.y < 0 && phase != Phase.MIX) ((t.y + .55f) / .55f).coerceIn(0f, 1f) else 1f
            var turn = 0f
            if (t.pop == 0f) { val k = (at / burstFor).coerceIn(.0, 1.0).toFloat(); s *= if (k < .35f) 1 + k * .9f else 1.3f * (1 - (k - .35f) / .65f); turn = k * .5f; alpha = if (k < .3f) 1f else 1 - (k - .3f) / .7f }
            if (i == chosen) { s *= 1.08f + .06f * beat; turn = sin(time * 7).toFloat() * .07f }
            val h = hint; if (h != null && (h.first == i || h.second == i)) { val w = sin(idle * 9).toFloat() * (if (idle % 2 < .8) 1f else 0f); turn += w * .16f; s *= 1 + .06f * abs(w) }
            if (t.wobble > 0) turn += sin(t.wobble * 24).toFloat() * .22f * t.wobble
            val e = extraOf(t.p); val k = kindOf(t.p)
            val wide = s * (1 + t.squash * .8f); val tall = s * (1 - t.squash); val low = y + (s - tall) / 2
            if (e.blast || e == Extra.RAINBOW) g.put(Decor.HALO, x, y, cell * (1.45f + .2f * beat), alpha = alpha * (.55f + .3f * beat), rgb = if (k < 6) Decor.GEMS[k] else RAINBOW[(time * 3).toInt() % RAINBOW.size], glow = 1f)
            if (e == Extra.THORN) g.put(Decor.THORN, x, low, wide * 1.12f, tall * 1.12f, alpha, turn + sin(time * 1.3 + i).toFloat() * .05f)
            g.put(if (e == Extra.RAINBOW) 6 else k.coerceAtMost(6), x, low, wide * (if (e == Extra.THORN) .74f else 1f), tall * (if (e == Extra.THORN) .74f else 1f), alpha, if (e == Extra.RAINBOW) turn + (time * 1.1).toFloat() else turn)
            when (e) { Extra.ROW -> g.put(Decor.ROW, x, low, s * (.92f + .08f * beat), alpha = alpha); Extra.COLUMN -> g.put(Decor.COLUMN, x, low, s * (.92f + .08f * beat), alpha = alpha); Extra.BOMB -> g.put(Decor.BOMB, x, low, s * (.88f + .1f * beat), alpha = alpha); Extra.TWICE -> g.put(Decor.TWICE, x, low, s, alpha = alpha, turn = turn); Extra.ICE -> g.put(Decor.ICE, x, y, cell * .98f, alpha = alpha, turn = turn * .4f); else -> {} }
            if (i == chosen) g.put(Decor.MARK, x, y, cell * 1.02f, rgb = 0xFFFFFF)
        }
        // De temps en temps, une pièce scintille : la table n'est jamais tout à fait immobile.
        if (phase == Phase.IDLE && random.nextInt(50) == 0) random.nextInt(Board.N).let { spark(Decor.SHARD, cx(it) - cell * .16f, cy(it) - cell * .18f, 0f, 0f, cell * .5f, .5f, 0xFFFFFF, glow = .7f) }
        if (flash > 0) g.put(Decor.TILE, mx, my, full * 1.05f, full * 1.05f, flash, glow = 1f)
    }

    /** Un plateau aux coins arrondis comme ceux des cases : deux bandes et quatre disques. */
    private fun slab(g: Gl.Batch, x: Float, y: Float, side: Float, rgb: Int) {
        val r = cell * .3f
        g.put(Decor.PAPER, x, y, side, side - 2 * r, rgb = rgb, plain = true); g.put(Decor.PAPER, x, y, side - 2 * r, side, rgb = rgb, plain = true)
        for (k in 0..3) g.put(Decor.DOT, x + (side / 2 - r) * (if (k % 2 == 0) -1 else 1), y + (side / 2 - r) * (if (k < 2) -1 else 1), 2 * r / .8f, rgb = rgb)
    }

    private fun paw(g: Gl.Batch) {
        if (pawIn <= 0f) return
        // Son empreinte flotte au-dessus des pièces, puis se pose pour en faire glisser une.
        val rgb = fur; val up = 1 - pawPress
        val y = pawY - cell * (.16f + .05f * sin(time * 6).toFloat()) * up
        val s = cell * (1.12f + .22f * up) * (if (phase == Phase.PAW || phase == Phase.SWAP) .5f + .5f * pawIn else 1.3f - .3f * pawIn)
        g.put(Decor.HALO, pawX, pawY + cell * .2f, cell * 1.2f, cell * .9f, alpha = .45f * pawIn * up, rgb = 0x101436)
        g.put(Decor.HALO, pawX, y, s * 1.9f, alpha = .6f * pawIn, rgb = rgb, glow = 1f)
        g.put(Decor.PAW, pawX, y, s, alpha = pawIn, turn = tilt, rgb = rgb)
    }
    /** Sa couleur, avivée : une fourrure sombre se verrait mal sur la grille. */
    private val fur = FloatArray(3).let { h -> android.graphics.Color.colorToHSV(self.sheet.colors.main or (0xFF shl 24), h); h[1] = min(.62f, h[1] * 1.1f); h[2] = 1f; android.graphics.Color.HSVToColor(h) and 0xFFFFFF }
    /** L'empreinte penche du côté où elle va. */
    private var tilt = 0f

    /** Ce qu'elle sème derrière elle, réparti sur tout le chemin parcouru depuis l'image d'avant. */
    private fun trail(d: Float) {
        dust += d * (if (calm) 6 else if (modest) 45 else 110)
        val n = dust.toInt(); dust -= n
        for (k in 1..n) {
            val t = k / n.toFloat(); val x = wasX + (pawX - wasX) * t; val y = wasY + (pawY - wasY) * t
            spark(if (random.nextInt(4) == 0) Decor.DOT else Decor.SHARD, x + (random.nextFloat() - .5f) * cell * .8f, y + (random.nextFloat() - .4f) * cell * .7f, random.nextFloat() * 6.28f, cell * (.2f + .8f * random.nextFloat()), cell * (.16f + .26f * random.nextFloat()), .5f + .6f * random.nextFloat(), if (random.nextInt(3) == 0) 0xFFFFFF else fur, fall = 1.2f, glow = .6f)
        }
        wasX = pawX; wasY = pawY
    }
    private var wasX = 0f; private var wasY = 0f
    private var dust = 0f

    // ---- Les étincelles ----

    private class Spark { var cell = 0; var x = 0f; var y = 0f; var vx = 0f; var vy = 0f; var fall = 0f; var drag = 0f; var size = 0f; var long = 0f; var age = 0f; var life = 1f; var turn = 0f; var spin = 0f; var rgb = 0; var glow = 0f; var ring = 0f; var beam = false; var homing = false; var hx = 0f; var hy = 0f; var number = Int.MIN_VALUE; var delay = 0f
        fun clear() { x = 0f; y = 0f; vx = 0f; vy = 0f; fall = 0f; drag = 0f; size = 0f; long = 0f; age = 0f; life = 1f; turn = 0f; spin = 0f; rgb = 0xFFFFFF; glow = 0f; ring = 0f; beam = false; homing = false; number = Int.MIN_VALUE; delay = 0f } }
    private val pool = Array(MOST) { Spark() }
    private var sparks = 0
    /** Sans animations dans les réglages du téléphone, presque plus d'étincelles. */
    private val calm = home.calm
    private val most get() = if (calm) 24 else if (modest) 110 else MOST
    private fun few(n: Int) = if (calm) n / 6 else if (modest) (n + 1) / 2 else n
    private fun bitsClear() { sparks = 0 }

    private fun bit(): Spark? = if (sparks >= most) null else pool[sparks++].also { it.clear() }

    private fun spark(cell: Int, x: Float, y: Float, angle: Float, speed: Float, size: Float, life: Float, rgb: Int, fall: Float = 0f, glow: Float = 0f, drag: Float = 1.6f) {
        val o = bit() ?: return
        o.cell = cell; o.x = x; o.y = y; o.vx = cos(angle) * speed; o.vy = sin(angle) * speed - (if (fall > 0) speed * .35f else 0f); o.fall = fall * this.cell; o.drag = drag; o.size = size; o.life = life; o.rgb = rgb; o.glow = glow; o.turn = random.nextFloat() * 6; o.spin = if (speed > 0) (random.nextFloat() - .5f) * 14 else 0f
    }
    private fun ring(x: Float, y: Float, size: Float, rgb: Int) { val o = bit() ?: return; o.cell = Decor.RING; o.x = x; o.y = y; o.ring = size * cell; o.life = .45f; o.rgb = rgb; o.glow = .7f }
    /** Un nombre qui jaillit et monte. */
    private fun pop(x: Float, y: Float, n: Int, rgb: Int, size: Float) { if (n == 0) return; val o = bit() ?: return; o.number = n; o.x = x; o.y = y; o.vy = -cell * .9f; o.life = 1.1f; o.rgb = rgb; o.size = cell * .72f * size }
    private fun comet(x: Float, y: Float, what: Int, rgb: Int) { val o = bit() ?: return; o.cell = what; o.x = x; o.y = y; o.homing = true; o.hx = (random.nextFloat() - .5f) * cell * 5; o.hy = -random.nextFloat() * cell * 2; o.vx = x; o.vy = y; o.life = .6f + random.nextFloat() * .3f; o.size = cell * (if (what < 7) .7f else .34f); o.rgb = if (what < 7) 0xFFFFFF else rgb; o.glow = if (what < 7) 0f else .6f; o.spin = 5f }
    private fun confetti(wait: Float) { repeat(few(if (wait == 0f) 6 else 20)) { val o = bit() ?: return; o.cell = Decor.PAPER; o.x = random.nextFloat() * frame.w; o.y = -cell * random.nextFloat(); o.vx = (random.nextFloat() - .5f) * cell * 3; o.vy = cell * (2 + 4 * random.nextFloat()); o.fall = cell * 2.5f; o.drag = .5f; o.size = cell * (.22f + .16f * random.nextFloat()); o.life = 2.6f; o.spin = (random.nextFloat() - .5f) * 16; o.rgb = RAINBOW[random.nextInt(RAINBOW.size)]; o.delay = wait } }

    /** Où vole ce que l'on gagne : les cartes des scores, de part et d'autre de lui. */
    @Volatile var goals = floatArrayOf(.14f, .2f, .86f, .2f)

    private fun sparks(g: Gl.Batch, d: Float) {
        var i = 0
        while (i < sparks) {
            val o = pool[i]
            if (o.delay > 0) { o.delay -= d; i++; continue }
            o.age += d
            if (o.age >= o.life) { if (o.homing) land(o); sparks--; pool[i] = pool[sparks]; pool[sparks] = o; continue }
            val k = o.age / o.life
            if (o.homing) {
                // Une courbe : elle s'écarte, puis file vers la carte de qui a marqué.
                val gx = goals[mover * 2] * frame.w; val gy = goals[mover * 2 + 1] * high; val e = k * k
                o.x = o.vx + (gx - o.vx) * e + o.hx * sin(k * PI).toFloat(); o.y = o.vy + (gy - o.vy) * e + o.hy * sin(k * PI).toFloat(); o.turn += o.spin * d
                g.put(Decor.HALO, o.x, o.y, o.size * 1.6f, alpha = .5f, rgb = o.rgb, glow = 1f); g.put(o.cell, o.x, o.y, o.size * (1 - .4f * e), turn = o.turn, rgb = o.rgb, glow = o.glow)
            } else if (o.number != Int.MIN_VALUE) {
                o.y += o.vy * (1 - k) * d
                val s = o.size * (if (k < .12f) k / .12f * 1.3f else if (k < .24f) 1.3f - (k - .12f) * 2.5f else 1f); val a = min(1f, (1 - k) * 3)
                val text = abs(o.number).toString(); val step = s * .56f; var x = o.x - step * text.length / 2
                g.put(if (o.number < 0) Decor.MINUS else Decor.PLUS, x, o.y, s * .9f, alpha = a, rgb = o.rgb); for (c in text) { x += step; g.put(Decor.DIGIT + (c - '0'), x, o.y, s, alpha = a, rgb = o.rgb) }
            } else if (o.ring > 0) { val e = 1 - (1 - k) * (1 - k); g.put(o.cell, o.x, o.y, o.ring * (.2f + .8f * e), alpha = (1 - k) * .9f, rgb = o.rgb, glow = o.glow) }
            else if (o.beam) g.put(o.cell, o.x, o.y, o.long * min(1f, k * 5 + .2f), o.size * (1 - k * k), alpha = min(1f, (1 - k) * 2), turn = o.turn, rgb = o.rgb, glow = o.glow)
            else {
                val f = exp(-o.drag * d); o.vx *= f; o.vy = o.vy * f + o.fall * d; o.x += o.vx * d; o.y += o.vy * d; o.turn += o.spin * d
                val flip = if (o.cell == Decor.PAPER) abs(cos(o.age * 7 + o.size)) * .8f + .2f else 1f
                val still = o.spin == 0f
                g.put(o.cell, o.x, o.y, o.size * (if (still) sin(k * PI).toFloat() else 1 - .5f * k), o.size * flip * (if (still) sin(k * PI).toFloat() else 1 - .5f * k), alpha = min(1f, (1 - k) * 2.4f), turn = o.turn, rgb = o.rgb, glow = o.glow)
            }
            i++
        }
    }
    private fun land(o: Spark) { ring(o.x, o.y, .9f, o.rgb) }
    private fun spray(i: Int, what: Int, rgb: Int, n: Int, power: Float) = repeat(few(n)) { spark(what, cx(i), cy(i), random.nextFloat() * 6.28f, cell * 4 * power, cell * .24f, .5f, rgb, fall = 10f) }

    private fun mix(a: Int, b: Int, t: Float): Int { val c = { s: Int -> ((a shr s and 255) + ((b shr s and 255) - (a shr s and 255)) * t).toInt() shl s }; return c(16) or c(8) or c(0) }
    private fun blendWhite(c: Int) = mix(c, 0xFFFFFF, .45f)

    companion object {
        const val MOST = 260
        /** Corail pour l'enfant, menthe pour lui : partout les mêmes. */
        val TEAM = intArrayOf(0xFF7D6B, 0x6FD6C2)
        private val RAINBOW = intArrayOf(0xFF7D6B, 0xFFD166, 0x7FDB7A, 0x5DB8F5, 0xB98CF0, 0xFFB3D9)
    }
}
