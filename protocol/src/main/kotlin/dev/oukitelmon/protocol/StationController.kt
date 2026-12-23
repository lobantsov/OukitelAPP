package dev.oukitelmon.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [email]/[password] may be empty: then the app works over Wi-Fi only, with no cloud fallback. */
data class StationConfig(
    val region: Region,
    val email: String,
    val password: String,
    val productKey: String,
    val deviceKey: String,
    val authKey: String,
    val name: String,
    val lastIp: String? = null,
) {
    val hasCloud: Boolean get() = email.isNotBlank() && password.isNotEmpty()
}

enum class Link { CONNECTING, LAN, CLOUD, OFFLINE }

data class StationState(
    val values: Map<Int, Any> = emptyMap(),
    val link: Link = Link.CONNECTING,
    val lastUpdateMs: Long = 0,
    val message: String? = null,
) {
    fun num(tag: Int): Double? = (values[tag] as? Number)?.toDouble()
    fun bool(tag: Int): Boolean? = values[tag] as? Boolean
    fun sub(tag: Int, subTag: Int): Double? = ((values[tag] as? Map<*, *>)?.get(subTag) as? Number)?.toDouble()
}

/**
 * Keeps the freshest possible view of one station: local LAN session first (about 1 s updates),
 * cloud polling as a fallback while the phone is away from home or the LAN link fails.
 */
class StationController(
    private var config: StationConfig,
    private val scope: CoroutineScope,
    private val onConfigChanged: (StationConfig) -> Unit = {},
    private val cloudPollMs: Long = 10_000,
    private val cloudPhaseMs: Long = 60_000,
    private val cloudBackgroundPollMs: Long = 30_000,
    /** Diagnostic sink: short human-readable lines about the link. */
    private val log: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow(StationState())
    val state: StateFlow<StationState> = _state.asStateFlow()

    private val cloud = CloudClient(config.region)
    private var session: LocalSession? = null
    private var job: Job? = null

    val canControl: Boolean get() = session?.isReady == true

    /** true while someone looks at the screen (1 s updates); false = eco background monitoring. */
    @Volatile var live: Boolean = true
        private set

    fun setLive(value: Boolean) {
        if (value == live) return
        live = value
        log(if (value) "режим: живий (екран апки відкритий)" else "режим: ощадний (фон)")
        if (job?.isActive == true) { stop(); start() } // reconnect in the new mode
    }

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { loop() }
    }

    fun stop() {
        // Cancelling lets the session finish cleanly (it switches the station's fast mode off,
        // then closes the socket within about a second).
        job?.cancel()
        job = null
        session = null
    }

    /** Toggles an output (tags 43 AC, 44 USB, 46 DC). Only possible over the LAN link. */
    suspend fun setSwitch(tag: Int, on: Boolean) {
        val s = session?.takeIf { it.isReady } ?: throw OukitelException("Перемикачі працюють лише в домашній Wi-Fi")
        s.setBool(tag, on)
        merge(mapOf(tag to on), Link.LAN) // optimistic; the next report confirms
    }

    /** Writes a numeric setting, e.g. tag 20 (AC charging power limit, %). LAN only. */
    suspend fun setNumber(tag: Int, value: Long) {
        val s = session?.takeIf { it.isReady } ?: throw OukitelException("Налаштування змінюються лише в домашній Wi-Fi")
        s.setNumber(tag, value)
        merge(mapOf(tag to value), Link.LAN)
    }

    private suspend fun loop() {
        var authRetried = false
        while (scope.isActive) {
            if (!live) {
                if (config.hasCloud) cloudBackground()
                else {
                    // no cloud login: never wake the station from the background, wait for the app
                    log("фон: без входу в хмару фон не працює (станцію не будимо)")
                    status(Link.OFFLINE, "У фоні дані йдуть лише через хмару: увійди з поштою WonderFree")
                    while (!live) delay(60_000)
                }
                continue
            }
            val ip = findStation()
            if (ip != null) {
                status(Link.CONNECTING, "Connecting to $ip")
                log("LAN: підключення до $ip (${if (live) "живий" else "ощадний"})")
                var reports = 0
                var windowStart = System.currentTimeMillis()
                try {
                    val s = LocalSession(ip, config.authKey, live = live)
                    session = s
                    s.run {
                        merge(it, Link.LAN)
                        reports++
                        val now = System.currentTimeMillis()
                        if (reports == 1) log("LAN: перші дані отримано")
                        if (now - windowStart >= 600_000) { log("LAN: $reports звітів за 10 хв"); reports = 0; windowStart = now }
                    }
                    log("LAN: сесію перепідключено за планом")
                    authRetried = false
                    continue // planned recycle: reconnect at once
                } catch (e: CancellationException) {
                    throw e
                } catch (e: OukitelAuthException) {
                    session = null
                    if (!authRetried && config.hasCloud && refreshAuthKey()) { authRetried = true; continue }
                    log("LAN: станція не прийняла ключ (${e.message})")
                    status(Link.OFFLINE, "Станція не прийняла ключ. Можливо, він змінився: вийди і введи новий.")
                    if (!config.hasCloud) { delay(30_000); continue }
                } catch (e: OukitelException) {
                    session = null
                    log("LAN: обрив після $reports звітів: ${e.message}")
                    status(_state.value.link, e.message)
                }
            }
            if (config.hasCloud) {
                cloudPhase()
            } else {
                log("станцію не знайдено в мережі")
                status(Link.OFFLINE, "Станцію не знайдено в цій Wi-Fi мережі")
                delay(5_000)
            }
        }
    }

    private suspend fun findStation(): String? {
        // Fast path: the last known IP usually still works, skip the 3 s broadcast.
        config.lastIp?.let { if (reachable(it)) return it }
        val found = runCatching { Discovery.discover(config.deviceKey, 3_000) }.getOrDefault(emptyList()).firstOrNull()?.ip
        if (found != null && found != config.lastIp) updateConfig(config.copy(lastIp = found))
        return found
    }

    private suspend fun reachable(ip: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            java.net.Socket().use { it.connect(java.net.InetSocketAddress(ip, Ports.CONTROL), 1_500) }
            true
        }.getOrDefault(false)
    }

    private suspend fun cloudPhase() {
        val until = System.currentTimeMillis() + cloudPhaseMs
        var logged = false
        while (System.currentTimeMillis() < until) {
            try {
                ensureCloudLogin()
                val values = cloud.businessAttributes(config.productKey, config.deviceKey)
                merge(values, Link.CLOUD)
                if (!logged) { log("хмара: отримано ${values.size} значень"); logged = true }
                // back on the home Wi-Fi? leave the slow cloud path right away
                if (config.lastIp?.let { reachable(it) } == true) return
            } catch (e: CancellationException) {
                throw e
            } catch (e: CloudAuthException) {
                // token expired: sign in again and retry right away
                val relogin = runCatching { cloud.login(config.email, config.password) }
                log(if (relogin.isSuccess) "хмара: токен оновлено" else "хмара: повторний вхід не вдався: ${relogin.exceptionOrNull()?.message}")
                status(Link.OFFLINE, "Cloud: ${e.message}")
                if (relogin.isSuccess) continue
            } catch (e: Exception) {
                log("хмара: ${e.message}")
                status(Link.OFFLINE, "No connection: ${e.message}")
            }
            delay(cloudPollMs)
        }
    }

    /**
     * Background monitoring without touching the station: any LAN request that returns data
     * needs the fast mode (tag 100), and that lights the station's screen. The station reports
     * to the cloud on its own, so in the background we only read the cloud shadow.
     */
    private suspend fun cloudBackground() {
        log("фон: лише хмара, станцію по Wi-Fi не чіпаємо")
        var last: Map<Int, Any>? = null
        var polls = 0
        var changes = 0
        var lastChangeMs = System.currentTimeMillis()
        var windowStart = lastChangeMs
        while (!live) {
            try {
                ensureCloudLogin()
                val values = cloud.businessAttributes(config.productKey, config.deviceKey)
                polls++
                val now = System.currentTimeMillis()
                if (last == null) log("хмара: отримано ${values.size} значень")
                else if (values != last) {
                    changes++
                    val diff = values.filter { (k, v) -> last!![k] != v }.keys.take(6)
                    log("хмара: дані змінились через ${(now - lastChangeMs) / 1000} с (теги ${diff.joinToString(",")})")
                    lastChangeMs = now
                }
                last = values
                merge(values, Link.CLOUD)
                if (now - windowStart >= 600_000) {
                    log("хмара: $changes змін за $polls опитувань (10 хв)")
                    polls = 0; changes = 0; windowStart = now
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CloudAuthException) {
                val relogin = runCatching { cloud.login(config.email, config.password) }
                log(if (relogin.isSuccess) "хмара: токен оновлено" else "хмара: повторний вхід не вдався: ${relogin.exceptionOrNull()?.message}")
                if (relogin.isSuccess) continue
                status(Link.OFFLINE, "Cloud: ${e.message}")
            } catch (e: Exception) {
                log("хмара: ${e.message}")
                status(Link.OFFLINE, "No connection: ${e.message}")
            }
            delay(cloudBackgroundPollMs)
        }
    }

    private suspend fun ensureCloudLogin() {
        if (cloud.token == null) cloud.login(config.email, config.password)
    }

    private suspend fun refreshAuthKey(): Boolean = runCatching {
        ensureCloudLogin()
        val key = cloud.regenerateAuthKey(config.productKey, config.deviceKey)
        if (key != config.authKey) updateConfig(config.copy(authKey = key))
        true
    }.getOrDefault(false)

    private fun updateConfig(c: StationConfig) {
        config = c
        onConfigChanged(c)
    }

    private fun merge(values: Map<Int, Any>, link: Link) = _state.update {
        val merged = LinkedHashMap(it.values)
        for ((k, v) in values) {
            val old = merged[k]
            // struct reports may be partial: merge sub-tags instead of replacing
            merged[k] = if (v is Map<*, *> && old is Map<*, *>) old + v else v
        }
        it.copy(values = merged, link = link, lastUpdateMs = System.currentTimeMillis(), message = null)
    }

    private fun status(link: Link, message: String?) = _state.update { it.copy(link = link, message = message) }
}
