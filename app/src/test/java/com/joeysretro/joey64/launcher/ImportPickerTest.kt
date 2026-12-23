package com.joeysretro.joey64.launcher

import android.app.Application
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPickerTest {
    @Test fun onlyExplicitHandoffOpensOnce() {
        val model = ImportModel(Application())
        assertFalse(model.takePickerRequest())
        model.restart(openPicker = true)
        assertTrue(model.takePickerRequest())
        assertFalse(model.takePickerRequest())
        model.restart(openPicker = true)
        model.restart()
        assertFalse(model.takePickerRequest())
    }
}
