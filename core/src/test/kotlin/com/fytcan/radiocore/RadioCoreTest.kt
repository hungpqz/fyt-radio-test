package com.fytcan.radiocore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioCoreTest {
    private var t = 0L
    private fun ev(code: Int, vararg ints: Int, module: Int = 1, dt: Long = 100) =
        RadioEvent(module, code, ints.toList(), emptyList(), (t + dt).also { t = it })

    @Test fun freqUnits() {
        assertEquals(91_000, Freq.toKhz(9100))        // UNISOC 10 kHz
        assertEquals(91_000, Freq.toKhz(91000))       // kHz
        assertEquals(675, Freq.toKhz(675))            // AM
        assertNull(Freq.toKhz(0))
        assertEquals("FM 91.00 MHz", Freq.label(91_000))
        assertEquals("FM 102.70 MHz", Freq.label(102_700))
        assertEquals("AM 675 kHz", Freq.label(675))
    }

    @Test fun bandPlanFromExtra() {
        val fm = BandPlan.fromExtra(listOf(8750, 10800, 10, 205))!!
        assertTrue(fm.isFm); assertEquals(87_500, fm.minKhz); assertEquals(100, fm.stepKhz)
        assertTrue(VietnamPlan.check(fm).ok)
        val am = BandPlan.fromExtra(listOf(522, 1620, 9, 122))!!
        assertFalse(am.isFm); assertTrue(VietnamPlan.check(am).ok)
        val fmKhz = BandPlan.fromExtra(listOf(87500, 108000, 100, 205))!!
        assertTrue(fmKhz.isFm); assertEquals(100, fmKhz.stepKhz)
    }

    @Test fun usaPlanMissesEvenStations() {
        val usa = BandPlan.fromExtra(listOf(8750, 10790, 20, 102))!!
        val c = VietnamPlan.check(usa)
        assertFalse(c.ok)
        assertTrue(91_000 in c.unreachable)
        assertFalse(102_700 in c.unreachable)
    }

    @Test fun japanPlanRejected() {
        val jp = BandPlan.fromExtra(listOf(7600, 9000, 10, 140))!!
        assertFalse(VietnamPlan.check(jp).ok)
    }

    @Test fun stateReducer() {
        var s = RadioState()
        s = s.apply(ev(0, 1, module = 0))
        s = s.apply(ev(RadioCodes.U_FREQ, 9100))
        s = s.apply(ev(RadioCodes.U_AREA, 0))
        s = s.apply(ev(RadioCodes.U_EXTRA_FREQ_INFO, 8750, 10790, 20, 102))
        s = s.apply(ev(RadioCodes.U_STEREO, 1))
        assertEquals(true, s.radioIsSource)
        assertEquals(91_000, s.freqKhz)
        assertEquals(0, s.area)
        assertEquals(200, s.fmPlan!!.stepKhz)
        assertEquals(true, s.stereo)
        assertEquals(1, s.freqUpdates)
    }

    private fun runScan(events: List<RadioEvent>, start: RadioState = RadioState()): ScanSummary {
        var s = start
        val sess = ScanSession(s, 0)
        for (e in events) { s = s.apply(e); sess.onEvent(e, s) }
        return sess.summary(t + 5_000)
    }

    @Test fun seekStopsWithSearchState() {
        val ev = mutableListOf<RadioEvent>()
        ev += ev(RadioCodes.U_EXTRA_FREQ_INFO, 8750, 10800, 10, 205)
        for (f in listOf(9100, 9600, 10000)) {
            ev += ev(RadioCodes.U_SEARCH_STATE, 2)
            ev += ev(RadioCodes.U_FREQ, f - 20, dt = 50)
            ev += ev(RadioCodes.U_FREQ, f, dt = 50)
            ev += ev(RadioCodes.U_SEARCH_STATE, 0)
            ev += ev(RadioCodes.U_STEREO, 1)
        }
        val sum = runScan(ev)
        assertEquals(listOf(91_000, 96_000, 100_000), sum.stationsKhz)
        assertEquals(3, sum.strongFm)
        assertTrue(sum.searchSeen)
    }

    @Test fun seekStopsWithoutSearchState() {
        val ev = mutableListOf<RadioEvent>()
        for (f in listOf(9100, 9600)) {
            for (k in 5 downTo 0) ev += ev(RadioCodes.U_FREQ, f - k * 10, dt = 60)
            t += 3_000 // đứng yên ở đài
        }
        val sum = runScan(ev)
        assertEquals(listOf(91_000, 96_000), sum.stationsKhz)
    }

    @Test fun presetListAfterAutoScan() {
        val before = RadioState().apply(ev(RadioCodes.U_CHANNEL_FREQ, 8750, 8750, 8750))
        val sum = runScan(listOf(
            ev(RadioCodes.U_FREQ, 8750),
            ev(RadioCodes.U_CHANNEL_FREQ, 9000, 9100, 9600, 10000, 10270, 10450, 0),
        ), before)
        assertEquals(6, sum.stations)
        assertTrue(sum.presetsChanged)
    }

    @Test fun diagnosisWrongArea() {
        val s = RadioState(area = 0, fmPlan = BandPlan(true, 87_500, 107_900, 200), freqUpdates = 3)
        val v = Diagnosis.run(DiagInput(true, true, s, null, emptyMap()))
        assertEquals(Cause.SETTINGS, v.findings.first().cause)
        assertTrue(v.findings.first().score >= 60)
    }

    @Test fun diagnosisNoStationsWithHissPointsToAntenna() {
        val s = RadioState(area = 2, fmPlan = BandPlan(true, 87_500, 108_000, 100), freqUpdates = 50)
        val scan = ScanSummary(60_000, 50, true, emptyList(), 0, 0, emptyList(), 50, false, true, false)
        val v = Diagnosis.run(DiagInput(true, true, s, scan,
            mapOf(Checklist.HISS to Answer.YES, Checklist.WIRE_TEST to Answer.YES)))
        val top = v.findings.first().cause
        assertTrue(top == Cause.ANTENNA || top == Cause.ANT_POWER)
        assertTrue(v.findings.none { it.cause == Cause.SCREEN && it.score >= 30 })
    }

    @Test fun diagnosisWireTestFailsPointsToScreen() {
        val s = RadioState(area = 2, fmPlan = BandPlan(true, 87_500, 108_000, 100), freqUpdates = 50)
        val scan = ScanSummary(60_000, 50, true, emptyList(), 0, 0, emptyList(), 50, false, true, false)
        val v = Diagnosis.run(DiagInput(true, true, s, scan,
            mapOf(Checklist.HISS to Answer.NO, Checklist.WIRE_TEST to Answer.NO, Checklist.OTHER_SOUND to Answer.YES)))
        assertEquals(Cause.SCREEN, v.findings.first().cause)
    }

    @Test fun diagnosisGoodReception() {
        val s = RadioState(area = 2, fmPlan = BandPlan(true, 87_500, 108_000, 100), freqUpdates = 50)
        val scan = ScanSummary(60_000, 50, true, listOf(90_000, 91_000, 94_000, 96_500, 100_000, 104_500),
            6, 0, listOf(91_000, 100_000, 104_500), 80, false, true, true)
        val v = Diagnosis.run(DiagInput(true, true, s, scan, emptyMap()))
        assertTrue(v.findings.isEmpty())
        assertTrue(v.headline.contains("tốt"))
    }

    @Test fun diagnosisMcuSilent() {
        val scan = ScanSummary(60_000, 0, false, emptyList(), 0, 0, emptyList(), 0, false, false, false)
        val v = Diagnosis.run(DiagInput(true, true, RadioState(), scan, emptyMap()))
        assertEquals(Cause.SCREEN, v.findings.first().cause)
    }
}
