package com.midknightltd.highwaterlist.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Keep and Keep all on photo rows ask what happened before saving, as the judge guide says ("Then pick what happened"). */
class PhotoKeepStateTest {
    @Test fun theFirstKeepAsksAndNeverSavesDamagedByItself() {
        assertEquals(PhotoKeep.Ask(listOf("a", "b")), photoKeep(null, listOf("a", "b")))
    }

    @Test fun aKeepAfterAnAnswerUsesThatAnswer() {
        assertEquals(PhotoKeep.Keep(listOf("c"), "destroyed"), photoKeep("destroyed", listOf("c")))
    }

    @Test fun thePhotoScreenHasNoFixedDamagedState() {
        val src = File("src/main/java/com/midknightltd/highwaterlist/ui/ScreensPhoto.kt").readText()
        assertFalse(src.contains("damageState = \"damaged\""))
    }
}
