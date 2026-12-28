package dev.oukitelmon.app.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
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
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun AppRoot(vm: MainViewModel) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(AppTheme.colors.background)) {
        when (val s = screen) {
            Screen.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = AppTheme.colors.secondaryLabel)
            is Screen.Login -> LoginScreen(s, vm::login, vm::showManual)
            is Screen.Manual -> ManualScreen(s, vm::importShare, vm::scan, vm::saveManual, vm::showLogin)
            is Screen.PickDevice -> PickDeviceScreen(s, vm::pick)
            is Screen.Dashboard -> DashboardScreen(s.name, vm)
        }
    }
}

/** Layout shared by the screens before a station is connected. */
@Composable
private fun SetupScreen(title: String, intro: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = ScreenMargin).padding(top = 40.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = AppType.largeTitle, color = AppTheme.colors.label, modifier = Modifier.semantics { heading() })
            intro?.let { Text(it, style = AppType.body, color = AppTheme.colors.secondaryLabel) }
        }
        content()
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(text, style = AppType.subhead, color = AppTheme.colors.redText, modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
internal fun LoginScreen(s: Screen.Login, onLogin: (Region, String, String, Boolean) -> Unit, onManual: () -> Unit) {
    var remember by rememberSaveable { mutableStateOf(true) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var region by rememberSaveable { mutableStateOf(Region.EU) }
    SetupScreen(
        "Oukitel Monitor",
        "Увійди акаунтом WonderFree один раз, щоб отримати ключ станції. Далі вдома дані йдуть напряму по Wi-Fi.",
    ) {
        Group {
            FieldRow("Email", email, { email = it }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            RowDivider()
            FieldRow("Пароль", password, { password = it }, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        }
        Column {
            GroupHeader("Регіон акаунта")
            SegmentedControl(Region.entries, region, { region = it }, Modifier.fillMaxWidth()) { it.name }
        }
        Group(footer = if (remember) "Поза домом дані йтимуть через хмару" else "Пароль використається один раз, далі тільки Wi-Fi") {
            SwitchRow("Запам'ятати пароль", remember, { remember = it })
        }
        s.error?.let { ErrorText(it) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CapsuleButton("Увійти", { onLogin(region, email, password, remember) }, Modifier.fillMaxWidth(),
                enabled = email.isNotBlank() && password.isNotEmpty(), busy = s.busy)
            CapsuleButton("У мене вже є ключ станції", onManual, Modifier.fillMaxWidth(), ButtonKind.Plain)
        }
    }
}

@Composable
internal fun ManualScreen(
    s: Screen.Manual,
    onCode: (String) -> Unit,
    onScan: () -> Unit,
    onSave: (name: String, mac: String, key: String, productKey: String) -> Unit,
    onBack: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("Oukitel P2001E Plus") }
    var mac by rememberSaveable { mutableStateOf("") }
    var key by rememberSaveable { mutableStateOf("") }
    var pk by rememberSaveable { mutableStateOf("p11wN7") }
    var code by rememberSaveable { mutableStateOf("") }
    var errorIsAboutCode by rememberSaveable { mutableStateOf(false) } // shows the error next to the button that caused it
    BackHandler(onBack = onBack)
    SetupScreen("Вхід без акаунта") {
        Group(header = "Код доступу", footer = "Є код від когось із сім'ї? Встав його сюди.") {
            FieldRow("Код (oukitel://…)", code, { code = it }, singleLine = false)
        }
        if (errorIsAboutCode) s.error?.let { ErrorText(it) }
        CapsuleButton("Підключитись за кодом", { errorIsAboutCode = true; onCode(code) }, Modifier.fillMaxWidth(), enabled = code.isNotBlank())

        Group(
            header = "Або ключ вручну",
            footer = "Працює тільки вдома в Wi-Fi. Потрібен ключ станції (authKey): його видає лише хмара Oukitel, " +
                "тому дістати його без акаунта можна тільки звідти, де він уже є, наприклад з Home Assistant.",
        ) {
            FieldRow("MAC станції", mac, { mac = it })
            RowDivider()
            if (s.scanning) GroupRow {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AppTheme.colors.secondaryLabel)
                Text("Шукаю станцію…", style = AppType.body, color = AppTheme.colors.secondaryLabel)
            } else ActionRow("Знайти в цій Wi-Fi", { errorIsAboutCode = false; onScan() })
            s.found.forEach { st ->
                RowDivider()
                GroupRow(Modifier.clickable { st.mac?.let { mac = it } }) {
                    Icon(Icons.Rounded.Wifi, null, tint = AppTheme.colors.secondaryLabel)
                    Column {
                        Text(st.mac ?: "MAC невідомий", style = AppType.body, color = AppTheme.colors.label)
                        Footnote(st.ip)
                    }
                }
            }
            RowDivider()
            FieldRow("Ключ (authKey, base64)", key, { key = it })
            RowDivider()
            FieldRow("Назва", name, { name = it })
            RowDivider()
            FieldRow("productKey", pk, { pk = it })
        }
        if (!errorIsAboutCode) s.error?.let { ErrorText(it) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CapsuleButton("Підключитись", { errorIsAboutCode = false; onSave(name, mac, key, pk) }, Modifier.fillMaxWidth(),
                ButtonKind.Gray, enabled = mac.isNotBlank() && key.isNotBlank())
            CapsuleButton("Назад до входу", onBack, Modifier.fillMaxWidth(), ButtonKind.Plain)
        }
    }
}

@Composable
private fun PickDeviceScreen(s: Screen.PickDevice, onPick: (CloudDevice) -> Unit) {
    SetupScreen("Обери станцію") {
        Group {
            s.devices.forEachIndexed { i, d ->
                if (i > 0) RowDivider()
                GroupRow(Modifier.clickable(enabled = !s.busy) { onPick(d) }) {
                    Column {
                        Text(d.name, style = AppType.body, color = AppTheme.colors.label)
                        Footnote(d.deviceKey)
                    }
                }
            }
        }
        if (s.busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = AppTheme.colors.secondaryLabel)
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
    val stationScroll = rememberScrollState()
    val historyScroll = rememberLazyListState()
    LaunchedEffect(toast) { toast?.let { snackbar.showSnackbar(it); vm.toastShown() } }

    DashboardFrame(tab, { tab = it }, snackbar) { pad ->
        if (tab == 0) StationScreen(name, st, vm::setSwitch, { showShare = true }, { confirmLogout = true }, pad, stationScroll) { UpdateCard() }
        else HistoryScreen(vm, pad, historyScroll)
    }

    if (showShare) ShareSheet(vm.shareCode()) { showShare = false }
    if (confirmLogout) ConfirmAlert(
        "Вийти з акаунта?", "Збережений ключ станції буде видалено з телефона.", "Вийти",
        onConfirm = { confirmLogout = false; vm.logout() }, onDismiss = { confirmLogout = false },
    )
}

/** Tab bar floating over the content; the content gets the padding it needs to scroll clear of it. */
@Composable
internal fun DashboardFrame(
    tab: Int,
    onTab: (Int) -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable (PaddingValues) -> Unit,
) {
    val c = AppTheme.colors
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val barSpace = with(LocalDensity.current) { 86.dp + (13.sp.toDp() - 13.dp).coerceAtLeast(0.dp) }
    Box(Modifier.fillMaxSize().background(c.background)) {
        content(PaddingValues(top = safe.calculateTopPadding() + 56.dp, bottom = safe.calculateBottomPadding() + barSpace))
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(safe.calculateBottomPadding() + barSpace)
                .background(Brush.verticalGradient(listOf(c.background.copy(alpha = 0f), c.background))),
        )
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SnackbarHost(snackbar) { Snackbar(it, containerColor = c.elevated, contentColor = c.label) }
            FloatingTabBar(
                listOf(TabItem("Станція", Icons.Rounded.BatteryChargingFull), TabItem("Історія", Icons.Rounded.History)), tab, onTab,
            )
        }
    }
}

@Composable
internal fun StationScreen(
    name: String,
    st: StationState,
    onSwitch: (Int, Boolean) -> Unit,
    onShare: () -> Unit,
    onLogout: () -> Unit,
    pad: PaddingValues,
    scroll: ScrollState = rememberScrollState(),
    updateCard: @Composable () -> Unit = {},
) {
    val threshold = with(LocalDensity.current) { 44.dp.toPx() }
    val collapsed by remember(threshold) { derivedStateOf { scroll.value > threshold } }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(pad).padding(horizontal = ScreenMargin),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(name, style = AppType.largeTitle, color = AppTheme.colors.label, modifier = Modifier.semantics { heading() })
                LinkStatus(st)
            }
            updateCard()
            BatteryCard(st)
            PowerCards(st)
            OutputsGroup(st, onSwitch)
            DetailsGroup(st)
            Group(Modifier.padding(top = 8.dp)) { ActionRow("Вийти з акаунта", onLogout, destructive = true) }
        }
        TopBar(name, collapsed) { CircleIconButton(Icons.Rounded.GroupAdd, "Додати в сім'ю", onShare) }
    }
}

private fun usbTotal(st: StationState): Double? {
    val parts = listOfNotNull(st.sub(Tag.USB_INFO, 2), st.sub(Tag.USB_INFO, 3), st.sub(Tag.TYPEC_INFO, 2),
        st.sub(Tag.TYPEC_INFO, 5), st.sub(Tag.TYPEC_INFO, 6), st.sub(Tag.TYPEC_INFO, 7))
    return if (parts.isEmpty()) null else parts.sum()
}

@Composable
private fun LinkStatus(st: StationState) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1_000); now = System.currentTimeMillis() } }
    val age = if (st.lastUpdateMs == 0L) null else ((now - st.lastUpdateMs) / 1000).coerceAtLeast(0)
    val c = AppTheme.colors
    val (icon, label) = when (st.link) {
        Link.LAN -> Icons.Rounded.Wifi to "Wi-Fi"
        Link.CLOUD -> Icons.Rounded.Cloud to "Хмара"
        Link.CONNECTING -> Icons.Rounded.Wifi to "Підключення…"
        Link.OFFLINE -> Icons.Rounded.CloudOff to "Офлайн"
    }
    val color = if (st.link == Link.OFFLINE) c.redText else c.secondaryLabel
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = color)
        Text(if (age != null) "$label · ${if (age < 60) "$age с" else formatMinutes((age / 60).toInt())} тому" else label, style = AppType.subhead, color = color)
    }
    st.message?.let { Footnote(it) }
}

/** The answer people open the app for during a blackout: how long the station will last. */
@Composable
private fun BatteryCard(st: StationState) {
    val c = AppTheme.colors
    val pct = st.num(Tag.BATTERY_PERCENT)
    val level by animateFloatAsState(((pct ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f), label = "battery")
    val input = st.num(Tag.INPUT_POWER) ?: 0.0
    val output = st.num(Tag.OUTPUT_POWER) ?: 0.0
    val charging = input > output && input > 0
    val status = if (charging) "Заряджається" else if (output > 0) "Розряджається" else "Очікування"
    val minutes = (if (charging) st.num(Tag.CHARGING_MINUTES) else st.num(Tag.REMAINING_MINUTES))?.takeIf { it > 0 }?.toInt()
    val fill = when { pct == null -> c.fill; pct < 20 -> c.red; pct < 50 -> c.amber; else -> c.green }

    Group {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                if (minutes != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (charging) Icon(Icons.Rounded.Bolt, null, Modifier.size(18.dp), tint = c.greenText)
                    Text(status, style = AppType.subhead.copy(fontWeight = FontWeight.SemiBold), color = if (charging) c.greenText else c.secondaryLabel)
                }
                Text(minutes?.let(::formatMinutes) ?: status, style = AppType.largeTitle, color = c.label)
                if (minutes != null) Text(if (charging) "до повного заряду" else "залишилось", style = AppType.subhead, color = c.secondaryLabel)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                BatteryShape(level, fill, Modifier.weight(1f).height(48.dp))
                Text(pct?.let { "${it.roundToInt()}%" } ?: "—", style = AppType.title1, color = c.label)
            }
            val temperature = st.num(Tag.TEMPERATURE)?.let { "Температура ${it.roundToInt()} °C" }
            if (isLargeText()) Column {
                Footnote(CAPACITY)
                temperature?.let { Footnote(it) }
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Footnote(CAPACITY)
                temperature?.let { Footnote(it) }
            }
        }
    }
}

private const val CAPACITY = "Ємність 2048 Wh"

/** Battery lying on its side, like the status bar icon, filled to [level] (0..1). */
@Composable
private fun BatteryShape(level: Float, fill: Color, modifier: Modifier) {
    val track = AppTheme.colors.fill
    Canvas(modifier) {
        val nub = 5.dp.toPx()
        val gap = 3.dp.toPx()
        val body = Size(size.width - nub - gap, size.height)
        val r = CornerRadius(14.dp.toPx())
        val shape = Path().apply { addRoundRect(RoundRect(0f, 0f, body.width, body.height, r)) }
        clipPath(shape) {
            drawRect(track, size = body)
            drawRect(fill, size = Size(body.width * level, body.height))
        }
        val nubHeight = size.height * 0.36f
        drawRoundRect(track, Offset(size.width - nub, (size.height - nubHeight) / 2), Size(nub, nubHeight), CornerRadius(nub / 2))
    }
}

private fun formatMinutes(m: Int): String = if (m >= 60) "${m / 60} год ${m % 60} хв" else "$m хв"

@Composable
private fun PowerCards(st: StationState) {
    val input = listOf("Мережа" to st.num(Tag.AC_INPUT_POWER), "Сонце" to st.num(Tag.SOLAR_INPUT_POWER))
    val output = listOf("AC" to st.sub(Tag.AC_INFO, 2), "12V" to st.sub(Tag.DC_INFO, 2), "USB" to usbTotal(st))
    if (isLargeText()) {
        PowerCard("Вхід", Icons.Rounded.ArrowDownward, st.num(Tag.INPUT_POWER), Modifier, input)
        PowerCard("Вихід", Icons.Rounded.ArrowUpward, st.num(Tag.OUTPUT_POWER), Modifier, output)
    } else Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PowerCard("Вхід", Icons.Rounded.ArrowDownward, st.num(Tag.INPUT_POWER), Modifier.weight(1f).fillMaxHeight(), input)
        PowerCard("Вихід", Icons.Rounded.ArrowUpward, st.num(Tag.OUTPUT_POWER), Modifier.weight(1f).fillMaxHeight(), output)
    }
}

@Composable
private fun PowerCard(title: String, icon: ImageVector, total: Double?, modifier: Modifier, parts: List<Pair<String, Double?>>) {
    val c = AppTheme.colors
    Column(
        modifier.fillMaxWidth().background(c.cell, RoundedCornerShape(GroupRadius)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, Modifier.size(18.dp), tint = c.secondaryLabel)
            Text(title, style = AppType.subhead.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel)
        }
        Text(
            buildAnnotatedString {
                if (total == null) append("—") else {
                    append("${total.roundToInt()}")
                    withStyle(SpanStyle(fontSize = AppType.headline.fontSize, color = c.secondaryLabel)) { append(" W") }
                }
            },
            style = AppType.title1, color = c.label,
        )
        Spacer(Modifier.height(4.dp))
        parts.forEach { (label, v) ->
            if (v != null) Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, style = AppType.subhead, color = c.secondaryLabel)
                Text("${v.roundToInt()} W", style = AppType.subhead, color = c.label)
            }
        }
    }
}

@Composable
private fun OutputsGroup(st: StationState, onSwitch: (Int, Boolean) -> Unit) {
    val lan = st.link == Link.LAN
    Group(
        Modifier.padding(top = 8.dp), header = "Виходи",
        footer = if (lan) null else "Перемикачі працюють, коли телефон у тій самій Wi-Fi, що й станція.",
    ) {
        listOf(Tag.AC_OUTPUT to "AC 230V", Tag.DC_OUTPUT to "DC 12V", Tag.USB_OUTPUT to "USB").forEachIndexed { i, (tag, label) ->
            if (i > 0) RowDivider()
            SwitchRow(label, st.bool(tag) == true, { onSwitch(tag, it) }, enabled = lan && st.bool(tag) != null)
        }
    }
}

@Composable
private fun DetailsGroup(st: StationState) {
    val rows = listOfNotNull(
        st.sub(Tag.AC_INFO, 3)?.let { "Напруга AC" to "${it.roundToInt()} V" },
        st.sub(Tag.DC_INFO, 3)?.let { "Напруга 12V" to "%.1f V".format(it) },
        (st.values[Tag.INVERTER_VERSION] as? String)?.let { "Прошивка інвертора" to it },
        (st.values[Tag.BMS_VERSION] as? String)?.let { "Прошивка BMS" to it },
    )
    if (rows.isEmpty()) return
    Group(Modifier.padding(top = 8.dp), header = "Деталі") {
        rows.forEachIndexed { i, (k, v) ->
            if (i > 0) RowDivider()
            ValueRow(k, v)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareSheet(code: String?, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AppTheme.colors.background) {
        ShareContent(
            enabled = code != null,
            onSend = {
                if (code != null) {
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, code) }
                    ctx.startActivity(Intent.createChooser(send, "Поділитися доступом"))
                }
                onDismiss()
            },
            onCopy = { if (code != null) clipboard.setText(AnnotatedString(code)) },
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun ShareContent(enabled: Boolean, onSend: () -> Unit, onCopy: () -> Unit, onDismiss: () -> Unit) {
    val c = AppTheme.colors
    var copied by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Додати в сім'ю", style = AppType.title1, color = c.label, modifier = Modifier.semantics { heading() })
        Text(
            "Надішли цей код людині. Вона встановлює апку, тисне \"У мене вже є ключ станції\" і вставляє код. " +
                "Керувати станцією зможе, коли буде в тій самій Wi-Fi.",
            style = AppType.body, color = c.label,
        )
        Text("Код дає повний доступ до станції, тому надсилай його лише своїм.", style = AppType.subhead, color = c.redText)
        Spacer(Modifier.height(4.dp))
        CapsuleButton("Надіслати", onSend, Modifier.fillMaxWidth(), enabled = enabled)
        CapsuleButton(if (copied) "Скопійовано" else "Копіювати код", { onCopy(); copied = true }, Modifier.fillMaxWidth(), ButtonKind.Gray, enabled = enabled)
        CapsuleButton("Закрити", onDismiss, Modifier.fillMaxWidth(), ButtonKind.Plain)
    }
}
