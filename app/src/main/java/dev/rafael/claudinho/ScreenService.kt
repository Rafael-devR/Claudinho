package dev.rafael.claudinho

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume

/** Algo em que dá para tocar, escrever ou rolar. */
class Element(val label: String, val kind: String, val node: AccessibilityNodeInfo)

class Screen(val app: String, val text: String, val sensitive: Boolean, val elements: List<Element> = emptyList())

/** Só lê a tela quando você pede ou enquanto o agente está ligado. */
class ScreenService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    // Ao reconectar, a instância nova pode chegar antes de a antiga ir embora.
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** Janelas de app visíveis, a ativa primeiro. */
    private fun roots() = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        .sortedByDescending { it.isActive }
        .mapNotNull { it.root }
        .filter { it.packageName?.toString() != packageName }

    /** null se não houver janela de app para ler. Com [numbered], os controles vêm numerados para o agente. */
    suspend fun read(numbered: Boolean = false): Screen? = withContext(Dispatchers.Default) {
        val apps = runCatching { roots() }.getOrDefault(emptyList())
        val root = apps.firstOrNull() ?: return@withContext null
        // O print pega a tela inteira (inclusive tela dividida).
        if (apps.any { isSensitive(it.packageName?.toString().orEmpty()) }) return@withContext Screen("", "", true)
        val out = StringBuilder()
        val elements = mutableListOf<Element>()
        var visited = 0
        fun own(n: AccessibilityNodeInfo) = n.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
            ?: n.contentDescription?.toString()?.trim().orEmpty()
        fun gather(n: AccessibilityNodeInfo, depth: Int): String {
            if (n.isPassword) return ""
            val here = own(n)
            if (here.isNotEmpty() || depth > 5) return here
            return (0 until n.childCount).mapNotNull { n.getChild(it) }.map { gather(it, depth + 1) }.filter { it.isNotEmpty() }.joinToString(" ").take(160)
        }
        fun walk(n: AccessibilityNodeInfo, covered: Boolean) {
            if (++visited > 1500 || out.length > 7000 || n.isPassword || !n.isVisibleToUser) return
            val kind = if (!numbered || !n.isEnabled) null else when {
                n.isEditable -> "campo"
                n.isClickable -> if (n.isCheckable) "opção ${if (n.isChecked) "ligada" else "desligada"}" else "botão"
                n.isScrollable -> "lista"
                else -> null
            }
            var inside = covered
            if (kind != null) {
                val label = if (kind == "lista") own(n) else gather(n, 0).ifEmpty { n.hintText?.toString().orEmpty() }
                elements += Element(label, kind, n)
                out.appendLine("[${elements.size}] $kind: ${label.ifEmpty { n.viewIdResourceName?.substringAfterLast('/') ?: "sem nome" }.replace('\n', ' ')}")
                if (kind != "lista") inside = true
            } else if (!inside) own(n).let { if (it.isNotEmpty()) out.appendLine(it) }
            for (i in 0 until n.childCount) n.getChild(i)?.let { walk(it, inside) }
        }
        walk(root, false)
        Screen(root.packageName?.toString().orEmpty(), out.toString(), false, elements)
    }

    /** Faz um passo do agente. Devolve o que deu errado, ou null. */
    suspend fun perform(action: String, target: Element?, text: String): String? = withContext(Dispatchers.Default) {
        when (action) {
            "voltar" -> if (performGlobalAction(GLOBAL_ACTION_BACK)) null else "não consegui voltar"
            "inicio" -> if (performGlobalAction(GLOBAL_ACTION_HOME)) null else "não consegui ir ao início"
            else -> {
                val n = target?.node ?: return@withContext "esse número não está na lista"
                if (!n.refresh() || !n.isVisibleToUser) return@withContext "o elemento sumiu da tela"
                if (n.isPassword || isOffLimits(n.packageName?.toString().orEmpty())) return@withContext "nisso eu não mexo"
                val ok = when (action) {
                    "tocar" -> n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    "escrever" -> n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                    })
                    "rolar" -> n.performAction(if (plain(text) == "cima") AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    else -> false
                }
                if (ok) null else "não funcionou"
            }
        }
    }

    /** Onde o elemento está, para o mascote olhar para lá. */
    fun place(e: Element) = Rect().also { e.node.getBoundsInScreen(it) }

    private suspend fun capture(): Bitmap? {
        val shot = suspendCancellableCoroutine<Bitmap?> { cont ->
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val b = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    result.hardwareBuffer.close()
                    cont.resume(b)
                }
                override fun onFailure(errorCode: Int) = cont.resume(null)
            })
        }
        // Se um app sensível abriu bem na hora do print, joga o print fora.
        val safe = withContext(Dispatchers.Default) {
            runCatching { roots().none { isSensitive(it.packageName?.toString().orEmpty()) } }.getOrDefault(false)
        }
        return shot.takeIf { safe }
    }

    /** Print guardado em arquivo, para os salvos. */
    suspend fun screenshotFile(): String? {
        val b = capture() ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val f = File(filesDir, "print-${System.currentTimeMillis()}.jpg")
                f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                f.path
            }.getOrNull()
        }
    }

    /** Print reduzido só na memória, para o Claude ver. */
    suspend fun picture(): ByteArray? {
        val b = capture() ?: return null
        return withContext(Dispatchers.Default) {
            val k = 1100f / maxOf(b.width, b.height)
            val small = if (k < 1) Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true) else b
            ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 70, it) }.toByteArray()
        }
    }

    companion object {
        @Volatile var instance: ScreenService? = null
    }
}
