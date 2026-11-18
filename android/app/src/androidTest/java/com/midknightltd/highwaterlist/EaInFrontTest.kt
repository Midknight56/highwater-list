package com.midknightltd.highwaterlist

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.midknightltd.highwaterlist.debug.DebugWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** E-A: going to the background and back is seen by the core, so a call blocked in the background runs again. */
@RunWith(AndroidJUnit4::class)
class EaInFrontTest {
    private val app = ApplicationProvider.getApplicationContext<HighwaterListApp>()

    @After fun tearDown() { app.core = null }

    @Test fun theCoreKnowsWhenTheAppLeavesAndComesBack() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))
        runBlocking { w.core.start() }
        app.core = w.core
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            assertEquals(true, w.core.inFront.value)
            s.moveToState(Lifecycle.State.CREATED)
            assertEquals("stopped: not in front", false, w.core.inFront.value)
            s.moveToState(Lifecycle.State.RESUMED)
            assertEquals("back in front", true, w.core.inFront.value)
        }
    }
}
