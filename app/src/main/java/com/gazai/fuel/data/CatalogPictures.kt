package com.gazai.fuel.data

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** What a server answered: the status, how long it asks to wait, and the picture when the status is 200. */
class PictureReply(val status: Int, val retryAfterSeconds: Long?, val body: ByteArray?)

/**
 * The catalogue's pictures. Those of common models come with the app. The others are downloaded from Wikimedia when
 * they are on the screen, a few at a time, and kept. Whatever goes wrong, the answer is "no picture", never an error.
 */
object CatalogPictures {
    /** The widths Wikimedia keeps ready; it refuses any other. */
    private const val SMALL = 330
    private const val MEDIUM = 500
    private const val LARGE = 960
    private const val MAX_BYTES = 4_000_000
    private const val ASSET = "asset:"
    private const val RETRY_AFTER_FAILURE_MS = 10 * 60_000L

    private val slots = Semaphore(3)

    /** Not before this moment (elapsed time): Wikimedia said there were too many requests. */
    @Volatile private var pausedUntil = 0L
    private val failed = ConcurrentHashMap<String, Long>()

    /** Replaced in tests, which must not use the internet. */
    @Volatile var fetch: suspend (Context, String) -> PictureReply = ::fetchFromWikimedia

    internal fun reset() {
        pausedUntil = 0L
        failed.clear()
        fetch = ::fetchFromWikimedia
    }

    /** Pictures of people's own vehicles stay until the vehicle goes. Not in the backup: they can be downloaded again. */
    private fun keptDir(ctx: Context) = File(ctx.noBackupFilesDir, "catalog")

    /** Pictures seen in the list. Android may clear these when the phone is full. */
    private fun seenDir(ctx: Context) = File(ctx.cacheDir, "catalog")

    // The picture's address is part of the name: a newer version of the app may have a better picture.
    private fun name(m: CatalogModel) = "${m.id}_${Integer.toHexString(m.picture.hashCode())}.jpg"

    private fun kept(ctx: Context, m: CatalogModel) = File(keptDir(ctx), name(m))

    private fun seen(ctx: Context, m: CatalogModel) = File(seenDir(ctx), name(m))

    /** The best picture that is on the phone now: a file path, or "asset:..." for one that comes with the app. */
    fun local(ctx: Context, m: CatalogModel): String? = when {
        m.picture == null -> null
        kept(ctx, m).exists() -> kept(ctx, m).path
        m.bundled -> "$ASSET$BUNDLED/${m.id}.webp"
        seen(ctx, m).exists() -> seen(ctx, m).path
        else -> null
    }

    fun open(ctx: Context, path: String) =
        if (path.startsWith(ASSET)) ctx.assets.open(path.removePrefix(ASSET)) else File(path).inputStream()

    fun address(m: CatalogModel, large: Boolean): String {
        val base = "https://thumb.wikimedia.org/wikipedia/commons"
        val width = when {
            !large -> SMALL
            m.pictureWidth > LARGE -> LARGE
            m.pictureWidth > MEDIUM -> MEDIUM
            else -> return "https://upload.wikimedia.org/wikipedia/commons/${m.picture}" // the original is this small
        }
        return "$base/thumb/${m.picture}/${width}px-${m.picture!!.substringAfterLast('/')}"
    }

    /**
     * Downloads the picture if a better one than [local] is wanted: a large one to keep for a vehicle ([keep]), or a
     * small one for the list. Returns its path, or null when there is nothing new.
     */
    suspend fun download(ctx: Context, m: CatalogModel, keep: Boolean): String? {
        if (m.picture == null) return null
        val target = if (keep) kept(ctx, m) else seen(ctx, m)
        if (target.exists() || (!keep && local(ctx, m) != null)) return null
        // Someone flicking through the list only wants the pictures where they stop.
        if (!keep) delay(200)
        val address = address(m, keep)
        return slots.withPermit {
            val now = SystemClock.elapsedRealtime()
            if (target.exists()) return@withPermit target.path
            if (now < pausedUntil || (failed[address] ?: 0L) > now) return@withPermit null
            try {
                val reply = fetch(ctx, address)
                if (reply.status == 429 || reply.status == 503) {
                    val wait = (reply.retryAfterSeconds ?: 60L).coerceIn(30L, 3600L)
                    pausedUntil = SystemClock.elapsedRealtime() + wait * 1000
                    return@withPermit null
                }
                val body = reply.body
                if (reply.status != 200 || body == null || !isPicture(body)) {
                    failed[address] = now + RETRY_AFTER_FAILURE_MS
                    return@withPermit null
                }
                withContext(Dispatchers.IO) { write(target, body) }
                target.path
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed[address] = now + 30_000 // no connection, most likely: try again soon
                null
            }
        }
    }

    /** Under another name first, so half a picture is never taken for a whole one. */
    private fun write(target: File, body: ByteArray) {
        target.parentFile!!.mkdirs()
        val part = File(target.parentFile, "${UUID.randomUUID()}.part")
        try {
            part.writeBytes(body)
            check(part.renameTo(target)) { "could not write" }
        } finally {
            part.delete()
        }
    }

    private fun isPicture(b: ByteArray) = b.size > 100 &&
        ((b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte()) || (b[0] == 0x89.toByte() && b[1] == 'P'.code.toByte()))

    /** Removes kept pictures that no vehicle uses any more. */
    fun forgetUnused(ctx: Context, vehicles: List<Vehicle>) {
        val used = vehicles.mapNotNull { it.catalogId }.toSet()
        keptDir(ctx).listFiles()?.forEach {
            val id = it.name.substringBeforeLast('_')
            // "Q819982-2006" is the picture of a model for some of its years.
            if (id !in used && id.substringBeforeLast('-') !in used) it.delete()
        }
    }

    private suspend fun fetchFromWikimedia(ctx: Context, address: String): PictureReply = withContext(Dispatchers.IO) {
        coroutineScope {
            val conn = URL(address).openConnection() as HttpURLConnection
            // Leaving the screen stops the download, instead of finishing one nobody sees.
            val abort = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    conn.disconnect()
                }
            }
            try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 20_000
                conn.useCaches = false
                conn.setRequestProperty("User-Agent", userAgent(ctx))
                conn.setRequestProperty("Accept", "image/*")
                val status = conn.responseCode
                val body = if (status != 200) null else conn.inputStream.use { input ->
                    val bytes = input.readNBytesUpTo(MAX_BYTES + 1)
                    bytes.takeIf { it.size <= MAX_BYTES }
                }
                PictureReply(status, conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull(), body)
            } finally {
                abort.cancel()
            }
        }
    }

    private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** Wikimedia asks apps to say what they are. The app and its public address; nothing about the person. */
    internal fun userAgent(ctx: Context): String {
        val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"
        return "GazAI/$version (https://github.com/mcastae813/GazAI)"
    }

    private const val BUNDLED = "catalog/pictures"
}
