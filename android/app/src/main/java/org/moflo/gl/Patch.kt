package org.moflo.gl

import org.moflo.app.Home
import org.moflo.core.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Le jardin : six carrés, le temps qu'il fait, et lui qui s'y promène. */
class Patch(private val home: Home, cue: (Cue) -> Unit) : Scene(cue) {
    private class Self(val sheet: Sheet, val growth: Growth, val worn: Set<Accessory>, val emblem: Topic?, val bloom: Int, val calling: Talent?, val mood: Double, val asleep: Boolean)
    private val self = home.ask { Self(life.sheet, life.growth, life.worn.toSet(), life.interests.firstOrNull().takeIf { life.stage == Stage.GROWN }, life.path.bloom, life.path.calling, mood, asleep()) }!!
    /** La nuit, il dort dans sa chambre : le jardin est calme. */
    val alone = self.asleep
    private val actor = Actor(self.sheet)
    private var body: Gl.Body? = null
    private var batch: Gl.Batch? = null
    private val calm = home.calm
    override val rate = 30

    /** Ce que montre un carré. */
    private data class View(val plant: Plant?, val stage: Int, val wet: Boolean, val thirsty: Boolean, val ripe: Boolean)
    private var beds: List<View> = List(Garden.BEDS) { View(null, 0, false, false, false) }
    private val grewAt = DoubleArray(Garden.BEDS) { -9.0 }
    private var decor: Any? = null
    private var sync = .0
    private var outside = Outside(null, Weather.CLEAR)
    private var night = 0f
    private var hour = .0

    private class Speck(val cell: Int, var x: Float, var y: Float, var vx: Float, var vy: Float, val size: Float, val life: Float, val rgb: Int, val fall: Float, val glow: Float) { var age = 0f; var turn = 0f }
    private val specks = ArrayList<Speck>()

    /** L'arrosoir au-dessus d'un carré, et la récolte qui s'envole vers lui. */
    private var canAt = -9.0; private var canBed = 0
    private var flyAt = -9.0; private var flyBed = 0; private var flown: Plant? = null; private var caught = true
    private var strollAt = 3.0
    private var goal: Int? = null

    override fun start(gl: Gl) {
        batch = gl.Batch(Decor.duel(if (gl.detail > 512) 1024 else 512), Decor.DUEL_GRID, 220)
        if (alone) return
        val b = gl.Body(self.sheet, self.growth, self.worn, self.emblem, self.bloom, self.calling); body = b
        actor.reach = 1.7; actor.mood = self.mood.coerceAtLeast(.3)
        actor.emit = { p -> val (x, y) = over(actor, b); puff(p, x, y) }
        if (time == .0) { actor.place(-1.6, .4); actor.goTo(.0, .3, 1.5) }
        repeat(6) { actor.update(.033) }
        actor.noise = { tell(Cue.Heard(it)) }
    }
    override fun stop() { body = null; batch = null }

    override fun resize(gl: Gl, w: Int, h: Int) { frame = Frame(w, h, min(w / 4.5f, h / 8.7f), w / 2f, .535f, .075f); decor = null; sync = .0; refresh(gl) }

    private fun refresh(gl: Gl) {
        val now = System.currentTimeMillis()
        val v = home.ask { life.garden.advance(now, clock); life.garden.beds.map { View(it.plant, it.stage, it.wet > Garden.DRY, it.thirsty, it.ripe) } } ?: return
        for (i in v.indices) if (v[i].plant != null && v[i].plant == beds[i].plant && v[i].stage > beds[i].stage) grewAt[i] = time
        beds = v
        hour = org.moflo.app.Debug.hour ?: Clock.LOCAL.hour(now); outside = Outside.at(now); night = if (Decor.dusk(hour)) .8f else if (hour > 18) .2f else 0f
        val want = listOf((hour * 6).toInt(), outside, frame.w, frame.h)
        if (want != decor) { gl.background(Flora.garden(frame, hour, outside)); decor = want }
    }
    fun refreshSoon() { sync = .0 }

    private fun bx(i: Int) = frame.w * X[i % 3]
    private fun by(i: Int) = frame.h * Y[i / 3]
    private val size get() = min(frame.w * .29f, frame.h * .155f)

    private fun speck(cell: Int, x: Float, y: Float, vx: Float, vy: Float, size: Float, life: Float, rgb: Int, fall: Float = 0f, glow: Float = 0f) { if (specks.size < if (calm) 24 else 110) specks += Speck(cell, x, y, vx, vy, size, life, rgb, fall, glow) }
    private fun burst(x: Float, y: Float, n: Int, colors: IntArray) = repeat(if (calm) n / 4 else n) { val a = random.nextFloat() * 6.283f; val v = size * (1f + 2.2f * random.nextFloat()); speck(if (it % 3 == 0) Decor.DOT else Decor.SHARD, x, y, cos(a) * v, sin(a) * v - size, size * (.08f + .12f * random.nextFloat()), .6f + .7f * random.nextFloat(), colors[it % colors.size], size * 5, .3f) }

    /** À poster sur le fil du rendu, après l'action. */
    fun sown(i: Int) { sync = .0; grewAt[i] = time; burst(bx(i), by(i), 8, intArrayOf(0xA87350, 0x8A5A3C)); come(i); actor.play(Clip.NOD) }
    fun watered(i: Int) { sync = .0; canAt = time; canBed = i; come(i) }
    fun picked(i: Int, p: Plant) { sync = .0; flyAt = time; flyBed = i; flown = p; caught = false; burst(bx(i), by(i) - size * .4f, 26, tones(p)); if (!alone) { actor.hush(); actor.watch = X[i % 3] * 2.0 - 1 to -.6 } }
    fun feel(f: Feeling) { if (!alone) { val b = body ?: return; actor.play(if (f == Feeling.DELIGHT) Clip.LAUGH else Clip.TILT); val (x, y) = over(actor, b); repeat(3) { puff(Puff.HEART, x, y) } } }
    private fun come(i: Int) { goal = i; strollAt = time + 6 }
    private fun tones(p: Plant) = when (p) { Plant.CARROT, Plant.PUMPKIN -> intArrayOf(0xFF9D4D, 0xFFD166, 0x7FD0A6); Plant.TULIP, Plant.BERRY -> intArrayOf(0xFF7D8E, 0xFFFFFF, 0x7FD0A6); Plant.SUNFLOWER -> intArrayOf(0xFFD166, 0xFFB03B, 0xFFFFFF); Plant.MELON -> intArrayOf(0x4FA884, 0xFF7D8E, 0xFFFFFF); Plant.LAVENDER -> intArrayOf(0xB98CF0, 0xE2D4FF, 0xFFFFFF); Plant.SNOWDROP -> intArrayOf(0xFFFFFF, 0xDDE8FF, 0x7FD0A6) }

    /** Une caresse, ici aussi. Position en fractions de l'écran. */
    fun touch(what: Touch, fx: Double, fy: Double) {
        if (what != Touch.DOWN || alone) return
        val b = body ?: return; val s = frame.unit * frame.scale(actor.pose.depth); val x = fx * frame.w; val y = fy * frame.h
        val up = (foot(actor) - y) / s / b.height
        if (abs(x - frame.x(actor.pose.x)) < s * .9 * b.growth.size && up in -.05..1.15) { actor.hush(); val f = home.tell { pet(if (up > .6) Zone.HEAD else Zone.CHEEK, System.currentTimeMillis()).first } ?: return; feel(f); tell(Cue.Petted(f, null)) }
        else if (fy < Y[0] - .06 && fy > Flora.HORIZON) { actor.goTo((x - frame.w / 2) / frame.unit / 1.02, .3, 1.5); actor.play(Clip.SNIFF); strollAt = time + 5 }
    }

    private fun live() {
        val a = actor
        goal?.let { i -> a.goTo((bx(i) - frame.w / 2.0) / frame.unit / 1.02 * .76, .05, 2.0); a.facing = .0; a.watch = .0 to -.8; if (!a.moving) { goal = null; a.play(if (random.nextBoolean()) Clip.SNIFF else Clip.TILT); strollAt = time + 5 }; return }
        if (time < strollAt || !a.idle || a.moving) return
        strollAt = time + 4 + random.nextDouble() * 5
        // Il va voir ce qui pousse, ou il regarde passer le temps.
        val busy = beds.indices.filter { beds[it].plant != null }
        if (busy.isNotEmpty() && random.nextDouble() < .5) goal = busy[random.nextInt(busy.size)]
        else if (random.nextDouble() < .6) { a.watch = null; a.goTo(random.nextDouble() * 2.4 - 1.2, .15 + random.nextDouble() * .5); a.facing = random.nextDouble() - .5 }
        else { a.watch = .0 to .3; a.facing = -.15; a.play(listOf(Clip.TILT, Clip.NOD, Clip.JUMP, Clip.STRETCH)[random.nextInt(4)]) }
    }

    override fun frame(gl: Gl, dt: Double) {
        time += dt; sync -= dt; val d = dt.toFloat()
        if (sync <= 0) { sync = 1.0; refresh(gl) }
        val g = batch ?: return
        if (!alone) live()
        gl.begin()
        body?.let { actor(gl, actor, it, dt, night) }
        val s = size; val sun = 1 - .45f * night
        fun tint(rgb: Int) = blend(rgb, 0x1B2250, .5 * night) and 0xFFFFFF
        for (i in beds.indices) {
            val b = beds[i]; val x = bx(i); val y = by(i)
            // La terre, plus foncée quand elle est humide.
            g.put(Decor.HALO, x, y + s * .07f, s * 1.5f, s * .7f, alpha = .4f, rgb = 0x1B2250)
            g.put(Decor.DOT, x, y + s * .06f, s * 1.32f, s * .66f, rgb = tint(0x6B4430)); g.put(Decor.DOT, x, y, s * 1.24f, s * .58f, rgb = tint(if (b.wet) 0x7A4E38 else 0xB98560))
            for (k in 0..4) g.put(Decor.DOT, x + s * (-.36f + .18f * k), y + s * .05f * (if (k % 2 == 0) 1 else -1), s * .1f, s * .04f, rgb = tint(if (b.wet) 0x5F3B2A else 0x9C6B49))
            if (b.ripe) g.put(Decor.HALO, x, y - s * .4f, s * (1.5f + .12f * sin(time * 2.4 + i).toFloat()), alpha = .5f, rgb = 0xFFE9A8, glow = .8f)
            else if (b.plant == null) { g.put(Decor.DOT, x, y - s * .02f, s * .3f, s * .3f, alpha = .35f, rgb = 0xFFFFFF); g.put(Decor.DOT, x, y - s * .02f, s * .16f, s * .035f, plain = true, rgb = tint(0x6B4430)); g.put(Decor.DOT, x, y - s * .02f, s * .035f, s * .16f, plain = true, rgb = tint(0x6B4430)) }
        }
        g.draw()
        for (i in beds.indices) {
            val b = beds[i]; val p = b.plant ?: continue; val x = bx(i); val y = by(i) + s * .1f
            val fresh = (time - grewAt[i]).toFloat(); val pop = if (fresh < .7f) 1 + .35f * sin(fresh / .7f * PI).toFloat() * (1 - fresh / .7f) else 1f
            val z = s * pop * (if (b.stage >= 2) 1.02f else .8f)
            // Elle penche quand elle a soif, se balance quand tout va bien.
            val sway = if (b.thirsty && b.stage > 0) .13f + .02f * sin(time * .8 + i).toFloat() else .045f * sin(time * 1.5 + i * 1.3).toFloat()
            gl.sprite(Flora.cell(p, b.stage), x + z * .42f * sin(sway), y - z * .42f * cos(sway), z, 1f, sway)
            if (b.thirsty && time - canAt > 1.6) gl.sprite(Flora.DROP, x + s * .4f, y - s * .72f + s * .04f * sin(time * 3 + i).toFloat(), s * .27f)
            if (b.ripe && random.nextFloat() < d * .9f) speck(Decor.SHARD, x + (random.nextFloat() - .5f) * s * .8f, y - s * random.nextFloat() * .9f, 0f, -s * .1f, s * .16f, .8f, 0xFFF1C9, glow = .8f)
            if (!b.wet) {} else if (time - canAt < 2 && i == canBed && random.nextFloat() < d * 4) speck(Decor.DOT, x + (random.nextFloat() - .5f) * s * .8f, y, 0f, -s * .3f, s * .05f, .5f, 0xBFE8FF)
        }
        tools(gl, d)
        sky(g, d); flecks(g, d)
        if (night > .5f && sun < 1) for (i in 0 until if (calm) 2 else 7) { val k = .35f + .65f * max(.0, sin(time * 1.3 + i * 1.7)).toFloat(); g.put(Decor.HALO, frame.w * (.5f + .44f * sin(time * (.11 + .02 * i) + i * 1.9).toFloat()), frame.h * (.58f + .2f * sin(time * (.17 + .015 * i) + i * 2.6).toFloat()), s * .22f, alpha = k, rgb = 0xFFE36B, glow = .8f) }
        g.draw()
        bits(gl, dt)
    }

    private fun tools(gl: Gl, d: Float) {
        val s = size; val c = (time - canAt).toFloat()
        if (c < 1.7f) {
            val x = bx(canBed); val y = by(canBed); val inn = min(1f, c / .25f) * min(1f, (1.7f - c) / .25f); val tip = -.5f * min(1f, max(0f, c - .15f) / .25f)
            // À droite, l'arrosoir passe de l'autre côté : il sortirait de l'écran.
            val side = if (canBed % 3 == 2) -1 else 1
            gl.sprite(Flora.CAN, x + side * s * .5f, y - s * 1.15f, s * .7f, inn, side * tip, side < 0)
            if (c in .35f..1.35f) repeat(if (calm) 1 else 2) { speck(Decor.DOT, x + side * s * (.14f - .3f * random.nextFloat()), y - s * 1.0f, -side * s * .3f * random.nextFloat(), s * .6f, s * .07f, .42f, 0x8ED4FF, s * 9) }
        }
        val p = flown ?: return; val f = (time - flyAt).toFloat() / .95f
        val b = body; val s2 = frame.unit * frame.scale(actor.pose.depth)
        val tx = if (b == null) frame.w / 2f else frame.x(actor.pose.x); val ty = if (b == null) frame.h * .3f else foot(actor) - s2 * b.height * .42f
        if (f < 1) {
            val e = f * f * (3 - 2 * f); val x = bx(flyBed) + (tx - bx(flyBed)) * e; val y = by(flyBed) - s * .4f + (ty - by(flyBed) + s * .4f) * e - sin(f * PI).toFloat() * s * 1.1f
            gl.sprite(Flora.cell(p), x, y, s * (1.1f - .35f * e), 1f, f * 6.283f * if (tx > bx(flyBed)) 1 else -1)
            speck(Decor.SHARD, x, y, 0f, s * .2f, s * .14f, .5f, tones(p)[0], glow = .5f)
        } else {
            if (!caught) { caught = true; if (b != null) { actor.watch = null; actor.facing = -.1; if (p.food != null || p == Plant.PUMPKIN) { actor.now(Clip.EAT); actor.play(Clip.JUMP) } else { actor.now(Clip.SNIFF); actor.play(Clip.CUDDLE) } }; tell(Cue.Heard(if (b == null) Noise.CHIME else Noise.POP)) }
            val hold = (f - 1) * .95f; val span = 2.4f
            if (hold > span) { flown = null; if (b != null) { val (hx, hy) = over(actor, b); repeat(4) { puff(Puff.HEART, hx, hy) } }; return }
            // Ce qui se mange rapetisse ; une fleur reste entière, contre lui.
            val left = if (p.flower) 1f else 1 - .8f * hold / span
            gl.sprite(Flora.cell(p), tx, ty + s * .1f, s * .75f * left, min(1f, (span - hold) * 3), .06f * sin(time * 8).toFloat())
            if (!p.flower && (time % .4) < d) burst(tx, ty, 3, tones(p))
        }
    }

    /** Pluie, neige, feuilles ou pétales sur tout l'écran : calculés, donc sans mémoire. */
    private fun sky(g: Gl.Batch, d: Float) {
        val w = frame.w.toFloat(); val h = frame.h.toFloat(); val s = size
        val rain = outside.weather == Weather.RAIN; val snow = outside.weather == Weather.SNOW; val drift = !rain && !snow && (outside.season == Season.AUTUMN || outside.season == Season.SPRING)
        val n = (if (rain) 46 else if (snow) 44 else if (drift) 9 else 0) / if (calm) 5 else 1
        for (i in 0 until n) {
            val speed = if (rain) 1.5 else if (snow) .09 + .02 * (i % 4) else .06 + .015 * (i % 3); val t = time * speed + i * .377; val k = (t % 1.0).toFloat(); val lane = ((i * .618 + t.toInt() * .271) % 1.0).toFloat()
            val y = h * (k * 1.1f - .05f)
            if (rain) g.put(Decor.DOT, w * lane - k * s * .3f, y, s * .018f, s * .2f, alpha = .55f, turn = .06f, rgb = 0xD5EEFF)
            else if (snow) g.put(Decor.DOT, w * lane + s * .3f * sin(time + i * 2).toFloat(), y, s * (.05f + .03f * (i % 3)), alpha = .9f)
            else g.put(if (outside.season == Season.AUTUMN) Decor.CHIP else Decor.DOT, w * lane + s * .6f * sin(time * .9 + i * 2).toFloat(), y, s * (if (outside.season == Season.AUTUMN) .16f else .1f), s * (if (outside.season == Season.AUTUMN) .16f else .06f), alpha = .95f, turn = (time * 1.4 + i).toFloat(), rgb = if (outside.season == Season.AUTUMN) (if (i % 2 == 0) 0xFFB03B else 0xE8792F) else 0xFFD5DF)
        }
    }

    private fun flecks(g: Gl.Batch, d: Float) {
        val it = specks.iterator()
        while (it.hasNext()) { val b = it.next(); b.age += d; if (b.age > b.life) { it.remove(); continue }; b.vy += b.fall * d; b.x += b.vx * d; b.y += b.vy * d; b.turn += d * 4; val t = b.age / b.life; g.put(b.cell, b.x, b.y, b.size * (1 - .4f * t), alpha = min(1f, (1 - t) * 2), turn = b.turn, rgb = b.rgb, glow = b.glow) }
    }

    companion object {
        /** Le milieu de chaque carré, en parts de l'écran : l'interface pose ses boutons au même endroit. */
        val X = floatArrayOf(.19f, .5f, .81f)
        val Y = floatArrayOf(.64f, .79f)
    }
}

/** Son anniversaire : un gâteau, des bougies à souffler du doigt, puis la fête. */
class Cake(private val home: Home, private val party: Party, cue: (Cue) -> Unit) : Scene(cue) {
    private class Self(val sheet: Sheet, val growth: Growth, val worn: Set<Accessory>, val emblem: Topic?, val bloom: Int, val calling: Talent?, val topics: List<Topic>, val found: List<Gift>)
    private val self = home.ask { begin(System.currentTimeMillis()); Self(life.sheet, life.growth, life.worn.toSet(), life.interests.firstOrNull().takeIf { life.stage == Stage.GROWN }, life.path.bloom, life.path.calling, life.interests, life.found) }!!
    private val actor = Actor(self.sheet)
    private var body: Gl.Body? = null
    private var batch: Gl.Batch? = null
    private val calm = home.calm
    override val rate = 30
    private val out = DoubleArray(party.candles) { -1.0 }
    /** Quand la dernière s'est éteinte. */
    private var doneAt = -1.0
    private class Bit2(val rgb: Int, var x: Float, var y: Float, var vx: Float, var vy: Float, val size: Float, val cell: Int) { var turn = 0f; var age = 0f }
    private val paper = ArrayList<Bit2>()

    override fun start(gl: Gl) {
        batch = gl.Batch(Decor.duel(if (gl.detail > 512) 1024 else 512), Decor.DUEL_GRID, 260)
        val b = gl.Body(self.sheet, self.growth, self.worn, self.emblem, self.bloom, self.calling); body = b
        actor.place(.0, .8); actor.facing = -.1; actor.mood = 1.0; actor.rest = Look.HAPPY; actor.emit = { p -> val (x, y) = over(actor, b); puff(p, x, y) }
        repeat(20) { actor.update(.033) }
        actor.noise = { tell(Cue.Heard(it)) }
        if (time == .0) actor.play(Clip.JUMP)
    }
    override fun stop() { body = null; batch = null }
    override fun resize(gl: Gl, w: Int, h: Int) {
        frame = Frame(w, h)
        gl.background(Decor.room(frame, 22.0, self.topics, self.found, lamp = false, bloom = max(1, self.bloom), bed = false))
    }

    private val wide get() = min(frame.w * (if (party.years > 0) .62f else .56f), frame.h * .34f)
    private val cx get() = frame.w / 2f
    private val cy get() = frame.h * .765f - wide * .47f
    private fun candle(i: Int): Pair<Float, Float> {
        val n = out.size; val span = wide * (if (party.years > 0) .36f else .42f); val row = if (n > 6) i % 2 else 0
        val top = cy - wide * (if (party.years > 0) .185f else -.09f)
        return cx + (if (n == 1) 0f else span * (i / (n - 1f) - .5f)) to top + row * wide * .035f
    }

    /** Un doigt qui passe sur une flamme l'éteint. */
    fun touch(what: Touch, fx: Double, fy: Double) {
        if (what == Touch.UP) return
        val x = fx * frame.w; val y = fy * frame.h
        if (doneAt < 0) { for (i in out.indices) if (out[i] < 0) { val (a, b) = candle(i); if (hypot(x - a, y - (b - wide * .3f)) < max(wide * .11f, frame.w * .055f)) blow(i) } }
        else if (what == Touch.DOWN) { shower(x.toFloat(), y.toFloat(), 18); if (time - doneAt > 2 && actor.idle) actor.play(listOf(Clip.JUMP, Clip.SPIN, Clip.LAUGH, Clip.DANCE)[random.nextInt(4)]) }
    }
    /** Pour un lecteur d'écran, ou si l'enfant n'y arrive pas : la suivante. */
    fun help() { out.indices.firstOrNull { out[it] < 0 }?.let(::blow) }

    private fun blow(i: Int) {
        out[i] = time; tell(Cue.Stroked(Stroke.entries[i % Stroke.entries.size], i))
        if (out.all { it >= 0 }) { doneAt = time; tell(Cue.Over); actor.hush(); actor.play(Clip.CUDDLE); actor.play(Clip.JUMP); actor.play(Clip.SPIN); actor.play(Clip.LAUGH) } else if (actor.idle) actor.play(Clip.NOD)
    }

    private fun shower(x: Float, y: Float, n: Int) = repeat(if (calm) n / 6 else n) { if (paper.size < 150) { val a = random.nextFloat() * 6.283f; val v = frame.unit * (1 + 3 * random.nextFloat()); paper += Bit2(TONES[random.nextInt(TONES.size)], x, y, cos(a) * v, sin(a) * v - frame.unit * 2, frame.unit * (.09f + .08f * random.nextFloat()), if (random.nextInt(4) == 0) Decor.SHARD else Decor.PAPER) } }

    override fun frame(gl: Gl, dt: Double) {
        time += dt; val d = dt.toFloat(); val g = batch ?: return; val b = body ?: return
        val lit = out.count { it < 0 }; val w = wide
        if (doneAt < 0) { actor.watch = .0 to -.55; if (actor.idle && time % 6 < dt) actor.play(if (random.nextBoolean()) Clip.TILT else Clip.NOD) } else actor.watch = .0 to .1
        gl.begin()
        // La lueur des bougies, dans la chambre assombrie.
        if (lit > 0) g.put(Decor.HALO, cx, cy - w * .4f, w * (2.6f + .08f * sin(time * 7).toFloat()), alpha = .28f + .3f * lit / out.size, rgb = 0xFFB35C, glow = .9f)
        g.draw()
        actor(gl, actor, b, dt, if (doneAt < 0) .35f else .05f)
        gl.shadow(cx, cy + w * .36f, w * .95f, .4f)
        gl.sprite(if (party.years > 0) Flora.TALL else Flora.SMALL, cx, cy, w)
        for (i in out.indices) {
            val (x, y) = candle(i); val s = w * .2f
            gl.sprite(Flora.CANDLE, x, y - s * .4f, s)
            if (out[i] < 0) { val f = 1 + .1f * sin(time * 13 + i * 2).toFloat(); gl.sprite(Flora.FLAME, x, y - s * 1.28f, s * .7f * f, 1f, .1f * sin(time * 9 + i).toFloat()); g.put(Decor.HALO, x, y - s * 1.25f, s * 1.9f, alpha = .55f, rgb = 0xFFD98A, glow = 1f) }
            else { val t = ((time - out[i]) / 1.3).toFloat(); if (t < 1) gl.sprite(Flora.SMOKE, x + s * .2f * sin(t * 6), y - s * (1.1f + 1.2f * t), s * (.4f + .7f * t), (1 - t) * .8f) }
        }
        if (doneAt >= 0) { val t = time - doneAt; if (t < 3.2 && (t % .45) < dt) shower(frame.w * (.15f + .7f * random.nextFloat()), frame.h * (.2f + .2f * random.nextFloat()), 26) }
        val it = paper.iterator(); while (it.hasNext()) { val p = it.next(); p.age += d; if (p.y > frame.h || p.age > 6) { it.remove(); continue }; p.vx *= 1 - 1.6f * d; p.vy = min(p.vy + frame.unit * 5 * d, frame.unit * 1.7f); p.x += (p.vx + frame.unit * .4f * sin(p.age * 3 + p.size)) * d; p.y += p.vy * d; p.turn += d * 5; g.put(p.cell, p.x, p.y, p.size, p.size * (.35f + .65f * abs(cos(p.age * 5 + p.size))), turn = p.turn, rgb = p.rgb) }
        g.draw(); bits(gl, dt)
    }

    companion object { val SMALL = Flora.SMALL; private val TONES = intArrayOf(0xFF7D6B, 0xFFD166, 0x8EE0CF, 0xB98CF0, 0x5DB8F5, 0xFFFAF0) }
}
