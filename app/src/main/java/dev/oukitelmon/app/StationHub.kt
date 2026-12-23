package dev.oukitelmon.app

import android.content.Context
import android.net.wifi.WifiManager
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import dev.oukitelmon.protocol.EventDetector
import dev.oukitelmon.protocol.EventLog
import dev.oukitelmon.protocol.StationConfig
import dev.oukitelmon.protocol.StationController
import dev.oukitelmon.protocol.StationEvent
import dev.oukitelmon.protocol.StationState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

private val Context.settings by preferencesDataStore("settings")

/**
 * App-wide owner of the station link. Lives as long as the process, so the screen and the
 * background monitoring service share one connection and one event detector.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StationHub(private val app: Context) {
    val store = SecureStore(app)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val eventLog = EventLog(File(app.filesDir, "events.jsonl"))
    private val notifier = Notifier(app)

    private val _config = MutableStateFlow<StationConfig?>(null)
    val config: StateFlow<StationConfig?> = _config.asStateFlow()

    private val _controller = MutableStateFlow<StationController?>(null)
    val controller: StateFlow<StationController?> = _controller.asStateFlow()

    val state: StateFlow<StationState> = _controller
        .flatMapLatest { it?.state ?: flowOf(StationState()) }
        .stateIn(scope, SharingStarted.Eagerly, StationState())

    private val diagFile = File(app.filesDir, "diag.log")

    /** Appends a timestamped diagnostic line (kept to the newest ~500 lines on disk). */
    fun diag(msg: String) {
        val line = java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + "  " + msg
        scope.launch(Dispatchers.IO) {
            synchronized(diagFile) {
                diagFile.appendText(line + "\n")
                if (diagFile.length() > 80_000) diagFile.writeText(diagFile.readLines().takeLast(500).joinToString("\n", postfix = "\n"))
            }
        }
    }

    suspend fun diagnostics(): String {
        val pm = app.getSystemService(android.os.PowerManager::class.java)
        val header = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}\n" +
            "стежити у фоні: ${if (backgroundWanted()) "так" else "ні"}, сервіс працює: ${if (serviceActive) "так" else "ні"}, " +
            "оптимізація батареї: ${if (pm.isIgnoringBatteryOptimizations(app.packageName)) "вимкнена" else "УВІМКНЕНА"}\n"
        val body = withContext(Dispatchers.IO) {
            synchronized(diagFile) { if (diagFile.exists()) diagFile.readLines().takeLast(300).joinToString("\n") else "" }
        }
        return header + body
    }

    fun isIgnoringBatteryOptimizations(): Boolean =
        app.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName)

    private val _events = MutableStateFlow<List<StationEvent>>(emptyList())
    val events: StateFlow<List<StationEvent>> = _events.asStateFlow()

    private val bgKey = booleanPreferencesKey("background_monitoring")
    val backgroundEnabled: StateFlow<Boolean> = app.settings.data.map { it[bgKey] ?: false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    private var uiVisible = false
    private var serviceActive = false
    private var detectorJob: Job? = null

    private val multicastLock = (app.getSystemService(Context.WIFI_SERVICE) as WifiManager)
        .createMulticastLock("oukitel-discovery").apply { setReferenceCounted(false) }

    private val initLock = Mutex()
    private var initialized = false

    /** Loads the saved station once per process (called by the screen, the service and on boot). */
    suspend fun init(): StationConfig? = initLock.withLock {
        if (!initialized) {
            initialized = true
            diag("старт процесу апки, версія ${appVersion()}")
            store.load()?.let { setConfig(it, save = false) }
            _events.value = withContext(Dispatchers.IO) { eventLog.all() }
            // The system (MIUI in particular) may have killed the service: bring it back.
            if (_config.value != null && backgroundWanted()) {
                diag("фоновий моніторинг увімкнено в налаштуваннях, перезапуск сервісу")
                runCatching { MonitorService.start(app) }.onFailure { diag("не вдалося запустити сервіс: ${it.message}") }
            }
        }
        _config.value
    }

    suspend fun setConfig(cfg: StationConfig, save: Boolean = true) {
        if (save) store.save(cfg)
        _controller.value?.stop()
        _config.value = cfg
        _controller.value = StationController(cfg, scope, onConfigChanged = { c ->
            _config.value = c
            scope.launch { store.save(c) }
        }, log = ::diag)
        startDetector()
        updateRunning()
    }

    suspend fun logout() {
        setBackground(false)
        _controller.value?.stop()
        _controller.value = null
        _config.value = null
        detectorJob?.cancel()
        store.clear()
        withContext(Dispatchers.IO) { eventLog.clear() }
        _events.value = emptyList()
        updateRunning()
    }

    suspend fun setBackground(enabled: Boolean) {
        app.settings.edit { it[bgKey] = enabled }
        if (enabled) MonitorService.start(app) else MonitorService.stop(app)
    }

    fun onUiVisible(visible: Boolean) {
        if (visible != uiVisible) diag(if (visible) "апку відкрито" else "апку згорнуто")
        uiVisible = visible; updateRunning()
    }

    fun onServiceActive(active: Boolean) {
        if (active != serviceActive) diag(if (active) "фоновий моніторинг запущено" else "фоновий моніторинг зупинено")
        serviceActive = active; updateRunning()
    }

    fun clearHistory() = scope.launch {
        withContext(Dispatchers.IO) { eventLog.clear() }
        _events.value = emptyList()
    }

    /** Keep the live link only while someone (screen or background service) needs it. */
    private fun updateRunning() {
        val c = _controller.value
        val needed = (uiVisible || serviceActive) && c != null
        if (needed) {
            multicastLock.acquire()
            c!!.setLive(uiVisible) // background-only: eco mode so the station can sleep
            c.start()
        } else { c?.stop(); multicastLock.release() }
    }

    private fun startDetector() {
        detectorJob?.cancel()
        var detector = EventDetector()
        detectorJob = scope.launch {
            // evaluate every second so debounces and the link watchdog fire on time
            while (isActive) {
                if (!(uiVisible || serviceActive)) {
                    detector = EventDetector() // nobody watching: start clean next time
                    delay(1_000)
                    continue
                }
                val events = detector.onState(state.value, System.currentTimeMillis())
                if (events.isNotEmpty()) {
                    events.forEach { diag("подія: ${it.type}") }
                    withContext(Dispatchers.IO) { events.forEach(eventLog::append) }
                    _events.value = events.reversed() + _events.value
                    events.forEach { notifier.notifyEvent(it, _config.value?.name ?: "Oukitel") }
                }
                delay(1_000)
            }
        }
    }

    fun appVersion(): String = runCatching {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName
    }.getOrNull() ?: "?"

    suspend fun backgroundWanted(): Boolean = app.settings.data.first()[bgKey] ?: false
}
