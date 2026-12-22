package dev.rafael.claudinho

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** O que falta para tudo funcionar. Relido sempre que o app volta para a frente. */
data class Ready(val overlay: Boolean = false, val mic: Boolean = false, val screen: Boolean = false)

/** O que as telas pedem para a Activity fazer. */
interface Doors {
    val ready: Ready
    val message: String
    fun overlayPermission()
    fun micPermission()
    fun screenPermission()
    fun root()
    fun copyCode()
    /** Liga ou desliga o serviço conforme os ajustes. */
    fun sync()
}

class MainActivity : ComponentActivity(), Doors {
    override var ready by mutableStateOf(Ready())
    override var message by mutableStateOf("")
    private var destination by mutableStateOf<Place?>(null)
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { check(); sync() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arrive(intent)
        setContent {
            val dark = when (Core.settings.theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val bars = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(bars, bars)
            }
            ClaudinhoTheme { Home(this, destination) { destination = null } }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); arrive(intent) }

    private fun arrive(intent: Intent) {
        intent.getStringExtra(PLACE)?.let { name -> destination = Place.entries.find { it.name == name } }
    }

    override fun onResume() { super.onResume(); check(); sync() }

    override fun onPause() { super.onPause(); if (Core.soul.listening) Voice.cancel() }

    private fun check() {
        ready = Ready(
            SystemSettings.canDrawOverlays(this),
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
            ScreenService.instance != null,
        )
    }

    override fun sync() = OverlayService.sync(this)

    override fun overlayPermission() = open(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION, true)
    override fun screenPermission() = open(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS, false)

    override fun micPermission() {
        val list = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) list += Manifest.permission.POST_NOTIFICATIONS
        permissions.launch(list.toTypedArray())
    }

    private fun open(action: String, forThisApp: Boolean) {
        val intent = Intent(action)
        if (forThisApp) intent.data = Uri.parse("package:$packageName")
        runCatching { startActivity(intent) }.onFailure { message = "Este celular não abriu essa tela de ajustes." }
    }

    override fun copyCode() {
        val clip = ClipData.newPlainText("claudinho", Core.store.token)
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        message = "Código copiado. No Termux: python claudinho_server.py codigo"
    }

    override fun root() {
        message = "Pedindo root…"
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { Root.setup(applicationContext) }
            message = if (ok) "Tudo configurado com root." else "O root não funcionou. Use os passos abaixo."
            kotlinx.coroutines.delay(800) // o Android leva um instante para ligar o serviço de tela
            check(); sync()
        }
    }

    companion object { const val PLACE = "place" }
}
