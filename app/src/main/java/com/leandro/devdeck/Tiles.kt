package com.leandro.devdeck

import android.content.Context
import android.service.quicksettings.TileService

/** Remembers whether a tile sits in Quick Settings, so the app only offers to add the ones that are missing. */
abstract class TrackedTileService : TileService() {
    override fun onTileAdded() = Tiles.setAdded(this, javaClass, true)

    override fun onTileRemoved() = Tiles.setAdded(this, javaClass, false)

    // Listening means the tile is in the panel: also covers tiles added before this tracking existed.
    override fun onStartListening() = Tiles.setAdded(this, javaClass, true)
}

object Tiles {
    fun prefs(context: Context) = context.getSharedPreferences("tiles", Context.MODE_PRIVATE)

    // The system's tile list (sysui_qs_tiles) is only readable by apps targeting SDK 33 or lower, so this is what the
    // tile callbacks and the add request recorded. Gap: a tile added earlier on a panel page not shown since.
    fun isAdded(context: Context, service: Class<*>) = prefs(context).getBoolean(service.name, false)

    fun setAdded(context: Context, service: Class<*>, added: Boolean) =
        prefs(context).edit().putBoolean(service.name, added).apply()
}
