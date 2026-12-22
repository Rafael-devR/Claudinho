package dev.rafael.claudinho

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Quem consegue sair da frente para a tela de trás ser lida (o balão flutuante). */
interface Host { suspend fun <T> away(block: suspend () -> T): T }

/** Uma conversa por vez, a mesma no app e no balão. */
class Talk {
    private val soul get() = Core.soul
    private var job by mutableStateOf<Job?>(null)
    /** Pedido do agente que ficou esperando uma resposta sua, e em qual conversa. */
    private var waiting: Pair<Chat, String>? = null
    val busy get() = job != null

    /** Com [act], o pedido vai para o agente executar no celular. */
    fun send(text: String, host: Host?, act: Boolean = false) {
        if (busy || text.isBlank()) return
        val chat = Core.chats.current
        val history = chat.messages.takeLast(10).filter { !it.failed }.map { (if (it.mine) "pessoa: " else "você: ") + it.text.take(1200) }
        Core.chats.add(chat, Msg(true, text.trim()))
        soul.wake()
        val mine = Core.scope.launch {
            try {
                run(chat, text.trim(), history, host, act)
            } catch (e: CancellationException) {
                throw e
            } catch (e: BrainError) {
                fail(chat, e.message!!)
            } catch (e: Exception) {
                fail(chat, "Algo deu errado: ${e.message}")
            }
        }
        job = mine
        mine.invokeOnCompletion {
            // Tudo roda na thread principal, então isto também.
            if (job === mine) job = null
            soul.phase = Soul.Phase.NONE
            Core.chats.save()
        }
    }

    fun stop() { job?.cancel(); Voice.hush() }

    private suspend fun run(chat: Chat, text: String, history: List<String>, host: Host?, act: Boolean) {
        val pending = waiting?.takeIf { it.first === chat }?.second
        waiting = null
        if (pending != null) return perform(chat, "$pending\nResposta da pessoa: $text")
        if (act) return perform(chat, text)
        when (val c = parseCommand(text)) {
            is Command.SaveNote -> save(chat, Saved(System.currentTimeMillis(), c.note, "", "", null))
            is Command.SaveScreen -> screen(chat, host, picture = true) { s, image ->
                save(chat, Saved(System.currentTimeMillis(), c.said, s.text, s.app, image))
            }
            is Command.LookScreen -> screen(chat, host, picture = false) { s, _ -> ask(chat, text, history, host, s) }
            is Command.Act -> perform(chat, c.task)
            is Command.Ask -> {
                val result = solve(c.question)
                if (result != null) return reply(chat, result, Mood.HAPPY)
                // Com o agente ligado, ele já sabe o que está na tela.
                val seen = if (Core.settings.agentOn && host != null) ScreenService.instance?.read()?.takeIf { !it.sensitive } else null
                ask(chat, text, history, host, seen)
            }
        }
    }

    private suspend fun ask(chat: Chat, text: String, history: List<String>, host: Host?, screen: Screen?) {
        soul.phase = Soul.Phase.THINKING
        val slow = Core.scope.launch { delay(4_000); if (soul.phase == Soul.Phase.THINKING) soul.phase = Soul.Phase.PROCESSING }
        val picture = if (screen != null && Core.settings.agentPicture) host?.away { ScreenService.instance?.picture() } else null
        val date = SimpleDateFormat("dd/MM HH:mm", Locale.ROOT)
        val notes = Core.store.relevant(text).map { "${date.format(Date(it.time))} | ${it.said} | ${it.screenText.take(400)}" }
        val request = Request(
            text, notes, history, if (Core.settings.agentOn) Core.agent.recent.toList() else emptyList(),
            screen?.let { "App: ${Core.appName(it.app)}\n${it.text}" }.orEmpty(), picture, short = host != null,
        )
        val answer = Msg(false, "")
        val arrived = StringBuilder()
        // O texto aparece num ritmo constante, mesmo chegando aos trancos.
        val typing = Core.scope.launch {
            while (true) {
                val shown = answer.text.length
                if (arrived.length > shown) {
                    if (shown == 0) { Core.chats.add(chat, answer); soul.phase = Soul.Phase.TALKING }
                    val next = shown + maxOf(1, (arrived.length - shown) / 10)
                    answer.text = arrived.substring(0, next)
                }
                delay(16)
            }
        }
        try {
            val full = Core.brain.chat(request) { arrived.append(it) }
            if (arrived.isEmpty()) arrived.append(full)
            while (answer.text.length < arrived.length) delay(16)
            soul.flash(Mood.HAPPY, 1_800)
            Voice.say(full)
        } finally {
            typing.cancel()
            slow.cancel()
        }
    }

    private suspend fun perform(chat: Chat, task: String) {
        when (val r = Core.agent.act(task)) {
            is Agent.Result.Done -> reply(chat, r.text, Mood.HAPPY)
            is Agent.Result.Question -> { waiting = chat to "$task\nVocê perguntou: ${r.text}"; reply(chat, r.text, Mood.CALLING) }
            is Agent.Result.Failed -> fail(chat, r.text)
        }
        // O balão saiu da frente durante a tarefa; o resultado aparece ao lado do mascote.
        soul.tip(chat.messages.last().text, known = true)
    }

    private suspend fun screen(chat: Chat, host: Host?, picture: Boolean, then: suspend (Screen, String?) -> Unit) {
        val service = ScreenService.instance ?: return fail(chat, "Ligue o “ler a tela” em Conexão, no app do Claudinho.")
        if (host == null) return fail(chat, "Para eu ver a tela, me chame pelo mascote em cima do outro app.")
        val (s, image) = host.away {
            val s = service.read()
            s to if (picture && s != null && !s.sensitive) service.screenshotFile() else null
        }
        when {
            s == null -> fail(chat, "Não achei nada na tela.")
            s.sensitive -> fail(chat, "Esse app é sensível, então eu não olho.")
            else -> then(s, image)
        }
    }

    private fun save(chat: Chat, item: Saved) {
        runCatching { Core.store.add(item) }
            .onSuccess { reply(chat, if (item.app.isEmpty()) "Anotado!" else "Salvei a tela!", Mood.HAPPY) }
            .onFailure { fail(chat, "Não consegui salvar: ${it.message}") }
    }

    private fun reply(chat: Chat, text: String, mood: Mood) {
        Core.chats.add(chat, Msg(false, text))
        soul.flash(mood)
        Voice.say(text)
    }

    private fun fail(chat: Chat, text: String) {
        Core.chats.add(chat, Msg(false, text)).failed = true
        soul.flash(Mood.CONFUSED, 5_000)
    }
}
