package com.leandro.devdeck

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Runs only while the proxy is on and owns its notification. Probes the proxy every 15 s and right after the default
 * network changes; two misses in a row turn it off. Polling, because neither closing Charles nor dropping Wi-Fi
 * (with mobile data already up) produces a "new network" event.
 */
class ProxyService : Service() {
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private var misses = 0

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            // A network that has just become default may not route yet.
            executor.schedule(::check, 3, TimeUnit.SECONDS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        executor.scheduleWithFixedDelay(::check, 15, 15, TimeUnit.SECONDS)
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(networkCallback)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Called again on every sync, so the notification follows address changes.
        val notification = Proxy.activeNotification(this, Proxy.current(this))
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Proxy.ID_ACTIVE, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Proxy.ID_ACTIVE, notification)
        }
        return START_STICKY
    }

    private fun check() {
        val (host, port) = Proxy.currentTarget(this) ?: return stopSelf()
        if (!Prefs.autoOff(this)) return
        misses = if (Proxy.reachable(host, port)) 0 else misses + 1
        if (misses >= 2) Proxy.autoOff(this)
    }

    override fun onDestroy() {
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkCallback)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null
}
