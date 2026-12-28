/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

@Suppress("CheckReturnValue")
val SimpIcons.Stop: ImageVector
  get() {
    if (_Stop != null) {
      return _Stop!!
    }
    _Stop =
      ImageVector.Builder(
          name = "Stop",
          defaultWidth = 24.dp,
          defaultHeight = 24.dp,
          viewportWidth = 24f,
          viewportHeight = 24f,
        )
        .apply {
          path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.Companion.NonZero,
          ) {
            moveTo(8f, 6f)
            lineTo(16f, 6f)
            quadTo(18f, 6f, 18f, 8f)
            lineTo(18f, 16f)
            quadTo(18f, 18f, 16f, 18f)
            lineTo(8f, 18f)
            quadTo(6f, 18f, 6f, 16f)
            lineTo(6f, 8f)
            quadTo(6f, 6f, 8f, 6f)
            close()
          }
        }
        .buildSimpIcon()
    return _Stop!!
  }

private var _Stop: ImageVector? = null
