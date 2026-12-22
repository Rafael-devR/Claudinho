package dev.rafael.claudinho

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalTime

enum class Place(val title: String, val icon: ImageVector) {
    CHAT("Conversa", Icons.New), MASCOT("Mascote", Icons.Face), AGENT("Agente", Icons.Eye),
    SAVED("Salvos", Icons.Bookmark), CONNECT("Conexão", Icons.Link),
}

@Composable
fun Home(doors: Doors, destination: Place?, onArrived: () -> Unit) {
    val t = LocalTones.current
    var place by rememberSaveable { mutableStateOf(Place.CHAT) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val mascot = remember { MascotState(Core.gestures) }
    LaunchedEffect(destination) { destination?.let { place = it; onArrived() } }
    fun menu() { focus.clearFocus(); scope.launch { drawer.open() } }
    BackHandler(place != Place.CHAT) { place = Place.CHAT }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(Modifier.width(310.dp), drawerContainerColor = t.paper, drawerContentColor = t.ink) {
                Menu(place, onPlace = { place = it; scope.launch { drawer.close() } }, onChat = { Core.talk.stop(); Core.chats.open(it); place = Place.CHAT; scope.launch { drawer.close() } })
            }
        },
    ) {
        AnimatedContent(
            place, Modifier.fillMaxSize().background(t.paper),
            transitionSpec = {
                val way = if (targetState.ordinal > initialState.ordinal) 1 else -1
                val glide = spring(0.9f, 420f, IntOffset(1, 1))
                (slideInHorizontally(glide) { it / 5 * way } + fadeIn()) togetherWith (slideOutHorizontally(glide) { -it / 8 * way } + fadeOut())
            }, label = "place",
        ) { at ->
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Icons.Menu, "Menu", ::menu)
                    Text(
                        if (at == Place.CHAT) Core.chats.current.takeIf { it.messages.isNotEmpty() }?.title.orEmpty() else at.title,
                        Modifier.weight(1f).padding(horizontal = 8.dp), style = Body15.copy(fontWeight = FontWeight.Medium, fontSize = 16.sp),
                        textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (at == Place.CHAT) RoundButton(Icons.New, "Nova conversa", { Core.talk.stop(); Core.chats.fresh() }) else Spacer(Modifier.size(48.dp))
                }
                when (at) {
                    Place.CHAT -> ChatScreen(mascot, doors) { place = Place.CONNECT }
                    Place.MASCOT -> Page { MascotScreen(mascot, doors) }
                    Place.AGENT -> Page { AgentScreen(doors) { place = Place.CONNECT } }
                    Place.SAVED -> SavedScreen()
                    Place.CONNECT -> Page { ConnectScreen(doors) }
                }
            }
        }
    }
}

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp), Arrangement.spacedBy(20.dp), content = content)
}

@Composable
private fun Menu(place: Place, onPlace: (Place) -> Unit, onChat: (Chat) -> Unit) {
    val t = LocalTones.current
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { Text("Claudinho", style = Body15.copy(fontFamily = Serif, fontSize = 26.sp, lineHeight = 32.sp), modifier = Modifier.padding(12.dp, 20.dp)) }
        items(Place.entries) { p ->
            Row(
                Modifier.fillMaxWidth().press({ if (p == Place.CHAT) { Core.talk.stop(); Core.chats.fresh() }; onPlace(p) })
                    .background(if (p == place && p != Place.CHAT) t.soft else t.paper, RoundedCornerShape(14.dp)).padding(12.dp, 13.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                Glyph(p.icon, tint = if (p == Place.CHAT) t.accent else t.ink)
                Text(if (p == Place.CHAT) "Nova conversa" else p.title, style = Body15.copy(fontWeight = FontWeight.Medium), color = if (p == Place.CHAT) t.accent else t.ink)
            }
        }
        if (Core.chats.all.isNotEmpty()) item { Text("Recentes", style = Small, color = t.dim, modifier = Modifier.padding(12.dp, 22.dp, 12.dp, 6.dp)) }
        items(Core.chats.all, key = { it.id }) { c ->
            var confirm by remember { mutableStateOf(false) }
            Row(
                Modifier.animateItem().fillMaxWidth().press({ onChat(c) })
                    .background(if (place == Place.CHAT && c === Core.chats.current) t.soft else t.paper, RoundedCornerShape(14.dp)).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(c.title, Modifier.weight(1f), style = Body15, maxLines = 1, overflow = TextOverflow.Ellipsis)
                RoundButton(Icons.Trash, if (confirm) "Toque de novo para apagar" else "Apagar conversa", {
                    if (confirm) { if (c === Core.chats.current) Core.talk.stop(); Core.chats.delete(c) } else confirm = true
                }, tint = if (confirm) t.error else t.dim)
            }
        }
    }
}

private fun greeting() = when (LocalTime.now().hour) {
    in 5..11 -> "Bom dia"; in 12..17 -> "Boa tarde"; in 18..23 -> "Boa noite"; else -> "Ainda acordado?"
}

@Composable
private fun ColumnScope.ChatScreen(mascot: MascotState, doors: Doors, onSetup: () -> Unit) {
    val t = LocalTones.current
    val chat = Core.chats.current
    LaunchedEffect(Unit) { Core.soul.wake() }
    AnimatedContent(chat, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { fadeIn() + scaleIn(spring(0.9f, 400f), 0.97f) togetherWith fadeOut() }, label = "chat") { c ->
        if (c.messages.isEmpty()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Mascot(mascot, Core.soul.mood, Core.settings.look, Modifier.size(210.dp).petting(mascot))
                Text(greeting(), style = Body15.copy(fontFamily = Serif, fontSize = 32.sp, lineHeight = 40.sp), textAlign = TextAlign.Center)
                Text("O que vamos fazer?", style = Body15.copy(fontSize = 16.sp), color = t.dim, modifier = Modifier.padding(top = 4.dp, bottom = 20.dp))
                if (!doors.ready.overlay || !doors.ready.screen) Chip("Terminar a configuração", onSetup, on = true, icon = Icons.Link)
                else Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    listOf("O que eu salvei esta semana?", "Me ajuda a escrever uma mensagem", "Quanto é 15% de 80?").forEach { Chip(it, { Core.talk.send(it, null) }) }
                }
            }
        } else {
            val list = rememberLazyListState()
            // De baixo para cima: o fim da conversa fica sempre à vista enquanto o texto cresce.
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(20.dp, 12.dp), reverseLayout = true, verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.Top)) {
                item(key = "busy") { Busy(mascot) }
                items(c.messages.asReversed(), key = { System.identityHashCode(it) }) { Message(it) }
            }
            LaunchedEffect(c.messages.size) { list.animateScrollToItem(0) }
        }
    }
    Composer(null, Modifier.padding(12.dp, 6.dp, 12.dp, 10.dp))
}

/** Tocar faz carinho: ele reage, e a rede aprende que você gostou do último gesto. */
@Composable
fun Modifier.petting(mascot: MascotState): Modifier = pointerInput(mascot) {
    detectTapGestures { mascot.body.pet(); Core.soul.wake(); Core.saveGestures() }
}
