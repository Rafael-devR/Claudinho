package dev.rafael.claudinho

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Articulações do corpo. Braço: 0 = caído, 1 = aberto, 2 = para cima. */
enum class Joint(val rest: Float, val stiffness: Float) {
    X(0f, 90f), Y(0f, 110f), TURN(0f, 80f), SQUASH(0f, 160f), LOOK_X(0f, 140f), LOOK_Y(0f, 140f),
    LID(1f, 260f), SMILE(0.5f, 120f), MOUTH(0f, 300f), BROW(0f, 120f),
    ARM_L(0.25f, 130f), ARM_R(0.25f, 130f), FOOT_L(0f, 200f), FOOT_R(0f, 200f), BLUSH(0.35f, 40f),
}

/**
 * Animação procedural: humor + gesto + ruído viram alvos, e molas levam cada articulação até lá.
 * Nada é quadro gravado, então qualquer mudança no meio do caminho continua suave.
 */
class Body(private val brain: GestureBrain, private val random: Random = Random()) {
    private val n = Joint.entries.size
    private val pose = FloatArray(n) { Joint.entries[it].rest }
    private val speed = FloatArray(n)
    private val goal = FloatArray(n)
    private val seed = random.nextFloat() * 100

    /** Quanto cada humor está presente (0..1), para os objetos entrarem e saírem com transição. */
    val presence = FloatArray(Mood.entries.size)
    var time = 0f; private set
    var gesture = Gesture.REST; private set
    /** Pulso de carinho: 1 logo após o toque, cai sozinho. */
    var love = 0f; private set

    private var choice = Choice(Gesture.REST, 0.5f, 0.5f, 0.5f)
    private var clock = 0f
    private var length = 1f
    private var pause = 1.5f
    private var side = 1f
    private var mood = Mood.IDLE
    private var blinkIn = 2f
    private var blink = 0f
    private var energy = 0.6f
    private var affection = 0.4f
    private var sinceTouch = 0f

    // Mundo de fora.
    var level = 0f
    var dragged = false
    var pullX = 0f
    var pullY = 0f

    operator fun get(j: Joint) = pose[j.ordinal]

    fun pet() {
        love = 1f
        affection = min(1f, affection + 0.15f)
        touched()
        brain.reward(1f)
    }

    fun touched() { sinceTouch = 0f; energy = min(1f, energy + 0.1f) }

    fun play(g: Gesture) = start(Choice(g, 0.7f, 0.5f, 0.6f))

    private fun start(c: Choice) {
        endGesture()
        choice = c
        gesture = c.gesture
        clock = 0f
        side = if (random.nextBoolean()) 1f else -1f
        length = when (c.gesture) {
            Gesture.REST -> 1f
            Gesture.DANCE -> 3.4f
            Gesture.STRETCH, Gesture.YAWN -> 2.4f
            Gesture.LOOK_AROUND, Gesture.SCRATCH, Gesture.LEAN, Gesture.SIGH -> 2.2f
            Gesture.SPIN, Gesture.HOP -> 0.9f
            else -> 1.6f
        } / (0.7f + 0.6f * c.speed)
    }

    private fun endGesture() {
        // A volta completa termina no mesmo lugar em que começou.
        if (gesture == Gesture.SPIN) pose[Joint.TURN.ordinal] -= 360f * side * smooth(min(1f, clock / length))
        gesture = Gesture.REST
    }

    /** Avança [dt] segundos. [calm] desliga gestos e ruído (animações desativadas no sistema). */
    fun step(dt: Float, newMood: Mood, hour: Float, calm: Boolean = false) {
        val d = dt.coerceIn(0f, 0.25f)
        time += d
        sinceTouch += d
        energy += ((if (newMood == Mood.SLEEPING) 0.2f else 0.6f) - energy) * d * 0.02f
        love = max(0f, love - d * 0.7f)
        if (newMood != mood) { mood = newMood; endGesture(); pause = 0.35f }
        for (m in presence.indices) {
            val to = if (m == mood.ordinal) 1f else 0f
            presence[m] += (to - presence[m]) * min(1f, d * 6)
        }
        if (gesture != Gesture.REST) {
            clock += d
            if (clock >= length) { endGesture(); pause = nextPause() }
        } else if (!calm && !dragged) {
            pause -= d
            if (pause <= 0) {
                start(brain.choose(Context(mood, energy, min(1f, sinceTouch / 120), affection, hour, choice.gesture)))
                if (gesture == Gesture.REST) pause = nextPause()
            }
        }
        blinkIn -= d
        if (blinkIn <= 0) { blink = 1f; blinkIn = if (random.nextInt(5) == 0) 0.25f else 2f + random.nextFloat() * 4 }
        blink = max(0f, blink - d * 7)

        for (i in 0 until n) goal[i] = Joint.entries[i].rest
        moodPose(if (calm) 0f else 1f)
        if (!calm) gesturePose()
        if (dragged) dragPose()
        if (love > 0) { set(Joint.SMILE, 1f); set(Joint.BLUSH, 1f); set(Joint.LID, 0.1f); add(Joint.SQUASH, sin(time * 14) * 0.05f * love) }

        // Molas em passos curtos, para ficarem estáveis mesmo a poucos quadros por segundo.
        val steps = max(1, (d * 120 + 0.99f).toInt())
        val h = d / steps
        val damping = 1.35f - 0.7f * choice.bounce
        repeat(steps) {
            for (i in 0 until n) {
                val k = Joint.entries[i].stiffness
                speed[i] += ((goal[i] - pose[i]) * k - speed[i] * damping * 1.2f * sqrt(k)) * h
                pose[i] += speed[i] * h
            }
        }
    }

    /** Olho aberto de fato: pálpebra menos a piscada. */
    val eye: Float get() = (this[Joint.LID] * (1 - blink)).coerceIn(0f, 1.4f)

    private fun nextPause() = when (mood) {
        Mood.IDLE -> 1.5f + random.nextFloat() * 6 * (1.4f - energy)
        Mood.SLEEPING -> 5f + random.nextFloat() * 8
        else -> 0.4f + random.nextFloat() * 1.8f
    }

    private fun set(j: Joint, v: Float) { goal[j.ordinal] = v }
    private fun add(j: Joint, v: Float) { goal[j.ordinal] += v }

    /** Ruído suave em -1..1; cada canal é diferente e nunca se repete igual. */
    fun noise(channel: Int, rate: Float): Float {
        val t = time * rate + seed + channel * 17.3f
        return (sin(t) + sin(t * 1.73f + 1.3f) * 0.6f + sin(t * 0.41f + channel) * 0.8f) / 2.4f
    }

    private fun moodPose(life: Float) {
        val breath = when (mood) { Mood.SLEEPING -> 1.1f; Mood.HAPPY, Mood.WORKING -> 3.4f; else -> 2.1f }
        add(Joint.SQUASH, sin(time * breath) * 0.03f * life)
        add(Joint.X, noise(1, 0.5f) * 0.8f * life)
        add(Joint.TURN, noise(2, 0.6f) * 2.5f * life)
        add(Joint.LOOK_X, noise(3, 0.7f) * 0.35f * life)
        add(Joint.LOOK_Y, noise(4, 0.5f) * 0.2f * life)
        add(Joint.ARM_L, noise(5, 0.8f) * 0.1f * life)
        add(Joint.ARM_R, noise(6, 0.8f) * 0.1f * life)
        when (mood) {
            Mood.IDLE -> {}
            Mood.LISTENING -> {
                set(Joint.LID, 1.2f); add(Joint.LOOK_Y, -0.2f); set(Joint.MOUTH, 0.15f); set(Joint.SMILE, 0.4f)
                add(Joint.SQUASH, -level * 0.1f); add(Joint.TURN, 6f); set(Joint.ARM_R, 1.7f); set(Joint.BROW, 0.4f)
            }
            Mood.THINKING -> {
                add(Joint.LOOK_X, 0.6f); add(Joint.LOOK_Y, -0.7f); set(Joint.SMILE, 0f); set(Joint.BROW, 0.5f)
                set(Joint.ARM_R, 1.45f + sin(time * 5) * 0.06f * life); add(Joint.TURN, -4f)
            }
            Mood.PROCESSING -> {
                add(Joint.Y, -3f + sin(time * 2.4f) * 2 * life); set(Joint.LID, 0.7f); set(Joint.SMILE, 0.3f)
                add(Joint.LOOK_X, sin(time * 3.2f) * 0.5f * life); add(Joint.LOOK_Y, sin(time * 1.6f) * 0.4f * life)
                set(Joint.ARM_L, 0.9f); set(Joint.ARM_R, 0.9f)
            }
            Mood.WORKING -> {
                add(Joint.LOOK_Y, 0.7f); set(Joint.SMILE, 0.35f); set(Joint.BROW, -0.35f); set(Joint.LID, 0.85f)
                set(Joint.ARM_L, 0.55f + max(0f, sin(time * 17)) * 0.3f * life)
                set(Joint.ARM_R, 0.55f + max(0f, sin(time * 17 + 2.4f)) * 0.3f * life)
            }
            Mood.WATCHING -> {
                val scan = sin(time * 1.7f) * life
                add(Joint.LOOK_X, scan); add(Joint.TURN, scan * 6); add(Joint.X, scan * 3)
                set(Joint.ARM_R, 1.25f); set(Joint.LID, 1.15f); set(Joint.SMILE, 0.2f)
            }
            Mood.TALKING -> {
                set(Joint.MOUTH, (0.45f + noise(7, 11f) * 0.7f * life).coerceIn(0.05f, 1f)); set(Joint.SMILE, 0.6f)
                add(Joint.ARM_L, 0.4f + noise(8, 3f) * 0.4f * life); add(Joint.ARM_R, 0.4f + noise(9, 3f) * 0.4f * life)
            }
            Mood.HAPPY -> {
                val jump = abs(sin(time * 5.5f)) * life
                add(Joint.Y, -7 * jump); set(Joint.SQUASH, 0.1f - 0.2f * jump); set(Joint.SMILE, 1f); set(Joint.MOUTH, 0.55f)
                set(Joint.LID, 0.1f); set(Joint.ARM_L, 1.8f); set(Joint.ARM_R, 1.8f); set(Joint.BLUSH, 0.9f)
            }
            Mood.CONFUSED -> {
                add(Joint.TURN, 13f); set(Joint.SMILE, -0.45f); set(Joint.BROW, 0.8f); add(Joint.LOOK_X, -0.3f)
            }
            Mood.SURPRISED -> {
                set(Joint.LID, 1.35f); set(Joint.MOUTH, 0.7f); set(Joint.SMILE, 0f); set(Joint.BROW, 1f)
                set(Joint.SQUASH, -0.12f); set(Joint.ARM_L, 1.3f); set(Joint.ARM_R, 1.3f)
            }
            Mood.CALLING -> {
                set(Joint.ARM_R, 1.9f + sin(time * 11) * 0.25f * life); set(Joint.SMILE, 0.8f); set(Joint.MOUTH, 0.4f)
                add(Joint.Y, -abs(sin(time * 4)) * 4 * life); set(Joint.LID, 1.15f)
            }
            Mood.SLEEPING -> {
                set(Joint.LID, 0f); set(Joint.SMILE, 0.3f); add(Joint.SQUASH, 0.13f); set(Joint.LOOK_X, 0f); set(Joint.LOOK_Y, 0.3f)
                set(Joint.ARM_L, 0.05f); set(Joint.ARM_R, 0.05f); add(Joint.TURN, 5f); set(Joint.MOUTH, 0.12f + sin(time * 1.1f) * 0.1f * life)
            }
        }
    }

    private fun gesturePose() {
        if (gesture == Gesture.REST) return
        val p = min(1f, clock / length)
        val a = 0.6f + 0.8f * choice.size
        val e = sin(p * PI).toFloat()              // entra e sai
        val hold = smooth(min(1f, min(p, 1 - p) * 4)) // chega, segura e volta
        fun wave(cycles: Float) = sin(p * cycles * 2 * PI).toFloat()
        val near = if (side > 0) Joint.ARM_R else Joint.ARM_L
        when (gesture) {
            Gesture.REST -> {}
            Gesture.LOOK_AROUND -> { add(Joint.LOOK_X, wave(1f) * 0.9f * side); add(Joint.LOOK_Y, -0.3f * e); add(Joint.TURN, wave(1f) * 5 * side * a) }
            Gesture.WAVE -> { set(near, 0.25f + hold * (1.6f + wave(4f) * 0.3f * a)); add(Joint.TURN, -5 * hold * side); add(Joint.SMILE, 0.4f * hold) }
            Gesture.STRETCH -> {
                add(Joint.SQUASH, -0.2f * hold * a); add(Joint.ARM_L, 1.7f * hold); add(Joint.ARM_R, 1.7f * hold)
                add(Joint.LID, -0.8f * hold); add(Joint.TURN, wave(1f) * 5)
            }
            Gesture.HOP -> {
                val air = if (p < 0.2f) 0f else sin((p - 0.2f) / 0.8f * PI).toFloat()
                add(Joint.Y, -13 * air * a); add(Joint.SQUASH, if (p < 0.2f) 0.2f else -0.12f * air)
                add(Joint.ARM_L, air); add(Joint.ARM_R, air); add(Joint.FOOT_L, air); add(Joint.FOOT_R, air)
            }
            Gesture.SPIN -> { add(Joint.TURN, 360 * side * smooth(p)); add(Joint.Y, -8 * e * a); add(Joint.ARM_L, e); add(Joint.ARM_R, e) }
            Gesture.YAWN -> {
                set(Joint.MOUTH, hold * 0.95f); add(Joint.LID, -0.9f * hold); add(Joint.SQUASH, -0.08f * hold)
                set(near, 0.25f + 1.3f * hold); add(Joint.LOOK_Y, -0.4f * hold)
            }
            Gesture.DANCE -> {
                add(Joint.X, wave(4f) * 5 * a); add(Joint.TURN, wave(4f) * 11 * a); add(Joint.Y, -abs(wave(4f)) * 4)
                add(Joint.ARM_L, 0.7f + wave(4f) * 0.7f); add(Joint.ARM_R, 0.7f - wave(4f) * 0.7f)
                add(Joint.FOOT_L, max(0f, wave(4f))); add(Joint.FOOT_R, max(0f, -wave(4f))); add(Joint.SMILE, 0.4f)
            }
            Gesture.SCRATCH -> { set(near, 0.25f + hold * (1.75f + wave(7f) * 0.12f)); add(Joint.TURN, 7 * hold * side); add(Joint.LOOK_Y, -0.4f * hold) }
            Gesture.LEAN -> { add(Joint.TURN, 10 * hold * side * a); add(Joint.LOOK_X, 0.5f * hold * side); add(Joint.X, 2.5f * hold * side) }
            Gesture.NOD -> { add(Joint.LOOK_Y, wave(2f) * 0.7f); add(Joint.Y, wave(2f) * 2 * a); add(Joint.SQUASH, wave(2f) * 0.05f) }
            Gesture.SHAKE -> { add(Joint.LOOK_X, wave(3f) * 0.8f); add(Joint.TURN, wave(3f) * 6 * a) }
            Gesture.CLAP -> { val c = abs(wave(4f)); add(Joint.ARM_L, 0.7f * hold + c * 0.5f); add(Joint.ARM_R, 0.7f * hold + c * 0.5f); add(Joint.Y, -c * 3) }
            Gesture.TAP_FOOT -> { add(if (side > 0) Joint.FOOT_R else Joint.FOOT_L, abs(wave(3f)) * hold); add(Joint.LOOK_X, 0.5f * hold * side); add(Joint.SMILE, -0.2f) }
            Gesture.SHRUG -> { add(Joint.ARM_L, 0.95f * hold); add(Joint.ARM_R, 0.95f * hold); add(Joint.SQUASH, 0.06f * hold); add(Joint.BROW, 0.5f * hold) }
            Gesture.SIGH -> { add(Joint.SQUASH, if (p < 0.4f) -0.09f * a else 0.09f * e); add(Joint.LID, -0.4f * e); set(Joint.MOUTH, 0.2f * e) }
        }
    }

    private fun dragPose() {
        set(Joint.ARM_L, 1.8f); set(Joint.ARM_R, 1.8f); set(Joint.LID, 1.25f); set(Joint.MOUTH, 0.35f)
        set(Joint.TURN, (-pullX * 0.9f).coerceIn(-35f, 35f)); set(Joint.SQUASH, -0.14f)
        set(Joint.FOOT_L, sin(time * 13) * 0.6f); set(Joint.FOOT_R, -sin(time * 13) * 0.6f)
        set(Joint.LOOK_X, (pullX / 20).coerceIn(-1f, 1f)); set(Joint.LOOK_Y, (pullY / 20).coerceIn(-1f, 1f))
    }

    private fun smooth(v: Float) = v * v * (3 - 2 * v)
}
