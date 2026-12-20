package dev.oukitelmon.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.oukitelmon.protocol.EventType
import dev.oukitelmon.protocol.StationEvent
import dev.oukitelmon.protocol.StationState
import dev.oukitelmon.protocol.Tag
import kotlin.math.roundToInt

class Notifier(private val ctx: Context) {
    init {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_EVENTS, "Події станції", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Зарядка, зникнення і повернення світла, втрата зв'язку"
        })
        nm.createNotificationChannel(NotificationChannel(CH_MONITOR, "Фоновий моніторинг", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Постійне сповіщення, поки апка стежить за станцією"
            setShowBadge(false)
        })
    }

    fun notifyEvent(e: StationEvent, station: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val (title, text) = EventText.title(e) to EventText.details(e)
        val n = NotificationCompat.Builder(ctx, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle(title)
            .setContentText("$station · $text")
            .setWhen(e.timeMs).setShowWhen(true)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .setPriority(if (e.type == EventType.POWER_LOST) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .build()
        NotificationManagerCompat.from(ctx).notify((e.timeMs % Int.MAX_VALUE).toInt(), n)
    }

    fun monitorNotification(st: StationState, station: String): Notification {
        val pct = st.num(Tag.BATTERY_PERCENT)?.roundToInt()
        val inW = st.num(Tag.INPUT_POWER)?.roundToInt() ?: 0
        val outW = st.num(Tag.OUTPUT_POWER)?.roundToInt() ?: 0
        val text = if (pct == null) "Підключення…" else "$pct% · вхід $inW W · вихід $outW W"
        return NotificationCompat.Builder(ctx, CH_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_bolt)
            .setContentTitle(station)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .build()
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CH_EVENTS = "events"
        const val CH_MONITOR = "monitor"
        const val MONITOR_ID = 1
    }
}

/** Ukrainian texts for events, shared by notifications and the history screen. */
object EventText {
    fun title(e: StationEvent): String = when (e.type) {
        EventType.CHARGE_STARTED -> "Зарядка почалась"
        EventType.CHARGE_FINISHED -> if ((e.battery ?: 0) >= 99) "Станцію заряджено" else "Зарядка зупинилась"
        EventType.POWER_LOST -> "Зникло світло, станція в режимі ДБЖ"
        EventType.POWER_RESTORED -> "Світло повернулось"
        EventType.LINK_LOST -> "Немає зв'язку зі станцією"
        EventType.LINK_RESTORED -> "Зв'язок відновлено"
    }

    fun details(e: StationEvent): String {
        val parts = mutableListOf<String>()
        e.battery?.let { parts += "$it%" }
        when (e.type) {
            EventType.CHARGE_STARTED -> {
                e.watts?.let { parts += "$it W" }
                when (e.source) { "solar" -> parts += "від сонця"; "grid+solar" -> parts += "мережа і сонце"; "grid" -> parts += "від мережі" }
            }
            EventType.CHARGE_FINISHED -> {
                val from = e.fromBattery
                val to = e.battery
                if (from != null && to != null) parts += "+${to - from}%"
                e.sinceMs?.let { parts += "за ${duration(e.timeMs - it)}" }
            }
            EventType.POWER_LOST -> e.watts?.let { parts += "навантаження $it W" }
            EventType.LINK_LOST -> parts += "можливо, вимкнувся роутер або станція"
            else -> {}
        }
        return parts.joinToString(" · ")
    }

    fun duration(ms: Long): String {
        val m = (ms / 60_000).coerceAtLeast(0)
        return if (m >= 60) "${m / 60} год ${m % 60} хв" else "$m хв"
    }
}
