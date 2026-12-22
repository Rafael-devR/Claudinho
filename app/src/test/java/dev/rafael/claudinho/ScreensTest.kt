package dev.rafael.claudinho

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Random

/** Desenha tudo de verdade e guarda as imagens em app/build/previews. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h850dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    private val doors = object : Doors {
        override val ready = Ready(true, true, false)
        override val message = ""
        override fun overlayPermission() {}
        override fun micPermission() {}
        override fun screenPermission() {}
        override fun root() {}
        override fun copyCode() {}
        override fun sync() {}
    }

    @Before fun clock() { rule.mainClock.autoAdvance = false }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        lateinit var view: View
        rule.setContent { view = LocalView.current; ClaudinhoTheme(content) }
        rule.mainClock.advanceTimeBy(1_500)
        val out = File("build/previews").apply { mkdirs() }
        rule.runOnUiThread {
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            File(out, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun posed(mood: Mood, gesture: Gesture? = null, seconds: Float = 1.6f) = MascotState(Core.gestures).apply {
        val steps = (seconds * 60).toInt()
        repeat(steps) { if (gesture != null && it == steps - 40) body.play(gesture); body.step(1 / 60f, mood, 14f) }
    }

    @OptIn(ExperimentalLayoutApi::class)
    private fun sheet(name: String, cells: List<Triple<String, MascotState, Look>>) = shoot(name) {
        FlowRow(Modifier.fillMaxSize()) {
            cells.forEachIndexed { i, (label, state, look) ->
                Column(Modifier.background(if (i / 3 % 2 == 0) Color.White else Color(0xFF20242C)).width(132.dp)) {
                    Mascot(state, Mood.IDLE, look, Modifier.size(132.dp), active = false)
                    Text(label, style = Small, color = Color.Gray)
                }
            }
        }
    }

    @Test fun humores() = sheet("humores", Mood.entries.map { Triple(it.label, posed(it), Look(wear = Wear.SPROUT)) })
    @Test fun gestos() = sheet("gestos", Gesture.entries.drop(1).map { Triple(it.name, posed(Mood.IDLE, it), Look()) })
    @Test fun corpos() = sheet("corpos", Shape.entries.mapIndexed { i, s -> Triple(s.label, posed(Mood.IDLE), Look(s, Tint.entries[i], Eyes.entries[i % 3])) } +
        Wear.entries.drop(1).mapIndexed { i, w -> Triple(w.label, posed(Mood.IDLE), Look(Shape.entries[i % 5], Tint.entries[8 - i], Eyes.BIG, w)) } +
        Triple("carinho", posed(Mood.IDLE).apply { body.pet(); repeat(35) { body.step(1 / 60f, Mood.IDLE, 14f) } }, Look(Shape.CAT, Tint.ROSE)))

    private fun home(name: String, place: Place, theme: ThemeMode) { Core.settings.theme = theme; shoot(name) { Home(doors, place) {} } }
    private fun talk() {
        Core.chats.fresh()
        val c = Core.chats.current
        Core.chats.add(c, Msg(true, "Como eu desentupo a pia sem produto?", 1))
        Core.chats.add(c, Msg(false, "Dá para resolver com o que você tem em casa:\n\n1. Tire a água parada.\n2. Jogue **meia xícara de bicarbonato** no ralo.\n3. Depois, meia xícara de vinagre.\n\nEspere 15 minutos e use `água quente`.", 2))
    }

    @Test fun inicio() = home("inicio", Place.CHAT, ThemeMode.LIGHT)
    @Test fun inicioEscuro() = home("inicio-escuro", Place.CHAT, ThemeMode.DARK)
    @Test fun conversa() { talk(); home("conversa", Place.CHAT, ThemeMode.LIGHT) }
    @Test fun mascote() = home("mascote", Place.MASCOT, ThemeMode.LIGHT)
    @Test fun agente() = home("agente", Place.AGENT, ThemeMode.DARK)
    @Test fun conexao() = home("conexao", Place.CONNECT, ThemeMode.LIGHT)
    @Test fun salvos() { Core.store.add(Saved(1, "comprar cabo usb", "", "", null)); home("salvos", Place.SAVED, ThemeMode.LIGHT) }

    @Test fun balao() {
        talk()
        Core.settings.theme = ThemeMode.LIGHT
        shoot("balao") {
            Column(Modifier.background(Color(0xFF7C93A8)).fillMaxSize(), Arrangement.Bottom) {
                SpeechBubble(Speech.Tip("Esse link imita o dos Correios, mas o endereço é outro. Melhor não abrir.")) {}
                Card(MutableTransitionState(true), MascotState(Core.gestures), object : Host { override suspend fun <T> away(block: suspend () -> T) = block() }, {}, {}, {})
            }
        }
    }
}
