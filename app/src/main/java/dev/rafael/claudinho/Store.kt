package dev.rafael.claudinho

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom

data class Saved(val time: Long, val said: String, val screenText: String, val app: String, val image: String?)

/** Tudo fica no armazenamento privado do app. */
class Store(private val context: Context) {
    private val file = File(context.filesDir, "salvos.json")
    private val prefs = context.getSharedPreferences("claudinho", Context.MODE_PRIVATE)

    val token: String
        get() = prefs.getString("token", null) ?: ByteArray(18)
            .also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
            .also { prefs.edit().putString("token", it).apply() }

    fun all(): List<Saved> = synchronized(lock) { load() }

    private fun load(): List<Saved> {
        if (!file.exists()) return emptyList()
        val a = runCatching { JSONArray(file.readText()) }.getOrElse {
            file.renameTo(File(context.filesDir, "salvos-corrompido.json"))
            return emptyList()
        }
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            Saved(it.getLong("t"), it.optString("said"), it.optString("text"), it.optString("app"),
                it.optString("img").ifEmpty { null })
        }
    }

    fun add(s: Saved) = synchronized(lock) { write(all() + s) }

    fun delete(s: Saved) = synchronized(lock) {
        s.image?.let { File(it).delete() }
        write(all().filterNot { it.time == s.time })
    }

    private fun write(list: List<Saved>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("t", it.time).put("said", it.said).put("text", it.screenText)
                .put("app", it.app).put("img", it.image ?: ""))
        }
        val tmp = File(file.path + ".tmp")
        tmp.writeText(a.toString())
        check(tmp.renameTo(file)) { "não consegui gravar" }
    }

    /** Só o que tem a ver com a pergunta, mais os últimos. */
    fun relevant(question: String): List<Saved> {
        val words = plain(question).split(Regex("\\W+")).filter { it.length > 3 }
        val all = all()
        val hits = all.filter { s -> val t = plain(s.said + " " + s.screenText); words.any { it in t } }
        return (hits.takeLast(5) + all.takeLast(5)).distinctBy { it.time }.sortedBy { it.time }
    }

    private companion object { val lock = Any() }
}
