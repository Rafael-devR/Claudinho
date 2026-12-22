package dev.rafael.claudinho

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Fala com o servidor no Termux (127.0.0.1), que chama o Claude Code. Rode fora da thread principal. */
object Brain {
    fun ask(token: String, question: String, memories: List<Saved>, screen: String?): String {
        val date = SimpleDateFormat("dd/MM HH:mm", Locale.ROOT)
        val notes = JSONArray()
        memories.forEach {
            notes.put("${date.format(Date(it.time))} | ${it.said} | ${it.screenText.take(400)}")
        }
        val body = JSONObject().put("question", question).put("notes", notes).put("screen", screen ?: "")
        return try {
            val c = URL("http://127.0.0.1:8765/ask").openConnection() as HttpURLConnection
            c.connectTimeout = 3_000
            c.readTimeout = 100_000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val ok = c.responseCode == 200
            val text = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            val json = JSONObject(text)
            if (ok) json.getString("answer") else "erro: " + json.optString("error", "${c.responseCode}")
        } catch (e: java.net.ConnectException) {
            "meu cérebro tá desligado. abre o Termux e roda o servidor."
        } catch (e: Exception) {
            "não consegui pensar: ${e.message}"
        }
    }
}
