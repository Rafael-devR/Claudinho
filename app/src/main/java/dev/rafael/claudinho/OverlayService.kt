package dev.rafael.claudinho

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context as AndroidContext
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings as SystemSettings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Mantém vivos o mascote flutuante, o balão e o agente. Cada um liga e desliga sozinho. */
class OverlayService : Service(), Host {
    private lateinit var wm: WindowManager
    private val owner = OverlayOwner()
    private val scope = CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main)
    private val soul get() = Core.soul
    private val settings get() = Core.settings
    private val mascot by lazy { MascotState(Core.gestures) }

    /** O desenho não recebe toques; quem recebe é uma janela invisível só do tamanho do corpo. */
    private var figure: View? = null
    private var touch: View? = null
    private var bubble: View? = null
    private var panel: View? = null
    private val cardVisible = MutableTransitionState(false)
    private var showing by mutableStateOf(false)
    private var tucked = false
    private var glide: Job? = null
    private var closing: Job? = null
    private var x = 0f
    private var y = 0f
    var hidden = false; private set

    private fun dp(v: Number) = v.toFloat() * resources.displayMetrics.density
    private val side get() = dp(settings.mascotSize)
    private val bodySide get() = side * BODY
    private val bounds get() = wm.currentWindowMetrics.bounds

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        if (!startNotification() || !SystemSettings.canDrawOverlays(this)) { stopSelf(); return }
        instance = this
        soul.wake()
        scope.launch { snapshotFlow { settings.mascotOn }.collectLatest { if (it) showMascot() else removeMascot() } }
        scope.launch { snapshotFlow { settings.agentOn }.collectLatest { if (it) Core.agent.watch() } }
        scope.launch { snapshotFlow { settings.followCode }.collectLatest { if (it) Core.agent.followCode() } }
        scope.launch { snapshotFlow { settings.mascotSize to settings.restAlpha }.collectLatest { place() } }
        scope.launch { snapshotFlow { soul.mood }.collectLatest { fade(it) } }
        scope.launch { snapshotFlow { soul.speech }.collectLatest(::showSpeech) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            settings.mascotOn = false; settings.agentOn = false
            stopSelf()
        } else if (instance != null) {
            startNotification() // inclui o microfone, se a permissão acabou de ser dada
            if (hidden && intent?.action == SHOW) toggleHidden()
        }
        return START_STICKY
    }

    // ---- notificação ----

    private fun startNotification(): Boolean {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("claudinho", "Claudinho ligado", NotificationManager.IMPORTANCE_MIN))
        nm.createNotificationChannel(NotificationChannel("dicas", "Dicas do agente", NotificationManager.IMPORTANCE_DEFAULT))
        val stop = PendingIntent.getService(this, 0, Intent(this, OverlayService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "claudinho")
            .setSmallIcon(R.drawable.ic_claudinho)
            .setContentTitle(if (settings.agentOn) "O agente está acompanhando sua tela" else "Claudinho está aqui")
            .setContentIntent(openApp(Place.AGENT))
            .addAction(Notification.Action.Builder(null, "Desligar tudo", stop).build())
            .build()
        val base = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        // Iniciado em segundo plano, o Android recusa o microfone; então liga sem ele.
        return (mic && runCatching { startForeground(1, n, base or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) }.isSuccess) ||
            runCatching { startForeground(1, n, base) }.isSuccess
    }

    private fun openApp(place: Place) = PendingIntent.getActivity(this, place.ordinal,
        Intent(this, MainActivity::class.java).putExtra(MainActivity.PLACE, place.name), PendingIntent.FLAG_IMMUTABLE)

    private fun notifyTip(text: String) {
        getSystemService(NotificationManager::class.java).notify(2, Notification.Builder(this, "dicas")
            .setSmallIcon(R.drawable.ic_claudinho).setContentTitle("Claudinho").setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(openApp(Place.AGENT)).build())
    }

    // ---- janelas ----

    private fun params(w: Int, h: Int, flags: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun compose(content: @Composable () -> Unit) = ComposeView(this).apply { setContent { ClaudinhoTheme(content) } }

    private fun frame(onBack: (() -> Unit)?, content: View) = object : FrameLayout(this) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (onBack == null || event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
            if (event.action == KeyEvent.ACTION_UP) onBack()
            return true
        }
    }.apply { addView(content); owner.attach(this) }

    @SuppressLint("ClickableViewAccessibility")
    private fun showMascot() {
        if (figure != null) return
        val free = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        x = bounds.width() - bodySide - dp(8)
        y = bounds.height() * 0.62f
        val draw = frame(null, compose { Mascot(mascot, soul.mood, settings.look, Modifier.fillMaxSize(), showing) })
        val hand = View(this).apply {
            contentDescription = "Claudinho"
            setOnTouchListener(Grab())
            setOnClickListener { tap() } // leitor de tela
        }
        wm.addView(draw, params(side.toInt(), side.toInt(), free or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE).apply { alpha = settings.restAlpha / 100f })
        wm.addView(hand, params(bodySide.toInt(), bodySide.toInt(), free))
        figure = draw; touch = hand
        hidden = false
        place()
        refresh()
    }

    private fun removeMascot() {
        figure?.let(wm::removeView); touch?.let(wm::removeView)
        figure = null; touch = null; showing = false
    }

    /** x, y são o canto do corpo; o desenho sobra em volta. */
    private fun place() {
        val f = figure ?: return
        val t = touch ?: return
        val fl = f.layoutParams as WindowManager.LayoutParams
        val tl = t.layoutParams as WindowManager.LayoutParams
        fl.width = side.toInt(); fl.height = side.toInt()
        fl.x = (x - side * (1 - BODY) / 2).roundToInt(); fl.y = (y - side * TOP).roundToInt()
        tl.width = bodySide.toInt(); tl.height = bodySide.toInt()
        tl.x = x.roundToInt(); tl.y = y.roundToInt()
        wm.updateViewLayout(f, fl); wm.updateViewLayout(t, tl)
    }

    private fun refresh() {
        val visible = !hidden && panel == null
        figure?.visibility = if (visible) View.VISIBLE else View.GONE
        touch?.visibility = if (visible) View.VISIBLE else View.GONE
        showing = visible && figure != null
    }

    /** Fica mais transparente quando não está fazendo nada. */
    private suspend fun fade(mood: Mood) {
        val quiet = mood == Mood.IDLE || mood == Mood.SLEEPING || mood == Mood.WATCHING
        if (quiet) delay(1_500)
        val lp = figure?.layoutParams as? WindowManager.LayoutParams ?: return
        AnimationState(lp.alpha).animateTo(if (quiet) settings.restAlpha / 100f else 1f, spring(1f, 90f)) {
            lp.alpha = value.coerceIn(0f, 1f)
            figure?.let { wm.updateViewLayout(it, lp) }
        }
    }

    private fun glideTo(toX: Float, toY: Float) {
        glide?.cancel()
        glide = scope.launch {
            val fromX = x; val fromY = y
            AnimationState(0f).animateTo(1f, spring(0.62f, 260f)) {
                x = fromX + (toX - fromX) * value; y = fromY + (toY - fromY) * value
                place()
            }
        }
    }

    private fun limitY(v: Float) = v.coerceIn(dp(30), bounds.height() - bodySide - dp(48))

    /** Fica com meio corpo para fora, espiando. */
    private fun tuck(left: Boolean) {
        tucked = true
        Core.gestures.reward(-1f)
        Core.saveGestures()
        glideTo(if (left) -bodySide * 0.55f else bounds.width() - bodySide * 0.45f, limitY(y))
    }

    private fun toEdge() {
        tucked = false
        val left = x + bodySide / 2 < bounds.width() / 2
        glideTo(if (left) dp(8) else bounds.width() - bodySide - dp(8), limitY(y))
    }

    private fun tap() {
        soul.wake()
        mascot.body.touched()
        if (tucked) toEdge() else openCard(listen = true)
    }

    private inner class Grab : View.OnTouchListener {
        private val slop = ViewConfiguration.get(this@OverlayService).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0f
        private var startY = 0f
        private var petted = false
        private var speed: VelocityTracker? = null
        private var hold: Job? = null

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val body = mascot.body
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    glide?.cancel()
                    downX = e.rawX; downY = e.rawY; startX = x; startY = y; petted = false
                    speed = VelocityTracker.obtain()
                    soul.wake(); body.touched()
                    hold = scope.launch {
                        delay(ViewConfiguration.getLongPressTimeout().toLong())
                        petted = true
                        body.pet(); Core.saveGestures()
                        if (settings.haptics) v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!body.dragged && !petted && (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop)) {
                        hold?.cancel(); body.dragged = true; tucked = false
                    }
                    if (body.dragged) {
                        x = startX + e.rawX - downX; y = startY + e.rawY - downY
                        place()
                        // Posição na tela, porque a janela anda junto com o dedo.
                        speed?.let {
                            val m = MotionEvent.obtain(e); m.setLocation(e.rawX, e.rawY); it.addMovement(m); m.recycle()
                            it.computeCurrentVelocity(16)
                            body.pullX = it.xVelocity / dp(1); body.pullY = it.yVelocity / dp(1)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    hold?.cancel()
                    if (body.dragged) {
                        body.dragged = false
                        val center = x + bodySide / 2
                        val fling = body.pullX * dp(1) * 8 // continua um pouco na direção do gesto
                        when {
                            center < bodySide * 0.35f -> tuck(true)
                            center > bounds.width() - bodySide * 0.35f -> tuck(false)
                            settings.snap -> edgeFor(center + fling)
                            else -> glideTo(x, limitY(y))
                        }
                    } else if (!petted && e.actionMasked == MotionEvent.ACTION_UP) {
                        if (settings.haptics) v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        tap()
                    }
                    speed?.recycle(); speed = null
                }
            }
            return true
        }

        private fun edgeFor(target: Float) =
            glideTo(if (target < bounds.width() / 2) dp(8) else bounds.width() - bodySide - dp(8), limitY(y + mascot.body.pullY * dp(1) * 5))
    }

    fun toggleHidden() {
        hidden = if (panel != null) true else !hidden
        if (panel != null) closeCard()
        refresh()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (figure != null) if (tucked) tuck(x < 0) else toEdge()
    }

    // ---- balão de conversa ----

    private fun openCard(listen: Boolean) {
        closing?.cancel(); closing = null
        hidden = false
        if (panel == null) {
            val view = frame(::closeCard, compose {
                Card(cardVisible, mascot, this, ::closeCard, onExpand = {
                    closeCard()
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.PLACE, Place.CHAT.name))
                }, onAgent = {
                    if (settings.agentAccepted) { settings.agentOn = !settings.agentOn; startNotification() }
                    else { closeCard(); openApp(Place.AGENT).send() }
                })
            })
            val lp = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
            lp.gravity = Gravity.BOTTOM
            @Suppress("DEPRECATION")
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            panel = view
            wm.addView(view, lp)
        }
        refresh()
        cardVisible.targetState = true
        if (listen && !Core.talk.busy) Voice.listen { Core.talk.send(it, this) }
    }

    private fun closeCard() {
        if (panel == null || closing != null) return
        Voice.cancel()
        cardVisible.targetState = false
        closing = scope.launch {
            delay(320)
            panel?.let(wm::removeView)
            panel = null; closing = null
            refresh()
        }
    }

    override suspend fun <T> away(block: suspend () -> T): T {
        val card = panel ?: return block()
        card.visibility = View.GONE
        try { delay(350); return block() } finally { card.visibility = View.VISIBLE }
    }

    // ---- balãozinho ----

    private fun showSpeech(speech: Speech?) {
        bubble?.let(wm::removeView)
        bubble = null
        if (speech == null) return
        if (speech is Speech.Tip && (figure == null || hidden)) return notifyTip(speech.text)
        if (speech is Speech.Doing) closeCard() // sai da frente para o agente trabalhar
        val view = frame(null, compose { SpeechBubble(speech) { tip ->
            if (!tip.known) Core.chats.add(Core.chats.current, Msg(false, tip.text))
            soul.speech = null
            openCard(listen = false)
        } })
        val lp = params(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
        if (figure == null || hidden) { lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; lp.y = dp(24).toInt() }
        else {
            val left = x + bodySide / 2 < bounds.width() / 2
            val above = y > bounds.height() * 0.3f
            lp.gravity = (if (above) Gravity.BOTTOM else Gravity.TOP) or (if (left) Gravity.LEFT else Gravity.RIGHT)
            lp.x = dp(4).toInt()
            lp.y = (if (above) bounds.height() - y - systemBottom() + dp(4) else y + bodySide).toInt()
        }
        bubble = view
        wm.addView(view, lp)
    }

    private fun systemBottom() = wm.currentWindowMetrics.windowInsets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom

    override fun onDestroy() {
        instance = null
        scope.cancel()
        Voice.cancel()
        listOfNotNull(panel, bubble, figure, touch).forEach { runCatching { wm.removeView(it) } }
        panel = null; bubble = null; figure = null; touch = null
        owner.destroy()
        super.onDestroy()
    }

    /** Religa depois que o celular reinicia, se a pessoa pediu. */
    class Boot : BroadcastReceiver() {
        override fun onReceive(context: AndroidContext, intent: Intent) {
            if (intent.action == Intent.ACTION_BOOT_COMPLETED && Core.settings.boot) sync(context)
        }
    }

    companion object {
        private const val STOP = "stop"
        private const val SHOW = "show"
        /** Parte do desenho ocupada pelo corpo, e onde ela começa. */
        private const val BODY = 0.56f
        private const val TOP = 0.26f
        @Volatile var instance: OverlayService? = null

        /** Deixa o serviço de acordo com os ajustes. */
        fun sync(context: AndroidContext) {
            val intent = Intent(context, OverlayService::class.java)
            if ((Core.settings.mascotOn || Core.settings.agentOn) && SystemSettings.canDrawOverlays(context)) {
                runCatching { context.startForegroundService(intent) }
            } else context.stopService(intent)
        }

        /** Mostra o mascote de novo, se estava escondido. */
        fun show(context: AndroidContext) {
            Core.settings.mascotOn = true
            runCatching { context.startForegroundService(Intent(context, OverlayService::class.java).setAction(SHOW)) }
        }
    }
}
