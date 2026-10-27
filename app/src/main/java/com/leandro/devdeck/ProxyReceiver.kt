package com.leandro.devdeck

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ProxyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Proxy.ACTION_OFF -> Proxy.disable(context)
            // The proxy setting survives a reboot, the watchdog service does not.
            Intent.ACTION_BOOT_COMPLETED -> Proxy.sync(context)
        }
    }
}
