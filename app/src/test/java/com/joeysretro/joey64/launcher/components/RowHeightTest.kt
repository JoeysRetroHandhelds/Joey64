package com.joeysretro.joey64.launcher.components

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RowHeightTest {
    @Test fun switchingInputDoesNotChangeSettingsRowMeasurements() {
        val launcher = File("src/main/java/com/joeysretro/joey64/launcher")
        val row = launcher.resolve("components/Rows.kt").readText()
            .substringAfter("fun JoeyRow(").substringBefore("\n}")
        assertTrue(row.contains("vertical = JoeyTheme.spacing.rowPadV"))
        // Requesting keyboard focus is fine. Measuring against the current input mode is not.
        assertFalse(row.contains(".inputMode"))
        assertFalse(row.contains("heightIn(min = 48.dp)"))
        val theme = launcher.resolve("theme/Theme.kt").readText()
        assertTrue(theme.contains("val rowPadV: Dp = 9.dp"))
        assertFalse(Regex("""rowPadV\s*=""").containsMatchIn(theme))
    }
}
