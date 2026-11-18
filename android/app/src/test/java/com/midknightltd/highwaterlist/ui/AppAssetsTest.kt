package com.midknightltd.highwaterlist.ui

import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue

/**
 * The files the app reads at run time are in the APK's assets, where a phone reads them. Other tests read shared/
 * from disk, so a file left out of the APK passes them. "Walkthrough claim" (More) reads the built in claim, which is
 * product data; the other fixtures are test data and stay out.
 */
@RunWith(RobolectricTestRunner::class)
class AppAssetsTest {
    private val assets get() = ApplicationProvider.getApplicationContext<android.content.Context>().assets

    @Test fun theWalkthroughClaimShipsInTheApk() {
        val text = runCatching { assets.open("shared/fixtures/walkthrough/claim.json").bufferedReader().use { it.readText() } }.getOrNull()
        assertTrue(text != null && text.trimStart().startsWith("{"), "shared/fixtures/walkthrough/claim.json is in the APK")
    }

    @Test fun testFixturesStayOutOfTheApk() {
        for (path in listOf("shared/fixtures/walkthrough/policy-wording.pdf", "shared/fixtures/walkthrough/policy-wording.txt")) {
            assertTrue(runCatching { assets.open(path).close() }.isFailure, "$path is test data and stays out of the APK")
        }
    }
}
