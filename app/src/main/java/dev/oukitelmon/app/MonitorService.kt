package dev.oukitelmon.app

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Keeps the station link and event detection alive while the app is in the background. */
class MonitorService : Service() {
    private val hub get() = (application as OukitelApp).hub
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notifier = Notifier(this)
        val first = notifier.monitorNotification(hub.state.value, hub.config.value?.name ?: "Oukitel")
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        ServiceCompat.startForeground(this, Notifier.MONITOR_ID, first, type)
        if (job == null) {
            job = hub.scope.launch {
                if (hub.config.value == null) hub.init()
                if (hub.config.value == null) { stopSelf(); return@launch }
                hub.onServiceActive(true)
                hub.state.combine(hub.config) { st, cfg -> st to (cfg?.name ?: "Oukitel") }.collect { (st, name) ->
                    runCatching {
                        NotificationManagerCompat.from(this@MonitorService)
                            .notify(Notifier.MONITOR_ID, notifier.monitorNotification(st, name))
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        job = null
        hub.onServiceActive(false)
        super.onDestroy()
    }

    companion object {
        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, MonitorService::class.java))
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, MonitorService::class.java)) }
    }
}
