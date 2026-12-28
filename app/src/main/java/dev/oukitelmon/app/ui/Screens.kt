package dev.oukitelmon.app.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.oukitelmon.app.MainViewModel
import dev.oukitelmon.app.Screen
import dev.oukitelmon.protocol.CloudDevice
import dev.oukitelmon.protocol.Link
import dev.oukitelmon.protocol.Region
import dev.oukitelmon.protocol.StationState
import dev.oukitelmon.protocol.Tag
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun AppRoot(vm: MainViewModel) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { // gives text the theme's color
        when (val s = screen) {
            Screen.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            is Screen.Login -> LoginScreen(s, vm::login, vm::showManual)
            is Screen.Manual -> ManualScreen(s, vm)
            is Screen.PickDevice -> PickDeviceScreen(s, vm::pick)
            is Screen.Dashboard -> DashboardScreen(s.name, vm)
        }
    }
}

@Composable
internal fun LoginScreen(s: Screen.Login, onLogin: (Region, String, String, Boolean) -> Unit, onManual: () -> Unit) {
    var remember by rememberSaveable { mutableStateOf(true) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf(Region.EU) }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Text("Oukitel Monitor", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Увійди акаунтом WonderFree один раз, щоб отримати ключ станції. Далі вдома дані йдуть напряму по Wi-Fi.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text("Пароль") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
        Text("Регіон акаунта", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Region.entries.forEach { r -> FilterChip(region == r, { region = r }, label = { Text(r.name) }) }
        }
        Row(
            Modifier.fillMaxWidth().toggleable(remember, role = Role.Checkbox) { remember = it }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(remember, null)
            Column {
                Text("Запам'ятати пароль")
                Text(
                    if (remember) "Поза домом дані йтимуть через хмару" else "Пароль використається один раз, далі тільки Wi-Fi",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = { onLogin(region, email, password, remember) },
            enabled = !s.busy && email.isNotBlank() && password.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (s.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Увійти")
        }
        TextButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) { Text("У мене вже є ключ станції") }
    }
}

@Composable
private fun ManualScreen(s: Screen.Manual, vm: MainViewModel) {
    var name by rememberSaveable { mutableStateOf("Oukitel P2001E Plus") }
    var mac by rememberSaveable { mutableStateOf("") }
    var key by rememberSaveable { mutableStateOf("") }
    var pk by rememberSaveable { mutableStateOf("p11wN7") }
    BackHandler(onBack = vm::showLogin)
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(32.dp))
        Text("Вхід без акаунта", style = MaterialTheme.typography.headlineSmall)
        Text("Є код доступу від когось із сім'ї? Встав його сюди:", style = MaterialTheme.typography.bodyMedium)
        var code by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(code, { code = it }, label = { Text("Код доступу (oukitel://…)") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { vm.importShare(code) }, enabled = code.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Підключитись за кодом") }
        HorizontalDivider()
        Text("Або введи ключ вручну:", style = MaterialTheme.typography.bodyMedium)
        Text(
            "Працює тільки вдома в Wi-Fi. Потрібен ключ станції (authKey): його видає лише хмара Oukitel, " +
                "тому дістати його без акаунта можна тільки звідти, де він уже є, наприклад з Home Assistant.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(mac, { mac = it }, label = { Text("MAC станції") }, singleLine = true, modifier = Modifier.weight(1f))
            Button(onClick = vm::scan, enabled = !s.scanning) {
                if (s.scanning) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Знайти")
            }
        }
        s.found.forEach { st ->
            Card(Modifier.fillMaxWidth().clickable { st.mac?.let { mac = it } }) {
                Column(Modifier.padding(12.dp)) {
                    Text(st.mac ?: "MAC невідомий", fontWeight = FontWeight.SemiBold)
                    Text(st.ip, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        OutlinedTextField(key, { key = it }, label = { Text("Ключ (authKey, base64)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(name, { name = it }, label = { Text("Назва") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(pk, { pk = it }, label = { Text("productKey") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(onClick = { vm.saveManual(name, mac, key, pk) }, enabled = mac.isNotBlank() && key.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text("Підключитись")
        }
        TextButton(onClick = vm::showLogin, modifier = Modifier.fillMaxWidth()) { Text("Назад до входу") }
    }
}

@Composable
private fun PickDeviceScreen(s: Screen.PickDevice, onPick: (CloudDevice) -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(32.dp))
        Text("Обери станцію", style = MaterialTheme.typography.headlineSmall)
        s.devices.forEach { d ->
            Card(Modifier.fillMaxWidth().clickable(enabled = !s.busy) { onPick(d) }) {
                Column(Modifier.padding(16.dp)) {
                    Text(d.name, fontWeight = FontWeight.SemiBold)
                    Text(d.deviceKey, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (s.busy) CircularProgressIndicator()
    }
}

@Composable
private fun DashboardScreen(name: String, vm: MainViewModel) {
    val st by vm.station.collectAsStateWithLifecycle()
    val toast by vm.toast.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmLogout by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); vm.toastShown() } }

    DashboardContent(name, st, tab, { tab = it }, vm::setSwitch, { showShare = true }, { confirmLogout = true }, snackbar,
        updateCard = { UpdateCard() }, history = { HistoryScreen(vm, it) })

    if (showShare) ShareDialog(vm.shareCode()) { showShare = false }

    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text("Вийти з акаунта?") },
        text = { Text("Збережений ключ станції буде видалено з телефона.") },
        confirmButton = { TextButton({ confirmLogout = false; vm.logout() }) { Text("Вийти", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirmLogout = false }) { Text("Скасувати") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardContent(
    name: String,
    st: StationState,
    tab: Int,
    onTab: (Int) -> Unit,
    onSwitch: (Int, Boolean) -> Unit,
    onShare: () -> Unit,
    onLogout: () -> Unit,
    snackbar: SnackbarHostState,
    updateCard: @Composable () -> Unit,
    history: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        LinkBadge(st)
                    }
                },
                expandedHeight = TopAppBarDefaults.TopAppBarExpandedHeight * LocalDensity.current.fontScale.coerceIn(1f, 1.6f),
                actions = {
                    IconButton(onShare) { Icon(Icons.Filled.GroupAdd, "Додати в сім'ю") }
                    IconButton(onLogout) { Icon(Icons.AutoMirrored.Filled.Logout, "Вийти") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { onTab(0) }, icon = { Icon(Icons.Filled.BatteryChargingFull, null) }, label = { Text("Станція") })
                NavigationBarItem(tab == 1, { onTab(1) }, icon = { Icon(Icons.Filled.History, null) }, label = { Text("Історія") })
            }
        },
    ) { pad ->
        if (tab == 1) {
            history(Modifier.padding(pad))
            return@Scaffold
        }
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            updateCard()
            BatteryCard(st)
            val input = listOf("Мережа" to st.num(Tag.AC_INPUT_POWER), "Сонце" to st.num(Tag.SOLAR_INPUT_POWER))
            val output = listOf("AC" to st.sub(Tag.AC_INFO, 2), "12V" to st.sub(Tag.DC_INFO, 2), "USB" to usbTotal(st))
            if (isLargeText()) {
                PowerCard("Вхід", st.num(Tag.INPUT_POWER), Modifier.fillMaxWidth(), input)
                PowerCard("Вихід", st.num(Tag.OUTPUT_POWER), Modifier.fillMaxWidth(), output)
            } else Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PowerCard("Вхід", st.num(Tag.INPUT_POWER), Modifier.weight(1f).fillMaxHeight(), input)
                PowerCard("Вихід", st.num(Tag.OUTPUT_POWER), Modifier.weight(1f).fillMaxHeight(), output)
            }
            OutputsCard(st, onSwitch)
            DetailsCard(st)
            st.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

private fun usbTotal(st: StationState): Double? {
    val parts = listOfNotNull(st.sub(Tag.USB_INFO, 2), st.sub(Tag.USB_INFO, 3), st.sub(Tag.TYPEC_INFO, 2),
        st.sub(Tag.TYPEC_INFO, 5), st.sub(Tag.TYPEC_INFO, 6), st.sub(Tag.TYPEC_INFO, 7))
    return if (parts.isEmpty()) null else parts.sum()
}

@Composable
private fun LinkBadge(st: StationState) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); now = System.currentTimeMillis() } }
    val age = if (st.lastUpdateMs == 0L) null else ((now - st.lastUpdateMs) / 1000).coerceAtLeast(0)
    val (icon, label) = when (st.link) {
        Link.LAN -> Icons.Filled.Wifi to "Wi-Fi"
        Link.CLOUD -> Icons.Filled.Cloud to "Хмара"
        Link.CONNECTING -> Icons.Filled.Wifi to "Підключення…"
        Link.OFFLINE -> Icons.Filled.CloudOff to "Офлайн"
    }
    val color = if (st.link == Link.OFFLINE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = color)
        Spacer(Modifier.width(4.dp))
        val ago = age?.let { if (it < 60) "$it с" else formatMinutes((it / 60).toInt()) }
        Text(if (ago != null) "$label · $ago тому" else label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

@Composable
private fun BatteryCard(st: StationState) {
    val pct = st.num(Tag.BATTERY_PERCENT)
    val anim by animateFloatAsState(((pct ?: 0.0) / 100.0).toFloat(), label = "battery")
    val color = when { pct == null -> MaterialTheme.colorScheme.outline; pct < 20 -> Red; pct < 50 -> Amber; else -> Green }
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val input = st.num(Tag.INPUT_POWER) ?: 0.0
    val output = st.num(Tag.OUTPUT_POWER) ?: 0.0
    val gauge = @Composable {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(140.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.6f))) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 14.dp.toPx()
                val arc = Size(size.width - w, size.height - w)
                val tl = Offset(w / 2, w / 2)
                drawArc(track, 135f, 270f, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
                if (anim > 0f) drawArc(color, 135f, 270f * anim, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(pct?.let { "${it.roundToInt()}%" } ?: "—", fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Text("2048 Wh", style = MaterialTheme.typography.labelSmall, color = secondary)
            }
        }
    }
    val details = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val charging = input > output && input > 0
            Text(if (charging) "Заряджається" else if (output > 0) "Розряджається" else "Очікування",
                style = MaterialTheme.typography.titleMedium)
            val minutes = if (charging) st.num(Tag.CHARGING_MINUTES) else st.num(Tag.REMAINING_MINUTES)
            minutes?.takeIf { it > 0 }?.let {
                Column {
                    Text(if (charging) "До повного" else "Залишилось", style = MaterialTheme.typography.bodyMedium, color = secondary)
                    Text(formatMinutes(it.toInt()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            st.num(Tag.TEMPERATURE)?.let {
                Text("Температура: ${it.roundToInt()} °C", style = MaterialTheme.typography.bodySmall, color = secondary)
            }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        if (isLargeText()) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { gauge(); details() }
        else Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) { gauge(); details() }
    }
}

private fun formatMinutes(m: Int): String = if (m >= 60) "${m / 60} год ${m % 60} хв" else "$m хв"

@Composable
private fun PowerCard(title: String, total: Double?, modifier: Modifier, parts: List<Pair<String, Double?>>) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(total?.let { "${it.roundToInt()} W" } ?: "—", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            parts.forEach { (label, v) ->
                if (v != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = secondary)
                    Text("${v.roundToInt()} W", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun OutputsCard(st: StationState, onSwitch: (Int, Boolean) -> Unit) {
    val lan = st.link == Link.LAN
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Виходи", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = 8.dp))
            listOf(Tag.AC_OUTPUT to "AC 230V", Tag.DC_OUTPUT to "DC 12V", Tag.USB_OUTPUT to "USB").forEachIndexed { i, (tag, label) ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                val on = st.bool(tag) == true
                val enabled = lan && st.bool(tag) != null
                Row(
                    Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch) { onSwitch(tag, it) }
                        .heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, Modifier.weight(1f))
                    Switch(checked = on, onCheckedChange = null, enabled = enabled, colors = SwitchDefaults.colors(
                        // away from home the switches are locked, but must still show what is on
                        disabledCheckedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                    ))
                }
            }
            if (!lan) Text("Перемикачі працюють, коли телефон у тій самій Wi-Fi, що й станція.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
    }
}

@Composable
private fun DetailsCard(st: StationState) {
    val rows = listOfNotNull(
        st.sub(Tag.AC_INFO, 3)?.let { "Напруга AC" to "${it.roundToInt()} V" },
        st.sub(Tag.DC_INFO, 3)?.let { "Напруга 12V" to "%.1f V".format(it) },
        (st.values[Tag.INVERTER_VERSION] as? String)?.let { "Прошивка інвертора" to it },
        (st.values[Tag.BMS_VERSION] as? String)?.let { "Прошивка BMS" to it },
    )
    if (rows.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Деталі", style = MaterialTheme.typography.labelLarge)
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(k, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(v, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}


@Composable
private fun ShareDialog(code: String?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Додати в сім'ю") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Надішли цей код людині. Вона встановлює апку, тисне \"У мене вже є ключ станції\" і вставляє код. " +
                    "Керувати станцією зможе, коли буде в тій самій Wi-Fi.")
                Text("Код дає повний доступ до станції, тому надсилай його лише своїм.", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
                if (code != null) OutlinedButton(onClick = { clipboard.setText(AnnotatedString(code)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Копіювати код")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (code != null) {
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, code) }
                    ctx.startActivity(Intent.createChooser(send, "Поділитися доступом"))
                }
                onDismiss()
            }, enabled = code != null) { Text("Надіслати") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрити") } },
    )
}
