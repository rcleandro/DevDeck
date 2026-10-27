package com.leandro.devdeck

import android.content.Context
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * A `Settings.Global` key flipped with WRITE_SECURE_SETTINGS. Turning it off remembers the value it had, so turning it
 * back on restores it (e.g. private DNS in hostname mode) instead of forcing [on].
 */
class Toggle(
    val key: String,
    val title: String,
    val description: String,
    private val on: String,
    private val off: String,
    // What the system assumes while the key has never been written.
    private val unset: String = off,
) {
    fun isOn(context: Context) = (Settings.Global.getString(context.contentResolver, key) ?: unset) != off

    fun set(context: Context, enabled: Boolean) {
        if (!Proxy.canWrite(context)) return
        val prefs = context.getSharedPreferences("toggles", Context.MODE_PRIVATE)
        val value = if (enabled) {
            prefs.getString(key, null) ?: on
        } else {
            Settings.Global.getString(context.contentResolver, key)?.takeIf { it != off }
                ?.let { prefs.edit().putString(key, it).apply() }
            off
        }
        Settings.Global.putString(context.contentResolver, key, value)
    }
}

object Toggles {
    // Mode "hostname" also needs private_dns_specifier (e.g. dns.google), which only the system screen sets.
    val privateDns = Toggle(
        "private_dns_mode", "DNS privado", "Criptografa o DNS. Desligue para usar DNS local ou o DNS Spoofing do seu proxy",
        on = "opportunistic", off = "off", unset = "opportunistic",
    )

    fun privateDnsProvider(context: Context) =
        Settings.Global.getString(context.contentResolver, "private_dns_specifier")?.takeIf { it.isNotBlank() }

    fun setPrivateDnsMode(context: Context, mode: String) {
        if (Proxy.canWrite(context)) Settings.Global.putString(context.contentResolver, privateDns.key, mode)
    }
    val stayAwake = Toggle(
        Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "Tela ligada carregando", "Não apaga enquanto estiver no cabo",
        on = "7", off = "0", // 7 = AC | USB | wireless
    )
    val adbWifi = Toggle(
        "adb_wifi_enabled", "Depuração sem fio", "Desligar derruba o adb conectado por Wi-Fi",
        on = "1", off = "0",
    )

    val animationScales = listOf(0f, 0.5f, 1f, 5f)

    fun animationScale(context: Context) =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

    fun setAnimationScale(context: Context, scale: Float) {
        if (!Proxy.canWrite(context)) return
        listOf(
            Settings.Global.WINDOW_ANIMATION_SCALE,
            Settings.Global.TRANSITION_ANIMATION_SCALE,
            Settings.Global.ANIMATOR_DURATION_SCALE,
        ).forEach { Settings.Global.putFloat(context.contentResolver, it, scale) }
    }
}

/** Quick Settings tile for one [Toggle]. */
abstract class ToggleTileService(private val toggle: Toggle) : TileService() {
    override fun onStartListening() = render()

    override fun onClick() {
        toggle.set(this, !toggle.isOn(this))
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        tile.state = if (toggle.isOn(this)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}

class PrivateDnsTileService : ToggleTileService(Toggles.privateDns)
