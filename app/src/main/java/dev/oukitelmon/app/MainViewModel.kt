package dev.oukitelmon.app

import android.app.Application
import android.content.Context
import android.net.wifi.WifiManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.oukitelmon.protocol.CloudAuthException
import dev.oukitelmon.protocol.CloudClient
import dev.oukitelmon.protocol.CloudDevice
import dev.oukitelmon.protocol.Crypto
import dev.oukitelmon.protocol.DiscoveredStation
import dev.oukitelmon.protocol.Discovery
import dev.oukitelmon.protocol.Region
import dev.oukitelmon.protocol.ShareCode
import dev.oukitelmon.protocol.StationConfig
import dev.oukitelmon.protocol.StationEvent
import dev.oukitelmon.protocol.StationState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Loading : Screen
    data class Login(val busy: Boolean = false, val error: String? = null) : Screen
    data class PickDevice(val devices: List<CloudDevice>, val busy: Boolean = false, val error: String? = null) : Screen
    data class Manual(val scanning: Boolean = false, val found: List<DiscoveredStation> = emptyList(), val error: String? = null) : Screen
    data class Dashboard(val name: String) : Screen
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val hub = (app as OukitelApp).hub
    private val _screen = MutableStateFlow<Screen>(Screen.Loading)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    val station: StateFlow<StationState> = hub.state
    val events: StateFlow<List<StationEvent>> = hub.events
    val backgroundEnabled: StateFlow<Boolean> = hub.backgroundEnabled

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private var pendingLogin: Triple<Region, String, String>? = null
    private var rememberPassword = true
    private var cloud: CloudClient? = null

    init {
        viewModelScope.launch {
            val cfg = hub.init()
            _screen.value = if (cfg == null) Screen.Login() else Screen.Dashboard(cfg.name)
        }
    }

    fun login(region: Region, email: String, password: String, remember: Boolean) {
        rememberPassword = remember
        _screen.value = Screen.Login(busy = true)
        viewModelScope.launch {
            try {
                val c = CloudClient(region)
                c.login(email.trim(), password)
                val devices = c.devices()
                cloud = c
                pendingLogin = Triple(region, email.trim(), password)
                when (devices.size) {
                    0 -> _screen.value = Screen.Login(error = "На акаунті немає станцій з Wi-Fi")
                    1 -> pick(devices.first())
                    else -> _screen.value = Screen.PickDevice(devices)
                }
            } catch (e: CloudAuthException) {
                _screen.value = Screen.Login(error = "Невірний email або пароль (${e.message})")
            } catch (e: Exception) {
                _screen.value = Screen.Login(error = "Помилка: ${e.message}")
            }
        }
    }

    fun pick(device: CloudDevice) {
        val (region, email, password) = pendingLogin ?: return
        val c = cloud ?: return
        (_screen.value as? Screen.PickDevice)?.let { _screen.value = it.copy(busy = true) }
        viewModelScope.launch {
            // regenerateAuthKey returns the live key; the list copy can be stale on shared accounts
            val authKey = runCatching { c.regenerateAuthKey(device.productKey, device.deviceKey) }.getOrDefault(device.authKey)
            // Without a saved password the app works over home Wi-Fi only (no cloud fallback).
            val cfg = if (rememberPassword) StationConfig(region, email, password, device.productKey, device.deviceKey, authKey, device.name)
            else StationConfig(region, "", "", device.productKey, device.deviceKey, authKey, device.name)
            pendingLogin = null
            open(cfg)
        }
    }

    fun showManual() { _screen.value = Screen.Manual() }
    fun showLogin() { _screen.value = Screen.Login() }

    /** Finds stations on the current Wi-Fi so the user doesn't have to type the MAC. */
    fun scan() {
        _screen.value = Screen.Manual(scanning = true)
        val lock = (getApplication<Application>().getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createMulticastLock("oukitel-scan").apply { acquire() }
        viewModelScope.launch {
            val found = try {
                runCatching { Discovery.discover(timeoutMs = 4_000) }.getOrDefault(emptyList())
            } finally {
                lock.release()
            }
            _screen.value = Screen.Manual(found = found, error = if (found.isEmpty()) "Станцію не знайдено. Телефон у тій самій Wi-Fi?" else null)
        }
    }

    /** Wi-Fi-only setup with a key the user already has (no cloud account needed). */
    fun saveManual(name: String, mac: String, authKey: String, productKey: String) {
        val dk = mac.lowercase().filter { it.isLetterOrDigit() }
        val key = authKey.trim()
        val valid = dk.length == 12 && runCatching { Crypto.authKeyToKey(key).size == 16 }.getOrDefault(false)
        if (!valid) {
            _screen.value = Screen.Manual(error = "Перевір MAC (12 символів) і ключ (base64, 16 байт)")
            return
        }
        viewModelScope.launch { open(StationConfig(Region.EU, "", "", productKey.trim().ifEmpty { "p11wN7" }, dk, key, name.ifBlank { "Oukitel" })) }
    }

    /** Imports an access code a family member shared (Wi-Fi only, no account needed). */
    fun importShare(text: String) {
        val code = ShareCode.parse(text)
        if (code == null) {
            _screen.value = Screen.Manual(error = "Код не розпізнано. Скопіюй його повністю, він починається з oukitel://")
            return
        }
        viewModelScope.launch { open(StationConfig(Region.EU, "", "", code.productKey, code.deviceKey, code.authKey, code.name)) }
    }

    /** Access code for family members, or null before a station is set up. */
    fun shareCode(): String? = hub.config.value?.let { ShareCode(it.productKey, it.deviceKey, it.authKey, it.name).encode() }

    fun logout() {
        viewModelScope.launch {
            hub.logout()
            _screen.value = Screen.Login()
        }
    }

    fun setSwitch(tag: Int, on: Boolean) {
        val c = hub.controller.value ?: return
        viewModelScope.launch {
            runCatching { c.setSwitch(tag, on) }.onFailure { _toast.value = it.message }
        }
    }

    fun setBackground(enabled: Boolean) {
        viewModelScope.launch { hub.setBackground(enabled) }
    }

    fun clearHistory() { hub.clearHistory() }

    val appVersion: String get() = hub.appVersion()
    suspend fun diagnostics(): String = "Oukitel Monitor ${hub.appVersion()}\n" + hub.diagnostics()
    fun isIgnoringBatteryOptimizations(): Boolean = hub.isIgnoringBatteryOptimizations()

    fun toastShown() { _toast.value = null }

    /** Called from the activity lifecycle. */
    fun onForeground(visible: Boolean) = hub.onUiVisible(visible)

    private suspend fun open(cfg: StationConfig) {
        hub.setConfig(cfg)
        _screen.value = Screen.Dashboard(cfg.name)
    }
}
