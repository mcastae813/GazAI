package com.gazai.fuel.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun icon(name: String, vararg paths: String, width: Float = 24f, height: Float = 24f, stroke: Float = 1.8f): ImageVector =
    ImageVector.Builder(name, width.dp, height.dp, width, height).apply {
        paths.forEach {
            addPath(
                addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = stroke,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

/** GazAI's own line icons. */
object GazIcons {
    val Stats = icon("Stats", "M4 19a9 9 0 1 1 16 0M12 15l4 -5", circle(12f, 15.5f, 1.2f))
    val Log = icon("Log", "M5 4h14v16l-3 -2l-2 2l-2 -2l-2 2l-2 -2l-3 2zM9 9h6M9 13h6")
    val Camera = icon("Camera", "M4 8h3l2 -3h6l2 3h3a1 1 0 0 1 1 1v9a1 1 0 0 1 -1 1H4a1 1 0 0 1 -1 -1V9a1 1 0 0 1 1 -1z", circle(12f, 13f, 3.5f))
    val Garage = icon("Garage", "M3 10l9 -6l9 6v10H3zM7 20v-7h10v7M7 16.5h10")
    val Settings = icon("Settings", "M4 7h9M17 7h3M4 17h3M11 17h9", circle(15f, 7f, 2f), circle(9f, 17f, 2f))
    val Back = icon("Back", "M15 5l-7 7l7 7")
    val Forward = icon("Forward", "M9 5l7 7l-7 7")
    val Search = icon("Search", "M15.5 15.5L20 20", circle(10.5f, 10.5f, 6.5f))
    val Close = icon("Close", "M6 6l12 12M18 6l-12 12")
    val Down = icon("Down", "M6 9l6 6l6 -6")
    val Plus = icon("Plus", "M12 5v14M5 12h14")
    val Check = icon("Check", "M5 12.5l4.5 4.5l9.5 -10")
    val Wrench = icon("Wrench", "M14.5 6.5a4 4 0 0 1 5 -1.5l-2.5 2.5l1.5 2l2.5 -2a4 4 0 0 1 -5.5 5L8 20a2 2 0 0 1 -3 -3l7.5 -7.5a4 4 0 0 1 2 -3z")
    val More = icon("More", "M12 5.5v0.01M12 12v0.01M12 18.5v0.01", stroke = 3.2f)
    val Edit = icon("Edit", "M4 20l1 -4.5L16 4.5l3.5 3.5L8.5 19zM13.5 7l3.5 3.5")
    val Delete = icon("Delete", "M4 7h16M9.5 7V4h5v3M6 7l1 13h10l1 -13M10 11v5.5M14 11v5.5")
    val Picture = icon("Picture", "M4 5h16v14H4zM4 16l4.5 -4.5l4 4l2.5 -2.5l5 4.5", circle(15.5f, 9f, 1.3f))
    val Crop = icon("Crop", "M7 3v14h14M3 7h14v14")
    val Star = icon("Star", "M12 4l2.5 5.2l5.7 0.8l-4.1 4l1 5.7l-5.1 -2.7l-5.1 2.7l1 -5.7l-4.1 -4l5.7 -0.8z")
    val Note = icon("Note", "M5 4h14v11l-5 5H5zM14 20v-5h5M9 9h6M9 12.5h3")
    val Car = icon("Car", "M5 22v-6l9 -2l8 -8h18l9 8l10 2v6h-5M5 22h4M21 22h22", circle(15f, 23f, 5f), circle(49f, 23f, 5f), width = 64f, height = 32f, stroke = 2.2f)
    val Motorcycle = icon(
        "Motorcycle", "M14 23l9 -8h15l5 -4M23 15l-3 -4h-7M23 15l4 8h9l7 -12M50 23l-9 -17h-5M27 15l3 -4h9",
        circle(14f, 23f, 6.5f), circle(50f, 23f, 6.5f), width = 64f, height = 32f, stroke = 2.2f,
    )

    fun vehicle(type: String) = if (type == "motorcycle") Motorcycle else Car
}
