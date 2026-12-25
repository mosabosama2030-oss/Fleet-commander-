package com.mosaabai.fleetcommander

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FleetCommanderDeviceSmokeTest {
    @Test
    fun launcherActivityCreatesComposeWindowWithoutFinishing() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertEquals("com.mosaabai.fleetcommander", activity.packageName)
                assertNotNull(activity.window)
                assertNotNull(activity.window.decorView)
                assertFalse(activity.isFinishing)
            }
        } finally {
            scenario.close()
        }
    }

    @Test
    fun launcherActivitySurvivesRecreation() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.recreate()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertNotNull(activity.window?.decorView)
                assertFalse(activity.isDestroyed)
                assertFalse(activity.isFinishing)
            }
        } finally {
            scenario.close()
        }
    }
}
