package dev.rafael.claudinho

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

class Msg(val mine: Boolean, text: String, val time: Long = System.currentTimeMillis()) {
    var text by mutableStateOf(text)
    var failed by mutableStateOf(false)
}

class Chat(val id: Long, val messages: MutableList<Msg> = mutableStateListOf()) {
    val title get() = messages.firstOrNull { it.mine }?.text?.lineSequence()?.first()?.take(60) ?: "Nova conversa"
    val time get() = messages.lastOrNull()?.time ?: id
}

/** Conversas, da mais nova para a mais antiga. Use na thread principal; a gravação sai dela. */
class Chats(private val file: File) {
    private val disk = Executors.newSingleThreadExecutor()
    val all = mutableStateListOf<Chat>()
    var current by mutableStateOf(Chat(System.currentTimeMillis()))
        private set

    init {
        runCatching {
            if (file.exists()) {
                val a = JSONArray(file.readText())
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    val m = o.getJSONArray("m")
                    all += Chat(o.getLong("id"), mutableStateListOf<Msg>().apply {
                        for (j in 0 until m.length()) m.getJSONObject(j).let { add(Msg(it.getBoolean("me"), it.getString("x"), it.getLong("t"))) }
                    })
                }
            }
        }.onFailure { file.renameTo(File(file.path + ".corrompido")); all.clear() }
        // Continua a conversa se ela é recente.
        all.firstOrNull()?.takeIf { System.currentTimeMillis() - it.time < 30 * 60_000 }?.let { current = it }
    }

    fun open(chat: Chat) { current = chat }
    fun fresh() { if (current.messages.isNotEmpty()) current = Chat(System.currentTimeMillis()) }

    fun add(chat: Chat, msg: Msg): Msg {
        chat.messages += msg
        all.remove(chat)
        all.add(0, chat)
        while (all.size > 100) all.removeAt(all.lastIndex)
        return msg
    }

    fun delete(chat: Chat) {
        all.remove(chat)
        if (current === chat) current = Chat(System.currentTimeMillis())
        save()
    }

    fun save() {
        val a = JSONArray()
        all.forEach { c ->
            val m = JSONArray()
            c.messages.takeLast(200).forEach { m.put(JSONObject().put("me", it.mine).put("x", it.text).put("t", it.time)) }
            a.put(JSONObject().put("id", c.id).put("m", m))
        }
        val text = a.toString()
        disk.execute {
            runCatching {
                val tmp = File(file.path + ".tmp")
                tmp.writeText(text)
                tmp.renameTo(file)
            }
        }
    }
}
