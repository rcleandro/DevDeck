package com.leandro.devdeck

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile

class ProxyTileService : TrackedTileService() {
    override fun onStartListening() {
        super.onStartListening()
        render()
    }

    override fun onClick() {
        when {
            Proxy.current(this) != null -> Proxy.disable(this)
            // Nothing to turn on yet: send the user to the app to grant the permission or set the address.
            !Proxy.canWrite(this) || Prefs.host(this).isBlank() -> return openApp()
            else -> Proxy.enable(this)
        }
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        val address = Proxy.current(this)
        tile.state = if (address != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = address ?: "Desligado"
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(Proxy.openApp(this))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
