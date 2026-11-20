package com.midknightltd.highwaterlist.ui

import android.graphics.Bitmap
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import com.midknightltd.hybridkit.a11y.Contrast
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pixel 6 report, 19 Nov: "Save your changes?" was light text on Material's default cream dialog box. Every dialog
 * must draw on the palette's own surface, so its text meets 4.5 to 1 (ThemeContrastTest checks text on surface for
 * each palette). The box colour is read from the drawn pixels, in all three palettes.
 */
@RunWith(RobolectricTestRunner::class)
class DialogContrastTest {
    @get:Rule val rule = createComposeRule()

    @Test fun noScreenCallsMaterialsDialogOrPopupsDirectly() {
        val direct = Regex("""(?<![\w])(AlertDialog|DatePickerDialog|DatePicker|TimePicker|DropdownMenu|ModalBottomSheet)\(""")
        val found = File("src/main/java/com/midknightltd/highwaterlist/ui").walk().filter { it.isFile && it.name.endsWith(".kt") && it.name != "Dialogs.kt" }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (direct.containsMatchIn(l)) "${f.name}:${i + 1}" else null } }.toList()
        assertEquals(emptyList(), found, "use ThemedDialog")
    }

    /** The colour that covers most of the dialog: its box. */
    private fun boxColour(b: Bitmap): Int = (0 until b.height step 2).flatMap { y -> (0 until b.width step 2).map { x -> b.getPixel(x, y) } }
        .filter { (it ushr 24) == 0xFF }.groupingBy { it }.eachCount().maxBy { it.value }.key

    @Test fun theSaveDialogDrawsOnThePaletteSurfaceInEveryPalette() {
        var palette by androidx.compose.runtime.mutableStateOf(Palette.highWater)
        rule.setContent {
            Tokens.p = palette
            androidx.compose.runtime.key(palette) { // a new dialog for each palette, as after a palette change in More
                ThemedDialog(
                    onDismissRequest = {},
                    title = { Text(S("item.unsaved"), style = Type.title) },
                    confirmButton = { TextButton(onClick = {}) { Text(S("common.save"), color = palette.text) } },
                )
            }
        }
        val faults = mutableListOf<String>()
        for (p in listOf(Palette.highWater, Palette.dryLand, Palette.blueTarp)) {
            palette = p
            rule.waitForIdle()
            val box = boxColour(rule.onNode(isDialog()).captureToImage().asAndroidBitmap())
            val r = Contrast.ratio(p.text.toArgb(), box)
            if (box != p.surface.toArgb() || r < 4.5) faults += "palette ${p.name}: box #%08X, text %.2f to 1".format(box, r)
        }
        Tokens.p = Palette.highWater
        assertTrue(faults.isEmpty(), faults.joinToString("; "))
    }
}
