package dev.rafael.claudinho

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Message(msg: Msg) {
    val t = LocalTones.current
    // Só mensagem nova entra com animação; ao abrir uma conversa antiga ela já está no lugar.
    val enter = remember { Animatable(if (System.currentTimeMillis() - msg.time < 600) 0f else 1f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(0.8f, 380f)) }
    Box(Modifier.fillMaxWidth().graphicsLayer { alpha = enter.value.coerceIn(0f, 1f); translationY = (1 - enter.value) * 28.dp.toPx() }) {
        if (msg.mine) {
            Text(
                msg.text, style = Body15.copy(fontSize = 16.sp),
                modifier = Modifier.align(Alignment.CenterEnd).padding(start = 48.dp).background(t.soft, RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)).padding(horizontal = 16.dp, vertical = 11.dp),
            )
        } else SelectionContainer { Rich(msg.text, if (msg.failed) t.error else t.ink) }
    }
}

/** Markdown básico: títulos, listas, negrito, itálico e código. */
@Composable
fun Rich(text: String, color: Color = LocalTones.current.ink) {
    val t = LocalTones.current
    val style = Body15.copy(fontFamily = Serif, fontSize = 17.sp, lineHeight = 26.sp, color = color)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        blocks(text).forEach { b ->
            when (b) {
                is Block.Code -> Text(
                    b.text, style = Small.copy(fontFamily = FontFamily.Monospace, color = t.ink), softWrap = false,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(t.soft).horizontalScroll(rememberScrollState()).padding(12.dp),
                )
                is Block.Title -> Text(inline(b.text, t.soft), style = style.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold))
                is Block.Item -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Text(b.mark, style = style); Text(inline(b.text, t.soft), style = style) }
                is Block.Plain -> Text(inline(b.text, t.soft), style = style)
            }
        }
    }
}

sealed interface Block {
    data class Plain(val text: String) : Block
    data class Title(val text: String) : Block
    data class Item(val mark: String, val text: String) : Block
    data class Code(val text: String) : Block
}

fun blocks(text: String): List<Block> {
    val out = mutableListOf<Block>()
    val plain = mutableListOf<String>()
    var code: MutableList<String>? = null
    fun flush() { if (plain.isNotEmpty()) out += Block.Plain(plain.joinToString("\n")); plain.clear() }
    for (line in text.lines()) {
        val open = code
        val s = line.trim()
        when {
            s.startsWith("```") -> if (open == null) { flush(); code = mutableListOf() } else { out += Block.Code(open.joinToString("\n")); code = null }
            open != null -> open += line
            s.isEmpty() -> flush()
            Regex("^#{1,6} ").containsMatchIn(s) -> { flush(); out += Block.Title(s.trimStart('#').trim()) }
            Regex("^[-*•] ").containsMatchIn(s) -> { flush(); out += Block.Item("•", s.drop(2).trim()) }
            Regex("^\\d{1,2}[.)] ").containsMatchIn(s) -> { flush(); out += Block.Item(s.substringBefore(' '), s.substringAfter(' ')) }
            else -> plain += line
        }
    }
    flush()
    code?.let { out += Block.Code(it.joinToString("\n")) } // ainda chegando
    return out
}

private val marks = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`|(?<![*\\w])\\*([^*\\s][^*]*)\\*(?![*\\w])")

private fun inline(text: String, codeFill: Color): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (m in marks.findAll(text)) {
        append(text, at, m.range.first)
        val (bold, code, italic) = m.destructured
        when {
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
            code.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, background = codeFill)) { append(code) }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic) }
        }
        at = m.range.last + 1
    }
    append(text, at, text.length)
}

/** Mascote pequeno ao lado do que ele está fazendo, enquanto a resposta não vem. */
@Composable
fun Busy(state: MascotState) {
    val soul = Core.soul
    val waiting = soul.acting || soul.phase == Soul.Phase.THINKING || soul.phase == Soul.Phase.PROCESSING
    AnimatedVisibility(waiting, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Mascot(state, soul.mood, Core.settings.look, Modifier.size(64.dp))
            val label = (soul.speech as? Speech.Doing)?.text ?: soul.mood.label.replaceFirstChar { it.uppercase() } + "…"
            AnimatedContent(label, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "busy") {
                Text(it, style = Body15.copy(fontFamily = Serif), color = LocalTones.current.dim)
            }
        }
    }
}

/** Barras da voz: cada uma responde ao volume com seu próprio peso. */
@Composable
private fun Wave() {
    val t = LocalTones.current
    Row(Modifier.fillMaxWidth().height(40.dp), Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        for (i in 0 until 21) {
            val weight = 1f - kotlin.math.abs(i - 10) / 13f
            val h by animateFloatAsState(0.12f + Core.soul.level * weight * (0.55f + 0.45f * ((i * 37) % 10) / 10f), spring(0.45f, Spring.StiffnessMedium - i * 40f), label = "bar")
            Box(Modifier.width(4.dp).fillMaxHeight(h.coerceIn(0.1f, 1f)).background(t.accent, RoundedCornerShape(2.dp)))
        }
    }
}

/** Caixa de escrever, falar e mandar executar. */
@Composable
fun Composer(host: Host?, modifier: Modifier = Modifier) {
    val t = LocalTones.current
    val soul = Core.soul
    val talk = Core.talk
    var text by remember { mutableStateOf("") }
    var act by remember { mutableStateOf(false) }
    fun send(s: String) { talk.send(s, host, act); text = "" }
    Column(
        modifier.fillMaxWidth().border(1.dp, t.line, RoundedCornerShape(26.dp)).background(t.surface, RoundedCornerShape(26.dp))
            .padding(start = 8.dp, end = 6.dp, top = 12.dp, bottom = 4.dp),
    ) {
        if (Voice.problem.isNotEmpty()) Text(Voice.problem, style = Small, color = t.error, modifier = Modifier.padding(horizontal = 10.dp))
        AnimatedVisibility(soul.listening, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column {
                Wave()
                Text(Voice.heard.ifEmpty { "Ouvindo…" }, style = Body15, color = t.dim, modifier = Modifier.padding(horizontal = 10.dp))
            }
        }
        if (!soul.listening) {
            val hint = if (act) "O que eu faço no celular?" else "Converse com o Claudinho"
            BasicTextField(
                text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 10.dp).semantics { contentDescription = hint },
                textStyle = Body15.copy(fontSize = 16.sp, color = t.ink), cursorBrush = SolidColor(t.accent), maxLines = 6,
                decorationBox = { field -> Box { if (text.isEmpty()) Text(hint, style = Body15.copy(fontSize = 16.sp), color = t.dim); field() } },
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip(if (act) "Executar" else "Conversar", { act = !act }, on = act, icon = if (act) Icons.Hand else Icons.Face)
            Spacer(Modifier.weight(1f))
            RoundButton(if (soul.listening) Icons.Stop else Icons.Mic, if (soul.listening) "Parar de ouvir" else "Falar", { Voice.toggle(::send) },
                tint = if (soul.listening) t.accent else t.dim, enabled = !talk.busy)
            AnimatedVisibility(talk.busy || text.isNotBlank(), enter = scaleIn(spring(0.5f, 600f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
                RoundButton(if (talk.busy) Icons.Stop else Icons.Up, if (talk.busy) "Parar" else "Enviar",
                    { if (talk.busy) talk.stop() else send(text) }, fill = t.accent, tint = t.onAccent, size = 38.dp)
            }
        }
    }
}
