package dev.rafael.claudinho

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class ThemeMode(val label: String) { SYSTEM("Do sistema"), LIGHT("Claro"), DARK("Escuro") }

/** Preferências: gravadas no celular e observáveis pelas telas. */
class Settings(private val prefs: SharedPreferences) {
    var mascotOn by bool("mascot", true)
    var agentOn by bool("agent", false)
    /** A pessoa leu e aceitou o que o agente envia. */
    var agentAccepted by bool("agentAccepted", false)
    var agentSeconds by int("agentSeconds", 30)
    var agentPicture by bool("agentPicture", true)
    var agentActs by bool("agentActs", false)
    var followCode by bool("followCode", true)

    var shape by enum("shape", Shape.BLOB)
    var tint by enum("tint", Tint.CLAY)
    var eyes by enum("eyes", Eyes.ROUND)
    var wear by enum("wear", Wear.SPROUT)
    var mascotSize by int("mascotSize", 96)
    var restAlpha by int("restAlpha", 75)
    var snap by bool("snap", true)
    var haptics by bool("haptics", true)

    var speak by bool("speak", false)
    var boot by bool("boot", false)
    var theme by enum("theme", ThemeMode.SYSTEM)

    val look get() = Look(shape, tint, eyes, wear)

    private fun bool(key: String, start: Boolean) = Pref(prefs.getBoolean(key, start)) { prefs.edit().putBoolean(key, it).apply() }
    private fun int(key: String, start: Int) = Pref(prefs.getInt(key, start)) { prefs.edit().putInt(key, it).apply() }
    private inline fun <reified E : Enum<E>> enum(key: String, start: E) =
        Pref(enumValues<E>().find { it.name == prefs.getString(key, null) } ?: start) { prefs.edit().putString(key, it.name).apply() }

    private class Pref<T>(start: T, private val write: (T) -> Unit) : ReadWriteProperty<Any?, T> {
        private var state by mutableStateOf(start)
        override fun getValue(thisRef: Any?, property: KProperty<*>) = state
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) { if (value != state) { state = value; write(value) } }
    }
}
