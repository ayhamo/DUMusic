/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPictureReaderTest {
    @Test
    fun aJpegIsReadRowByRow() {
        val image = BufferedImage(32, 16, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until 16) for (x in 0 until 32) image.setRGB(x, y, (if (y < 8) Color.WHITE else Color.BLACK).rgb)
        val bytes = ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
        val picture = assertNotNull(DesktopPictureReader.picture(bytes))
        assertEquals(32 to 16, picture.width to picture.height)
        assertTrue(abs(picture.values[5] - 255) < 8)
        assertTrue(picture.values[15 * 32 + 5] < 8)
    }

    @Test
    fun whatIsNoPictureIsNull() = assertNull(DesktopPictureReader.picture("no picture".encodeToByteArray()))
}
