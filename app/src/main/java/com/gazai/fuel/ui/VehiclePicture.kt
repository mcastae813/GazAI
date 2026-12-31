package com.gazai.fuel.ui

import android.content.Context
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.gazai.fuel.data.Catalog
import com.gazai.fuel.data.CatalogModel
import com.gazai.fuel.data.CatalogPictures
import com.gazai.fuel.data.PhotoFrame
import com.gazai.fuel.data.Vehicle
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Pictures already read, so they don't blink when a screen is opened again. A changed picture has a new path. */
private val loaded = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.asAndroidBitmap().allocationByteCount
}

/** Null when it can't be read. The path may be one of [CatalogPictures], inside the app. */
private fun decode(ctx: Context, path: String, options: BitmapFactory.Options) = try {
    CatalogPictures.open(ctx, path).use { BitmapFactory.decodeStream(it, null, options) }
} catch (e: IOException) {
    null
}

private fun bounds(path: String) =
    BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeFile(path, it) }

/** Width / height of the picture in a file, or null when it can't be read. Only looks at the start of the file. */
fun pictureAspect(path: String): Float? = bounds(path).let { if (it.outHeight > 0) it.outWidth.toFloat() / it.outHeight else null }

/** Reads a picture off the main thread, no larger than needed for [maxSide] pixels. */
@Composable
fun rememberPicture(path: String?, maxSide: Int): Pair<ImageBitmap?, Boolean> {
    val ctx = LocalContext.current
    val key = "$path@$maxSide"
    var bitmap by remember(key) { mutableStateOf(loaded.get(key)) }
    var loading by remember(key) { mutableStateOf(path != null && bitmap == null) }
    LaunchedEffect(key) {
        if (path == null || bitmap != null) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { decode(ctx, path, it) }
                .let { maxOf(it.outWidth, it.outHeight) }
            var sample = 1
            while (size / (sample * 2) >= maxSide) sample *= 2
            decode(ctx, path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }?.also { loaded.put(key, it) }
        loading = false
    }
    return bitmap to loading
}

/** Whether pictures of models may be downloaded (a setting). */
val LocalPictureDownloads = compositionLocalOf { false }

/** The list of models, or null while it is being read. */
@Composable
fun rememberCatalog(): Catalog? {
    val ctx = LocalContext.current.applicationContext
    return produceState(Catalog.ready) { value = Catalog.get(ctx) }.value
}

/**
 * The catalogue's picture of a model: what is on the phone at once, and a better or missing one as soon as it is
 * downloaded. [keep] is for people's own vehicles; without it, it is a small one for the list. True: being read.
 */
@Composable
fun rememberCatalogPicture(model: CatalogModel?, keep: Boolean, maxSide: Int): Pair<ImageBitmap?, Boolean> {
    val ctx = LocalContext.current.applicationContext
    val allowed = LocalPictureDownloads.current
    var path by remember(model) { mutableStateOf(model?.let { CatalogPictures.local(ctx, it) }) }
    LaunchedEffect(model, keep, allowed) {
        if (model != null && allowed) CatalogPictures.download(ctx, model, keep)?.let { path = it }
    }
    val (bitmap, loading) = rememberPicture(path, maxSide)
    // The first picture stays until the better one has been read.
    val last = remember(model) { arrayOfNulls<ImageBitmap>(1) }
    if (bitmap != null) last[0] = bitmap
    return (bitmap ?: last[0]) to loading
}

/** What there is to show for a vehicle. [model] is set when it is the catalogue's picture, not the owner's. */
class ShownPicture(val bitmap: ImageBitmap?, val frame: PhotoFrame, val loading: Boolean, val model: CatalogModel?)

/** The owner's picture if there is one, otherwise the catalogue's picture of the model they chose, of about that [year]. */
@Composable
fun rememberVehiclePicture(path: String?, catalogId: String?, year: Int?, large: Boolean): ShownPicture {
    val maxSide = if (large) 1400 else 500
    if (path != null || catalogId == null) {
        val (bitmap, loading) = rememberPicture(path, maxSide)
        return ShownPicture(bitmap, path?.let { PhotoFrame.fromPath(it) } ?: PhotoFrame(), loading, null)
    }
    val catalog = rememberCatalog()
    val model = remember(catalog, catalogId, year) { catalog?.pictured(catalogId, year) }
    val (bitmap, loading) = rememberCatalogPicture(model, keep = true, maxSide)
    return ShownPicture(bitmap, PhotoFrame(), loading || catalog == null, model)
}

/**
 * A vehicle's picture, showing the part its owner chose, or the one of the model from the catalogue, or a drawing of
 * a car or motorcycle when there is none.
 * [description] is read by screen readers; leave it null where the vehicle's name is right next to the picture.
 */
@Composable
fun VehiclePicture(v: Vehicle, description: String?, modifier: Modifier = Modifier) =
    VehiclePicture(rememberVehiclePicture(v.photoPath, v.catalogId, v.year, large = false), v.type, description, modifier)

@Composable
fun VehiclePicture(shown: ShownPicture, type: String, description: String?, modifier: Modifier = Modifier) {
    PictureBox(
        shown.bitmap, shown.frame, type,
        modifier.then(
            if (description == null) Modifier
            else Modifier.semantics { contentDescription = description; role = Role.Image },
        ),
        showDrawing = !shown.loading,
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
