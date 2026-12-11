package com.tungsten.fcl.activity

import android.content.Context
import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tungsten.fcl.R
import com.tungsten.fcl.ui.AstraLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AstraLandscapeTest {
    @Test
    fun jojoRequestsLandscapeAndDisplaysWideWindow() = verifyLandscape(true)

    @Test
    fun normalRequestsLandscapeAndDisplaysWideWindow() = verifyLandscape(false)

    private fun verifyLandscape(jojo: Boolean) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val previous = AstraLayout.isJojo(context)
        try {
            AstraLayout.setJojo(context, jojo)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val deadline = SystemClock.uptimeMillis() + 10000
                var ready = false
                while (!ready && SystemClock.uptimeMillis() < deadline) {
                    scenario.onActivity { activity ->
                        val root = activity.binding.root
                        ready = root.width > root.height && root.height > 0 &&
                            (!jojo || activity.findViewById<View>(R.id.astra_jojo_header) != null)
                    }
                    if (!ready) Thread.sleep(100)
                }
                assertTrue("Launcher window must be wider than tall", ready)
                scenario.onActivity { activity ->
                    assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                        activity.requestedOrientation)
                }
            }
        } finally {
            AstraLayout.setJojo(context, previous)
        }
    }
}
