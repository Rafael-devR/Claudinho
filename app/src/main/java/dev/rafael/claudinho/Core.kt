package dev.rafael.claudinho

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class App : Application() {
    override fun onCreate() { super.onCreate(); Core.start(this) }
}

/** O que existe uma vez só e é dividido entre o app e o balão flutuante. */
object Core {
    lateinit var app: Context; private set
    lateinit var settings: Settings; private set
    lateinit var store: Store; private set
    lateinit var chats: Chats; private set
    lateinit var brain: Brain; private set
    lateinit var talk: Talk; private set
    lateinit var agent: Agent; private set
    val gestures = GestureBrain()
    val soul = Soul()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val weights get() = File(app.filesDir, "gestos.bin")

    fun start(context: Context) {
        app = context.applicationContext
        settings = Settings(app.getSharedPreferences("ajustes", Context.MODE_PRIVATE))
        store = Store(app)
        chats = Chats(File(app.filesDir, "conversas.json"))
        brain = Brain({ store.token })
        talk = Talk()
        agent = Agent()
        scope.launch(Dispatchers.Default) {
            val known = runCatching { weights.readBytes() }.getOrNull()
            if (known == null || !gestures.load(known)) learnFromBirth()
        }
    }

    private fun learnFromBirth() {
        val fresh = GestureBrain().apply { train() }.save()
        gestures.load(fresh)
        runCatching { weights.writeBytes(fresh) }
    }

    /** Esquece o que aprendeu com você e volta ao instinto. */
    fun resetGestures() { scope.launch(Dispatchers.Default) { learnFromBirth() } }

    fun saveGestures() { scope.launch(Dispatchers.IO) { runCatching { weights.writeBytes(gestures.save()) } } }

    /** Abre o app pelo nome. Devolve o que deu errado, ou null. */
    suspend fun openApp(name: String): String? {
        val pm = app.packageManager
        val apps = withContext(Dispatchers.Default) {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .associateBy({ it.loadLabel(pm).toString() }, { it.activityInfo.packageName })
        }
        val found = matchApp(name, apps.keys.toList()) ?: return "não achei o app “$name”"
        val pkg = apps.getValue(found)
        if (isOffLimits(pkg)) return "o $found eu não abro sozinho"
        val intent = pm.getLaunchIntentForPackage(pkg) ?: return "não consegui abrir o $found"
        return runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .fold({ null }, { "não consegui abrir o $found" })
    }

    fun appName(pkg: String): String = runCatching {
        app.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(pkg, 0)).toString() }
    }.getOrDefault(pkg.substringAfterLast('.'))
}

/** O que aparece no balãozinho ao lado do mascote. */
sealed interface Speech {
    /** [known]: já está na conversa. */
    class Tip(val text: String, val known: Boolean = false) : Speech
    class Doing(val text: String) : Speech
    class Confirm(val text: String, val answer: CompletableDeferred<Boolean>) : Speech
}

/** O que está acontecendo, em camadas. O humor é sempre deduzido daqui, então nunca fica preso. */
class Soul {
    enum class Phase { NONE, THINKING, PROCESSING, TALKING }

    var listening by mutableStateOf(false)
    var level by mutableFloatStateOf(0f)
    var phase by mutableStateOf(Phase.NONE)
    var acting by mutableStateOf(false)
    var looking by mutableStateOf(false)
    /** O que o Claude Code do terminal está fazendo. */
    var code by mutableStateOf<Mood?>(null)
    var asleep by mutableStateOf(false)
    var speech by mutableStateOf<Speech?>(null)
    private var flash by mutableStateOf<Mood?>(null)
    private var flashJob: Job? = null
    private var sleepJob: Job? = null

    val mood: Mood get() = when {
        speech is Speech.Confirm -> Mood.CALLING
        listening -> Mood.LISTENING
        acting -> Mood.WORKING
        phase == Phase.THINKING -> Mood.THINKING
        phase == Phase.PROCESSING -> Mood.PROCESSING
        phase == Phase.TALKING -> Mood.TALKING
        flash != null -> flash!!
        code != null -> code!!
        looking -> Mood.WATCHING
        asleep -> Mood.SLEEPING
        else -> Mood.IDLE
    }

    fun flash(m: Mood, millis: Long = 3_500) {
        flashJob?.cancel()
        flash = m
        flashJob = Core.scope.launch { delay(millis); flash = null }
    }

    /** Acorda e reinicia a contagem para dormir. */
    fun wake() {
        asleep = false
        sleepJob?.cancel()
        sleepJob = Core.scope.launch { delay(90_000); asleep = true }
    }

    fun tip(text: String, known: Boolean = false) {
        if (speech is Speech.Confirm || speech is Speech.Doing) return
        val mine = Speech.Tip(text, known)
        speech = mine
        wake()
        Core.scope.launch { delay(4_000L + text.length * 70); if (speech === mine) speech = null }
    }
}
