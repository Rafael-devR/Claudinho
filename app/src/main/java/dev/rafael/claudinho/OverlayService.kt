package dev.rafael.claudinho

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var store: Store
    private val owner = OverlayOwner()
    private val main = Handler(Looper.getMainLooper())
    private val card = CardState()

    private var bubble: View? = null
    private var panel: View? = null
    private var recognizer: SpeechRecognizer? = null
    private var docked by mutableStateOf(false)
    private var dockedLeft by mutableStateOf(false)
    private var turn = 0
    private var userHidden = false

    private val sleep = Runnable { if (card.mood == Mood.IDLE) card.mood = Mood.SLEEPING }
    private val removePanel = Runnable {
        panel?.let { wm.removeView(it) }
        panel = null
        card.said = ""; card.reply = ""
        bubble?.visibility = if (userHidden) View.GONE else View.VISIBLE
        settle()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        store = Store(this)
        if (!startNotification() || !android.provider.Settings.canDrawOverlays(this)) { stopSelf(); return }
        instance = this
        showBubble()
        settle()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) stopSelf()
        return START_NOT_STICKY
    }

    private fun startNotification(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("claudinho", "Claudinho", NotificationManager.IMPORTANCE_MIN))
        val stop = PendingIntent.getService(this, 0, Intent(this, OverlayService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "claudinho")
            .setSmallIcon(R.drawable.ic_claudinho)
            .setContentTitle("Claudinho está aqui")
            .addAction(Notification.Action.Builder(null, "Desligar", stop).build())
            .build()
        var type = 0
        if (Build.VERSION.SDK_INT >= 34) type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        return runCatching { startForeground(1, n, type) }.isSuccess
    }

    private fun params(w: Int, h: Int, flags: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT,
    )

    // ---- bolinha ----

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        val content = ComposeView(this).apply {
            setContent {
                Box(Modifier.fillMaxSize()) {
                    if (docked) {
                        // Só um olhinho espiando na borda.
                        val shape = if (dockedLeft) RoundedCornerShape(0.dp, 12.dp, 12.dp, 0.dp) else RoundedCornerShape(12.dp, 0.dp, 0.dp, 12.dp)
                        Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0B), shape), Alignment.Center) {
                            Box(Modifier.size(7.dp, 11.dp).background(Color.White))
                        }
                    } else {
                        Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0B), RoundedCornerShape(16.dp)).padding(8.dp)) {
                            Face(card.mood, Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
        val view = object : FrameLayout(this) {
            override fun onInterceptTouchEvent(ev: MotionEvent) = true
        }
        view.addView(content)
        view.contentDescription = "Claudinho"
        owner.attach(view)
        val lp = params(dp(80), dp(68), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = resources.displayMetrics.widthPixels - dp(92)
        lp.y = (resources.displayMetrics.heightPixels * 0.65f).toInt()

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragging = false
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; dragging = false
                    wake()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop) dragging = true
                    if (dragging) {
                        if (docked) { docked = false; lp.width = dp(80); lp.height = dp(68) }
                        lp.x = startX + (e.rawX - downX).toInt()
                        lp.y = startY + (e.rawY - downY).toInt()
                        wm.updateViewLayout(view, lp)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val screen = resources.displayMetrics.widthPixels
                    if (dragging) {
                        // Arrastou até a borda: esconde. Senão fica onde soltou.
                        if (lp.x < -dp(10)) dock(true) else if (lp.x + lp.width > screen + dp(10)) dock(false)
                    } else if (docked) {
                        docked = false; lp.width = dp(80); lp.height = dp(68)
                        lp.x = if (dockedLeft) dp(12) else screen - dp(92)
                        wm.updateViewLayout(view, lp)
                    } else openCard(listen = true)
                }
            }
            true
        }
        bubble = view
        wm.addView(view, lp)
    }

    private fun dock(left: Boolean) {
        val view = bubble ?: return
        val lp = view.layoutParams as WindowManager.LayoutParams
        docked = true; dockedLeft = left
        lp.width = dp(22); lp.height = dp(56)
        lp.x = if (left) 0 else resources.displayMetrics.widthPixels - dp(22)
        wm.updateViewLayout(view, lp)
    }

    fun toggleHidden() {
        userHidden = if (panel != null) true else !userHidden
        if (panel != null) closeCard()
        else bubble?.visibility = if (userHidden) View.GONE else View.VISIBLE
    }

    val hidden: Boolean get() = userHidden

    private fun wake() {
        main.removeCallbacks(sleep)
        if (card.mood == Mood.SLEEPING) card.mood = Mood.IDLE
    }

    private fun settle() {
        card.mood = Mood.IDLE
        main.removeCallbacks(sleep)
        main.postDelayed(sleep, 60_000)
    }

    // ---- card ----

    private fun openCard(listen: Boolean) {
        main.removeCallbacks(removePanel)
        wake()
        if (panel == null) {
            val content = ComposeView(this).apply {
                setContent { Card(card, ::toggleMic, ::handle, ::closeCard, ::toggleHidden) }
            }
            val view = object : FrameLayout(this) {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                        if (event.action == KeyEvent.ACTION_UP) closeCard()
                        return true
                    }
                    return super.dispatchKeyEvent(event)
                }
            }
            view.addView(content)
            owner.attach(view)
            val lp = params(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            )
            lp.gravity = Gravity.BOTTOM
            @Suppress("DEPRECATION")
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            panel = view
            wm.addView(view, lp)
        }
        userHidden = false
        bubble?.visibility = View.GONE
        card.visible.targetState = true
        if (listen) startListening()
    }

    private fun closeCard() {
        if (panel == null) return
        turn++
        stopListening()
        card.visible.targetState = false
        main.removeCallbacks(removePanel)
        main.postDelayed(removePanel, 450)
    }

    // ---- voz ----

    private fun toggleMic() { if (card.listening) recognizer?.stopListening() else startListening() }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
            !SpeechRecognizer.isRecognitionAvailable(this)
        ) {
            card.reply = "sem microfone por aqui. dá pra escrever."
            return
        }
        stopListening()
        turn++
        card.said = ""; card.reply = ""
        card.listening = true
        card.mood = Mood.LISTENING
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onRmsChanged(rmsdB: Float) { card.level = ((rmsdB + 2) / 12).coerceIn(0f, 1f) }
            override fun onPartialResults(b: Bundle) { b.best()?.let { card.said = it } }
            override fun onResults(b: Bundle) {
                val text = b.best()
                stopListening()
                if (text.isNullOrBlank()) confused("não ouvi nada.") else handle(text)
            }
            override fun onError(error: Int) {
                stopListening()
                confused(if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    "não entendi. toca no mic de novo." else "o microfone falhou (erro $error).")
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true),
        )
    }

    private fun Bundle.best() = getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private fun stopListening() {
        recognizer?.destroy()
        recognizer = null
        card.listening = false
        card.level = 0f
        if (card.mood == Mood.LISTENING) card.mood = Mood.IDLE
    }

    private fun confused(message: String) { card.mood = Mood.CONFUSED; card.reply = message }

    // ---- ações ----

    private fun handle(text: String) {
        stopListening()
        val mine = ++turn
        card.said = text
        card.reply = ""
        when (val command = parseCommand(text)) {
            is Command.SaveNote -> save(Saved(System.currentTimeMillis(), command.note, "", "", null))
            is Command.SaveScreen -> withScreen(mine, picture = true) { screen, image ->
                save(Saved(System.currentTimeMillis(), command.said, screen.text, screen.app, image))
            }
            is Command.LookScreen -> withScreen(mine, picture = false) { screen, _ -> think(mine, command.question, screen.text) }
            is Command.Ask -> {
                val result = solve(command.question)
                if (result != null) { card.mood = Mood.HAPPY; card.reply = result }
                else think(mine, command.question, null)
            }
        }
    }

    private fun save(item: Saved) {
        runCatching { store.add(item) }
            .onSuccess { card.mood = Mood.HAPPY; card.reply = if (item.app.isEmpty()) "anotado!" else "salvei!" }
            .onFailure { confused("não consegui salvar: ${it.message}") }
    }

    /** Esconde o card, lê a tela do app de trás e volta. */
    private fun withScreen(mine: Int, picture: Boolean, then: (Screen, String?) -> Unit) {
        val service = ScreenService.instance ?: return confused("liga o \"ler a tela\" no app do Claudinho.")
        panel?.visibility = View.GONE
        fun back() { panel?.visibility = View.VISIBLE }
        main.postDelayed({
            if (mine != turn) return@postDelayed back()
            val screen = service.read()
            when {
                screen == null -> { back(); confused("não achei nada na tela.") }
                screen.sensitive -> { back(); confused("esse app é sensível, não olho.") }
                !picture -> { back(); then(screen, null) }
                else -> service.screenshot { path -> back(); then(screen, path) }
            }
        }, 350)
    }

    private fun think(mine: Int, question: String, screen: String?) {
        card.mood = Mood.THINKING
        val token = store.token
        Thread {
            val answer = Brain.ask(token, question, store.relevant(question), screen)
            main.post {
                if (mine != turn) return@post
                card.mood = Mood.IDLE
                card.reply = answer
            }
        }.start()
    }

    override fun onDestroy() {
        instance = null
        main.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        panel?.let { wm.removeView(it) }
        bubble?.let { wm.removeView(it) }
        panel = null; bubble = null
        owner.destroy()
        super.onDestroy()
    }

    companion object {
        private const val STOP = "stop"
        @Volatile var instance: OverlayService? = null
    }
}
