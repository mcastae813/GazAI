package com.gazai.fuel.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A rectangle inside a picture, in the picture's own pixels. */
data class Crop(val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * The part of a vehicle's picture its owner chose to show: the middle of it ([cx], [cy], from 0 to 1) and how far
 * it is zoomed in. The whole picture is kept, so it can be adjusted again later. No Android here: only sums.
 *
 * The choice travels in the picture's file name ("vehicle_123_f500_420_150.jpg"), which needs no database column
 * and can't get separated from the picture in a backup. A name without it (0.4 and older) means the default.
 */
data class PhotoFrame(val cx: Float = 0.5f, val cy: Float = 0.5f, val zoom: Float = 1f) {

    /** What the large picture shows. As much of the picture as fits its shape, divided by the zoom. */
    fun region(imageWidth: Int, imageHeight: Int): Crop {
        val w = imageWidth.toFloat()
        val h = imageHeight.toFloat()
        val shape = heroAspect(w / h)
        val fullWidth = min(w, h * shape)
        val z = zoom.coerceIn(1f, MAX_ZOOM)
        return place(cx * w, cy * h, fullWidth / z, fullWidth / shape / z, w, h)
    }

    /**
     * What a box with the shape [aspect] (width / height) shows: everything in [region], plus what is needed
     * around it to fill the box. It only cuts into the region where the picture itself has no more to give.
     */
    fun cropFor(imageWidth: Int, imageHeight: Int, aspect: Float): Crop {
        val w = imageWidth.toFloat()
        val h = imageHeight.toFloat()
        val r = region(imageWidth, imageHeight)
        val width = min(max(r.width, r.height * aspect), min(w, h * aspect))
        return place(r.left + r.width / 2, r.top + r.height / 2, width, width / aspect, w, h)
    }

    /** Moves the frame by a number of picture pixels, stopping at the picture's edges. */
    fun moved(imageWidth: Int, imageHeight: Int, dx: Float, dy: Float): PhotoFrame {
        val r = region(imageWidth, imageHeight)
        return copy(
            cx = (r.left + r.width / 2 + dx) / imageWidth,
            cy = (r.top + r.height / 2 + dy) / imageHeight,
        ).settled(imageWidth, imageHeight)
    }

    fun zoomedTo(imageWidth: Int, imageHeight: Int, zoom: Float): PhotoFrame =
        copy(zoom = zoom.coerceIn(1f, MAX_ZOOM)).settled(imageWidth, imageHeight)

    /** The same view with its middle where it really is, so moving back from an edge responds at once. */
    private fun settled(imageWidth: Int, imageHeight: Int): PhotoFrame {
        val r = region(imageWidth, imageHeight)
        return copy(cx = (r.left + r.width / 2) / imageWidth, cy = (r.top + r.height / 2) / imageHeight)
    }

    /** The ending for the picture's file name. */
    fun suffix() = "_f${(cx * 1000).roundToInt()}_${(cy * 1000).roundToInt()}_${(zoom * 100).roundToInt()}"

    companion object {
        const val MAX_ZOOM = 4f

        /** The large picture follows the picture's shape between nearly square and 4:3, what phones take. */
        fun heroAspect(imageAspect: Float) = imageAspect.coerceIn(0.97f, 4f / 3f)

        private val SUFFIX = Regex("""_f(\d{1,4})_(\d{1,4})_(\d{3})\.jpg$""")

        fun fromPath(path: String): PhotoFrame {
            val (x, y, z) = SUFFIX.find(path)?.destructured ?: return PhotoFrame()
            return PhotoFrame(x.toInt() / 1000f, y.toInt() / 1000f, z.toInt() / 100f)
        }

        private fun place(midX: Float, midY: Float, width: Float, height: Float, w: Float, h: Float) = Crop(
            left = (midX - width / 2).coerceIn(0f, max(0f, w - width)),
            top = (midY - height / 2).coerceIn(0f, max(0f, h - height)),
            width = width,
            height = height,
        )
    }
}
