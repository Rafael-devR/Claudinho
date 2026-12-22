package dev.rafael.claudinho

import android.app.KeyguardManager
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Acompanha a tela enquanto está ligado e, se você deixar, mexe no celular por você. */
class Agent {
    class Entry(val text: String, val spoke: Boolean, val time: String = now())
    sealed interface Result {
        class Done(val text: String) : Result
        class Question(val text: String) : Result
        class Failed(val text: String) : Result
    }

    private val settings get() = Core.settings
    private val soul get() = Core.soul

    var status by mutableStateOf("desligado"); private set
    /** Quantas vezes a tela foi enviada ao Claude desde que o app abriu. */
    var looks by mutableIntStateOf(0); private set
    /** Parte já usada da janela de 5 horas do plano; negativo = ainda não se sabe. */
    var usage by mutableFloatStateOf(-1f); private set
    val log = mutableStateListOf<Entry>()
    /** Últimas telas, só na memória: dão contexto às perguntas. */
    val recent = ArrayDeque<String>()

    /** Roda até ser cancelado. */
    suspend fun watch() {
        var lastApp = ""
        var lastText = ""
        status = "ligado, esperando a primeira olhada"
        try {
            while (true) {
                delay(settings.agentSeconds * 1000L)
                val service = ScreenService.instance
                val power = Core.app.getSystemService(PowerManager::class.java)
                val lock = Core.app.getSystemService(KeyguardManager::class.java)
                if (service == null) { status = "falta ligar “ler a tela” em Conexão"; continue }
                if (!power.isInteractive || lock.isKeyguardLocked) { status = "tela apagada, descansando"; continue }
                if (soul.listening || soul.acting || Core.talk.busy) continue
                if (usage >= LIMIT && !planFreed()) { status = "pausado: ${(usage * 100).toInt()}% do seu plano já foi usado"; continue }
                val s = service.read()
                if (s == null) { status = "nada para ver agora"; continue }
                if (s.sensitive) { status = "app sensível: não olho"; continue }
                if (s.app == lastApp && similarity(s.text, lastText) > 0.75f) { status = "nada mudou na tela"; continue }
                look(service, s)
                lastApp = s.app; lastText = s.text
            }
        } finally {
            status = "desligado"
            recent.clear()
        }
    }

    private suspend fun look(service: ScreenService, s: Screen) {
        val app = Core.appName(s.app)
        soul.looking = true
        status = "olhando o $app"
        try {
            val picture = if (settings.agentPicture) service.picture() else null
            // Entre ler e enviar a pessoa pode ter desligado o agente.
            if (!settings.agentOn) return
            val o = Core.brain.look(Request(recent = recent.toList(), screen = "App: $app\n${s.text}", image = picture))
            looks++
            readUsage(o)
            remember("tela do $app: ${s.text.replace('\n', ' ').take(500)}")
            status = "acompanhando o $app"
            val say = o.optString("fala").trim()
            when (o.optString("humor")) {
                "feliz" -> soul.flash(Mood.HAPPY)
                "surpreso" -> soul.flash(Mood.SURPRISED)
                "confuso", "preocupado" -> soul.flash(Mood.CONFUSED)
            }
            if (say.isNotEmpty()) {
                remember("você disse: $say")
                note(say, spoke = true)
                soul.tip(say)
            } else note("olhei o $app", spoke = false)
        } catch (e: BrainError) {
            status = if (e.code == 429) "ocupado, tento já já" else e.message!!
        } finally {
            soul.looking = false
        }
    }

    private suspend fun planFreed(): Boolean {
        runCatching { Core.brain.health() }.getOrNull()?.let(::readUsage)
        return usage < LIMIT
    }

    fun readUsage(o: JSONObject) { usage = o.optJSONObject("usage")?.optDouble("five_hour", -1.0)?.toFloat() ?: -1f }

    private fun remember(line: String) {
        recent.addLast("${now()} $line")
        while (recent.size > 10) recent.removeFirst()
    }

    private fun note(text: String, spoke: Boolean) {
        log.add(0, Entry(text, spoke))
        while (log.size > 60) log.removeAt(log.lastIndex)
    }

    // ---- executar ----

    suspend fun act(task: String): Result {
        if (!settings.agentActs) return Result.Failed("Para eu mexer no celular, ligue “Pode tocar na tela” em Agente.")
        val service = ScreenService.instance ?: return Result.Failed("Ligue o “ler a tela” em Conexão, no app do Claudinho.")
        // Os passos, o Parar e as confirmações aparecem no balãozinho, que é do serviço.
        if (OverlayService.instance == null) return Result.Failed("Ligue o mascote ou o agente primeiro, para você acompanhar o que eu faço.")
        val done = mutableListOf<String>()
        soul.acting = true
        soul.speech = Speech.Doing("Começando…")
        note("tarefa: ${task.lineSequence().first()}", spoke = true)
        try {
            repeat(MAX_STEPS) { n ->
                val s = service.read(numbered = true)
                if (s == null) {
                    // Só o próprio Claudinho está aberto: sai da frente.
                    service.perform("inicio", null, ""); delay(1_200)
                    done += "fui para a tela inicial"
                    return@repeat
                }
                if (s.sensitive || isOffLimits(s.app)) return Result.Failed("Parei: nesse app eu não mexo.")
                val o = Core.brain.step(Request(
                    task, recent = done.takeLast(12), screen = "App: ${Core.appName(s.app)}\n${s.text}",
                    image = if (s.elements.size < 3) service.picture() else null,
                ))
                val action = o.optString("acao")
                val text = o.optString("texto")
                val why = o.optString("motivo").ifEmpty { action }
                val target = s.elements.getOrNull(o.optInt("alvo") - 1)
                when (action) {
                    "pronto" -> return Result.Done(text.ifEmpty { "Pronto!" })
                    "perguntar" -> return Result.Question(text.ifEmpty { "Como prefere que eu continue?" })
                }
                soul.speech = Speech.Doing(why)
                note(why, spoke = false)
                val problem = when (action) {
                    "esperar" -> { delay(1_500); null }
                    "abrir" -> Core.openApp(text)
                    "tocar" -> if (target != null && isRisky(target.label) && !confirm(why, target.label)) return Result.Failed("Tudo bem, parei por aqui.")
                        else service.perform(action, target, text)
                    else -> service.perform(action, target, text)
                }
                done += "${n + 1}. $action ${target?.label.orEmpty().take(60)} $text ($why): ${problem ?: "feito"}"
                delay(1_200)
            }
            return Result.Failed("Tentei $MAX_STEPS passos e não terminei. Quer me explicar de outro jeito?")
        } finally {
            soul.acting = false
            soul.speech = null
        }
    }

    private suspend fun confirm(why: String, label: String): Boolean {
        val answer = CompletableDeferred<Boolean>()
        soul.speech = Speech.Confirm("$why\nPosso tocar em “${label.ifEmpty { "um botão sem nome" }.take(60)}”?", answer)
        return (withTimeoutOrNull(60_000) { answer.await() } ?: false).also { soul.speech = Speech.Doing(why) }
    }

    // ---- Claude Code do terminal ----

    /** Imita o Claude Code do Termux, avisado pelos ganchos. Roda até ser cancelado. */
    suspend fun followCode() {
        var since = -1
        var quietSince = System.currentTimeMillis()
        try {
            while (true) {
                val o = runCatching { Core.brain.events(since) }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
                if (o == null) { soul.code = null; delay(20_000); continue }
                since = o.getInt("last")
                val list = o.getJSONArray("events")
                if (list.length() == 0) {
                    // Sessão fechada sem avisar: não fica "trabalhando" para sempre.
                    if (System.currentTimeMillis() - quietSince > 180_000) soul.code = null
                    continue
                }
                quietSince = System.currentTimeMillis()
                soul.wake()
                when (list.getJSONObject(list.length() - 1).getString("state")) {
                    "pensando" -> soul.code = Mood.THINKING
                    "executando" -> soul.code = Mood.WORKING
                    "chamando" -> { soul.code = Mood.CALLING; soul.tip("O Claude Code precisa de você no terminal.") }
                    "pronto" -> { soul.code = null; soul.flash(Mood.HAPPY); soul.tip("O Claude Code terminou.") }
                    else -> soul.code = null
                }
            }
        } finally { soul.code = null }
    }

    private companion object {
        const val MAX_STEPS = 25
        const val LIMIT = 0.85f
        fun now(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
    }
}
