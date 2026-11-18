package com.midknightltd.highwaterlist.data

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The memory store that tests use must refuse every file path the phone's FileStore refuses, so a test can never pass
 * a save the phone would throw on (18 Nov: "Use my account" wrote archive/, which the FileStore refused; the memory
 * store took it and every test passed).
 */
class StoreParityTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun takes(s: DeviceStore, path: String) = runCatching { s.putFile(path, byteArrayOf(1)) }.isSuccess

    @Test fun theMemoryStoreTakesExactlyTheFilePathsTheFileStoreTakes() {
        val paths = listOf(
            "photos/a.jpg", "photos/a_thumb.jpg", "work/job-1/payload.json", "archive/list-1.json",
            "local/workspace.json", "other/x.json", "x.json", "photos/../local/private.json", "../outside.json",
        )
        val file = FileStore(tmp.newFolder("device"))
        val memory = MemoryStore()
        assertEquals(paths.associateWith { takes(file, it) }, paths.associateWith { takes(memory, it) })
    }
}
