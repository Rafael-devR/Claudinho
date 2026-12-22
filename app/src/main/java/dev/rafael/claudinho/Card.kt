package dev.rafael.claudinho

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Estado que o serviço altera e o card desenha. */
class CardState {
    var mood by mutableStateOf(Mood.IDLE)
    var listening by mutableStateOf(false)
    var level by mutableFloatStateOf(0f)
    var said by mutableStateOf("")
    var reply by mutableStateOf("")
    val visible = MutableTransitionState(false)
}

private val Ink = Color(0xFF0B0B0B)
private val Dim = Color(0xFFA8A8A8)
private val mono = TextStyle(fontFamily = FontFamily.Monospace, color = Color.White, fontSize = 15.sp)

@Composable
fun Card(state: CardState, onMic: () -> Unit, onSend: (String) -> Unit, onClose: () -> Unit, onHide: () -> Unit) {
    val soft = spring<androidx.compose.ui.unit.IntOffset>(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)
    AnimatedVisibility(
        visibleState = state.visible,
        enter = slideInVertically(soft) { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(10.dp)
                .background(Ink, RoundedCornerShape(24.dp))
                .border(1.dp, Color(0xFF333333), RoundedCornerShape(24.dp))
                .animateContentSize(spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow))
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Link("esconder", onHide)
                Link("fechar", onClose)
            }
            // O card cresce quando o microfone abre.
            val w by animateDpAsState(if (state.listening) 144.dp else 80.dp, spring(Spring.DampingRatioMediumBouncy), label = "w")
            Face(state.mood, Modifier.size(w, w * 0.75f))
            AnimatedContent(state.said, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "said") {
                if (it.isNotEmpty()) Text("> $it", style = mono.copy(color = Dim))
            }
            AnimatedVisibility(state.listening, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Wave(state.level)
                    Text("> ouvindo_", style = mono.copy(color = Dim, fontSize = 12.sp))
                }
            }
            if (state.reply.isNotEmpty()) {
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    Text(state.reply, style = mono)
                }
            }
            Input(onSend, onMic, state.listening)
        }
    }
}

@Composable
private fun Link(label: String, onClick: () -> Unit) {
    Box(Modifier.height(44.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text("[$label]", style = mono.copy(color = Dim, fontSize = 12.sp))
    }
}

@Composable
private fun Wave(level: Float) {
    Row(Modifier.height(44.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        val shape = listOf(0.3f, 0.6f, 1f, 0.5f, 0.9f, 0.7f, 1f, 0.5f, 0.3f)
        shape.forEach { k ->
            val h by animateDpAsState((6 + 36 * k * level).dp, spring(stiffness = Spring.StiffnessMedium), label = "bar")
            Box(Modifier.width(7.dp).height(h).background(Color.White))
        }
    }
}

@Composable
private fun Input(onSend: (String) -> Unit, onMic: () -> Unit, listening: Boolean) {
    var text by remember { mutableStateOf("") }
    fun send() { if (text.isNotBlank()) { onSend(text.trim()); text = "" } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f).border(1.dp, Color(0xFF444444), RoundedCornerShape(10.dp)).padding(12.dp)) {
            if (text.isEmpty()) Text("escreve aqui…", style = mono.copy(color = Dim))
            BasicTextField(
                text, { text = it }, Modifier.fillMaxWidth(), textStyle = mono,
                cursorBrush = SolidColor(Color.White), singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
            )
        }
        Box(
            Modifier.size(48.dp).background(Color.White, RoundedCornerShape(12.dp))
                .clickable { if (text.isBlank()) onMic() else send() },
            contentAlignment = Alignment.Center,
        ) {
            Text(if (listening) "■" else if (text.isBlank()) "mic" else "ok", style = mono.copy(color = Color.Black))
        }
    }
}
