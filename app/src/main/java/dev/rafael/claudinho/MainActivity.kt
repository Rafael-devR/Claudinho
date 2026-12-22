package dev.rafael.claudinho

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val mono = TextStyle(fontFamily = FontFamily.Monospace, color = Color.White, fontSize = 14.sp)

class MainActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)
    private var message by mutableStateOf("")
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }

    override fun onResume() { super.onResume(); refresh++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        setContent {
            val tick = refresh
            val saved = remember(tick) { store.all().reversed() }
            LazyColumn(
                Modifier.fillMaxSize().background(Color(0xFF0B0B0B)).safeDrawingPadding().padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Column(Modifier.padding(vertical = 16.dp), horizontalAlignment = Alignment.Start) {
                        Face(Mood.IDLE, Modifier.size(112.dp, 84.dp))
                        Text("> claudinho_", style = mono.copy(fontSize = 28.sp))
                        if (message.isNotEmpty()) Text(message, style = mono)
                    }
                }
                item { Action("configurar tudo com root") { rootSetup() } }
                item { Action("1. aparecer sobre outros apps") { open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true) } }
                item { Action("2. microfone e notificação") { askPermissions() } }
                item { Action("3. ligar \"ler a tela\"") { open(Settings.ACTION_ACCESSIBILITY_SETTINGS, false) } }
                item { Action("4. copiar o código do Termux") { copyToken(store.token) } }
                item { Action("LIGAR o Claudinho") { start() } }
                item { Action("desligar") { stopService(Intent(this@MainActivity, OverlayService::class.java)) } }
                item { Text("salvos (${saved.size})", style = mono.copy(fontSize = 20.sp), modifier = Modifier.padding(top = 16.dp)) }
                items(saved, key = { it.time }) { item -> SavedRow(item) { store.delete(item); refresh++ } }
            }
        }
    }

    @Composable
    private fun Action(label: String, onClick: () -> Unit) {
        Box(Modifier.fillMaxWidth().border(1.dp, Color(0xFF444444)).clickable(onClick = onClick).padding(16.dp)) {
            Text(label, style = mono)
        }
    }

    @Composable
    private fun SavedRow(item: Saved, onDelete: () -> Unit) {
        var open by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().border(1.dp, Color(0xFF333333)).clickable { open = !open }.padding(12.dp)) {
            val date = SimpleDateFormat("dd/MM HH:mm", Locale.ROOT).format(Date(item.time))
            Text("$date  ${item.app.substringAfterLast('.')}", style = mono.copy(color = Color(0xFFA8A8A8)))
            Text(item.said, style = mono)
            if (open) {
                val bitmap = remember(item.image) {
                    item.image?.let { BitmapFactory.decodeFile(it, BitmapFactory.Options().apply { inSampleSize = 2 }) }
                }
                bitmap?.let { Image(it.asImageBitmap(), "print salvo", Modifier.fillMaxWidth()) }
                if (item.screenText.isNotEmpty()) Text(item.screenText.take(1500), style = mono.copy(fontSize = 12.sp))
                Text(
                    if (confirm) "[toque de novo para apagar]" else "[apagar]",
                    style = mono.copy(color = Color(0xFFFF8A80)),
                    modifier = Modifier.clickable { if (confirm) onDelete() else confirm = true }.padding(vertical = 12.dp),
                )
            }
        }
    }

    private fun open(action: String, forThisApp: Boolean) {
        val intent = Intent(action)
        if (forThisApp) intent.data = Uri.parse("package:$packageName")
        startActivity(intent)
    }

    private fun askPermissions() {
        val list = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(list.toTypedArray())
    }

    private fun copyToken(token: String) {
        val clip = ClipData.newPlainText("claudinho", token)
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        message = "código copiado. veja o README."
    }

    private fun rootSetup() {
        message = "pedindo root…"
        Thread {
            val ok = Root.setup(applicationContext)
            runOnUiThread {
                message = if (ok) "root: tudo configurado. agora é só ligar." else "o root não funcionou. use os passos 1 a 3."
                refresh++
            }
        }.start()
    }

    private fun start() {
        if (!Settings.canDrawOverlays(this)) { message = "falta o passo 1."; return }
        // Reinicia para pegar a permissão de microfone, se acabou de ser dada.
        stopService(Intent(this, OverlayService::class.java))
        window.decorView.postDelayed({
            if (!isFinishing) startForegroundService(Intent(this, OverlayService::class.java))
        }, 300)
        message = "ligado!"
    }
}
