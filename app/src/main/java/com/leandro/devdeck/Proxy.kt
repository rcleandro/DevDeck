package com.leandro.devdeck

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.service.quicksettings.TileService
import android.text.format.DateFormat
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Date

/** The global HTTP proxy (`Settings.Global.HTTP_PROXY`) and everything that follows it: notification, watchdog, tile. */
object Proxy {
    // An empty value is not enough on every device; ":0" is what turns the proxy off for real.
    private const val OFF = ":0"
    private const val CHANNEL_ACTIVE = "active"
    private const val CHANNEL_ALERTS = "alerts"
    const val ID_ACTIVE = 1
    private const val ID_AUTO_OFF = 2
    const val ACTION_OFF = "com.leandro.devdeck.OFF"

    fun canWrite(context: Context) =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun current(context: Context): String? =
        Settings.Global.getString(context.contentResolver, Settings.Global.HTTP_PROXY)
            ?.takeIf { it.isNotBlank() && it != OFF }

    fun currentTarget(context: Context): Pair<String, Int>? {
        val value = current(context) ?: return null
        val port = value.substringAfterLast(':').toIntOrNull() ?: return null
        return value.substringBeforeLast(':') to port
    }

    fun enable(context: Context) {
        Prefs.restartTimer(context)
        write(context, Prefs.address(context))
    }

    fun disable(context: Context) {
        Prefs.setOffAt(context, 0)
        write(context, OFF)
    }

    fun autoOff(context: Context, reason: String) {
        disable(context)
        channels(context)
        context.getSystemService(NotificationManager::class.java).notify(
            ID_AUTO_OFF,
            Notification.Builder(context, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_tile)
                .setColor(context.getColor(R.color.accent))
                .setContentTitle("Proxy desligado automaticamente")
                .setContentText(reason)
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun write(context: Context, value: String) {
        if (!canWrite(context)) return
        Settings.Global.putString(context.contentResolver, Settings.Global.HTTP_PROXY, value)
        sync(context)
    }

    /** Puts the watchdog service (owner of the notification) and the tile in line with the current setting. */
    fun sync(context: Context) {
        val service = Intent(context, ProxyService::class.java)
        val address = current(context)
        if (address != null) {
            channels(context)
            context.getSystemService(NotificationManager::class.java).cancel(ID_AUTO_OFF)
            runCatching { context.startForegroundService(service) }.onFailure {
                // Background start not allowed (Android 12+): keep at least the reminder, the watchdog comes
                // back the next time the app or the notification is opened.
                context.getSystemService(NotificationManager::class.java).notify(ID_ACTIVE, activeNotification(context, address))
            }
        } else {
            context.stopService(service)
            context.getSystemService(NotificationManager::class.java).cancel(ID_ACTIVE)
        }
        TileService.requestListeningState(context, ComponentName(context, ProxyTileService::class.java))
    }

    /** Plain TCP connect: java.net.Socket does not go through the HTTP proxy, so this reaches the Mac directly. */
    fun reachable(host: String, port: Int, timeoutMs: Int = 1500) =
        runCatching { Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) } }.isSuccess

    /** This device's IPv4 on Wi-Fi/Ethernet; the Mac running Charles sits on the same subnet. */
    fun localIp(context: Context): String? {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val network = connectivity.activeNetwork ?: return null
        val caps = connectivity.getNetworkCapabilities(network) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        ) return null
        return connectivity.getLinkProperties(network)?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }

    private fun channels(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_ACTIVE, "Proxy ativo", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_ALERTS, "Alertas", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    fun activeNotification(context: Context, address: String?): Notification {
        val off = PendingIntent.getBroadcast(
            context, 1,
            Intent(context, ProxyReceiver::class.java).setAction(ACTION_OFF),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(context, CHANNEL_ACTIVE)
            .setSmallIcon(R.drawable.ic_tile)
            .setColor(context.getColor(R.color.accent))
            .setContentTitle("Proxy ativo")
            .setContentText(listOfNotNull(address, offAtText(context)).joinToString(" · "))
            .setOngoing(true)
            .setContentIntent(openApp(context))
            .addAction(Notification.Action.Builder(Icon.createWithResource(context, R.drawable.ic_tile), "Desligar", off).build())
            .build()
    }

    fun offAtText(context: Context) = Prefs.offAt(context).takeIf { it > 0 }
        ?.let { "desliga às " + DateFormat.getTimeFormat(context).format(Date(it)) }

    fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )
}

object Prefs {
    private fun prefs(context: Context) = context.getSharedPreferences("proxy", Context.MODE_PRIVATE)

    fun host(context: Context) = prefs(context).getString("host", "").orEmpty()
    fun port(context: Context) = prefs(context).getInt("port", 8888)
    fun autoOff(context: Context) = prefs(context).getBoolean("autoOff", true)
    fun address(context: Context) = "${host(context)}:${port(context)}"

    fun save(context: Context, host: String, port: Int) =
        prefs(context).edit().putString("host", host).putInt("port", port).apply()

    fun setAutoOff(context: Context, value: Boolean) = prefs(context).edit().putBoolean("autoOff", value).apply()

    // Minutes the proxy stays on before turning itself off (0 = never); offAt is the deadline of the current session.
    fun timerMinutes(context: Context) = prefs(context).getInt("timerMinutes", 0)
    fun setTimerMinutes(context: Context, minutes: Int) = prefs(context).edit().putInt("timerMinutes", minutes).apply()
    fun offAt(context: Context) = prefs(context).getLong("offAt", 0)
    fun setOffAt(context: Context, at: Long) = prefs(context).edit().putLong("offAt", at).apply()

    fun restartTimer(context: Context) =
        setOffAt(context, timerMinutes(context).takeIf { it > 0 }?.let { System.currentTimeMillis() + it * 60_000L } ?: 0)
}
