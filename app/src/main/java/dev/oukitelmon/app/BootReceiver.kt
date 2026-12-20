package dev.oukitelmon.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch

/** Restarts background monitoring after a phone reboot or an app update, if it was on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val hub = (context.applicationContext as OukitelApp).hub
        val pending = goAsync()
        hub.scope.launch {
            try {
                if (hub.backgroundWanted() && hub.init() != null) MonitorService.start(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
