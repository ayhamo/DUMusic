/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect

/**
 * The same picture in sRGB. Some covers carry a colour profile Android has no ColorSpace for, and System UI crashes
 * when it scales such a bitmap. One that is in sRGB already is returned as it is.
 *
 * The finding is Metrolist's (MediaArtworkProvider, https://github.com/MetrolistGroup/Metrolist, GPL-3.0). The code is ours.
 */
internal fun Bitmap.inSrgb(): Bitmap {
    if (colorSpace?.isSrgb == true) return this
    val copy = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) // sRGB unless told otherwise
    // Into a rectangle, or a different density would scale it. The original stays: Coil may keep it in its cache.
    Canvas(copy).drawBitmap(this, null, Rect(0, 0, width, height), null)
    return copy
}
