package dev.oukitelmon.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

enum class EventType {
    CHARGE_STARTED,
    CHARGE_FINISHED,
    POWER_LOST, // grid input gone, station runs from battery (UPS mode)
    POWER_RESTORED,
    LINK_LOST, // no data from the station for a while
    LINK_RESTORED,
}

@Serializable
data class StationEvent(
    val type: EventType,
    val timeMs: Long,
    val battery: Int? = null,
    /** Power relevant to the event: charging input, or load when on battery. */
    val watts: Int? = null,
    /** For CHARGE_FINISHED: when charging started and the battery level then. */
    val sinceMs: Long? = null,
    val fromBattery: Int? = null,
    val source: String? = null,
)

/**
 * Turns the stream of station snapshots into events. Debounced so short dips or spikes don't
 * produce noise. Inputs used: tag 4 total input, tag 11 AC charging, tag 12 solar charging,
 * tag 5 output, tag 1 battery. Grid presence is inferred as (total input - solar) > 0, which is
 * the best signal the firmware offers (no dedicated mains flag exists).
 */
class EventDetector(
    private val chargeOnW: Double = 10.0,
    private val chargeOffW: Double = 5.0,
    private val chargeStartDebounceMs: Long = 10_000,
    private val chargeStopDebounceMs: Long = 30_000,
    private val gridOnW: Double = 5.0,
    private val gridDebounceMs: Long = 5_000,
    private val linkLostAfterMs: Long = 120_000,
) {
    private var charging: Boolean? = null
    private var chargeStartMs = 0L
    private var chargeStartBattery: Int? = null
    private var chargeCandidateSince: Long? = null

    private var grid: Boolean? = null
    private var gridCandidateSince: Long? = null

    private var linkLost = false
    private var seenFresh = false

    /** Feed a snapshot taken at [nowMs] with data last updated at [st.lastUpdateMs]. */
    fun onState(st: StationState, nowMs: Long): List<StationEvent> {
        val out = mutableListOf<StationEvent>()
        val battery = st.num(Tag.BATTERY_PERCENT)?.toInt()

        // link watchdog (only after we've seen data at least once)
        if (st.lastUpdateMs > 0) {
            val stale = nowMs - st.lastUpdateMs > linkLostAfterMs
            if (stale && !seenFresh) return out // old data from before monitoring (re)started
            if (!stale) seenFresh = true
            if (stale && !linkLost) { linkLost = true; out += StationEvent(EventType.LINK_LOST, nowMs, battery) }
            else if (!stale && linkLost) { linkLost = false; out += StationEvent(EventType.LINK_RESTORED, nowMs, battery) }
            if (stale) return out // don't infer anything from frozen values
        }

        val totalIn = st.num(Tag.INPUT_POWER)
        val acCharge = st.num(Tag.AC_INPUT_POWER) ?: 0.0
        val solar = st.num(Tag.SOLAR_INPUT_POWER) ?: 0.0
        val output = st.num(Tag.OUTPUT_POWER) ?: 0.0
        val chargeW = acCharge + solar

        // --- charging ---
        if (totalIn != null || st.values.containsKey(Tag.AC_INPUT_POWER)) {
            val want = when (charging) {
                true -> chargeW >= chargeOffW
                else -> chargeW >= chargeOnW
            }
            if (charging == null) {
                charging = want
                if (want) { chargeStartMs = nowMs; chargeStartBattery = battery }
            } else if (want != charging) {
                val since = chargeCandidateSince ?: nowMs.also { chargeCandidateSince = it }
                val debounce = if (want) chargeStartDebounceMs else chargeStopDebounceMs
                if (nowMs - since >= debounce) {
                    charging = want
                    chargeCandidateSince = null
                    if (want) {
                        chargeStartMs = since
                        chargeStartBattery = battery
                        val src = when {
                            acCharge > 0 && solar > 0 -> "grid+solar"
                            solar > 0 -> "solar"
                            else -> "grid"
                        }
                        out += StationEvent(EventType.CHARGE_STARTED, since, battery, chargeW.toInt(), source = src)
                    } else {
                        out += StationEvent(EventType.CHARGE_FINISHED, since, battery, sinceMs = chargeStartMs.takeIf { it > 0 }, fromBattery = chargeStartBattery)
                    }
                }
            } else {
                chargeCandidateSince = null
            }
        }

        // --- grid / UPS ---
        if (totalIn != null) {
            val gridIn = (totalIn - solar).coerceAtLeast(0.0)
            var want = gridIn >= gridOnW
            // Full battery and nothing drawn: the station may report 0 W input with mains present.
            if (!want && grid == true && (battery ?: 0) >= 99 && output < gridOnW) want = true
            if (grid == null) {
                grid = want
            } else if (want != grid) {
                val since = gridCandidateSince ?: nowMs.also { gridCandidateSince = it }
                if (nowMs - since >= gridDebounceMs) {
                    grid = want
                    gridCandidateSince = null
                    out += if (want) StationEvent(EventType.POWER_RESTORED, since, battery, gridIn.toInt())
                    else StationEvent(EventType.POWER_LOST, since, battery, output.toInt())
                }
            } else {
                gridCandidateSince = null
            }
        }
        return out
    }
}

/** Append-only event history stored as JSON lines, trimmed to the newest [maxEvents]. */
class EventLog(private val file: File, private val maxEvents: Int = 2_000) {
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun append(e: StationEvent) {
        file.parentFile?.mkdirs()
        file.appendText(json.encodeToString(e) + "\n")
        val lines = file.readLines()
        if (lines.size > maxEvents * 1.2) file.writeText(lines.takeLast(maxEvents).joinToString("\n", postfix = "\n"))
    }

    /** Newest first. */
    @Synchronized
    fun all(): List<StationEvent> {
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { l -> l.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString<StationEvent>(it) }.getOrNull() } }.reversed()
    }

    @Synchronized
    fun clear() { file.delete() }
}
