package com.gross.aidreamcommunicator

import android.content.pm.ActivityInfo
import android.view.View
import android.widget.EditText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.viewpager2.widget.ViewPager2
import com.gross.aidreamcommunicator.ui.BrowserFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Rotation recreates the Activity: buttons must stay wired to the attached
 * fragments (not stale instances) and pages must keep loading. Uses direct
 * view calls (no input injection) so it runs on any API level. On-device.
 */
@RunWith(AndroidJUnit4::class)
class RotationTest {
    private fun activityOf(scenario: ActivityScenario<MainActivity>): MainActivity {
        var a: MainActivity? = null
        scenario.onActivity { a = it }
        return a ?: throw AssertionError("no activity")
    }

    private fun tapGo(scenario: ActivityScenario<MainActivity>, url: String) {
        val a = activityOf(scenario)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            a.findViewById<EditText>(R.id.urlBar).setText(url)
            a.findViewById<View>(R.id.btnGo).performClick()
        }
    }

    private fun waitForResumed(scenario: ActivityScenario<MainActivity>) {
        val deadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < deadline) {
            if (scenario.state.isAtLeast(Lifecycle.State.RESUMED)) {
                Thread.sleep(1000) // settle fragment views
                return
            }
            Thread.sleep(250)
        }
        fail("activity did not resume after rotation")
    }

    @Test
    fun buttonsAndLoadingSurviveRotation() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            // Go works before rotation.
            tapGo(scenario, "example.com")

            // Rotate to landscape; all tabs must survive recreation.
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            waitForResumed(scenario)
            scenario.onActivity { a ->
                assertEquals(4, a.findViewById<ViewPager2>(R.id.viewPager).adapter?.itemCount)
            }

            // Go still works after rotation and the page actually loads.
            tapGo(scenario, "example.org")
            var loaded: String? = null
            val deadline = System.currentTimeMillis() + 30000
            while (System.currentTimeMillis() < deadline) {
                scenario.onActivity { a ->
                    loaded = (a.supportFragmentManager.findFragmentByTag("f0") as? BrowserFragment)?.currentWebUrl()
                }
                if (loaded?.contains("example.org") == true) break
                Thread.sleep(500)
            }
            assertTrue("page did not load after rotation (url=$loaded)", loaded?.contains("example.org") == true)

            // Rotate back; Recover still opens the Archive tab.
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            waitForResumed(scenario)
            val a = activityOf(scenario)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                a.findViewById<View>(R.id.btnRecover).performClick()
            }
            scenario.onActivity { act ->
                assertEquals(1, act.findViewById<ViewPager2>(R.id.viewPager).currentItem)
            }
        } finally {
            scenario.close()
        }
    }
}
