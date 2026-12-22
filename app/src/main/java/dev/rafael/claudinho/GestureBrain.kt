package dev.rafael.claudinho

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** O que o Claudinho está vivendo agora. */
enum class Mood(val label: String) {
    IDLE("à toa"), LISTENING("ouvindo"), THINKING("pensando"), PROCESSING("processando"),
    WORKING("executando"), WATCHING("olhando"), TALKING("falando"), HAPPY("feliz"),
    CONFUSED("confuso"), SURPRISED("surpreso"), CALLING("chamando"), SLEEPING("descansando"),
}

enum class Gesture {
    REST, LOOK_AROUND, WAVE, STRETCH, HOP, SPIN, YAWN, DANCE, SCRATCH, LEAN, NOD, SHAKE, CLAP, TAP_FOOT, SHRUG, SIGH,
}

/** O que a rede enxerga na hora de escolher um gesto. */
data class Context(
    val mood: Mood,
    val energy: Float,        // 0 cansado .. 1 agitado
    val boredom: Float,       // 0 acabou de ser tocado .. 1 esquecido
    val affection: Float,     // 0 .. 1, sobe com carinho
    val hour: Float,          // 0 .. 24
    val last: Gesture,
)

/** Gesto escolhido e o jeito de fazer: a rede decide os dois. */
class Choice(val gesture: Gesture, val size: Float, val speed: Float, val bounce: Float)

/** Rede pequena: uma camada escondida (tanh), treinada por gradiente. */
class Net(val inputs: Int, val hidden: Int, val outputs: Int, random: Random) {
    private val w1 = FloatArray(inputs * hidden) { (random.nextGaussian() / sqrt(inputs.toFloat())).toFloat() }
    private val b1 = FloatArray(hidden)
    private val w2 = FloatArray(hidden * outputs) { (random.nextGaussian() / sqrt(hidden.toFloat())).toFloat() * 0.5f }
    private val b2 = FloatArray(outputs)
    private val h = FloatArray(hidden)

    fun forward(x: FloatArray): FloatArray {
        for (j in 0 until hidden) {
            var s = b1[j]
            for (i in 0 until inputs) s += x[i] * w1[j * inputs + i]
            h[j] = tanh(s)
        }
        return FloatArray(outputs) { k ->
            var s = b2[k]
            for (j in 0 until hidden) s += h[j] * w2[k * hidden + j]
            s
        }
    }

    /** Dá um passo na direção [push] (quanto cada saída deveria subir), para a mesma entrada do forward. */
    fun learn(x: FloatArray, push: FloatArray, rate: Float) {
        forward(x)
        for (j in 0 until hidden) {
            var s = 0f
            for (k in 0 until outputs) s += push[k] * w2[k * hidden + j]
            val g = rate * s * (1 - h[j] * h[j])
            b1[j] += g
            for (i in 0 until inputs) w1[j * inputs + i] += g * x[i]
        }
        for (k in 0 until outputs) {
            val g = rate * push[k]
            b2[k] += g
            for (j in 0 until hidden) w2[k * hidden + j] += g * h[j]
        }
    }

    private val layers get() = listOf(w1, b1, w2, b2)

    fun save(): ByteArray = ByteArrayOutputStream().also { out ->
        DataOutputStream(out).use { d -> layers.forEach { a -> a.forEach(d::writeFloat) } }
    }.toByteArray()

    /** false (e nada muda) se os bytes não forem desta rede. */
    fun load(bytes: ByteArray): Boolean {
        if (bytes.size != layers.sumOf { it.size } * 4) return false
        val d = DataInputStream(ByteArrayInputStream(bytes))
        val read = layers.map { a -> FloatArray(a.size) { d.readFloat() } }
        if (read.any { a -> a.any { !it.isFinite() } }) return false
        layers.zip(read).forEach { (to, from) -> from.copyInto(to) }
        return true
    }
}

/**
 * Escolhe os gestos. Nasce sabendo um repertório ([instinct]) e depois aprende com você:
 * carinho reforça o gesto que ele acabou de fazer, mandar embora enfraquece.
 */
class GestureBrain(private val random: Random = Random()) {
    private val gestures = Gesture.entries.size
    private val net = Net(Mood.entries.size + 6 + gestures, 24, gestures + 3, random)
    private var lastInput: FloatArray? = null
    private var lastChoice: Choice? = null

    @Synchronized
    fun train(rounds: Int = 16_000) {
        repeat(rounds) { n ->
            val c = Context(
                Mood.entries[random.nextInt(Mood.entries.size)], random.nextFloat(), random.nextFloat(),
                random.nextFloat(), random.nextFloat() * 24, Gesture.entries[random.nextInt(gestures)],
            )
            val x = encode(c)
            val out = net.forward(x)
            val p = softmax(out)
            val want = instinct(c)
            val style = instinctStyle(c)
            net.learn(x, FloatArray(gestures + 3) { k ->
                if (k < gestures) want[k] - p[k] else style[k - gestures] - sigmoid(out[k])
            }, 0.12f * (1 - 0.8f * n / rounds))
        }
    }

    @Synchronized
    fun odds(c: Context): FloatArray = softmax(net.forward(encode(c)))

    @Synchronized
    fun choose(c: Context): Choice {
        val x = encode(c)
        val out = net.forward(x)
        val p = softmax(out)
        var r = random.nextFloat()
        val pick = p.indices.firstOrNull { r -= p[it]; r <= 0 } ?: 0
        // O ruído no estilo faz cada repetição sair diferente.
        fun style(k: Int) = (sigmoid(out[gestures + k]) + random.nextGaussian().toFloat() * 0.15f).coerceIn(0f, 1f)
        return Choice(Gesture.entries[pick], style(0), style(1), style(2)).also { lastInput = x; lastChoice = it }
    }

    /** Reforça (+1) ou enfraquece (-1) o último gesto, no contexto em que ele aconteceu. */
    @Synchronized
    fun reward(value: Float) {
        val x = lastInput ?: return
        val c = lastChoice ?: return
        val out = net.forward(x)
        val p = softmax(out)
        val styles = floatArrayOf(c.size, c.speed, c.bounce)
        net.learn(x, FloatArray(gestures + 3) { k ->
            value * if (k < gestures) (if (k == c.gesture.ordinal) 1f else 0f) - p[k] else styles[k - gestures] - sigmoid(out[k])
        }, 0.08f)
        lastInput = null // uma recompensa por gesto
    }

    @Synchronized fun save(): ByteArray = net.save()
    @Synchronized fun load(bytes: ByteArray): Boolean = net.load(bytes)

    private fun encode(c: Context) = FloatArray(net.inputs).also { x ->
        x[c.mood.ordinal] = 1f
        val at = Mood.entries.size
        x[at] = c.energy; x[at + 1] = c.boredom; x[at + 2] = c.affection
        x[at + 3] = sin(c.hour / 12 * PI).toFloat(); x[at + 4] = cos(c.hour / 12 * PI).toFloat()
        x[at + 5] = 1f
        x[at + 6 + c.last.ordinal] = 1f
    }

    private fun sigmoid(v: Float) = 1 / (1 + exp(-v))

    private fun softmax(v: FloatArray): FloatArray {
        val top = (0 until gestures).maxOf { v[it] }
        val e = FloatArray(gestures) { exp(v[it] - top) }
        val sum = e.sum()
        return FloatArray(gestures) { e[it] / sum }
    }

    companion object {
        /** Repertório de nascença, o "professor" do primeiro treino. */
        fun instinct(c: Context): FloatArray {
            val w = FloatArray(Gesture.entries.size)
            fun put(vararg p: Pair<Gesture, Float>) = p.forEach { w[it.first.ordinal] = it.second }
            when (c.mood) {
                Mood.IDLE -> put(
                    Gesture.REST to 1.5f, Gesture.LOOK_AROUND to 2.5f, Gesture.LEAN to 1f, Gesture.SCRATCH to 0.6f,
                    Gesture.STRETCH to 0.4f + c.boredom, Gesture.TAP_FOOT to c.boredom * 1.5f, Gesture.SIGH to c.boredom,
                    Gesture.WAVE to c.affection * 1.5f, Gesture.HOP to c.energy * 1.2f, Gesture.SPIN to c.energy * 0.6f,
                    Gesture.DANCE to c.energy * c.affection * 2f, Gesture.YAWN to if (c.hour >= 22 || c.hour < 7) 3f else 0.2f,
                )
                Mood.LISTENING -> put(Gesture.REST to 2f, Gesture.LEAN to 2f, Gesture.NOD to 2.5f)
                Mood.THINKING -> put(Gesture.SCRATCH to 3f, Gesture.LEAN to 2f, Gesture.LOOK_AROUND to 1.5f, Gesture.TAP_FOOT to 1.5f)
                Mood.PROCESSING -> put(Gesture.REST to 1f, Gesture.NOD to 1.5f, Gesture.TAP_FOOT to 2f, Gesture.DANCE to c.energy, Gesture.SCRATCH to 1f)
                Mood.WORKING -> put(Gesture.REST to 2f, Gesture.NOD to 2f, Gesture.LEAN to 1f, Gesture.HOP to c.energy * 0.6f)
                Mood.WATCHING -> put(Gesture.LEAN to 2.5f, Gesture.REST to 1.5f, Gesture.NOD to 0.8f)
                Mood.TALKING -> put(Gesture.NOD to 2f, Gesture.SHRUG to 1f, Gesture.WAVE to 1f, Gesture.LEAN to 1f, Gesture.REST to 1f)
                Mood.HAPPY -> put(
                    Gesture.HOP to 2.5f, Gesture.CLAP to 2f, Gesture.DANCE to 1f + c.energy * 2, Gesture.SPIN to 0.5f + c.energy,
                    Gesture.WAVE to 1f,
                )
                Mood.CONFUSED -> put(Gesture.SHRUG to 3f, Gesture.SCRATCH to 2f, Gesture.SHAKE to 1.5f, Gesture.LEAN to 1f)
                Mood.SURPRISED -> put(Gesture.HOP to 3f, Gesture.SHAKE to 1f, Gesture.LOOK_AROUND to 1f)
                Mood.CALLING -> put(Gesture.WAVE to 4f, Gesture.HOP to 2f)
                Mood.SLEEPING -> put(Gesture.REST to 4f, Gesture.SIGH to 1f)
            }
            if (c.last != Gesture.REST) w[c.last.ordinal] *= 0.15f // evita repetir
            val sum = w.sum()
            return FloatArray(w.size) { w[it] / sum }
        }

        private fun instinctStyle(c: Context): FloatArray {
            val lively = when (c.mood) {
                Mood.HAPPY, Mood.CALLING, Mood.SURPRISED -> 0.85f
                Mood.SLEEPING -> 0.1f
                else -> 0.25f + 0.5f * c.energy
            }
            return floatArrayOf(lively, 0.2f + 0.6f * lively, 0.3f + 0.6f * c.affection)
        }
    }
}
