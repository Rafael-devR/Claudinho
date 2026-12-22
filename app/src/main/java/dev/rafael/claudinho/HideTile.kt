package dev.rafael.claudinho

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Botão nos atalhos rápidos: esconde ou mostra o Claudinho. */
class HideTile : TileService() {
    override fun onStartListening() = refresh()

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val overlay = OverlayService.instance
        if (overlay != null) {
            overlay.toggleHidden()
            refresh()
            return
        }
        val open = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(open)
        }
    }

    private fun refresh() {
        val overlay = OverlayService.instance
        qsTile?.apply {
            state = if (overlay != null && !overlay.hidden) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }
}
