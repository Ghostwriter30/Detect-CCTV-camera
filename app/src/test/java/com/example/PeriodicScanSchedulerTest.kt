package com.example

import com.example.data.worker.PeriodicScanScheduler
import org.junit.Assert.assertEquals
import org.junit.Test

class PeriodicScanSchedulerTest {

    @Test
    fun periodicScanIntervalIsFifteenMinutesAndCutoffRespectsGraceWindow() {
        assertEquals(15L, PeriodicScanScheduler.REPEAT_INTERVAL_MINUTES)
        assertEquals("camguard_periodic_device_scan", PeriodicScanScheduler.UNIQUE_PERIODIC_WORK_NAME)

        val sweepStart = 1_000_000L
        assertEquals(970_000L, PeriodicScanScheduler.computeStaleCutoffMs(sweepStart))
        assertEquals(0L, PeriodicScanScheduler.computeStaleCutoffMs(10_000L))
    }
}
