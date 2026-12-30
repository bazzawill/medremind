package com.medremind.wear

import android.app.NotificationManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearNightModeHelperTest {

    @Test
    fun evaluateQuietMode_falseWhenAllNormal() {
        assertFalse(
            WearNightModeHelper.evaluateQuietMode(
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                bedtimeMode = 0,
                clockworkBedtime = 0,
                theaterMode = 0,
                zenMode = 0
            )
        )
    }

    @Test
    fun evaluateQuietMode_trueForDndBedtimeOrTheaterMode() {
        assertTrue(
            WearNightModeHelper.evaluateQuietMode(
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                bedtimeMode = 0,
                clockworkBedtime = 0,
                theaterMode = 0,
                zenMode = 0
            )
        )
        assertTrue(
            WearNightModeHelper.evaluateQuietMode(
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                bedtimeMode = 1,
                clockworkBedtime = 0,
                theaterMode = 0,
                zenMode = 0
            )
        )
        assertTrue(
            WearNightModeHelper.evaluateQuietMode(
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                bedtimeMode = 0,
                clockworkBedtime = 1,
                theaterMode = 0,
                zenMode = 0
            )
        )
        assertTrue(
            WearNightModeHelper.evaluateQuietMode(
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                bedtimeMode = 0,
                clockworkBedtime = 0,
                theaterMode = 1,
                zenMode = 0
            )
        )
        assertTrue(
            WearNightModeHelper.evaluateQuietMode(
                interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALL,
                bedtimeMode = 0,
                clockworkBedtime = 0,
                theaterMode = 0,
                zenMode = 1
            )
        )
    }
}
