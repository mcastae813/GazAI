package com.gazai.fuel.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.gazai.fuel.ai.Images
import java.io.File
import java.util.UUID

/**
 * People's own vehicle pictures. They never leave the phone.
 *
 * A picture is a draft in the cache until the vehicle is saved with it. That way cancelling the form leaves
 * nothing in app storage, and a draft that got lost on the way is removed a day later at the latest.
 */
object VehiclePhotos {
    /** Sharp across a large phone screen with some zoom, and still well under a megabyte. */
    private const val MAX_SIDE = 1600
    private const val DAY_MS = 24 * 3600_000L

    private fun draftDir(ctx: Context) = File(ctx.cacheDir, "vehicle_drafts").apply { mkdirs() }

    private fun newDraft(ctx: Context, frame: PhotoFrame) =
        File(draftDir(ctx), "vehicle_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}${frame.suffix()}.jpg")

    /** Copies a picked or taken picture, upright and scaled down, so it survives the picker's link expiring. */
    fun importDraft(ctx: Context, uri: Uri): String {
        draftDir(ctx).listFiles()?.forEach { if (it.lastModified() < System.currentTimeMillis() - DAY_MS) it.delete() }
        val bitmap = Images.decode(ctx, uri, MAX_SIDE)
        val file = newDraft(ctx, PhotoFrame())
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it)) { "the phone could not write it" } }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        return file.absolutePath
    }

    /** A draft copy of the picture at [path] that shows the part in [frame]. */
    fun reframe(ctx: Context, path: String, frame: PhotoFrame): String =
        File(path).copyTo(newDraft(ctx, frame)).absolutePath

    fun isDraft(ctx: Context, path: String) = File(path).parentFile == draftDir(ctx)

    /** Deletes [path] if it is a draft. A picture that belongs to a saved vehicle is left alone. */
    fun discard(ctx: Context, path: String?) {
        if (path != null && isDraft(ctx, path)) File(path).delete()
    }

    /** Moves a draft into app storage and returns its new path. */
    fun keep(ctx: Context, draft: String): String {
        val from = File(draft)
        val to = File(File(ctx.filesDir, "vehicles").apply { mkdirs() }, from.name)
        try {
            from.copyTo(to, overwrite = true)
        } catch (e: Exception) {
            to.delete()
            throw e
        }
        from.delete()
        return to.absolutePath
    }
}
