package com.gazai.fuel.ai

import com.gazai.fuel.data.Vehicle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

class ApiException(val code: Int, message: String) : Exception(message)

/** Shown to the user as-is: says why reading failed and what each model answered. */
class ReadFailure(message: String) : Exception(message)

/** What a model does before it answers. Thinking takes time and counts against the answer's token limit. */
enum class Thinking { Never, Optional, Always }

data class ModelInfo(
    val id: String,
    val acceptsImages: Boolean,
    val thinking: Thinking = Thinking.Never,
    val created: Long = 0,
)

/** Structured result of reading a fill-up from text and/or a photo. Units are as the model saw them. */
data class ParsedFill(
    val vehicle: String?,
    val date: LocalDate?,
    val odometer: Double?,
    val odometerUnit: String?, // "km" | "mi"
    val volume: Double?,
    val volumeUnit: String?, // "L" | "gal"
    val totalCost: Double?,
    val pricePerUnit: Double?,
    val fullTank: Boolean?,
    val station: String?,
) {
    private val known get() = listOf(volume, totalCost, pricePerUnit).count { it != null }

    /** Enough to work out both liters and cost. */
    val isComplete get() = known >= 2

    val score get() = known
}

data class ReadResult(val fill: ParsedFill, val model: String)

object OpenRouter {
    private const val BASE = "https://openrouter.ai/api/v1"

    /** Upper bound for reading one fill-up across all the models tried. */
    private const val TIME_LIMIT_MS = 120_000L

    /** Longest wait for one model, so that one that never answers leaves time for the others. */
    private const val MODEL_LIMIT_MS = 25_000L

    /** The same for the model typed in Settings: the user chose it, so it may be slow. */
    private const val CHOSEN_MODEL_LIMIT_MS = 60_000L

    /** "Busy" often lasts only a moment, so a busy model is asked again once, at least this much later. */
    private const val RETRY_AFTER_MS = 3_000L

    /** How many models are asked again. Every request counts against the user's daily free limit. */
    private const val MAX_RETRIES = 2

    /** Room for the answer (about 100 tokens) plus the thinking of models that can't skip it. */
    private const val MAX_TOKENS = 4000

    /** OpenRouter's own router: it passes the request to some free model that is up. */
    internal const val FREE_ROUTER = "openrouter/free"

    /**
     * How long the list of free models is reused. Free models come and go, and one listed at price 0 can
     * get a price later, so the list must not live as long as the app process (which can be days).
     */
    private const val FREE_CACHE_MS = 60 * 60_000L

    @Volatile private var freeCache: List<ModelInfo>? = null
    @Volatile private var freeCacheAt = 0L

    private suspend fun call(path: String, apiKey: String?, body: String?): String = withContext(Dispatchers.IO) {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        // The blocking calls below ignore coroutine cancellation (Stop button, time limit). Closing the
        // connection from another thread makes them fail at once instead of waiting for the timeout.
        val abort = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                conn.disconnect()
            }
        }
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("X-Title", "GazAI")
            conn.setRequestProperty("HTTP-Referer", "https://github.com/mcastae813/gazai")
            if (!apiKey.isNullOrBlank()) conn.setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            if (body != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw ApiException(code, errorMessage(text))
            text
        } catch (e: IOException) {
            ensureActive() // closed because we were cancelled: report the cancellation, not the socket error
            throw e
        } finally {
            abort.cancel()
            conn.disconnect()
        }
    }

    private fun errorMessage(body: String): String =
        runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrNull() ?: body.take(200)

    private fun isZero(s: String?): Boolean = s != null && s.toDoubleOrNull() == 0.0

    /**
     * Free models currently offered by OpenRouter. The stored list is reused for [FREE_CACHE_MS]; after that
     * it is only used if a new one can't be downloaded. [force] always downloads, and fails if that fails.
     * [now] and [download] are parameters so this can be tested without a clock or a network.
     */
    internal suspend fun freeModels(
        force: Boolean = false,
        now: Long = System.currentTimeMillis(),
        download: suspend () -> List<ModelInfo> = ::downloadFreeModels,
    ): List<ModelInfo> {
        val stored = freeCache?.takeIf { !force }
        // A negative age means the clock was set back: treat the list as old instead of keeping it for longer.
        val age = now - freeCacheAt
        if (stored != null && age >= 0 && age < FREE_CACHE_MS) return stored
        return try {
            download().also {
                freeCache = it
                freeCacheAt = now
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // An old list is better than none. Its age stays as it is, so the next call tries the download again.
            stored ?: throw e
        }
    }

    private suspend fun downloadFreeModels(): List<ModelInfo> =
        withContext(Dispatchers.IO) { parseModels(call("/models", null, null)) }

    /**
     * The models in OpenRouter's list that are really free and can answer a question in text. This goes only by
     * what the list says about each model, never by its name: names change every few months.
     */
    internal fun parseModels(json: String): List<ModelInfo> {
        val data = JSONObject(json).getJSONArray("data")
        val out = ArrayList<ModelInfo>()
        for (i in 0 until data.length()) {
            val m = data.getJSONObject(i)
            if (!isFree(m.optJSONObject("pricing") ?: continue)) continue
            val id = m.getString("id")
            if (id.contains("guard") || id.contains("embed")) continue
            if (id.startsWith("~")) continue // a second name for a model that is also listed under its own
            val arch = m.optJSONObject("architecture")
            val inputs = arch?.optJSONArray("input_modalities")
            val outputs = arch?.optJSONArray("output_modalities")
            // Models that also output audio or images make music or pictures, even if they list text too.
            if (outputs != null && (outputs.length() != 1 || !outputs.has("text"))) continue
            // Every text model takes a token limit. One that doesn't only picks tools and can't write an answer.
            val params = m.optJSONArray("supported_parameters")
            if (params != null && !params.has("max_tokens")) continue
            val image = inputs?.has("image")
                ?: arch?.optString("modality").orEmpty().substringBefore("->").contains("image")
            val thinking = when {
                m.optJSONObject("reasoning")?.optBoolean("mandatory") == true -> Thinking.Always
                params != null && params.has("reasoning") -> Thinking.Optional
                else -> Thinking.Never
            }
            out += ModelInfo(id, image, thinking, m.optLong("created"))
        }
        return out
    }

    /**
     * Every price must be 0, not only the ones per token: music models cost 0 per token but have a price per
     * request. Web search is left out because GazAI never asks for it.
     */
    private fun isFree(pricing: JSONObject): Boolean =
        pricing.has("prompt") && pricing.has("completion") &&
            pricing.keys().asSequence().filter { it != "web_search" }.all { isZero(pricing.optString(it)) }

    private fun JSONArray.has(s: String): Boolean = (0 until length()).any { optString(it) == s }

    /**
     * The models to try, in order: the one typed in Settings, then the free ones that can answer without thinking
     * first, then those that always think (slow), the newest first in each group. OpenRouter's router goes last.
     * At most [limit] models, always keeping the router. [skip] are models that already failed for this fill-up; the
     * router is asked again anyway, because it can pick another model.
     */
    internal fun pickModels(
        free: List<ModelInfo>, explicit: String, needImage: Boolean, limit: Int, skip: Set<String> = emptySet(),
    ): List<ModelInfo> {
        val usable = free.filter { (!needImage || it.acceptsImages) && (it.id !in skip || it.id == FREE_ROUTER) }
        val typed = explicit.trim().takeIf { it.isNotEmpty() }
            ?.let { id -> free.find { it.id == id } ?: ModelInfo(id, needImage) }
        val (router, models) = usable.filter { it.id != typed?.id }.partition { it.id == FREE_ROUTER }
        val ordered = models.sortedWith(compareBy<ModelInfo> { it.thinking == Thinking.Always }.thenByDescending { it.created })
        return (listOfNotNull(typed) + ordered).take(limit - router.size) + router
    }

    private suspend fun candidates(
        load: suspend () -> List<ModelInfo>, explicit: String, needImage: Boolean, limit: Int,
        skip: Set<String> = emptySet(),
    ): List<ModelInfo> {
        val free = try {
            load()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (explicit.isBlank()) throw ReadFailure("Can't reach OpenRouter (${explain(e)}). Check your internet connection.")
            emptyList()
        }
        return pickModels(free, explicit, needImage, limit, skip)
    }

    internal fun requestBody(model: ModelInfo, content: Any): JSONObject {
        val body = JSONObject()
            .put("model", model.id)
            .put("temperature", 0)
            .put("max_tokens", MAX_TOKENS)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        // Copying a few numbers needs no thinking. Models that always think refuse to have it turned off, and the
        // router may pick one of those, so they are only asked to keep it short.
        when {
            model.thinking == Thinking.Always || model.id == FREE_ROUTER ->
                body.put("reasoning", JSONObject().put("effort", "low"))
            model.thinking == Thinking.Optional -> body.put("reasoning", JSONObject().put("enabled", false))
        }
        return body
    }

    /** One chat completion; returns the text that should contain the JSON. */
    private suspend fun complete(apiKey: String, model: ModelInfo, content: Any): String {
        val root = JSONObject(call("/chat/completions", apiKey, requestBody(model, content).toString()))
        root.optJSONObject("error")?.let { throw ApiException(it.optInt("code", 502), it.optString("message")) }
        val msg = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw IllegalStateException("no answer")
        val text = when (val c = msg.opt("content")) {
            is String -> c
            is JSONArray -> (0 until c.length()).joinToString("\n") { c.optJSONObject(it)?.optString("text").orEmpty() }
            else -> ""
        }
        if (text.contains('{')) return text
        // Some reasoning models put everything in the reasoning field.
        val reasoning = msg.optString("reasoning")
        if (reasoning.contains('{')) return reasoning
        throw IllegalStateException("empty answer")
    }

    internal fun explain(e: Exception): String = when (e) {
        is ApiException -> when {
            e.code == 429 -> "busy / rate limited (free models allow about 50 requests a day without credits)"
            e.code == 404 && (e.message.orEmpty().contains("data policy", true) || e.message.orEmpty().contains("privacy", true)) ->
                "blocked by your OpenRouter privacy settings"
            e.code == 404 || e.message.orEmpty().contains("not a valid model", true) -> "no longer offered on OpenRouter"
            e.code == 402 -> "needs credits"
            e.code == 408 || e.code >= 500 -> "provider error, try again"
            else -> "error ${e.code}: ${e.message.orEmpty().take(80)}"
        }
        is SocketTimeoutException -> "timed out"
        is UnknownHostException -> "no internet connection"
        else -> e.message?.take(80) ?: e.javaClass.simpleName
    }

    /** The model is busy or its provider has a problem: another try a moment later may work. */
    private fun isPassing(e: ApiException) = e.code == 429 || e.code == 408 || e.code >= 500

    /** The account's own limit for free models ("free-models-per-day" or "-per-min"): no free model will answer. */
    private fun isAccountLimit(e: ApiException) = e.code == 429 && e.message.orEmpty().contains("free-models-per-", true)

    /**
     * Reads a fill-up from a note and/or a photo. Photo: tries free vision models (with the on-device OCR
     * text as a hint), then, if [ocrFallback], text models fed only the OCR text. Keeps trying while models
     * answer without the numbers, for at most [timeLimitMs]; throws [ReadFailure] listing what each model did.
     * [loadModels] and [ask] are parameters so this can be tested without a network.
     */
    suspend fun parseFillUp(
        apiKey: String,
        visionModel: String,
        textModel: String,
        text: String,
        imageDataUri: String?,
        ocrText: String?,
        vehicles: List<Vehicle>,
        today: LocalDate,
        ocrFallback: Boolean = true,
        timeLimitMs: Long = TIME_LIMIT_MS,
        modelLimitMs: Long = MODEL_LIMIT_MS,
        retryAfterMs: Long = RETRY_AFTER_MS,
        loadModels: suspend () -> List<ModelInfo> = { freeModels() },
        ask: suspend (ModelInfo, Any) -> String = { model, content -> complete(apiKey, model, content) },
    ): ReadResult {
        if (apiKey.isBlank()) throw ReadFailure("Add your free OpenRouter API key in Settings first.")
        val attempts = mutableListOf<String>()
        var best: ReadResult? = null
        var outOfTime = false
        var answered = false
        val deadline = System.currentTimeMillis() + timeLimitMs
        val ocr = ocrText?.trim()?.take(1500)?.takeIf { it.isNotEmpty() }

        suspend fun tryModels(models: List<ModelInfo>, chosen: String, content: Any): ReadResult? {
            val queue = ArrayDeque(models)
            val busySince = HashMap<String, Long>()
            while (queue.isNotEmpty()) {
                val model = queue.removeFirst()
                val m = model.id
                // Asked again: wait until it has had a moment, unless the models in between already took that long.
                busySince[m]?.let { delay(it + retryAfterMs - System.currentTimeMillis()) }
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) {
                    outOfTime = true
                    return null
                }
                try {
                    val limit = if (m == chosen.trim()) maxOf(modelLimitMs, CHOSEN_MODEL_LIMIT_MS) else modelLimitMs
                    val reply = withTimeoutOrNull(minOf(left, limit)) { ask(model, content) }
                    if (reply == null) {
                        if (left <= limit) {
                            attempts += "$m: no answer before the time limit"
                            outOfTime = true
                            return null
                        }
                        attempts += "$m: no answer in ${limit / 1000} seconds"
                        continue
                    }
                    answered = true
                    val fill = parseReply(reply)
                    val r = ReadResult(fill, m)
                    if (fill.isComplete) return r
                    if (fill.score > (best?.fill?.score ?: 0)) best = r
                    attempts += "$m: ${if (fill.score > 0) "read only part of it" else "couldn't find the numbers"}"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    if (e.code == 401) throw ReadFailure("OpenRouter rejected the API key. Check it in Settings.")
                    if (isAccountLimit(e)) {
                        best?.let { return it }
                        throw ReadFailure(
                            if (e.message.orEmpty().contains("per-min", true)) {
                                "Too many free requests in the last minute. Wait a minute and try again."
                            } else {
                                "Your OpenRouter account has used up its free requests for today. Try again tomorrow, " +
                                    "or type the numbers in."
                            },
                        )
                    }
                    if (isPassing(e) && m !in busySince && busySince.size < MAX_RETRIES) {
                        // Ask the next model first, then this one again.
                        busySince[m] = System.currentTimeMillis()
                        queue.add(minOf(1, queue.size), model)
                    } else {
                        attempts += "$m: ${explain(e)}"
                    }
                } catch (e: Exception) {
                    attempts += "$m: ${explain(e)}"
                }
            }
            return null
        }

        if (imageDataUri != null) {
            val prompt = buildPrompt(text, vehicles, today, if (ocr != null) Mode.PhotoWithOcr(ocr) else Mode.Photo)
            val content = JSONArray()
                .put(JSONObject().put("type", "text").put("text", prompt))
                .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", imageDataUri)))
            val vision = candidates(loadModels, visionModel, needImage = true, limit = 6)
            if (vision.isEmpty()) attempts += "No free photo model is available on OpenRouter right now."
            tryModels(vision, visionModel, content)?.let { return it }
            if (ocrFallback) {
                if (ocr != null) {
                    val models = candidates(loadModels, textModel, needImage = false, limit = 4, skip = vision.map { it.id }.toSet())
                    tryModels(models, textModel, buildPrompt(text, vehicles, today, Mode.OcrOnly(ocr)))?.let { return it }
                } else {
                    attempts += "On-device text recognition found no text in the photo."
                }
            }
        } else {
            val models = candidates(loadModels, textModel, needImage = false, limit = 6)
            if (models.isEmpty()) attempts += "No free text model is available on OpenRouter right now."
            tryModels(models, textModel, buildPrompt(text, vehicles, today, Mode.Text))?.let { return it }
        }
        best?.let { return it }

        val headline = when {
            attempts.any { it.contains("privacy settings") } ->
                "Your OpenRouter privacy settings block free models. To use them, allow free model endpoints at " +
                    "openrouter.ai/settings/privacy (those providers may log or train on what you send), then try again."
            attempts.isNotEmpty() && attempts.all { it.contains("rate limited") } ->
                "All free models are busy or your daily free limit is used up. Try again in a while."
            outOfTime ->
                "Stopped after ${timeLimitMs / 1000} seconds without a clear reading. Free models may be busy: " +
                    "try again, or type the numbers in."
            !answered -> "No free AI model answered. Try again in a few minutes, or type the numbers in."
            imageDataUri != null ->
                "Couldn't read the pump. Make sure the total and liters are sharp and fill the photo, or type them in."
            else -> "Couldn't read the fill-up."
        }
        throw ReadFailure(headline + "\n\nDetails:\n" + attempts.joinToString("\n") { "- $it" })
    }

    /** End-to-end check for the Settings screen: a typed note, then [testPhoto] (10.000 L for 20.00). */
    suspend fun selfTest(apiKey: String, textModel: String, visionModel: String, testPhoto: String): String {
        val models = try {
            freeModels(force = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return "Can't reach OpenRouter: ${explain(e)}"
        }
        val head = "${models.size} free models, ${models.count { it.acceptsImages }} accept photos."
        val today = LocalDate.now()
        val note = testRead("Notes") {
            parseFillUp(apiKey, "", textModel, "filled up 10 liters for 20.00", null, null, emptyList(), today)
        }
        val photo = testRead("Photos") {
            parseFillUp(apiKey, visionModel, "", "", testPhoto, null, emptyList(), today, ocrFallback = false)
        }
        return "$head\n\n$note\n\n$photo"
    }

    private suspend fun testRead(what: String, read: suspend () -> ReadResult): String = try {
        val r = read()
        val ok = r.fill.volume.near(10.0) && r.fill.totalCost.near(20.0)
        "$what: ${if (ok) "OK" else "answered with the wrong numbers"} (${r.model} read ${r.fill.volume} L for " +
            "${r.fill.totalCost}${if (ok) "" else "; expected 10 L for 20.00"})."
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "$what: ${e.message}"
    }

    private fun Double?.near(x: Double) = this != null && abs(this - x) < 0.01

    private sealed interface Mode {
        data object Text : Mode
        data object Photo : Mode
        data class PhotoWithOcr(val ocr: String) : Mode
        data class OcrOnly(val ocr: String) : Mode
    }

    private fun buildPrompt(text: String, vehicles: List<Vehicle>, today: LocalDate, mode: Mode): String {
        val v = vehicles.joinToString("; ") { veh ->
            veh.name + " (" + listOf(veh.describe(), veh.type).filter { it.isNotBlank() }.joinToString(", ") + ")"
        }.ifBlank { "none" }
        val pumpHint = "On a fuel pump display the largest number labelled 'Total', 'Sale', 'Amount', 'Importe' or " +
            "'$' is total_cost; the one labelled 'Liters', 'Litros', 'Volume' or 'Gallons' is volume; the small one " +
            "labelled per liter/gallon is price_per_unit. Pumps often show volume with 3 decimals."
        val source = when (mode) {
            Mode.Text -> ""
            Mode.Photo -> "The image is a photo of a fuel pump display or receipt. $pumpHint"
            is Mode.PhotoWithOcr -> "The image is a photo of a fuel pump display or receipt. $pumpHint\n" +
                "On-device OCR read this text from the photo (it may contain mistakes; trust the image):\n${mode.ocr}"
            is Mode.OcrOnly -> "You cannot see the photo. On-device OCR read this text from a photo of a fuel pump " +
                "display or receipt (it may contain mistakes):\n${mode.ocr}\n$pumpHint"
        }
        return """
You extract fuel fill-up records.
$source
User vehicles: $v.
Today is $today.
User note: ${text.ifBlank { "(none)" }}

Reply with ONLY one JSON object, no markdown, with these keys (use null when unknown, never invent numbers):
{"vehicle": name of the matching user vehicle or null,
 "date": "YYYY-MM-DD" or null,
 "odometer": number or null,
 "odometer_unit": "km" or "mi" or null,
 "volume": fuel quantity number or null,
 "volume_unit": "L" or "gal" or null,
 "total_cost": number or null,
 "price_per_unit": number or null,
 "full_tank": true or false or null,
 "station": string or null}
Numbers must be plain JSON numbers with '.' as the decimal separator and no currency symbols.
""".trim()
    }

    /**
     * Parses "12.345", "12,345" (decimal comma), "1,234.56", "1.234,56", "$45.20", "45.20 MXN".
     * A single separator is normally the decimal point, because pumps show 3-decimal volumes. For [money]
     * (a total), a single separator followed by exactly 3 digits groups thousands: "1,050" is 1050, not 1.05.
     */
    internal fun parseNumber(raw: String, money: Boolean = false): Double? {
        val s = raw.filter { it.isDigit() || it == '.' || it == ',' || it == '-' }
        if (s.none { it.isDigit() }) return null
        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')
        fun threeDigitsAfter(i: Int) = s.length - i - 1 == 3
        val normalized = when {
            lastDot >= 0 && lastComma >= 0 -> {
                val dec = if (lastDot > lastComma) '.' else ','
                val thousands = if (dec == '.') ',' else '.'
                s.replace(thousands.toString(), "").replace(dec, '.')
            }
            lastComma >= 0 -> when {
                s.count { it == ',' } > 1 -> s.replace(",", "")
                money && threeDigitsAfter(lastComma) -> s.replace(",", "")
                else -> s.replace(',', '.')
            }
            lastDot >= 0 && s.count { it == '.' } > 1 -> s.replace(".", "")
            lastDot >= 0 && money && threeDigitsAfter(lastDot) -> s.replace(".", "")
            else -> s
        }
        return normalized.toDoubleOrNull()
    }

    internal fun parseReply(reply: String): ParsedFill {
        val cleaned = reply.replace("```json", "").replace("```", "")
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalStateException("answer had no JSON")
        val j = JSONObject(cleaned.substring(start, end + 1))
        fun num(k: String, money: Boolean = false): Double? {
            if (!j.has(k) || j.isNull(k)) return null
            return when (val o = j.get(k)) {
                is Number -> o.toDouble()
                is String -> parseNumber(o, money)
                else -> null
            }?.takeIf { it > 0 }
        }
        fun str(k: String): String? =
            if (!j.has(k) || j.isNull(k)) null else j.optString(k).trim().takeIf { it.isNotBlank() && it != "null" }
        val full = if (!j.has("full_tank") || j.isNull("full_tank")) null else when (val f = j.get("full_tank")) {
            is Boolean -> f
            is String -> f.equals("true", true)
            else -> null
        }
        return ParsedFill(
            vehicle = str("vehicle"),
            date = str("date")?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() },
            odometer = num("odometer"),
            odometerUnit = str("odometer_unit")?.lowercase(),
            volume = num("volume"),
            volumeUnit = str("volume_unit"),
            totalCost = num("total_cost", money = true),
            pricePerUnit = num("price_per_unit"),
            fullTank = full,
            station = str("station"),
        )
    }
}
