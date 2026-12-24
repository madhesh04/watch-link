package com.madhesh.watchlink.ui

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp

/** The app's few line icons. */
object Glyph {
    val Today = line("M4 13h4l3-8 4 14 3-6h3")
    val Stopwatch = line("M12 21a7 7 0 1 1 0-14a7 7 0 1 1 0 14M12 11v3.5M10 3h4")
    val Turn = line("M6 20V10h9M12 5l6 5-6 5")
    val Watch = line("M8 7h8v10H8zM10 7V3h4v4M10 17v4h4v-4")
    val Phone = line("M6 3h3l2 5-2.5 1.5a12 12 0 0 0 6 6L16 13l5 2v3a3 3 0 0 1-3 3A15 15 0 0 1 3 6a3 3 0 0 1 3-3z")
    val Erase = line("M9 6h11v12H9l-6-6zM12.5 9.5l5 5M17.500 9.500l-5 5")
    val Camera = line("M4 8h3.500l1.500-3h6l1.500 3H20v11H4zM12 16.500a3.500 3.500 0 1 1 0-7a3.500 3.500 0 1 1 0 7")
    val Play = line("M8 5l11 7-11 7z")
    val Pause = line("M9 5v14M15 5v14")
    val Previous = line("M18 6l-9 6 9 6zM6 6v12")
    val Skip = line("M6 6l9 6-9 6zM18 6v12")
    val Back = line("M15 5l-7 7 7 7")
    val Next = line("M9 5l7 7-7 7")

    private fun line(path: String) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(PathParser().parsePathString(path).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
}
