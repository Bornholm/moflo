package org.moflo.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GeneratorTest {
    private val golden = javaClass.getResource("/golden.jsonl")!!.readText().trim().lines().map(::JSONObject)

    @Test
    fun `la fiche est celle du prototype web`() {
        for (g in golden) {
            val e = g.getJSONObject("fiche")
            val s = Sheet.of(e.getString("graine"))
            val seed = s.seed
            for ((k, v) in mapOf("nom" to s.name, "caractere" to s.temper, "dominant" to s.dominant, "corps" to s.body, "oreilles" to s.ears, "queue" to s.tail, "yeux" to s.eyes, "bouche" to s.mouth, "motif" to s.mark, "palette" to s.palette))
                assertEquals("$seed $k", e.getString(k), v)
            assertEquals(seed, e.getLong("facettes"), s.facets.toLong() and 0xFFFFFFFFL)
            val m = e.getJSONObject("mesures")
            for ((k, v) in mapOf("largeur" to s.m.width, "hauteur" to s.m.height, "corpulence" to s.m.girth, "oreilles" to s.m.ears, "angle" to s.m.angle, "queue" to s.m.tail, "yeux" to s.m.eyes, "ecart" to s.m.gap, "regard" to s.m.gaze, "motif" to s.m.mark))
                assertEquals("$seed $k", m.getDouble(k), v, 1e-9)
        }
    }

    @Test
    fun `le maillage est celui du prototype web`() {
        for (g in golden) {
            val s = Sheet.of(g.getJSONObject("fiche").getString("graine"))
            val mesh = Mesh.of(s)
            assertEquals(s.seed, g.getInt("sommets"), mesh.count)
            assertEquals(s.seed, g.getDouble("somme"), mesh.vertices.sumOf { abs(it.toDouble()) }, 1.0)
        }
    }

    @Test
    fun `les morceaux couvrent tout le maillage et restent dans le budget`() {
        for (i in 0 until 200) for (worn in listOf(emptySet(), Accessory.entries.toSet())) for (age in listOf(.0, .5, 1.0)) {
            val mesh = Mesh.of(Sheet.of("b$i"), Growth(age), worn)
            assertTrue(mesh.vertices.all { it.isFinite() })
            assertEquals(mesh.count, mesh.ranges.values.sumOf { it.count() } + (mesh.scarf?.count() ?: 0))
            assertTrue(mesh.count / 3 <= 2600)
        }
    }

    @Test
    fun `deux graines neuves donnent deux creatures`() {
        val seeds = List(2000) { Sheet.freshSeed() }
        assertEquals(2000, seeds.map { Sheet.of(it).copy(seed = "", name = "", facets = 0) }.toSet().size)
        assertNotEquals(Sheet.of("a"), Sheet.of("b"))
    }
}
