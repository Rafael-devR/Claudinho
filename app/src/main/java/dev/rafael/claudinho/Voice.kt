package dev.rafael.claudinho

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Ouvir e falar, com o reconhecimento e a voz do próprio Android. Use na thread principal. */
object Voice {
    private val soul get() = Core.soul
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    var heard by mutableStateOf(""); private set
    /** Por que não deu para ouvir. */
    var problem by mutableStateOf(""); private set

    fun toggle(onText: (String) -> Unit) { if (soul.listening) recognizer?.stopListening() else listen(onText) }

    fun listen(onText: (String) -> Unit) {
        cancel()
        hush()
        if (Core.app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            problem = "Falta a permissão do microfone. Dá para escrever."; return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(Core.app)) {
            problem = "Este celular não tem reconhecimento de voz. Dá para escrever."; return
        }
        soul.wake()
        soul.listening = true
        val r = SpeechRecognizer.createSpeechRecognizer(Core.app)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onRmsChanged(rmsdB: Float) { soul.level = ((rmsdB + 2) / 12).coerceIn(0f, 1f) }
            override fun onPartialResults(b: Bundle) { b.best()?.let { heard = it } }
            override fun onResults(b: Bundle) {
                val text = b.best()
                cancel()
                if (text.isNullOrBlank()) failed("Não ouvi nada.") else onText(text)
            }
            override fun onError(error: Int) {
                cancel()
                failed(if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    "Não entendi. Toque no microfone de novo." else "O microfone falhou (erro $error).")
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

    private fun failed(why: String) { problem = why; soul.flash(Mood.CONFUSED) }

    private fun Bundle.best() = getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    fun cancel() {
        recognizer?.destroy()
        recognizer = null
        soul.listening = false
        soul.level = 0f
        heard = ""; problem = ""
    }

    fun say(text: String) {
        if (!Core.settings.speak) return
        val clean = text.replace(Regex("```[\\s\\S]*?```"), " ").replace(Regex("[*_`#]"), "").take(TextToSpeech.getMaxSpeechInputLength() - 1)
        val ready = tts
        if (ready != null) { ready.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "fala"); return }
        tts = TextToSpeech(Core.app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("pt", "BR")
                tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "fala")
            } else tts = null
        }
    }

    fun hush() { tts?.stop() }
}
