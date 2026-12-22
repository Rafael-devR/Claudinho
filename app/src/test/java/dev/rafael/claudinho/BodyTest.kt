package dev.rafael.claudinho

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.util.Random
import kotlin.math.abs

class BodyTest {
    private fun context(mood: Mood, last: Gesture = Gesture.REST, hour: Float = 14f) = Context(mood, 0.5f, 0.3f, 0.5f, hour, last)
    private fun learned() = GestureBrain(Random(2)).apply { load(weights) }

    @Test fun nasceSabendoORepertorio() {
        val b = learned()
        for (mood in Mood.entries) {
            val want = GestureBrain.instinct(context(mood))
            val got = b.odds(context(mood))
            val gap = want.indices.sumOf { abs(want[it] - got[it]).toDouble() } / 2
            assertTrue("$mood ficou longe do instinto: $gap", gap < 0.25)
        }
        val yawn = Gesture.YAWN.ordinal
        assertTrue(b.odds(context(Mood.IDLE, hour = 23.5f))[yawn] > 2 * b.odds(context(Mood.IDLE))[yawn])
    }

    @Test fun carinhoReforcaEEmpurraoEnfraquece() {
        for (value in floatArrayOf(1f, -1f)) {
            val b = learned()
            val c = context(Mood.IDLE)
            val g = b.choose(c).gesture.ordinal
            val before = b.odds(c)[g]
            b.reward(value)
            val after = b.odds(c)[g]
            assertTrue(if (value > 0) after > before else after < before)
            b.reward(value) // sem gesto novo, nada muda
            assertTrue(b.odds(c)[g] == after)
        }
    }

    @Test fun muitoCarinhoNaoQuebraARede() {
        val b = learned()
        repeat(3_000) { b.choose(context(Mood.HAPPY)); b.reward(1f) }
        assertTrue(b.odds(context(Mood.HAPPY)).all { it.isFinite() })
    }

    @Test fun salvaECarrega() {
        val c = context(Mood.HAPPY)
        val other = GestureBrain(Random(9))
        assertFalse(other.load(ByteArray(12)))
        assertTrue(other.load(weights))
        assertArrayEquals(learned().odds(c), other.odds(c), 0f)
    }

    @Test fun corpoContinuaEstavel() {
        val body = Body(learned(), Random(4))
        val random = Random(5)
        for (dt in floatArrayOf(1 / 120f, 1 / 60f, 1 / 12f, 0.25f)) repeat(4_000) { i ->
            if (random.nextInt(200) == 0) body.pet()
            body.dragged = i % 900 > 800
            body.pullX = random.nextFloat() * 200 - 100
            body.step(dt, Mood.entries[i / 300 % Mood.entries.size], 12f)
            for (j in Joint.entries) {
                val limit = if (j == Joint.TURN) 460f else if (j == Joint.Y || j == Joint.X) 45f else 5f
                assertTrue("$j = ${body[j]} com dt $dt", abs(body[j]) < limit)
            }
        }
    }

    companion object {
        lateinit var weights: ByteArray
        @BeforeClass @JvmStatic fun birth() { weights = GestureBrain(Random(1)).apply { train() }.save() }
    }
}
