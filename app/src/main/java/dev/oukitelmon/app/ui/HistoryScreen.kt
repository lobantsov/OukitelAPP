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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.PowerOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.oukitelmon.app.EventText
import dev.oukitelmon.app.MainViewModel
import dev.oukitelmon.protocol.EventType
import dev.oukitelmon.protocol.StationEvent
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: MainViewModel, pad: PaddingValues, list: LazyListState) {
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

    HistoryContent(
        events, background, vm.appVersion, ::enableBackground, { confirmClear = true },
        { scope.launch { diagText = vm.diagnostics() } }, pad, list,
    )

    diagText?.let { text ->
        ModalBottomSheet(onDismissRequest = { diagText = null }, containerColor = AppTheme.colors.background) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Діагностика", style = AppType.title1, color = AppTheme.colors.label, modifier = Modifier.semantics { heading() })
                Text(
                    text.ifBlank { "Поки порожньо" },
                    style = AppType.footnote, fontFamily = FontFamily.Monospace, color = AppTheme.colors.label,
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                )
                CapsuleButton("Копіювати", { clipboard.setText(AnnotatedString(text)); diagText = null }, Modifier.fillMaxWidth())
                CapsuleButton("Закрити", { diagText = null }, Modifier.fillMaxWidth(), ButtonKind.Plain)
            }
        }
    }

    if (confirmClear) ConfirmAlert(
        "Очистити історію?", "Усі збережені події буде видалено з телефона.", "Очистити",
        onConfirm = { confirmClear = false; vm.clearHistory() }, onDismiss = { confirmClear = false },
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
    pad: PaddingValues,
    list: LazyListState = rememberLazyListState(),
) {
    val threshold = with(LocalDensity.current) { 36.dp.toPx() }
    val collapsed by remember(threshold) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > threshold } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), state = list,
            contentPadding = PaddingValues(ScreenMargin, pad.calculateTopPadding(), ScreenMargin, pad.calculateBottomPadding()),
        ) {
            item {
                Text("Історія", style = AppType.largeTitle, color = AppTheme.colors.label,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 16.dp).semantics { heading() })
            }
            item {
                Group(
                    footer = "Сповіщення про зарядку і зникнення світла, навіть коли апка закрита. " +
                        "Працює, поки є зв'язок зі станцією (вдома через Wi-Fi, поза домом через хмару).",
                ) { SwitchRow("Стежити у фоні", background, onBackground) }
            }
            if (events.isEmpty()) item {
                Text("Подій ще немає. Тут з'являться початок і кінець зарядки, зникнення і повернення світла.",
                    style = AppType.body, color = AppTheme.colors.secondaryLabel, modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp))
            }
            // One lazy item per event, shaped so that each day reads as one group.
            val days = events.map { dayLabel(it.timeMs) }
            events.forEachIndexed { i, e ->
                val first = i == 0 || days[i - 1] != days[i]
                val last = i == events.lastIndex || days[i + 1] != days[i]
                if (first) item(key = "day-${days[i]}-${e.timeMs}") { GroupHeader(days[i], Modifier.padding(top = 24.dp)) }
                item(key = "${e.type}-${e.timeMs}") { EventRow(e, first, last) }
            }
            item {
                Group(Modifier.padding(top = 24.dp)) {
                    ValueRow("Версія", version)
                    RowDivider()
                    ActionRow("Діагностика", onDiagnostics)
                    if (events.isNotEmpty()) {
                        RowDivider()
                        ActionRow("Очистити історію", onClear, destructive = true)
                    }
                }
            }
        }
        TopBar("Історія", collapsed)
    }
}

@Composable
private fun EventRow(e: StationEvent, first: Boolean, last: Boolean) {
    val c = AppTheme.colors
    val (icon, color) = style(e.type)
    val top = if (first) GroupRadius else 0.dp
    val bottom = if (last) GroupRadius else 0.dp
    Column(Modifier.fillMaxWidth().background(c.cell, RoundedCornerShape(top, top, bottom, bottom))) {
        GroupRow(Modifier.semantics(mergeDescendants = true) {}) {
            Box(Modifier.size(34.dp).background(color.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(EventText.title(e), style = AppType.body, color = c.label)
                val d = EventText.details(e)
                if (d.isNotEmpty()) Footnote(d)
            }
            Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(e.timeMs)), style = AppType.subhead, color = c.secondaryLabel)
        }
        if (!last) RowDivider(startInset = 62.dp)
    }
}

@Composable
private fun style(t: EventType): Pair<ImageVector, Color> = when (t) {
    EventType.CHARGE_STARTED -> Icons.Rounded.Bolt to AppTheme.colors.greenText
    EventType.CHARGE_FINISHED -> Icons.Rounded.BatteryFull to AppTheme.colors.greenText
    EventType.POWER_LOST -> Icons.Rounded.PowerOff to AppTheme.colors.redText
    EventType.POWER_RESTORED -> Icons.Rounded.Power to AppTheme.colors.greenText
    EventType.LINK_LOST -> Icons.Rounded.WifiOff to AppTheme.colors.amberText
    EventType.LINK_RESTORED -> Icons.Rounded.Wifi to AppTheme.colors.amberText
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
