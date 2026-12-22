package dev.rafael.claudinho

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.delay
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

enum class Shape(val label: String) { BLOB("Gotinha"), PIXEL("Pixel"), GHOST("Fantasminha"), CAT("Gatinho"), ROBOT("Robozinho") }
enum class Tint(val label: String, val color: Color) {
    CLAY("Terracota", Color(0xFFD97757)), PEACH("Pêssego", Color(0xFFF2A97E)), ROSE("Rosa", Color(0xFFE58CA3)),
    LILAC("Lilás", Color(0xFFA695E0)), SKY("Céu", Color(0xFF6FA8DC)), MINT("Menta", Color(0xFF6DBE9B)),
    HONEY("Mel", Color(0xFFE8B84A)), CREAM("Creme", Color(0xFFEFE6D2)), COAL("Grafite", Color(0xFF55534D)),
}
enum class Eyes(val label: String) { ROUND("Redondos"), PIXEL("Quadrados"), BIG("Brilhantes") }
enum class Wear(val label: String) { NONE("Nada"), SPROUT("Folhinha"), ANTENNA("Antena"), HEADPHONES("Fone"), GLASSES("Óculos"), PARTY("Chapéu"), BOW("Laço") }

data class Look(val shape: Shape = Shape.BLOB, val tint: Tint = Tint.CLAY, val eyes: Eyes = Eyes.ROUND, val wear: Wear = Wear.NONE)

/** Um corpo vivo e o relógio que o redesenha. */
@Stable
class MascotState(brain: GestureBrain) {
    val body = Body(brain)
    var tick by mutableLongStateOf(0L)
}

/**
 * O mascote, sem fundo. Desenha no máximo a 60 quadros por segundo, menos quando está quieto,
 * e para por completo com [active] desligado.
 */
@Composable
fun Mascot(state: MascotState, mood: Mood, look: Look, modifier: Modifier = Modifier, active: Boolean = true) {
    val current by rememberUpdatedState(mood)
    LaunchedEffect(state, active) {
        var last = withFrameNanos { it }
        while (active) {
            val body = state.body
            val calm = !ValueAnimator.areAnimatorsEnabled()
            val quiet = current == Mood.SLEEPING && body.presence[Mood.SLEEPING.ordinal] > 0.98f && body.love == 0f && !body.dragged
            if (calm) delay(200) else if (quiet) delay(60)
            else if (current == Mood.IDLE && body.gesture == Gesture.REST && !body.dragged) delay(18)
            withFrameNanos { now ->
                val time = LocalTime.now()
                body.step((now - last) / 1e9f, current, time.hour + time.minute / 60f, calm)
                last = now
                state.tick = now
            }
        }
    }
    val paint = remember { MascotPaint() }
    Canvas(modifier) {
        state.tick // lido aqui: só o desenho é refeito, não a composição
        paint.draw(this, state.body, look)
    }
}

/** Desenha num quadro de 100x100 com o corpo no centro e sobra em volta para os objetos. */
private class MascotPaint {
    private val outline = Path()
    private val path = Path()

    fun draw(scope: DrawScope, body: Body, look: Look) = with(scope) {
        val unit = size.minDimension / 100f
        translate((size.width - 100 * unit) / 2, (size.height - 100 * unit) / 2) {
            scale(unit, Offset.Zero) { figure(body, look) }
        }
    }

    private fun DrawScope.figure(b: Body, look: Look) {
        val main = look.tint.color
        val dark = lerp(main, Color(0xFF2A1A14), 0.38f)
        val light = lerp(main, Color.White, 0.38f)
        val ink = if (look.tint == Tint.COAL) Color(0xFFF7F3E8) else Color(0xFF2B1D18)
        val floats = look.shape == Shape.GHOST
        val hover = if (floats) sin(b.time * 1.8f) * 2f - 2f else 0f
        val cx = 50 + b[Joint.X]
        val squash = b[Joint.SQUASH].coerceIn(-0.35f, 0.35f)
        val sx = 1 + squash
        val sy = 1 - squash
        val radius = 24f
        val floor = 80f
        // Os pés ficam no chão quando ele amassa.
        val cy = floor - 4 - radius * sy + b[Joint.Y] + hover

        val height = (-b[Joint.Y] - hover).coerceAtLeast(0f)
        val sw = radius * (1.5f - height * 0.03f).coerceAtLeast(0.5f)
        drawOval(Color.Black.copy(alpha = (0.2f - height * 0.008f).coerceAtLeast(0.05f)), Offset(cx - sw / 2, floor - 1.5f), Size(sw, 4.5f))

        orbit(b, cx, cy, main, front = false)
        rotate(b[Joint.TURN], Offset(cx, cy + radius * 0.6f)) {
            if (look.shape == Shape.CAT) tail(b, cx, cy, sx, sy, dark)
            if (!floats) feet(b, cx, floor, dark, sx, look.shape)
            arm(b, cx, cy, sx, sy, radius, -1f, b[Joint.ARM_L], dark)
            if (b[Joint.ARM_R] < 1.1f || b.presence[Mood.WATCHING.ordinal] < 0.3f) arm(b, cx, cy, sx, sy, radius, 1f, b[Joint.ARM_R], dark)
            scale(sx, sy, Offset(cx, cy)) {
                shape(b, look.shape, cx, cy, radius)
                // Contorno claro e fino: ele aparece em fundo claro ou escuro, sem caixa.
                drawPath(outline, Color.White.copy(alpha = 0.75f), style = Stroke(2.6f, join = StrokeJoin.Round))
                drawPath(outline, Brush.radialGradient(listOf(light, main, lerp(main, dark, 0.45f)), Offset(cx - 8, cy - 12), radius * 2.1f))
                if (look.shape == Shape.PIXEL) pixels(cx, cy, dark)
                face(b, look, cx, cy, ink)
                wear(b, look, cx, cy, radius, dark, light)
            }
            if (b.presence[Mood.WATCHING.ordinal] > 0.05f) lens(b, cx, cy, dark)
            if (b.presence[Mood.WORKING.ordinal] > 0.05f) laptop(b, cx, cy, sx, dark)
        }
        orbit(b, cx, cy, main, front = true)
        effects(b, cx, cy, main)
    }

    /** Raio do corpo em cada ângulo; o ruído no contorno deixa ele "vivo". */
    private fun reach(b: Body, shape: Shape, a: Double, r: Float): Float {
        val c = abs(cos(a)).toFloat()
        val s = abs(sin(a)).toFloat()
        fun box(n: Float) = (c.pow(n) + s.pow(n)).pow(-1 / n)
        val wobble = 1 + 0.018f * sin(a * 3 + b.time * 1.6).toFloat() + 0.012f * sin(a * 5 - b.time * 1.1).toFloat()
        val belly = 1 + 0.07f * sin(a).toFloat() * (if (sin(a) > 0) 1f else 0.6f)
        return r * when (shape) {
            Shape.BLOB, Shape.CAT -> box(2.5f) * wobble * belly
            Shape.GHOST -> box(if (sin(a) > 0) 3.4f else 2f) * wobble
            Shape.ROBOT -> box(5.5f) * 0.95f
            Shape.PIXEL -> 1f // tem contorno próprio
        }
    }

    private fun shape(b: Body, shape: Shape, cx: Float, cy: Float, r: Float) {
        outline.reset()
        if (shape == Shape.PIXEL) {
            // Degraus nos cantos, como na primeira versão do Claudinho.
            val s = 4f
            val w = r + 1
            val corner = listOf(w - 2 * s to -w, w - 2 * s to -w + s, w - s to -w + s, w - s to -w + 2 * s, w to -w + 2 * s)
            for (turn in 0..3) for ((x0, y0) in corner) {
                var x = x0; var y = y0
                repeat(turn) { val old = x; x = -y; y = old }
                if (outline.isEmpty) outline.moveTo(cx + x, cy + y) else outline.lineTo(cx + x, cy + y)
            }
            outline.close()
            return
        }
        if (shape == Shape.CAT) for (side in floatArrayOf(-1f, 1f)) {
            val flick = b.noise(if (side > 0) 11 else 12, 2f) * 1.5f
            outline.moveTo(cx + side * 21, cy - 9)
            outline.quadraticTo(cx + side * (21 + flick), cy - 27, cx + side * (17 + flick), cy - 32)
            outline.quadraticTo(cx + side * 9, cy - 27, cx + side * 4, cy - 21)
            outline.close()
        }
        val body = path.apply { reset() }
        val count = 40
        fun point(i: Int): Offset {
            val a = i * 2 * PI / count
            val d = reach(b, shape, a, r)
            var y = cy + d * sin(a).toFloat()
            val x = cx + d * cos(a).toFloat()
            if (shape == Shape.GHOST && sin(a) > 0.55) y += 3f + 3.2f * sin(x * 0.52f + b.time * 3f)
            return Offset(x, y)
        }
        var from = point(0)
        val start = (point(count - 1) + from) / 2f
        body.moveTo(start.x, start.y)
        for (i in 1..count) {
            val to = point(i % count)
            val mid = (from + to) / 2f
            body.quadraticTo(from.x, from.y, mid.x, mid.y)
            from = to
        }
        body.close()
        outline.op(outline, body, PathOperation.Union)
    }

    private fun DrawScope.pixels(cx: Float, cy: Float, dark: Color) {
        for ((x, y) in listOf(-17f to 13f, -13f to 17f, 13f to 17f, 17f to 13f, 17f to 9f)) {
            drawRect(dark.copy(alpha = 0.35f), Offset(cx + x - 2, cy + y - 2), Size(4f, 4f))
        }
    }

    private fun DrawScope.face(b: Body, look: Look, cx: Float, cy: Float, ink: Color) {
        val lx = b[Joint.LOOK_X].coerceIn(-1.3f, 1.3f) * 3.6f
        val ly = b[Joint.LOOK_Y].coerceIn(-1.3f, 1.3f) * 3f
        val ey = cy - 3f + ly
        val open = b.eye
        val joy = max(b.presence[Mood.HAPPY.ordinal], if (b.love > 0.05f) 1f else 0f)
        for (side in floatArrayOf(-1f, 1f)) {
            val ex = cx + side * 8.6f + lx
            if (open < 0.22f) {
                // Fechado: arco para cima se feliz, para baixo se dormindo.
                val bend = if (joy > 0.5f) -4.5f else 3f
                if (look.eyes == Eyes.PIXEL || look.shape == Shape.PIXEL) {
                    val up = if (joy > 0.5f) -2.4f else 0f
                    drawRect(ink, Offset(ex - 4f, ey + 0.4f), Size(2.7f, 2.4f))
                    drawRect(ink, Offset(ex - 1.35f, ey + 0.4f + up), Size(2.7f, 2.4f))
                    drawRect(ink, Offset(ex + 1.3f, ey + 0.4f), Size(2.7f, 2.4f))
                } else {
                    path.reset(); path.moveTo(ex - 3.6f, ey + 1); path.quadraticTo(ex, ey + 1 + bend, ex + 3.6f, ey + 1)
                    drawPath(path, ink, style = Stroke(1.9f, cap = StrokeCap.Round))
                }
            } else when {
                look.eyes == Eyes.PIXEL || look.shape == Shape.PIXEL -> drawRect(ink, Offset(ex - 2.6f, ey - 4.2f * open), Size(5.2f, 8.4f * open))
                look.eyes == Eyes.BIG -> {
                    val h = 6.2f * open
                    drawOval(ink, Offset(ex - 5f, ey - h), Size(10f, h * 2))
                    drawCircle(Color.White.copy(alpha = 0.95f), 1.9f * open.coerceAtMost(1f), Offset(ex - 1.4f + lx * 0.2f, ey - h * 0.38f))
                    drawCircle(Color.White.copy(alpha = 0.7f), 0.9f, Offset(ex + 2f, ey + h * 0.35f))
                }
                else -> {
                    val h = 4.4f * open
                    drawOval(ink, Offset(ex - 2.9f, ey - h), Size(5.8f, h * 2))
                    drawCircle(Color.White.copy(alpha = 0.9f), 1.05f, Offset(ex - 0.8f, ey - h * 0.42f))
                }
            }
            val brow = b[Joint.BROW]
            if (abs(brow) > 0.12f) {
                val by = ey - 8.6f - brow * 1.6f
                drawLine(ink.copy(alpha = (abs(brow) * 2).coerceAtMost(1f)), Offset(ex - side * 2.6f, by - brow * 1.2f), Offset(ex + side * 2.6f, by + brow * 1.2f), 1.4f, StrokeCap.Round)
            }
            drawOval(Color(0xFFFF6F61).copy(alpha = b[Joint.BLUSH].coerceIn(0f, 1f) * 0.4f), Offset(cx + side * 14.5f + lx * 0.7f - 3.2f, ey + 5f), Size(6.4f, 3.8f))
        }
        val mx = cx + lx * 1.05f
        val my = ey + 7.2f
        val open2 = b[Joint.MOUTH].coerceIn(0f, 1f)
        val smile = b[Joint.SMILE].coerceIn(-1f, 1f)
        if (open2 > 0.09f) {
            val w = 2.6f + 1.8f * smile.coerceAtLeast(0f)
            path.reset()
            path.moveTo(mx - w, my)
            path.quadraticTo(mx, my - 1.5f * (1 - smile), mx + w, my)
            path.cubicTo(mx + w, my + 8 * open2, mx - w, my + 8 * open2, mx - w, my)
            drawPath(path, ink)
            if (open2 > 0.35f) drawOval(Color(0xFFE8705F), Offset(mx - w * 0.55f, my + 3.6f * open2), Size(w * 1.1f, 2.2f * open2))
        } else if (look.shape == Shape.PIXEL) {
            drawRect(ink, Offset(mx - 3.2f, my + 0.6f), Size(6.4f, 1.9f))
            if (abs(smile) > 0.25f) for (side in floatArrayOf(-1f, 1f)) drawRect(ink, Offset(mx + side * 4.1f - 0.95f, my + if (smile > 0) -1.2f else 2.4f), Size(1.9f, 1.9f))
        } else {
            path.reset(); path.moveTo(mx - 3.2f, my); path.quadraticTo(mx, my + 4.6f * smile, mx + 3.2f, my)
            drawPath(path, ink, style = Stroke(1.7f, cap = StrokeCap.Round))
        }
    }

    private fun hand(cx: Float, cy: Float, sx: Float, sy: Float, r: Float, side: Float, lift: Float): Pair<Offset, Offset> {
        val from = Offset(cx + side * r * 0.88f * sx, cy + 5 * sy)
        // 0 = para baixo, 1 = para o lado, 2 = para cima
        val a = (1 - lift) * PI / 2
        return from to Offset(from.x + side * 10.5f * cos(a).toFloat().coerceAtLeast(0.12f), from.y + 10.5f * sin(a).toFloat())
    }

    private fun DrawScope.arm(b: Body, cx: Float, cy: Float, sx: Float, sy: Float, r: Float, side: Float, lift: Float, color: Color) {
        val work = b.presence[Mood.WORKING.ordinal]
        if (work > 0.5f) return // as mãos aparecem no notebook
        val (from, to) = hand(cx, cy, sx, sy, r, side, lift.coerceIn(-0.2f, 2.2f))
        path.reset(); path.moveTo(from.x, from.y); path.quadraticTo((from.x + to.x) / 2 + side * 2, (from.y + to.y) / 2 + 1, to.x, to.y)
        drawPath(path, Color.White.copy(alpha = 0.6f), style = Stroke(7.6f, cap = StrokeCap.Round))
        drawPath(path, color, style = Stroke(5.8f, cap = StrokeCap.Round))
    }

    private fun DrawScope.feet(b: Body, cx: Float, floor: Float, color: Color, sx: Float, shape: Shape) {
        for (side in floatArrayOf(-1f, 1f)) {
            val lift = (if (side < 0) b[Joint.FOOT_L] else b[Joint.FOOT_R]) * 4
            val at = Offset(cx + side * 9.5f * sx - 5, floor - 6 - lift + b[Joint.Y])
            val round = if (shape == Shape.PIXEL) 0f else 3.5f
            drawRoundRect(color, at, Size(10f, 7f), CornerRadius(round, round))
        }
    }

    private fun DrawScope.tail(b: Body, cx: Float, cy: Float, sx: Float, sy: Float, color: Color) {
        val w = b.noise(13, 1.6f) * 7
        path.reset(); path.moveTo(cx - 18 * sx, cy + 14 * sy)
        path.cubicTo(cx - 32, cy + 16, cx - 36 + w * 0.4f, cy + 4, cx - 31 + w, cy - 6)
        drawPath(path, color, style = Stroke(5f, cap = StrokeCap.Round))
    }

    private fun DrawScope.wear(b: Body, look: Look, cx: Float, cy: Float, r: Float, dark: Color, light: Color) {
        val sway = b.noise(14, 1.8f) * 3 - b[Joint.TURN] * 0.12f
        val top = cy - r
        when (look.wear) {
            Wear.NONE -> {}
            Wear.SPROUT -> {
                val tip = Offset(cx + sway, top - 7)
                drawLine(Color(0xFF4E8A4A), Offset(cx, top + 1), tip, 1.7f, StrokeCap.Round)
                for (side in floatArrayOf(-1f, 1f)) {
                    path.reset(); path.moveTo(tip.x, tip.y)
                    path.quadraticTo(tip.x + side * 3, tip.y - 7, tip.x + side * 10, tip.y - 5)
                    path.quadraticTo(tip.x + side * 7, tip.y + 2, tip.x, tip.y)
                    drawPath(path, if (side < 0) Color(0xFF7CBF6B) else Color(0xFF5FA653))
                }
            }
            Wear.ANTENNA -> {
                val tip = Offset(cx + sway * 1.4f, top - 10)
                path.reset(); path.moveTo(cx, top + 1); path.quadraticTo(cx, top - 6, tip.x, tip.y)
                drawPath(path, dark, style = Stroke(1.8f, cap = StrokeCap.Round))
                val busy = 1 - b.presence[Mood.IDLE.ordinal] - b.presence[Mood.SLEEPING.ordinal]
                drawCircle(Color(0xFFFFD66B).copy(alpha = (0.35f * busy * (0.6f + 0.4f * sin(b.time * 8))).coerceIn(0f, 1f)), 6f, tip)
                drawCircle(Color(0xFFFFD66B), 2.8f, tip)
            }
            Wear.HEADPHONES -> {
                drawArc(Color(0xFF3A3833), 200f, 140f, false, Offset(cx - r - 1, top - 3), Size(2 * r + 2, 2 * r + 2), style = Stroke(3.4f, cap = StrokeCap.Round))
                for (side in floatArrayOf(-1f, 1f)) {
                    drawRoundRect(Color(0xFF3A3833), Offset(cx + side * (r + 0.5f) - 3.6f, cy - 9), Size(7.2f, 13f), CornerRadius(3.4f))
                    drawRoundRect(light, Offset(cx + side * (r + 0.5f) - 1.3f, cy - 6), Size(2.6f, 7f), CornerRadius(1.3f))
                }
            }
            Wear.GLASSES -> {
                val x = cx + b[Joint.LOOK_X].coerceIn(-1.3f, 1.3f) * 2.8f
                val y = cy - 3 + b[Joint.LOOK_Y].coerceIn(-1.3f, 1.3f) * 2.4f
                val frame = Color(0xFF2B2A27)
                for (side in floatArrayOf(-1f, 1f)) {
                    drawCircle(Color.White.copy(alpha = 0.18f), 7f, Offset(x + side * 8.6f, y))
                    drawCircle(frame, 7f, Offset(x + side * 8.6f, y), style = Stroke(1.5f))
                }
                drawLine(frame, Offset(x - 1.7f, y - 1), Offset(x + 1.7f, y - 1), 1.5f)
            }
            Wear.PARTY -> rotate(9 + sway, Offset(cx, top)) {
                path.reset(); path.moveTo(cx - 9, top + 3); path.lineTo(cx, top - 16); path.lineTo(cx + 9, top + 3)
                path.quadraticTo(cx, top + 6, cx - 9, top + 3)
                drawPath(path, Color(0xFF7C6BD6))
                drawLine(Color(0xFFFFD66B), Offset(cx - 5.6f, top - 3), Offset(cx + 6.6f, top - 1), 2f)
                drawCircle(Color(0xFFFFD66B), 3f, Offset(cx, top - 16))
            }
            Wear.BOW -> {
                val y = cy + 16f
                for (side in floatArrayOf(-1f, 1f)) {
                    path.reset(); path.moveTo(cx, y); path.lineTo(cx + side * 9, y - 5); path.quadraticTo(cx + side * 11, y, cx + side * 9, y + 5); path.close()
                    drawPath(path, Color(0xFFB8364B))
                }
                drawCircle(Color(0xFF8E2437), 2.6f, Offset(cx, y))
            }
        }
    }

    // ---- objetos e efeitos de cada humor ----

    private fun DrawScope.lens(b: Body, cx: Float, cy: Float, dark: Color) {
        val a = b.presence[Mood.WATCHING.ordinal]
        val c = Offset(cx + b[Joint.LOOK_X] * 10 + 7, cy - 1 + b[Joint.LOOK_Y] * 4)
        val grip = Offset(c.x + 14, c.y + 15)
        drawLine(Color(0xFF6B4A3A).copy(alpha = a), Offset(c.x + 6.5f, c.y + 7), grip, 3.6f, StrokeCap.Round)
        drawCircle(Color(0xFFBFE3F5).copy(alpha = 0.38f * a), 9.5f, c)
        drawArc(Color.White.copy(alpha = 0.8f * a), 200f, 60f, false, Offset(c.x - 6.5f, c.y - 6.5f), Size(13f, 13f), style = Stroke(1.6f, cap = StrokeCap.Round))
        drawCircle(Color(0xFF3A3833).copy(alpha = a), 9.5f, c, style = Stroke(2.4f))
        drawCircle(dark.copy(alpha = a), 3.6f, grip)
    }

    private fun DrawScope.laptop(b: Body, cx: Float, cy: Float, sx: Float, dark: Color) {
        val a = b.presence[Mood.WORKING.ordinal]
        val y = cy + 11 + (1 - a) * 14
        val grey = Color(0xFFD9D5CA)
        for (side in floatArrayOf(-1f, 1f)) {
            val tap = (if (side < 0) b[Joint.ARM_L] else b[Joint.ARM_R]) * 5
            path.reset(); path.moveTo(cx + side * 22 * sx, cy + 6); path.quadraticTo(cx + side * 25, cy + 13, cx + side * 14, y + 1 - tap)
            drawPath(path, dark.copy(alpha = a), style = Stroke(5.4f, cap = StrokeCap.Round))
        }
        drawRoundRect(grey.copy(alpha = a), Offset(cx - 14, y), Size(28f, 15f), CornerRadius(2.4f))
        drawRoundRect(Color(0xFFB9B4A6).copy(alpha = a), Offset(cx - 14, y), Size(28f, 15f), CornerRadius(2.4f), style = Stroke(0.8f))
        drawCircle(Color.White.copy(alpha = a * (0.7f + 0.3f * sin(b.time * 6))), 2f, Offset(cx, y + 7.5f))
        drawRoundRect(Color(0xFFB9B4A6).copy(alpha = a), Offset(cx - 17, y + 14.4f), Size(34f, 2.8f), CornerRadius(1.4f))
    }

    /** Anel de traços girando em volta: metade passa por trás do corpo. */
    private fun DrawScope.orbit(b: Body, cx: Float, cy: Float, color: Color, front: Boolean) {
        val a = b.presence[Mood.PROCESSING.ordinal]
        if (a < 0.03f) return
        // Dois cometas, um de cada lado.
        val n = 9
        rotate(-14f + sin(b.time * 0.9f) * 10, Offset(cx, cy)) {
            for (dot in 0 until 2 * n) {
                val i = dot % n
                val ang = b.time * 3.4f - i * 0.27f + if (dot < n) 0f else PI.toFloat()
                val depth = sin(ang)
                if (depth > 0 != front) continue
                val fade = 1 - i / n.toFloat()
                val p = Offset(cx + cos(ang) * 37, cy + depth * 11)
                val s = (1.4f + 2.6f * fade) * (0.8f + 0.25f * depth)
                drawCircle(Color.White.copy(alpha = 0.6f * a * fade), s + 0.9f, p)
                drawCircle(color.copy(alpha = a * fade), s, p)
            }
        }
    }

    private fun DrawScope.effects(b: Body, cx: Float, cy: Float, main: Color) {
        val t = b.time
        fun on(m: Mood) = b.presence[m.ordinal]
        fun loop(rate: Float, shift: Float) = ((t * rate + shift) % 1f)
        fun fade(p: Float) = sin(p * PI).toFloat()
        fun mark(build: Path.() -> Unit, width: Float, color: Color, alpha: Float) {
            path.reset(); path.build()
            drawPath(path, Color.White.copy(alpha = alpha * 0.85f), style = Stroke(width + 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, color.copy(alpha = alpha), style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        on(Mood.LISTENING).let { a ->
            if (a > 0.03f) for (i in 0..2) {
                val p = loop(0.7f, i / 3f)
                val r = 27 + p * (9 + 12 * b.level)
                for (start in floatArrayOf(-32f, 148f)) {
                    drawArc(main.copy(alpha = a * (1 - p) * 0.9f), start, 64f, false, Offset(cx - r, cy - r), Size(r * 2, r * 2), style = Stroke(1.8f + 1.8f * b.level, cap = StrokeCap.Round))
                }
            }
        }
        on(Mood.THINKING).let { a ->
            if (a > 0.03f) {
                val cloud = Offset(cx + 25, cy - 33 + sin(t * 1.5f) * 1.3f)
                val white = Color(0xFFFFFDF7)
                val line = Color(0xFFCFC9BA)
                for ((x, y, r) in listOf(Triple(-10f, 14f, 1.9f), Triple(-7f, 9.5f, 2.7f))) {
                    drawCircle(line.copy(alpha = a), r + 0.6f, cloud + Offset(x, y)); drawCircle(white.copy(alpha = a), r, cloud + Offset(x, y))
                }
                val puffs = listOf(Triple(-8f, 1f, 5f), Triple(0f, -3f, 6.5f), Triple(8f, 0f, 5.4f), Triple(0f, 3f, 5.4f))
                puffs.forEach { (x, y, r) -> drawCircle(line.copy(alpha = a), r + 0.7f + 0.4f * sin(t * 2 + x), cloud + Offset(x, y)) }
                puffs.forEach { (x, y, r) -> drawCircle(white.copy(alpha = a), r + 0.4f * sin(t * 2 + x), cloud + Offset(x, y)) }
                for (i in 0..2) {
                    val up = max(0f, sin(t * 5 - i * 0.9f))
                    drawCircle(main.copy(alpha = a * (0.45f + 0.55f * up)), 1.5f + 0.4f * up, cloud + Offset(-5f + i * 5, -1.6f * up))
                }
            }
        }
        on(Mood.WORKING).let { a ->
            if (a > 0.03f) for (i in 0..5) {
                // Pedacinhos de código subindo; cada volta sai num lugar e tamanho diferente.
                val round = (t * 0.6f + i / 6f).toInt()
                val p = loop(0.6f, i / 6f)
                val h = hash(i, round)
                val x = cx + (h - 0.5f) * 52
                val y = cy + 12 - p * (34 + 14 * hash(round, i))
                val w = 2.5f + 5 * hash(i + 7, round)
                drawRoundRect((if (i % 2 == 0) main else Color(0xFF7C9A6B)).copy(alpha = a * fade(p)), Offset(x - w / 2, y), Size(w, 2.2f), CornerRadius(1.1f))
            }
        }
        val party = max(on(Mood.HAPPY), 0f)
        if (party > 0.03f) for (i in 0..8) {
            val round = (t * 0.75f + i / 9f).toInt()
            val p = loop(0.75f, i / 9f)
            val ang = (hash(i, round) * 2 - 1) * 1.35 - PI / 2
            val d = 20 + 26 * p
            val at = Offset(cx + (cos(ang) * d).toFloat(), cy + (sin(ang) * d).toFloat() + 16 * p * p)
            rotate(p * 400 * (hash(round, i) - 0.5f), at) {
                drawRoundRect(CONFETTI[i % CONFETTI.size].copy(alpha = party * fade(p)), at - Offset(1.7f, 1f), Size(3.4f, 2f + 1.6f * hash(i, 3)), CornerRadius(0.7f))
            }
        }
        if (b.love > 0.02f) for (i in 0..3) {
            val p = (1 - b.love).let { (it * 1.25f - i * 0.08f).coerceIn(0f, 1f) }
            val x = cx + (i - 1.5f) * 13 + sin(p * 7 + i) * 2.4f
            val y = cy - 18 - p * 25
            val s = 3.2f + (i % 2) * 1.3f
            path.reset(); path.moveTo(x, y + s); path.cubicTo(x - s * 1.9f, y - s * 0.3f, x - s * 0.7f, y - s * 1.5f, x, y - s * 0.45f)
            path.cubicTo(x + s * 0.7f, y - s * 1.5f, x + s * 1.9f, y - s * 0.3f, x, y + s)
            drawPath(path, Color(0xFFE5566D).copy(alpha = fade(p).coerceIn(0f, 1f)))
        }
        on(Mood.CONFUSED).let { a ->
            if (a > 0.03f) mark({
                val x = cx + 27 + sin(t * 2) * 1.4f; val y = cy - 30 + sin(t * 3)
                moveTo(x - 4, y - 3); cubicTo(x - 4, y - 9.5f, x + 5, y - 9.5f, x + 4.5f, y - 3); cubicTo(x + 4, y, x, y + 0.5f, x, y + 4)
                moveTo(x, y + 8.2f); lineTo(x, y + 8.3f)
            }, 2.6f, main, a)
        }
        max(on(Mood.SURPRISED), on(Mood.CALLING)).let { a ->
            if (a > 0.03f) for (i in -1..1) mark({
                val ang = -PI / 2 + i * 0.55
                val r1 = 31f + 1.5f * sin(t * 9); val r2 = r1 + 7 - abs(i) * 2
                moveTo(cx + (cos(ang) * r1).toFloat(), cy + (sin(ang) * r1).toFloat()); lineTo(cx + (cos(ang) * r2).toFloat(), cy + (sin(ang) * r2).toFloat())
            }, 2.6f, main, a)
        }
        on(Mood.SLEEPING).let { a ->
            if (a > 0.03f) for (i in 0..2) {
                val p = loop(0.24f, i / 3f)
                val s = 2f + 3.2f * p
                val x = cx + 17 + p * 15 + sin(p * 6) * 2.4f
                val y = cy - 17 - p * 24
                mark({ moveTo(x - s, y - s); lineTo(x + s, y - s); lineTo(x - s, y + s); lineTo(x + s, y + s) }, 1.7f, main, a * fade(p))
            }
        }
    }

    private fun hash(a: Int, b: Int): Float {
        val v = sin(a * 127.1 + b * 311.7) * 43758.5453
        return (v - kotlin.math.floor(v)).toFloat()
    }

    private companion object {
        val CONFETTI = listOf(Color(0xFFE8B84A), Color(0xFF6DBE9B), Color(0xFF6FA8DC), Color(0xFFE58CA3), Color(0xFFD97757))
    }
}
