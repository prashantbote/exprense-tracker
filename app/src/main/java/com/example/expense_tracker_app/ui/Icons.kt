package com.example.expense_tracker_app.ui

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The design's line icons, drawn on a 24 by 24 grid. */
object Glyphs {
    private fun circle(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

    private val paths = mapOf(
        "bowl" to "M4 11h16a8 8 0 0 1 -16 0zM9 7V4M14 7V4M8 20h8",
        "car" to "M4 16v-4l2 -5h12l2 5v4zM4 12h16" + circle(8f, 17f, 1.6f) + circle(16f, 17f, 1.6f),
        "person" to circle(12f, 8f, 3.6f) + "M5 20a7 7 0 0 1 14 0",
        "bag" to "M5 8h14l-1 12H6zM9 8a3 3 0 0 1 6 0",
        "bike" to circle(6f, 16f, 3.4f) + circle(18f, 16f, 3.4f) + "M6 16l4 -7h5l3 7M10 9l4 7H6M14 6h2",
        "home" to "M4 11l8 -7 8 7v9H4zM10 20v-6h4v6",
        "bill" to "M6 3h12v18l-3 -2 -3 2 -3 -2 -3 2zM9 8h6M9 12h6",
        "cart" to "M3 5h2l2.500 10h10l2 -7H6.500" + circle(9f, 19f, 1.4f) + circle(16f, 19f, 1.4f),
        "health" to "M9 4h6v5h5v6h-5v5H9v-5H4V9h5z",
        "fun" to "M4 7h16v4a2 2 0 0 0 0 3v4H4v-4a2 2 0 0 0 0 -3zM14 7v11",
        "book" to "M12 6c-2 -1.500 -5 -2 -8 -1.500v13c3 -.5 6 0 8 1.500c2 -1.500 5 -2 8 -1.500v-13c-3 -.5 -6 0 -8 1.500zM12 6v13",
        "dots" to circle(6f, 12f, 1.2f) + circle(12f, 12f, 1.2f) + circle(18f, 12f, 1.2f),
        "swap" to "M5 9h13l-3.500 -3.500M19 15H6l3.500 3.500",
        "in" to "M12 4v12M7 11l5 5 5 -5M5 20h14",
        "goal" to "M3 19l6 -10 4 6 3 -4 5 8zM9 9V4l4 1.600L9 7",
        "bank" to "M4 10l8 -5 8 5zM6 10v7M10 10v7M14 10v7M18 10v7M4 20h16",
        "settings" to "M4 7h10M18 7h2M4 17h2M10 17h10" + circle(16f, 7f, 2f) + circle(8f, 17f, 2f),
        "search" to circle(11f, 11f, 6f) + "M20 20l-4.500 -4.500",
        "nav_home" to "M4 11l8 -7 8 7v9h-6v-6h-4v6H4z",
        "nav_list" to "M5 7h14M5 12h14M5 17h9",
        "nav_plan" to "M3 19l6 -10 4 6 3 -4 5 8zM9 9V4l4 1.600L9 7",
        "nav_insights" to "M6 20v-7M12 20V5M18 20v-10",
        "add" to "M12 5v14M5 12h14",
        "back" to "M15 5l-7 7 7 7",
        "forward" to "M9 5l7 7 -7 7",
        "up" to "M12 20V5M6 11l6 -6 6 6",
        "down" to "M12 4v15M6 13l6 6 6 -6",
        "close" to "M6 6l12 12M18 6L6 18",
        "picture" to "M4 5h16v14H4zM4 16l5 -5 4 4 3 -3 4 4" + circle(15f, 9f, 1.2f),
        "lock" to "M6 11h12v9H6zM8.500 11V8a3.500 3.500 0 0 1 7 0v3",
    )
    private val cache = HashMap<String, ImageVector>()

    fun get(name: String, stroke: Float = 1.8f): ImageVector = cache.getOrPut("$name$stroke") {
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).addPath(
            pathData = PathParser().parsePathString(paths[name] ?: paths.getValue("dots")).toNodes(),
            stroke = SolidColor(Color.Black), strokeLineWidth = stroke, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ).build()
    }
}

@Composable
fun Glyph(name: String, description: String? = null, size: Dp = 22.dp, tint: Color = Ink, stroke: Float = 1.8f, modifier: Modifier = Modifier) =
    Icon(Glyphs.get(name, stroke), description, modifier.size(size), tint)
