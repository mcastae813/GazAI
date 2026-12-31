package com.gazai.fuel.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.gazai.fuel.data.PhotoFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Pictures already read, so they don't blink when a screen is opened again. A changed picture has a new path. */
private val loaded = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount
}

private fun bounds(path: String) =
    BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(path, it) }

/** Width / height of the picture in a file, or null when it can't be read. Only looks at the start of the file. */
fun pictureAspect(path: String): Float? = bounds(path).let { if (it.outHeight > 0) it.outWidth.toFloat() / it.outHeight else null }

/** Reads a picture off the main thread, no larger than needed for [maxSide] pixels. */
@Composable
fun rememberPicture(path: String?, maxSide: Int): Pair<ImageBitmap?, Boolean> {
    val key = "$path@$maxSide"
    var bitmap by remember(key) { mutableStateOf(loaded.get(key)) }
    var loading by remember(key) { mutableStateOf(path != null && bitmap == null) }
    LaunchedEffect(key) {
        if (path == null || bitmap != null) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            val size = bounds(path).let { maxOf(it.outWidth, it.outHeight) }
            var sample = 1
            while (size / (sample * 2) >= maxSide) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }?.also { loaded.put(key, it) }
        loading = false
    }
    return bitmap to loading
}

/**
 * A vehicle's picture, showing the part its owner chose, or a drawing of a car or motorcycle when there is none.
 * [description] is read by screen readers; leave it null where the vehicle's name is right next to the picture.
 */
@Composable
fun VehiclePicture(path: String?, type: String, description: String?, modifier: Modifier = Modifier, large: Boolean = false) {
    val (bitmap, loading) = rememberPicture(path, if (large) 1400 else 500)
    PictureBox(
        bitmap, path?.let { PhotoFrame.fromPath(it) } ?: PhotoFrame(), type,
        modifier.then(
            if (description == null) Modifier
            else Modifier.semantics { contentDescription = description; role = Role.Image },
        ),
        showDrawing = !loading,
    )
}

/** Draws [bitmap] framed by [frame], or the drawing for the vehicle [type] when there is no bitmap. */
@Composable
fun PictureBox(bitmap: ImageBitmap?, frame: PhotoFrame, type: String, modifier: Modifier = Modifier, showDrawing: Boolean = true) {
    Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Canvas(Modifier.fillMaxSize()) {
                if (size.width < 1 || size.height < 1) return@Canvas
                val c = frame.cropFor(bitmap.width, bitmap.height, size.width / size.height)
                drawImage(
                    bitmap,
                    srcOffset = IntOffset(c.left.roundToInt(), c.top.roundToInt()),
                    srcSize = IntSize(
                        c.width.roundToInt().coerceIn(1, bitmap.width - c.left.roundToInt()),
                        c.height.roundToInt().coerceIn(1, bitmap.height - c.top.roundToInt()),
                    ),
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
            }
        } else if (showDrawing) {
            Icon(
                GazIcons.vehicle(type), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(max = 350.dp).fillMaxWidth(0.54f).aspectRatio(2f),
            )
        }
    }
}
