package com.midknightltd.highwaterlist.ui

import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.highwaterlist.debug.DebugWorld
import com.midknightltd.highwaterlist.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * Photos and PDFs are asked every time. Typed lines, notes, reminders, prices and the letter may offer "Do not ask
 * again for this kind of text" (the app's design). So only those five may keep a yes.
 */
@RunWith(RobolectricTestRunner::class)
class AskAgainTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @Before fun setUp() = TestShared.install()
    @After fun tearDown() = scope.cancel()

    @Test fun onlyTheTypedTextFeaturesMayBeRemembered() {
        val core = DebugWorld(scope).core
        val all = listOf(FeatureIds.F1, FeatureIds.F2, FeatureIds.F3, FeatureIds.F4, FeatureIds.F5, FeatureIds.F6, FeatureIds.F7, FeatureIds.F8, "model_test")
        assertEquals(
            listOf(FeatureIds.F2, FeatureIds.F3, FeatureIds.F6, FeatureIds.F7, FeatureIds.F8),
            all.filter { core.whatGoesUp.canRemember(it) },
        )
    }
}
