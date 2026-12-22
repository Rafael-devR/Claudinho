package dev.rafael.claudinho

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Balão de conversa que sobe por cima dos outros apps. */
@Composable
fun Card(visible: MutableTransitionState<Boolean>, mascot: MascotState, host: Host, onClose: () -> Unit, onExpand: () -> Unit, onAgent: () -> Unit) {
    val t = LocalTones.current
    AnimatedVisibility(
        visible,
        enter = slideInVertically(spring(0.78f, 380f, IntOffset(1, 1))) { it } + fadeIn(),
        exit = slideOutVertically(tween(260)) { it } + fadeOut(tween(220)),
    ) {
        val shape = RoundedCornerShape(30.dp)
        Column(
            Modifier.fillMaxWidth().padding(10.dp).shadow(10.dp, shape).background(t.paper, shape).border(1.dp, t.line, shape)
                .animateContentSize(spring(0.85f, 420f)).padding(12.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mascot(mascot, Core.soul.mood, Core.settings.look, Modifier.size(84.dp))
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text("Claudinho", style = Body15.copy(fontFamily = Serif, fontSize = 20.sp))
                    Text(Core.soul.mood.label, style = Small, color = t.dim)
                }
                RoundButton(Icons.Expand, "Abrir o app", onExpand, tint = t.dim)
                RoundButton(Icons.Hide, "Fechar", onClose, tint = t.dim)
            }
            val last = Core.chats.current.messages.takeLast(2)
            if (last.isNotEmpty()) {
                val scroll = rememberScrollState()
                val size = last.last().text.length
                LaunchedEffect(size) { scroll.animateScrollTo(scroll.maxValue) }
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(scroll).padding(horizontal = 6.dp), Arrangement.spacedBy(12.dp)) {
                    last.forEach { key(it) { Message(it) } }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Chip("Agente", onAgent, on = Core.settings.agentOn, icon = Icons.Eye)
                Chip("Olhar a tela", { Core.talk.send("olha minha tela e me ajuda", host) }, icon = Icons.Search)
                Chip("Salvar a tela", { Core.talk.send("salva esse aqui", host) }, icon = Icons.Bookmark)
                Chip("Nova conversa", { Core.talk.stop(); Core.chats.fresh() }, icon = Icons.New)
            }
            Composer(host)
        }
    }
}

/** Balãozinho ao lado do mascote: dica, passo do agente ou pedido de permissão. */
@Composable
fun SpeechBubble(speech: Speech, onOpen: (Speech.Tip) -> Unit) {
    val t = LocalTones.current
    val shown = remember { MutableTransitionState(false) }.apply { targetState = true }
    AnimatedVisibility(shown, enter = scaleIn(spring(0.62f, 480f), 0.6f, TransformOrigin(0.5f, 1f)) + fadeIn(), exit = fadeOut()) {
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier.padding(8.dp).widthIn(max = 280.dp).shadow(6.dp, shape).background(t.paper, shape).border(1.dp, t.line, shape)
                .animateContentSize(spring(0.8f, 500f)).padding(14.dp),
            Arrangement.spacedBy(10.dp),
        ) {
            when (speech) {
                is Speech.Tip -> Row(Modifier.press({ onOpen(speech) }, label = "Conversar sobre isso")) { Text(speech.text, style = Body15) }
                is Speech.Doing -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(speech.text, style = Small, modifier = Modifier.weight(1f, false))
                    Chip("Parar", { Core.talk.stop() }, icon = Icons.Stop)
                }
                is Speech.Confirm -> {
                    Text(speech.text, style = Body15)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BigButton("Pode", { speech.answer.complete(true) })
                        BigButton("Não", { speech.answer.complete(false) }, main = false)
                    }
                }
            }
        }
    }
}
