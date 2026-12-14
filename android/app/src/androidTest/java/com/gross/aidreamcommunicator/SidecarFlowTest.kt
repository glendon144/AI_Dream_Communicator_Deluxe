package com.gross.aidreamcommunicator

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.filters.SdkSuppress
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class SidecarFlowTest {
    // Run public view callbacks on the main thread. Dialog windows are
    // separate roots and may attach a frame after their parent is clicked.
    private fun find(root: View, label: String): TextView? {
        if (!root.isShown) return null
        if (root is TextView && (root.text.toString()==label || root.hint?.toString()==label)) return root
        if (root is ViewGroup) for(i in 0 until root.childCount) {
            find(root.getChildAt(i),label)?.let { return it }
        }
        return null
    }

    private fun view(label: String, action: (TextView) -> Unit = {}) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.uptimeMillis()+8000
        do {
            var found = false
            var failure: Throwable? = null
            instrumentation.runOnMainSync {
                try {
                    val match = WindowInspector.getGlobalWindowViews().asReversed()
                        .firstNotNullOfOrNull { find(it,label) }
                    if (match!=null) {
                        action(match)
                        found=true
                    }
                } catch(t: Throwable) { failure=t }
            }
            failure?.let { throw it }
            if(found) {
                instrumentation.waitForIdleSync()
                return
            }
            SystemClock.sleep(80)
        } while(SystemClock.uptimeMillis()<deadline)
        fail("Timed out waiting for $label")
    }

    private fun tap(label: String) = view(label) { target ->
        val list = target.parent as? ListView
        if (list!=null) {
            val position = list.getPositionForView(target)
            check(position>=0 && list.performItemClick(target,position,list.getItemIdAtPosition(position)))
        } else check(target.performClick()) { "No click handler for $label" }
    }
    private fun enter(label: String, value: String) = view(label) { (it as EditText).setText(value) }


    @Test fun firstAskContinuesAfterProviderSetup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("studio",Context.MODE_PRIVATE)
        val saved = prefs.all
        val keys = listOf("profile","Localurl","Localmodel","LocalneedsKey","last")
        prefs.edit().apply { keys.forEach { remove(it) } }.commit()
        try {
            ActivityScenario.launch<StudioActivity>(Intent(context,StudioActivity::class.java)
                .putExtra("mode","FunKit")).use {
                enter("Question or $ HELP","Which key?")
                tap("Ask / Run")
                tap("Local")
                enter("Server, /v1 or chat completions URL","m6:8080/v1")
                enter("Model ID","quinn")
                tap("Continue")
                view("Send to quinn?")
                assertEquals("http://m6:8080/v1/chat/completions",prefs.getString("Localurl",""))
                tap("Cancel")
                view("Which key?")
            }
        } finally {
            prefs.edit().apply {
                for(key in keys) when(val value=saved[key]) {
                    is String -> putString(key,value)
                    is Long -> putLong(key,value)
                    is Boolean -> putBoolean(key,value)
                    else -> remove(key)
                }
            }.commit()
        }
    }
    @Test fun switchModesAndReopenOutline() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Library.get(context)
        val prefs = context.getSharedPreferences("studio",Context.MODE_PRIVATE)
        val original = prefs.getLong("last",0L)
        val name = "Practice "+System.nanoTime()
        val id = db.save(Doc(title=name,body="# Trumpet\n- Scales"))
        try {
            val intent = Intent(context,StudioActivity::class.java).putExtra("id",id)
            ActivityScenario.launch<StudioActivity>(intent).use { activity ->
                tap("FunKit")
                view("Provider")
                tap("PiKit")
                tap("To OPML")
                tap("Cancel")
                activity.recreate()
                view(name+" outline")
            }
            val child = db.read(db.list(parent=id).single().first)
            assertEquals(id,child.parent)
            assertEquals(listOf("Trumpet","Scales"),Outline.parse(child.body).map { it.title })
        } finally {
            db.writableDatabase.delete("docs","id=? OR parent=?",arrayOf(id.toString(),id.toString()))
            prefs.edit().putLong("last",original).commit()
        }
    }
}
