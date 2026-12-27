package com.joeysretro.joey64.reports

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.joeysretro.joey64.states.FramePicture
import java.io.ByteArrayOutputStream

/** The paused game's picture for Report a problem: the raw picture (no menu, no overlay), 640 wide at most, 1 MB at most. */
object ProblemPicture {
    fun take(): ByteArray? {
        val png = FramePicture.capturePng(1500, 640) ?: return null
        if (png.size <= ProblemReports.MAX_PICTURE) return png
        val bmp = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return null
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it); bmp.recycle() }.toByteArray().takeIf { it.size <= ProblemReports.MAX_PICTURE }
    }
}
