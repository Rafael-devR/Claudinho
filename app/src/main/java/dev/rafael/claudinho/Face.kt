package dev.rafael.claudinho

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay

enum class Mood { IDLE, LISTENING, THINKING, HAPPY, SLEEPING, CONFUSED }

private class Px(val x: Int, val y: Int, val w: Int, val h: Int)
private fun px(vararg v: Int) = v.toList().chunked(4).map { Px(it[0], it[1], it[2], it[3]) }

// Grade de 16x12, igual ao design aprovado.
private val idle = px(3,3,2,3, 11,3,2,3, 6,8,4,1)
private val blink = px(3,5,2,1, 11,5,2,1, 6,8,4,1)
private val listening = px(3,2,2,4, 11,2,2,4, 7,7,2,1, 6,8,1,2, 9,8,1,2, 7,10,2,1)
private val thinking = px(4,2,2,2, 12,2,2,2)
private val happy = px(2,5,1,1, 3,4,1,1, 4,5,1,1, 11,5,1,1, 12,4,1,1, 13,5,1,1, 5,7,1,1, 10,7,1,1, 6,8,4,1)
private val sleeping = px(2,5,3,1, 11,5,3,1, 7,8,2,1, 13,0,3,1, 14,1,1,1, 13,2,1,1, 13,3,3,1)
private val confused = px(3,3,2,3, 11,4,2,1, 5,9,2,1, 7,8,2,1, 9,9,2,1)

@Composable
fun Face(mood: Mood, modifier: Modifier = Modifier) {
    var closed by remember { mutableStateOf(false) }
    LaunchedEffect(mood) {
        closed = false
        while (mood == Mood.IDLE) {
            delay(3600); closed = true
            delay(140); closed = false
        }
    }
    // As animações que repetem só existem nos humores que se mexem.
    val phase = if (mood == Mood.IDLE || mood == Mood.THINKING) {
        val t = rememberInfiniteTransition(label = "face")
        val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Restart), label = "phase")
        v
    } else 0f
    Canvas(modifier) {
        val u = minOf(size.width / 16f, size.height / 12f)
        val ox = (size.width - u * 16) / 2
        val bob = if (mood == Mood.IDLE && phase > 0.5f) -u * 0.35f else 0f
        val oy = (size.height - u * 12) / 2 + bob
        fun dot(p: Px) = drawRect(Color.White, Offset(ox + p.x * u, oy + p.y * u), Size(p.w * u + 0.5f, p.h * u + 0.5f))
        when (mood) {
            Mood.IDLE -> if (closed) blink else idle
            Mood.LISTENING -> listening
            Mood.THINKING -> thinking
            Mood.HAPPY -> happy
            Mood.SLEEPING -> sleeping
            Mood.CONFUSED -> confused
        }.forEach(::dot)
        if (mood == Mood.THINKING) {
            for (i in 0..((phase * 3).toInt().coerceAtMost(2))) dot(Px(5 + i * 3, 9, 1, 1))
        }
    }
}
