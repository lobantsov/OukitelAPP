package dev.oukitelmon.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EventDetectorTest {
    private fun st(battery: Int, totalIn: Int, ac: Int, solar: Int, out: Int, t: Long) = StationState(
        values = mapOf(Tag.BATTERY_PERCENT to battery.toLong(), Tag.INPUT_POWER to totalIn.toLong(), Tag.AC_INPUT_POWER to ac.toLong(),
            Tag.SOLAR_INPUT_POWER to solar.toLong(), Tag.OUTPUT_POWER to out.toLong()),
        link = Link.LAN, lastUpdateMs = t,
    )

    /** Feeds one snapshot per second for [seconds], returns all events. */
    private fun run(d: EventDetector, from: Long, seconds: Int, f: (Long) -> StationState): List<StationEvent> =
        (0 until seconds).flatMap { val t = from + it * 1000L; d.onState(f(t), t) }

    @Test fun chargeStartAndFinish() {
        val d = EventDetector()
        assertTrue(run(d, 0, 20) { st(40, 0, 0, 0, 50, it) }.isEmpty()) // idle baseline
        val start = run(d, 20_000, 20) { st(41, 600, 600, 0, 50, it) }.filter { it.type != EventType.POWER_RESTORED }
        assertEquals(listOf(EventType.CHARGE_STARTED), start.map { it.type })
        assertEquals("grid", start[0].source); assertEquals(20_000L, start[0].timeMs)
        // a 5 s dip must not end charging
        assertTrue(run(d, 40_000, 4) { st(60, 0, 0, 0, 50, it) }.isEmpty())
        assertTrue(run(d, 44_000, 11) { st(60, 600, 600, 0, 50, it) }.isEmpty())
        val stop = run(d, 55_000, 40) { st(100, 0, 0, 0, 0, it) }.filter { it.type == EventType.CHARGE_FINISHED }
        assertEquals(1, stop.size)
        assertEquals(20_000L, stop[0].sinceMs); assertEquals(41, stop[0].fromBattery); assertEquals(100, stop[0].battery)
    }

    @Test fun powerLostAndRestored() {
        val d = EventDetector()
        run(d, 0, 10) { st(80, 300, 200, 0, 100, it) } // on mains, charging + passthrough
        val lost = run(d, 10_000, 10) { st(80, 0, 0, 0, 100, it) }.filter { it.type == EventType.POWER_LOST }
        assertEquals(1, lost.size); assertEquals(100, lost[0].watts); assertEquals(10_000L, lost[0].timeMs)
        val back = run(d, 20_000, 10) { st(79, 400, 300, 0, 100, it) }.filter { it.type == EventType.POWER_RESTORED }
        assertEquals(1, back.size)
    }

    @Test fun solarOnlyIsNotGrid() {
        val d = EventDetector()
        run(d, 0, 10) { st(50, 300, 300, 0, 0, it) }
        val ev = run(d, 10_000, 20) { st(50, 200, 0, 200, 0, it) }
        assertTrue(ev.any { it.type == EventType.POWER_LOST })
    }

    @Test fun fullBatteryIdleIsNotPowerLoss() {
        val d = EventDetector()
        run(d, 0, 10) { st(99, 50, 50, 0, 0, it) }
        val ev = run(d, 10_000, 30) { st(100, 0, 0, 0, 0, it) }
        assertTrue(ev.none { it.type == EventType.POWER_LOST })
    }

    @Test fun linkLostAndRestored() {
        val d = EventDetector()
        d.onState(st(50, 0, 0, 0, 0, 1), 1)
        val lost = d.onState(st(50, 0, 0, 0, 0, 1), 130_000)
        assertEquals(listOf(EventType.LINK_LOST), lost.map { it.type })
        val back = d.onState(st(50, 0, 0, 0, 0, 131_000), 131_000)
        assertEquals(listOf(EventType.LINK_RESTORED), back.map { it.type })
    }

    @Test fun eventLogPersistsNewestFirst() {
        val f = File.createTempFile("events", ".jsonl"); f.delete()
        val log = EventLog(f, maxEvents = 5)
        repeat(10) { log.append(StationEvent(EventType.CHARGE_STARTED, it.toLong(), battery = it)) }
        val all = log.all()
        assertTrue(all.size in 5..6)
        assertEquals(9L, all.first().timeMs)
        f.delete()
    }
}
