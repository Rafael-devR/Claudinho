package dev.rafael.claudinho

import android.os.Handler
import android.os.Looper
import android.util.Base64
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Falha já escrita para a pessoa ler. */
class BrainError(message: String, val code: Int = 0) : Exception(message)

class Request(
    val question: String = "", val notes: List<String> = emptyList(), val history: List<String> = emptyList(),
    val recent: List<String> = emptyList(), val screen: String = "", val image: ByteArray? = null, val short: Boolean = false,
) {
    fun json(): String = JSONObject().put("question", question).put("notes", JSONArray(notes)).put("history", JSONArray(history))
        .put("recent", JSONArray(recent)).put("screen", screen).put("short", short)
        .apply { image?.let { put("image", Base64.encodeToString(it, Base64.NO_WRAP)) } }.toString()
}

/** Fala com o servidor no próprio celular (127.0.0.1), que chama o Claude Code. Cancelar a corrotina corta o pedido. */
class Brain(private val token: () -> String, private val base: String = "http://127.0.0.1:8765") {
    private val pool = Executors.newCachedThreadPool()
    private val main = Handler(Looper.getMainLooper())

    suspend fun health(): JSONObject = json("/health", null, 5_000)
    suspend fun look(r: Request): JSONObject = json("/look", r, 75_000)
    suspend fun step(r: Request): JSONObject = json("/step", r, 75_000)
    suspend fun events(since: Int): JSONObject = json("/events?since=$since", null, 35_000)

    /** Conversa: [onText] recebe os pedaços na thread principal; devolve o texto completo. */
    suspend fun chat(r: Request, onText: (String) -> Unit): String = call("/chat", r, 30_000) { c ->
        var full: String? = null
        c.inputStream.bufferedReader().useLines { lines ->
            for (line in lines) {
                val o = JSONObject(line)
                when (o.optString("type")) {
                    "text" -> o.getString("value").let { piece -> main.post { onText(piece) } }
                    "error" -> throw BrainError(o.optString("value").ifEmpty { "não consegui pensar" })
                    "done" -> full = o.getString("value")
                }
            }
        }
        full ?: throw BrainError("a resposta foi cortada no meio")
    }

    private suspend fun json(path: String, r: Request?, timeout: Int) =
        call(path, r, timeout) { JSONObject(it.inputStream.bufferedReader().readText()) }

    private suspend fun <T> call(path: String, r: Request?, timeout: Int, read: (HttpURLConnection) -> T): T =
        suspendCancellableCoroutine { cont ->
            val c = URL(base + path).openConnection() as HttpURLConnection
            cont.invokeOnCancellation { pool.execute { c.disconnect() } }
            pool.execute {
                val result = runCatching {
                    c.connectTimeout = 3_000
                    c.readTimeout = timeout
                    c.setRequestProperty("Authorization", "Bearer ${token()}")
                    if (r != null) {
                        val body = r.json().toByteArray()
                        c.requestMethod = "POST"
                        c.doOutput = true
                        c.setFixedLengthStreamingMode(body.size)
                        c.setRequestProperty("Content-Type", "application/json")
                        c.outputStream.use { it.write(body) }
                    }
                    if (c.responseCode != 200) {
                        val said = runCatching { JSONObject(c.errorStream.bufferedReader().readText()).getString("error") }.getOrNull()
                        throw BrainError(when (c.responseCode) {
                            401 -> "O código não bate. Rode de novo no Termux: python claudinho_server.py codigo"
                            400, 404 -> "O servidor no Termux é antigo. Atualize a pasta server/ e rode de novo."
                            else -> said ?: "erro ${c.responseCode}"
                        }, c.responseCode)
                    }
                    read(c)
                }.recoverCatching { e ->
                    throw when (e) {
                        is BrainError -> e
                        is java.net.ConnectException -> BrainError("Meu cérebro está desligado. Abra o Termux e rode o servidor.", -1)
                        is java.net.SocketTimeoutException -> BrainError("Demorou demais para responder.")
                        else -> BrainError("Não consegui pensar: ${e.message}")
                    }
                }
                c.disconnect()
                if (cont.isActive) result.fold({ cont.resume(it) }, { cont.resumeWithException(it) })
            }
        }
}
