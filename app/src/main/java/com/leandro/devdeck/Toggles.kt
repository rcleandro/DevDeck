package com.leandro.devdeck

import android.content.Context
import android.net.Uri
import android.provider.Settings
import android.service.quicksettings.Tile

/**
 * A `Settings.Global` (or, with [secure], `Settings.Secure`) key flipped with WRITE_SECURE_SETTINGS. Turning it off remembers the value it had, so turning it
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
    private val secure: Boolean = false,
) {
    val uri: Uri = if (secure) Settings.Secure.getUriFor(key) else Settings.Global.getUriFor(key)

    private fun get(context: Context) =
        if (secure) Settings.Secure.getString(context.contentResolver, key) else Settings.Global.getString(context.contentResolver, key)

    private fun put(context: Context, value: String) {
        if (secure) Settings.Secure.putString(context.contentResolver, key, value) else Settings.Global.putString(context.contentResolver, key, value)
    }

    fun isOn(context: Context) = (get(context) ?: unset) != off

    fun set(context: Context, enabled: Boolean) {
        if (!Proxy.canWrite(context)) return
        val prefs = context.getSharedPreferences("toggles", Context.MODE_PRIVATE)
        val value = if (enabled) {
            prefs.getString(key, null) ?: on
        } else {
            get(context)?.takeIf { it != off }?.let { prefs.edit().putString(key, it).apply() }
            off
        }
        put(context, value)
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
    // Accessibility services observe these keys, so the change shows at once in every app.
    val highTextContrast = Toggle(
        "high_text_contrast_enabled", "Texto em alto contraste", "Contorno nos textos de todos os apps",
        on = "1", off = "0", secure = true,
    )
    val colorInversion = Toggle(
        "accessibility_display_inversion_enabled", "Inversão de cores", "Inverte as cores da tela inteira",
        on = "1", off = "0", secure = true,
    )
    val autoTime = Toggle(
        Settings.Global.AUTO_TIME, "Data e hora automáticas", "Desligue para mudar a data à mão e testar expiração e cache",
        on = "1", off = "0",
    )
    val adbUsb = Toggle(
        Settings.Global.ADB_ENABLED, "Depuração USB", "Desligar derruba o adb conectado por cabo",
        on = "1", off = "0",
    )
    val adbWifi = Toggle(
        "adb_wifi_enabled", "Depuração sem fio", "Desligar derruba o adb conectado por Wi-Fi",
        on = "1", off = "0",
    )

    // Rotation: automatic, or locked to USER_ROTATION (0 = portrait, 1 = landscape). Apps that fix their own
    // orientation still win.
    const val ROTATION_AUTO = -1
    val rotations = listOf(ROTATION_AUTO to "Automática", 0 to "Retrato", 1 to "Paisagem")

    fun setRotation(context: Context, rotation: Int) {
        if (!Proxy.canWrite(context)) return
        val resolver = context.contentResolver
        if (rotation != ROTATION_AUTO) Settings.System.putInt(resolver, Settings.System.USER_ROTATION, rotation)
        Settings.System.putInt(resolver, Settings.System.ACCELEROMETER_ROTATION, if (rotation == ROTATION_AUTO) 1 else 0)
    }

    val fontScales = listOf(0.85f, 1f, 1.3f, 2f)

    fun fontScale(context: Context) = Settings.System.getFloat(context.contentResolver, Settings.System.FONT_SCALE, 1f)

    fun setFontScale(context: Context, scale: Float) {
        if (Proxy.canWrite(context)) Settings.System.putFloat(context.contentResolver, Settings.System.FONT_SCALE, scale)
    }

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
abstract class ToggleTileService(private val toggle: Toggle) : TrackedTileService() {
    override fun onStartListening() {
        super.onStartListening()
        render()
    }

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
