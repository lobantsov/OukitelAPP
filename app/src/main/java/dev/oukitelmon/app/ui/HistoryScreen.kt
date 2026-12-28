package dev.oukitelmon.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.PowerOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.oukitelmon.app.EventText
import dev.oukitelmon.app.MainViewModel
import dev.oukitelmon.protocol.EventType
import dev.oukitelmon.protocol.StationEvent
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(vm: MainViewModel, modifier: Modifier) {
    val events by vm.events.collectAsStateWithLifecycle()
    val background by vm.backgroundEnabled.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    var diagText by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.setBackground(true) }

    fun askBatteryExemption() {
        if (vm.isIgnoringBatteryOptimizations()) return
        runCatching {
            ctx.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(android.net.Uri.parse("package:" + ctx.packageName)),
            )
        }
    }

    fun enableBackground(on: Boolean) {
        if (on) askBatteryExemption() // otherwise the system may kill monitoring at night
        if (on && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.setBackground(on)
    }

    HistoryContent(events, background, vm.appVersion, ::enableBackground, { confirmClear = true },
        { scope.launch { diagText = vm.diagnostics() } }, modifier)

    diagText?.let { text ->
        AlertDialog(
            onDismissRequest = { diagText = null },
            title = { Text("Діагностика") },
            text = {
                Text(
                    text.ifBlank { "Поки порожньо" },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton({ clipboard.setText(AnnotatedString(text)); diagText = null }) { Text("Копіювати") } },
            dismissButton = { TextButton({ diagText = null }) { Text("Закрити") } },
        )
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Очистити історію?") },
        text = { Text("Усі збережені події буде видалено з телефона.") },
        confirmButton = { TextButton({ confirmClear = false; vm.clearHistory() }) { Text("Очистити", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Скасувати") } },
    )
}

@Composable
internal fun HistoryContent(
    events: List<StationEvent>,
    background: Boolean,
    version: String,
    onBackground: (Boolean) -> Unit,
    onClear: () -> Unit,
    onDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.toggleable(background, role = Role.Switch, onValueChange = onBackground).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Стежити у фоні", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Сповіщення про зарядку і зникнення світла, навіть коли апка закрита. " +
                                "Працює, поки є зв'язок зі станцією (вдома через Wi-Fi, поза домом через хмару).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(background, null)
                }
            }
        }
        if (events.isEmpty()) {
            item {
                Text("Подій ще немає. Тут з'являться початок і кінець зарядки, зникнення і повернення світла.",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 24.dp))
            }
        }
        var lastDay: String? = null
        events.forEach { e ->
            val day = dayLabel(e.timeMs)
            if (day != lastDay) {
                lastDay = day
                item(key = "day-$day-${e.timeMs}") {
                    Text(day, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                }
            }
            item(key = "${e.type}-${e.timeMs}") { EventRow(e) }
        }
        if (events.isNotEmpty()) item {
            TextButton(onClear, Modifier.fillMaxWidth()) { Text("Очистити історію") }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Версія $version", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onDiagnostics) { Text("Діагностика") }
            }
        }
    }
}

@Composable
private fun EventRow(e: StationEvent) {
    val (icon, bright) = style(e.type)
    val color = iconShade(bright)
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(EventText.title(e), fontWeight = FontWeight.Medium)
            val d = EventText.details(e)
            if (d.isNotEmpty()) Text(d, style = MaterialTheme.typography.bodySmall, color = secondary)
        }
        Spacer(Modifier.width(8.dp))
        Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(e.timeMs)), style = MaterialTheme.typography.labelMedium, color = secondary)
    }
}

private fun style(t: EventType): Pair<ImageVector, Color> = when (t) {
    EventType.CHARGE_STARTED -> Icons.Filled.Bolt to Green
    EventType.CHARGE_FINISHED -> Icons.Filled.BatteryFull to Green
    EventType.POWER_LOST -> Icons.Filled.PowerOff to Red
    EventType.POWER_RESTORED -> Icons.Filled.Power to Green
    EventType.LINK_LOST -> Icons.Filled.WifiOff to Amber
    EventType.LINK_RESTORED -> Icons.Filled.Wifi to Amber
}

private fun dayLabel(ms: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    return when {
        same(c, today) -> "Сьогодні"
        same(c, yesterday) -> "Вчора"
        else -> SimpleDateFormat("d MMMM", Locale.forLanguageTag("uk")).format(Date(ms))
    }
}
