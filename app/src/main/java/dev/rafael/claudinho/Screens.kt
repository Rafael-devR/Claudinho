package dev.rafael.claudinho

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---- mascote ----

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MascotScreen(mascot: MascotState, doors: Doors) {
    val t = LocalTones.current
    val s = Core.settings
    var mood by remember { mutableStateOf(Mood.IDLE) }
    Box(
        Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(t.soft, t.surface))), Alignment.Center,
    ) { Mascot(mascot, mood, s.look, Modifier.size(240.dp).petting(mascot)) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Mood.entries.forEach { m -> Chip(m.label.replaceFirstChar { it.uppercase() }, { mood = m }, on = mood == m) }
    }
    Group {
        Toggle("Mascote na tela", "Flutua por cima dos outros apps", s.mascotOn, Icons.Face) { s.mascotOn = it; doors.sync() }
        if (s.mascotOn && !doors.ready.overlay) Chip("Permitir aparecer sobre outros apps", doors::overlayPermission, on = true)
    }
    Group("Aparência") {
        Pick("Corpo", Shape.entries, s.shape, { it.label }) { s.shape = it }
        Text("Cor", style = Small, color = t.dim)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Tint.entries.forEach { c ->
                Box(Modifier.size(48.dp).press({ s.tint = c }).semantics { contentDescription = c.label; selected = s.tint == c }, Alignment.Center) {
                    if (s.tint == c) Box(Modifier.size(46.dp).border(2.5.dp, t.ink, CircleShape))
                    Box(Modifier.size(36.dp).background(c.color, CircleShape).border(1.dp, t.line, CircleShape))
                }
            }
        }
        Pick("Olhos", Eyes.entries, s.eyes, { it.label }) { s.eyes = it }
        Pick("Acessório", Wear.entries, s.wear, { it.label }) { s.wear = it }
    }
    Group("Na tela") {
        Dial("Tamanho", s.mascotSize, 64..160, "dp") { s.mascotSize = it }
        Dial("Opacidade parado", s.restAlpha, 30..100, "%") { s.restAlpha = it }
        Text("Até 80%, os toques em volta dele passam para o app de trás.", style = Small, color = t.dim)
        Toggle("Encostar na borda", "Ao soltar, ele desliza para o lado mais perto", s.snap) { s.snap = it }
        Toggle("Vibrar ao tocar", null, s.haptics) { s.haptics = it }
    }
    Group("Personalidade") {
        Text("Uma rede neural no próprio celular escolhe cada gesto. Quando você faz carinho, ela repete mais o que acabou de fazer; quando você o empurra para fora da tela, repete menos.", style = Small, color = t.dim)
        Text("Na tela: toque para conversar, segure para fazer carinho, arraste para mover e leve até a borda para ele só espiar.", style = Small, color = t.dim)
        var asked by remember { mutableStateOf(false) }
        Chip(if (asked) "Toque de novo para esquecer tudo" else "Esquecer o que aprendeu", { if (asked) Core.resetGestures(); asked = !asked })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Pick(title: String, options: List<T>, now: T, label: (T) -> String, onPick: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = Small, color = LocalTones.current.dim)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { Chip(label(it), { onPick(it) }, on = it == now) }
        }
    }
}

@Composable
private fun Dial(title: String, value: Int, range: IntRange, unit: String, onChange: (Int) -> Unit) {
    Column {
        Row { Text(title, Modifier.weight(1f), style = Body15.copy(fontWeight = FontWeight.Medium)); Text("$value $unit", style = Body15, color = LocalTones.current.dim) }
        Slider(value.toFloat(), { onChange(it.toInt()) }, Modifier.semantics { contentDescription = title }, valueRange = range.first.toFloat()..range.last.toFloat())
    }
}

// ---- agente ----

@Composable
fun AgentScreen(doors: Doors, onSetup: () -> Unit) {
    val t = LocalTones.current
    val s = Core.settings
    val agent = Core.agent
    var asking by remember { mutableStateOf(false) }
    fun turn(on: Boolean) { if (on && !s.agentAccepted) asking = true else { s.agentOn = on; doors.sync() } }
    Text("O agente acompanha sua tela com o Claude Code e fala quando tem algo útil.", style = Body15.copy(fontFamily = Serif, fontSize = 20.sp, lineHeight = 28.sp), modifier = Modifier.padding(horizontal = 6.dp))
    Group {
        Toggle("Agente", agent.status.replaceFirstChar { it.uppercase() }, s.agentOn, Icons.Eye, ::turn)
        if (s.agentOn && !(doors.ready.overlay && doors.ready.screen)) Chip("Terminar a configuração", onSetup, on = true, icon = Icons.Link)
        if (s.agentOn) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Fact(agent.looks.toString(), "olhadas agora")
            if (agent.usage >= 0) Fact("${(agent.usage * 100).toInt()}%", "do plano em 5 h")
        }
    }
    Group("Como ele olha") {
        Pick("No máximo uma vez a cada", listOf(10, 30, 60, 300), s.agentSeconds, { if (it < 60) "$it s" else "${it / 60} min" }) { s.agentSeconds = it }
        Text("Só envia quando a tela muda. Cada olhada gasta o limite do seu plano; ao chegar em 85% ele pausa sozinho.", style = Small, color = t.dim)
        Toggle("Enviar imagem também", "Vê fotos e gráficos, não só o texto. Gasta mais.", s.agentPicture) { s.agentPicture = it }
    }
    Group("O que ele pode fazer") {
        Toggle("Pode tocar na tela", "Peça “abre o YouTube” ou use o botão Executar. Ele confirma antes de enviar, comprar, apagar e parecidos.", s.agentActs, Icons.Hand) { s.agentActs = it }
        Toggle("Seguir o Claude Code", "O mascote imita o que o Claude Code faz no Termux e avisa quando termina. Rode uma vez: python claudinho_server.py ganchos", s.followCode) { s.followCode = it; doors.sync() }
    }
    if (agent.log.isNotEmpty()) Group("Atividade") {
        agent.log.take(20).forEach { e ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(e.time, style = Small, color = t.dim)
                Text(e.text, style = Small, color = if (e.spoke) t.ink else t.dim)
            }
        }
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false }, containerColor = t.surface,
        title = { Text("Antes de ligar", style = Body15.copy(fontFamily = Serif, fontSize = 22.sp)) },
        text = {
            Text("Enquanto estiver ligado, o texto e a imagem da sua tela vão para o Claude, pela sua conta, sempre que ela mudar. Isso inclui conversas e o nome de quem fala com você.\n\n" +
                "Campos de senha e apps de banco conhecidos ficam de fora, mas a lista não é completa. Desligue antes de abrir algo que não quer mostrar.", style = Body15)
        },
        confirmButton = { TextButton({ asking = false; s.agentAccepted = true; turn(true) }) { Text("Entendi, ligar") } },
        dismissButton = { TextButton({ asking = false }) { Text("Agora não") } },
    )
}

@Composable
private fun Fact(value: String, label: String) {
    Column { Text(value, style = Body15.copy(fontFamily = Serif, fontSize = 26.sp, lineHeight = 32.sp)); Text(label, style = Small, color = LocalTones.current.dim) }
}

// ---- salvos ----

@Composable
fun SavedScreen() {
    val t = LocalTones.current
    var all by remember { mutableStateOf<List<Saved>?>(null) }
    var search by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { all = withContext(Dispatchers.IO) { Core.store.all().reversed() } }
    val list = all ?: return
    val shown = remember(list, search) { val q = plain(search); if (q.isEmpty()) list else list.filter { q in plain(it.said + " " + it.screenText + " " + it.app) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().background(t.soft, RoundedCornerShape(18.dp)).padding(14.dp, 13.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Glyph(Icons.Search, 20.dp, t.dim)
                BasicTextField(search, { search = it }, Modifier.weight(1f).semantics { contentDescription = "Buscar nos salvos" }, singleLine = true, textStyle = Body15.copy(color = t.ink), cursorBrush = SolidColor(t.accent),
                    decorationBox = { f -> Box { if (search.isEmpty()) Text("Buscar nos salvos", style = Body15, color = t.dim); f() } })
            }
        }
        if (shown.isEmpty()) item {
            Text(if (search.isBlank()) "Nada salvo ainda. Diga “salva esse aqui” em cima de qualquer app, ou “salva: comprar cabo”." else "Nenhum salvo com “$search”.",
                style = Body15, color = t.dim, modifier = Modifier.padding(6.dp, 24.dp))
        }
        items(shown, key = { it.time }) { item ->
            Box(Modifier.animateItem()) { SavedRow(item) { scope.launch { all = withContext(Dispatchers.IO) { Core.store.delete(item); Core.store.all().reversed() } } } }
        }
    }
}

@Composable
private fun SavedRow(item: Saved, onDelete: () -> Unit) {
    val t = LocalTones.current
    var open by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val picture by produceState<ImageBitmap?>(null, item.image, open) {
        value = withContext(Dispatchers.IO) {
            item.image?.let { BitmapFactory.decodeFile(it, BitmapFactory.Options().apply { inSampleSize = if (open) 2 else 6 })?.asImageBitmap() }
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(t.surface).press({ open = !open; confirm = false }, label = if (open) "Fechar" else "Ver").animateContentSize().padding(14.dp), Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            picture?.takeIf { !open }?.let { Image(it, null, Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }
            Column(Modifier.weight(1f)) {
                Text(item.said, style = Body15.copy(fontWeight = FontWeight.Medium), maxLines = if (open) 20 else 2)
                val date = SimpleDateFormat("dd/MM HH:mm", Locale.ROOT).format(Date(item.time))
                val app = remember(item.app) { if (item.app.isEmpty()) "" else Core.appName(item.app) }
                Text(if (app.isEmpty()) date else "$date, $app", style = Small, color = t.dim)
            }
        }
        AnimatedVisibility(open) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                picture?.let { Image(it, "Print salvo", Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.FillWidth) }
                if (item.screenText.isNotEmpty()) Text(item.screenText.take(1500), style = Small, color = t.dim)
                Chip(if (confirm) "Toque de novo para apagar" else "Apagar", { if (confirm) onDelete() else confirm = true }, icon = Icons.Trash)
            }
        }
    }
}

// ---- conexão ----

@Composable
fun ConnectScreen(doors: Doors) {
    val t = LocalTones.current
    val s = Core.settings
    var link by remember { mutableStateOf("Testando…") }
    var linked by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    LaunchedEffect(round) {
        link = "Testando…"
        try {
            val o = Core.brain.health()
            linked = true
            Core.agent.readUsage(o)
            link = "Ligado, usando ${o.optString("model")}" + if (Core.agent.usage >= 0) ". ${(Core.agent.usage * 100).toInt()}% do plano usado em 5 h" else ""
        } catch (e: BrainError) { linked = false; link = e.message!! }
    }
    if (doors.message.isNotEmpty()) Text(doors.message, style = Body15, color = t.accent, modifier = Modifier.padding(horizontal = 6.dp))
    Group("No celular") {
        Step(1, "Aparecer sobre outros apps", "Para o mascote e o balão", doors.ready.overlay, doors::overlayPermission)
        Step(2, "Microfone e notificações", "Para falar com ele", doors.ready.mic, doors::micPermission)
        Step(3, "Ler a tela", "Em Acessibilidade, ligue “Claudinho (ler a tela)”", doors.ready.screen, doors::screenPermission)
        Chip("Tenho root: configurar tudo", doors::root)
    }
    Group("Claude Code") {
        Step(4, "Servidor no Termux", link, linked) { round++ }
        Text("cd Claudinho/server\npython claudinho_server.py codigo", style = Small.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.fillMaxWidth().background(t.soft, RoundedCornerShape(12.dp)).padding(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Copiar o código", doors::copyCode, icon = Icons.Copy)
            Chip("Testar de novo", { round++ })
        }
    }
    Group("Geral") {
        Toggle("Falar as respostas", "Com a voz do Android", s.speak) { s.speak = it; if (!it) Voice.hush() }
        Toggle("Ligar junto com o celular", "O microfone só funciona depois que você abre o app uma vez", s.boot) { s.boot = it }
        Pick("Tema", ThemeMode.entries, s.theme, { it.label }) { s.theme = it }
    }
}

@Composable
private fun Step(n: Int, title: String, detail: String, done: Boolean, onClick: () -> Unit) {
    val t = LocalTones.current
    Row(Modifier.fillMaxWidth().press(onClick), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(if (done) t.accent else t.soft, CircleShape), Alignment.Center) {
            if (done) Glyph(Icons.Check, 18.dp, t.onAccent) else Text("$n", style = Small.copy(fontWeight = FontWeight.Medium))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Body15.copy(fontWeight = FontWeight.Medium))
            Text(detail, style = Small, color = t.dim)
        }
    }
}
