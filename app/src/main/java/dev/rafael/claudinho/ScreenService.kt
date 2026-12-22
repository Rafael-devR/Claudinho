package dev.rafael.claudinho

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.io.File

data class Screen(val app: String, val text: String, val sensitive: Boolean)

/** Só lê quando o app pede; não observa nem grava nada sozinho. */
class ScreenService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** null se não houver janela de app para ler. */
    fun read(): Screen? {
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedByDescending { it.isActive }
            .mapNotNull { it.root }
            .filter { it.packageName?.toString() != packageName }
        val root = apps.firstOrNull() ?: return null
        // O print pega a tela inteira (inclusive tela dividida).
        if (apps.any { isSensitive(it.packageName?.toString().orEmpty()) }) return Screen("", "", true)
        val out = StringBuilder()
        var visited = 0
        fun walk(n: AccessibilityNodeInfo) {
            if (++visited > 1500 || out.length > 6000 || n.isPassword || !n.isVisibleToUser) return
            val t = n.text?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                ?: n.contentDescription?.toString()?.trim()
            if (!t.isNullOrEmpty()) out.appendLine(t)
            for (i in 0 until n.childCount) n.getChild(i)?.let(::walk)
        }
        walk(root)
        return Screen(root.packageName?.toString().orEmpty(), out.toString(), false)
    }

    fun screenshot(done: (String?) -> Unit) {
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                val bitmap = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                    ?.copy(Bitmap.Config.ARGB_8888, false)
                result.hardwareBuffer.close()
                if (bitmap == null) return done(null)
                Thread {
                    val path = runCatching {
                        val f = File(filesDir, "print-${System.currentTimeMillis()}.jpg")
                        f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                        f.path
                    }.getOrNull()
                    mainExecutor.execute { done(path) }
                }.start()
            }
            override fun onFailure(errorCode: Int) = done(null)
        })
    }

    companion object {
        @Volatile var instance: ScreenService? = null
    }
}
