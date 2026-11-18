package com.midknightltd.highwaterlist

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.midknightltd.highwaterlist.data.FeatureIds
import com.midknightltd.hybridkit.proof.BatchProofPhone
import com.midknightltd.hybridkit.proof.ProofRow
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Spec PA7: 20 device calls in a row through the app's real router (kit BatchProofPhone). Build and run: see
 * android/kit/proof.gradle. One CSV row per call.
 */
@RunWith(AndroidJUnit4::class)
class BatchProofTest {
    @Test fun batch() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use {
            val app = inst.targetContext.applicationContext as HighwaterListApp
            var core = app.core
            while (core == null) { delay(200); core = app.core }
            val rows = (1..20).map { ProofRow("pa7-%02d".format(it), FeatureIds.F2, "55 inch tv, 3 years old, living room") }
            BatchProofPhone.run(inst, InstrumentationRegistry.getArguments(), core.router, core.gate, rows, "highwater-pa7")
        }
        Unit
    }
}
