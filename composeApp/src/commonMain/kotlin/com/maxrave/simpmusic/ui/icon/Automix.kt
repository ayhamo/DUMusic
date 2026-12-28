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
val SimpIcons.Automix: ImageVector
  get() {
    if (_Automix != null) {
      return _Automix!!
    }
    _Automix =
      ImageVector.Builder(
          name = "Automix",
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
            moveTo(3f, 6f)
            lineTo(6.5f, 6f)
            lineTo(7.85f, 6.27f)
            lineTo(9.02f, 6.94f)
            lineTo(10.06f, 7.87f)
            lineTo(11.02f, 8.97f)
            lineTo(11.93f, 10.18f)
            lineTo(12.82f, 11.43f)
            lineTo(13.69f, 12.65f)
            lineTo(14.54f, 13.78f)
            lineTo(15.38f, 14.74f)
            lineTo(16.17f, 15.46f)
            lineTo(16.89f, 15.87f)
            lineTo(17.5f, 16f)
            lineTo(21f, 16f)
            lineTo(21.38f, 16.08f)
            lineTo(21.71f, 16.29f)
            lineTo(21.92f, 16.62f)
            lineTo(22f, 17f)
            lineTo(21.92f, 17.38f)
            lineTo(21.71f, 17.71f)
            lineTo(21.38f, 17.92f)
            lineTo(21f, 18f)
            lineTo(17.5f, 18f)
            lineTo(16.15f, 17.73f)
            lineTo(14.98f, 17.06f)
            lineTo(13.94f, 16.13f)
            lineTo(12.98f, 15.03f)
            lineTo(12.07f, 13.82f)
            lineTo(11.18f, 12.57f)
            lineTo(10.31f, 11.35f)
            lineTo(9.46f, 10.22f)
            lineTo(8.62f, 9.26f)
            lineTo(7.83f, 8.54f)
            lineTo(7.11f, 8.13f)
            lineTo(6.5f, 8f)
            lineTo(3f, 8f)
            lineTo(2.62f, 7.92f)
            lineTo(2.29f, 7.71f)
            lineTo(2.08f, 7.38f)
            lineTo(2f, 7f)
            lineTo(2.08f, 6.62f)
            lineTo(2.29f, 6.29f)
            lineTo(2.62f, 6.08f)
            close()
            moveTo(2.62f, 17.92f)
            lineTo(2.29f, 17.71f)
            lineTo(2.08f, 17.38f)
            lineTo(2f, 17f)
            lineTo(2.08f, 16.62f)
            lineTo(2.29f, 16.29f)
            lineTo(2.62f, 16.08f)
            lineTo(3f, 16f)
            lineTo(6.5f, 16f)
            lineTo(7.11f, 15.87f)
            lineTo(7.83f, 15.46f)
            lineTo(8.62f, 14.74f)
            lineTo(9.46f, 13.78f)
            lineTo(10.31f, 12.65f)
            lineTo(11.18f, 11.43f)
            lineTo(12.07f, 10.18f)
            lineTo(12.98f, 8.97f)
            lineTo(13.94f, 7.87f)
            lineTo(14.98f, 6.94f)
            lineTo(16.15f, 6.27f)
            lineTo(17.5f, 6f)
            lineTo(21f, 6f)
            lineTo(21.38f, 6.08f)
            lineTo(21.71f, 6.29f)
            lineTo(21.92f, 6.62f)
            lineTo(22f, 7f)
            lineTo(21.92f, 7.38f)
            lineTo(21.71f, 7.71f)
            lineTo(21.38f, 7.92f)
            lineTo(21f, 8f)
            lineTo(17.5f, 8f)
            lineTo(16.89f, 8.13f)
            lineTo(16.17f, 8.54f)
            lineTo(15.38f, 9.26f)
            lineTo(14.54f, 10.22f)
            lineTo(13.69f, 11.35f)
            lineTo(12.82f, 12.57f)
            lineTo(11.93f, 13.82f)
            lineTo(11.02f, 15.03f)
            lineTo(10.06f, 16.13f)
            lineTo(9.02f, 17.06f)
            lineTo(7.85f, 17.73f)
            lineTo(6.5f, 18f)
            lineTo(3f, 18f)
            close()
          }
        }
        .buildSimpIcon()
    return _Automix!!
  }

private var _Automix: ImageVector? = null
