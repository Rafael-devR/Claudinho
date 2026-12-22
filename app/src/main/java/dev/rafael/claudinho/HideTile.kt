package dev.rafael.claudinho

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Botão nos atalhos rápidos: esconde ou mostra o mascote. */
class HideTile : TileService() {
    override fun onStartListening() = refresh()

    override fun onClick() {
        val overlay = OverlayService.instance
        when {
            !SystemSettings.canDrawOverlays(this) -> openApp(Place.CONNECT)
            overlay == null || !Core.settings.mascotOn -> OverlayService.show(this)
            else -> overlay.toggleHidden()
        }
        refresh()
    }

    private fun refresh() = light(Core.settings.mascotOn && OverlayService.instance?.hidden == false)
}

/** Botão nos atalhos rápidos: liga ou desliga o agente. */
class AgentTile : TileService() {
    override fun onStartListening() = light(Core.settings.agentOn)

    override fun onClick() {
        val s = Core.settings
        // A primeira vez passa pelo aviso do que é enviado.
        if (!s.agentAccepted || !SystemSettings.canDrawOverlays(this)) return openApp(Place.AGENT)
        s.agentOn = !s.agentOn
        OverlayService.sync(this)
        light(s.agentOn)
    }
}

private fun TileService.light(on: Boolean) {
    qsTile?.apply { state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() }
}

@SuppressLint("StartActivityAndCollapseDeprecated")
private fun TileService.openApp(place: Place) {
    val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(MainActivity.PLACE, place.name)
    if (Build.VERSION.SDK_INT >= 34) {
        startActivityAndCollapse(PendingIntent.getActivity(this, 10, open, PendingIntent.FLAG_IMMUTABLE))
    } else {
        @Suppress("DEPRECATION")
        startActivityAndCollapse(open)
    }
}
