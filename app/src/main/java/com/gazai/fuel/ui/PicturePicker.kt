package com.gazai.fuel.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.gazai.fuel.ai.Images
import com.gazai.fuel.data.PhotoFrame
import com.gazai.fuel.data.VehiclePhotos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Everything for giving a vehicle a picture: the choices (camera, phone, adjust, remove) and adjusting which part
 * shows. Call the returned function with the vehicle's current picture, or null, to start. [onPicked] gets a draft
 * (see [VehiclePhotos]) that the caller keeps or discards, or null when the picture should be removed.
 *
 * What is going on is saveable: Android may recreate the screen, or restart GazAI, while the camera or the photo
 * picker is open.
 */
@Composable
fun rememberPicturePicker(type: String, onError: (String?) -> Unit, onPicked: (String?) -> Unit): (current: String?) -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var choosing by rememberSaveable { mutableStateOf(false) }
    var current by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    var adjusting by rememberSaveable { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }

    fun bringIn(uri: Uri, fromCamera: Boolean) {
        scope.launch {
            importing = true
            try {
                adjusting = withContext(Dispatchers.IO) {
                    // The camera wrote into GazAI's cache; the scaled copy is all that is needed.
                    VehiclePhotos.importDraft(ctx, uri).also { if (fromCamera) ctx.contentResolver.delete(uri, null, null) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError("Could not open the picture: ${e.message}")
            } finally {
                importing = false
            }
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri?.let(Uri::parse)
        cameraUri = null
        if (ok && uri != null) bringIn(uri, fromCamera = true)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) bringIn(uri, fromCamera = false)
    }

    if (choosing) {
        ActionSheet(onClose = { choosing = false }) {
            val has = current != null
            ActionLine(GazIcons.Camera, if (has) "Take a new photo" else "Take a photo") {
                choosing = false
                val uri = Images.newCameraUri(ctx, "vehicle")
                cameraUri = uri.toString()
                try {
                    camera.launch(uri)
                } catch (e: Exception) {
                    cameraUri = null
                    onError("Could not open the camera app.")
                }
            }
            ActionLine(GazIcons.Picture, if (has) "Choose another from the phone" else "Choose from the phone") {
                choosing = false
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            if (has) {
                ActionLine(GazIcons.Crop, "Adjust what shows") { choosing = false; adjusting = current }
                ActionLine(GazIcons.Delete, "Remove the picture", danger = true) { choosing = false; onPicked(null) }
            }
            MutedText(
                "Pictures stay on this phone, and in your Android backup if it's on. They are never sent to the AI.",
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
    }

    if (importing) {
        Dialog(onDismissRequest = {}) { CircularProgressIndicator() }
    }

    adjusting?.let { path ->
        fun close() {
            adjusting = null
            // The picture that was already there still belongs to the vehicle or the form.
            if (path != current) VehiclePhotos.discard(ctx, path)
        }
        AdjustPicture(path, type, onCancel = ::close) { frame ->
            try {
                onPicked(VehiclePhotos.reframe(ctx, path, frame))
            } catch (e: Exception) {
                onError("Could not save the picture: ${e.message}")
            }
            close()
        }
    }

    return { path ->
        onError(null)
        current = path
        choosing = true
    }
}

/** So turning the phone does not undo the adjusting. */
private val frameSaver = listSaver<PhotoFrame, Float>({ listOf(it.cx, it.cy, it.zoom) }, { PhotoFrame(it[0], it[1], it[2]) })

/** Full screen: drag and zoom the picture, and see how it comes out large and small. */
@Composable
private fun AdjustPicture(path: String, type: String, onCancel: () -> Unit, onDone: (PhotoFrame) -> Unit) {
    Dialog(onCancel, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AdjustPictureContent(path, type, onCancel, onDone)
    }
}

@Composable
fun AdjustPictureContent(path: String, type: String, onCancel: () -> Unit, onDone: (PhotoFrame) -> Unit) {
    val (bitmap, loading) = rememberPicture(path, 1400)
    var frame by rememberSaveable(path, stateSaver = frameSaver) { mutableStateOf(PhotoFrame.fromPath(path)) }
    val w = bitmap?.width ?: 1
    val h = bitmap?.height ?: 1
    val live by rememberUpdatedState(Triple(frame, w, h))

    fun nudge(x: Float, y: Float): Boolean {
        val r = frame.region(w, h)
        frame = frame.moved(w, h, x * r.width / 10, y * r.height / 10)
        return true
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(PANEL_EDGE),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ScreenTitle("Adjust the picture", Modifier.fillMaxWidth())
            if (bitmap == null) {
                Text(if (loading) "Opening the picture..." else "The picture could not be opened.")
            } else {
                PictureBox(
                    bitmap, frame, type,
                    Modifier.widthIn(max = 460.dp).fillMaxWidth()
                        .aspectRatio(PhotoFrame.heroAspect(w.toFloat() / h)).clip(MaterialTheme.shapes.large)
                        .pointerInput(path) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val (f, iw, ih) = live
                                val zoomed = f.zoomedTo(iw, ih, f.zoom * zoom)
                                val perPixel = zoomed.region(iw, ih).width / size.width
                                frame = zoomed.moved(iw, ih, -pan.x * perPixel, -pan.y * perPixel)
                            }
                        }
                        .semantics {
                            contentDescription = "The part of the picture that shows"
                            customActions = listOf(
                                CustomAccessibilityAction("Move left") { nudge(-1f, 0f) },
                                CustomAccessibilityAction("Move right") { nudge(1f, 0f) },
                                CustomAccessibilityAction("Move up") { nudge(0f, -1f) },
                                CustomAccessibilityAction("Move down") { nudge(0f, 1f) },
                            )
                        },
                )
                Text("Drag the picture to move it. Pinch or use the slider to zoom.", Modifier.fillMaxWidth())
                Slider(
                    frame.zoom, { frame = frame.zoomedTo(w, h, it) }, valueRange = 1f..PhotoFrame.MAX_ZOOM,
                    modifier = Modifier.semantics { contentDescription = "Zoom" },
                )
                Row(
                    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PictureBox(bitmap, frame, type, Modifier.width(112.dp).aspectRatio(CARD_ASPECT).clip(MaterialTheme.shapes.small))
                    MutedText("How it looks when it's small", Modifier.weight(1f))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) { QuietButton("Cancel", onCancel, Modifier.fillMaxWidth()) }
                Box(Modifier.weight(1f)) { MainButton("Use picture", { onDone(frame) }, Modifier.fillMaxWidth(), enabled = bitmap != null) }
            }
        }
    }
}

/** Shape of the picture on the smaller vehicle cards. 4:3, so a normal phone photo shows whole. */
const val CARD_ASPECT = 4f / 3f
