package dev.rafael.claudinho

import android.content.Context
import java.util.concurrent.TimeUnit

/** Lista fechada de comandos de root. Nada que venha da tela ou do modelo entra aqui. */
object Root {
    fun setup(context: Context): Boolean {
        val pkg = context.packageName
        val service = "$pkg/$pkg.ScreenService"
        val script = """
            set -e
            appops set $pkg SYSTEM_ALERT_WINDOW allow
            appops set $pkg ACCESS_RESTRICTED_SETTINGS allow || true
            pm grant $pkg android.permission.RECORD_AUDIO
            pm grant $pkg android.permission.POST_NOTIFICATIONS || true
            dumpsys deviceidle whitelist +$pkg
            cur=${'$'}(settings get secure enabled_accessibility_services)
            case "${'$'}cur" in
              *$service*) ;;
              null|"") settings put secure enabled_accessibility_services $service ;;
              *) settings put secure enabled_accessibility_services "${'$'}cur:$service" ;;
            esac
            settings put secure accessibility_enabled 1
        """.trimIndent()
        return runCatching {
            val p = ProcessBuilder("su", "-c", script).redirectErrorStream(true)
                .redirectOutput(java.io.File(context.cacheDir, "root.log")).start()
            if (!p.waitFor(30, TimeUnit.SECONDS)) { p.destroy(); false } else p.exitValue() == 0
        }.getOrDefault(false)
    }
}
