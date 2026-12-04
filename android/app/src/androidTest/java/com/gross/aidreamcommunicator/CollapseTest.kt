package com.gross.aidreamcommunicator

import android.content.pm.ActivityInfo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.appbar.AppBarLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Landscape: the header is collapsible (swipe up hides it, swipe down
 * restores it). Portrait: the header stays fixed. Runs on-device.
 */
@RunWith(AndroidJUnit4::class)
class CollapseTest {
    private fun activityOf(scenario: ActivityScenario<MainActivity>): MainActivity {
        var a: MainActivity? = null
        scenario.onActivity { a = it }
        return a ?: throw AssertionError("no activity")
    }

    private fun waitForResumed(scenario: ActivityScenario<MainActivity>) {
        val deadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < deadline) {
            if (scenario.state.isAtLeast(Lifecycle.State.RESUMED)) {
                Thread.sleep(1000)
                return
            }
            Thread.sleep(250)
        }
        fail("activity did not resume after rotation")
    }

    private fun appBarHeight(scenario: ActivityScenario<MainActivity>): Int {
        var h = -1
        scenario.onActivity { h = it.findViewById<AppBarLayout>(R.id.appBar).height }
        return h
    }

    /** AppBarLayout collapses by offsetting (top goes negative), not resizing. */
    private fun appBarTop(scenario: ActivityScenario<MainActivity>): Int {
        var t = 0
        scenario.onActivity { t = it.findViewById<AppBarLayout>(R.id.appBar).top }
        return t
    }

    private fun totalScrollRange(scenario: ActivityScenario<MainActivity>): Int {
        var r = 0
        scenario.onActivity { r = it.findViewById<AppBarLayout>(R.id.appBar).totalScrollRange }
        return r
    }

    private fun setExpanded(scenario: ActivityScenario<MainActivity>, expanded: Boolean) {
        val a = activityOf(scenario)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            a.findViewById<AppBarLayout>(R.id.appBar).setExpanded(expanded, false)
        }
    }

    private fun awaitTop(scenario: ActivityScenario<MainActivity>, expected: Int, timeoutMs: Long): Int {
        val deadline = System.currentTimeMillis() + timeoutMs
        var t = appBarTop(scenario)
        while (System.currentTimeMillis() < deadline && t != expected) {
            Thread.sleep(200)
            t = appBarTop(scenario)
        }
        return t
    }

    @Test
    fun landscapeHeaderCollapsesAndRestores() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            waitForResumed(scenario)

            // Every header child must scroll with enter-always + snap.
            val want = AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
                AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS or
                AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
            scenario.onActivity { a ->
                val bar = a.findViewById<AppBarLayout>(R.id.appBar)
                assertTrue("app bar has children", bar.childCount > 0)
                for (i in 0 until bar.childCount) {
                    val lp = bar.getChildAt(i).layoutParams as AppBarLayout.LayoutParams
                    assertEquals("child $i scroll flags", want, lp.scrollFlags)
                }
            }

            val expanded = appBarHeight(scenario)
            assertTrue("header visible first (h=$expanded)", expanded > 0)
            val range = totalScrollRange(scenario)
            assertTrue("scroll range covers header (range=$range h=$expanded)", range >= expanded)

            // Collapse (what an upward swipe does) -> header offset off-screen.
            setExpanded(scenario, false)
            assertEquals("collapsed offset", -range, awaitTop(scenario, -range, 5000))

            // Expand (what a downward swipe does) -> full header back.
            setExpanded(scenario, true)
            assertEquals("restored offset", 0, awaitTop(scenario, 0, 5000))
        } finally {
            scenario.close()
        }
    }

    @Test
    fun portraitHeaderStaysFixed() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            waitForResumed(scenario)

            scenario.onActivity { a ->
                val bar = a.findViewById<AppBarLayout>(R.id.appBar)
                for (i in 0 until bar.childCount) {
                    val lp = bar.getChildAt(i).layoutParams as AppBarLayout.LayoutParams
                    assertEquals("child $i must not scroll", 0, lp.scrollFlags)
                }
            }

            val before = appBarHeight(scenario)
            assertTrue("header visible (h=$before)", before > 0)
            setExpanded(scenario, false)
            Thread.sleep(1000)
            assertEquals("portrait header must not offset", 0, appBarTop(scenario))
            assertEquals("portrait header height unchanged", before, appBarHeight(scenario))
        } finally {
            scenario.close()
        }
    }
}
