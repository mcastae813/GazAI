package com.gazai.fuel.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.text.Normalizer

/** A model in the list that comes with the app. [id] is its number on Wikidata, or "x-..." for one added by hand. */
data class CatalogModel(
    val id: String,
    /** "car" or "motorcycle", as in [Vehicle.type]. */
    val type: String,
    val brand: String,
    val name: String,
    /** "Pickup", "Scooter"; empty when not known. */
    val body: String,
    val otherNames: List<String>,
    /** Common in Panama and Latin America. */
    val common: Boolean,
    /** Its picture comes with the app. */
    val bundled: Boolean,
    /** Where Wikimedia keeps the picture, "7/71/Name.jpg", or null when there is none. */
    val picture: String?,
    val pictureWidth: Int,
    val pictureHeight: Int,
    /** The model years its picture is of, "2013–2018" or "2026–", for the few models listed by generation as well. */
    val years: String = "",
) {
    val title get() = "$brand $name"

    /** What tells it apart from the rows around it: its years and what kind of vehicle it is. */
    val details: String get() = listOf(if (years.endsWith("–")) "From ${years.dropLast(1)}" else years, body)
        .filter { it.isNotEmpty() }.joinToString(" · ")

    /** The other name that [query] found it by, when the name on the screen doesn't explain it. */
    fun otherNameFor(query: String): String? {
        val q = Catalog.plain(query)
        return if (q.isEmpty() || q in Catalog.plain(title)) null else otherNames.firstOrNull { q in Catalog.plain(it) }
    }

    internal fun sold(year: Int): Boolean {
        val (from, to) = years.split('–').takeIf { it.size == 2 } ?: return false
        return year in (from.toIntOrNull() ?: return false)..(to.toIntOrNull() ?: 9999)
    }

    val pictureAspect: Float? get() = if (picture == null || pictureHeight <= 0) null else pictureWidth.toFloat() / pictureHeight

    /** The words of the names, and the names written without spaces, so "mt07", "mt 07" and "MT-07" all find it. */
    internal val words: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        (listOf(brand, name) + otherNames).flatMap { n -> Catalog.words(n) + Catalog.plain(n) }.distinct()
    }
}

/** Who made a catalogue picture and under which licence. */
data class PictureCredit(val model: CatalogModel, val licence: String, val author: String) {
    /** The picture's own page, with its full details. */
    val page get() = "https://commons.wikimedia.org/wiki/File:" + model.picture!!.substringAfterLast('/')
    val fileName: String get() = URLDecoder.decode(model.picture!!.substringAfterLast('/').replace("+", "%2B"), "UTF-8").replace('_', ' ')
    val licencePage: String? get() = licencePage(licence)
    val line get() = "Photo: ${author.ifEmpty { "author not named" }}, $licence"

    companion object {
        private val CC = Regex("""CC (BY|BY-SA) (\d\.\d)(?: ([A-Z]{2}))?""", RegexOption.IGNORE_CASE)

        fun licencePage(licence: String): String? {
            if (licence == "CC0") return "https://creativecommons.org/publicdomain/zero/1.0/"
            val (kind, version, country) = CC.matchEntire(licence)?.destructured ?: return null
            val where = if (country.isEmpty()) "" else "${country.lowercase()}/"
            return "https://creativecommons.org/licenses/${kind.lowercase()}/$version/$where"
        }
    }
}

data class CatalogBrand(val name: String, val models: List<CatalogModel>) {
    val common = models.any { it.common }
    /** How many models, not counting the same model by years. */
    val count = models.count { it.years.isEmpty() }
}

/**
 * The cars and motorcycles people can choose from. Made by tools/catalog from Wikidata and shipped as a file, so
 * searching needs no internet. Common brands and models come first, as they do in the file.
 */
class Catalog(val models: List<CatalogModel>) {
    private val byId = models.associateBy { it.id }
    private val brands = models.groupBy { it.type }.mapValues { (_, all) ->
        val list = all.groupBy { it.brand }.map { CatalogBrand(it.key, it.value) }
        list.filter { it.common } + list.filter { !it.common }.sortedBy { plain(it.name) }
    }

    fun model(id: String?): CatalogModel? = id?.let { byId[it] }

    fun brands(type: String): List<CatalogBrand> = brands[type].orEmpty()

    /** The best-known model of every common brand, then the second of each, and so on. */
    fun quickPicks(type: String, count: Int): List<CatalogModel> {
        val lists = brands(type).map { b -> b.models.filter { it.common && it.years.isEmpty() } }.filter { it.isNotEmpty() }
        return (0 until (lists.maxOfOrNull { it.size } ?: 0)).asSequence()
            .flatMap { i -> lists.asSequence().mapNotNull { it.getOrNull(i) } }.take(count).toList()
    }

    /**
     * Models matching every word of [query], best match first. Those of [type] come before the others, except a
     * common model called exactly that: looking for "pulsar" while "Car" is chosen means the motorcycle.
     */
    fun search(query: String, type: String, brand: String? = null, limit: Int = 200): List<CatalogModel> {
        val wanted = words(query)
        if (wanted.isEmpty()) return emptyList()
        val whole = plain(query)
        return models.mapIndexedNotNull { i, m ->
            if (brand != null && (m.brand != brand || m.type != type)) return@mapIndexedNotNull null
            var score = 0
            for (w in wanted) {
                val points = when {
                    m.words.any { it == w } -> 0
                    // "rav4 2015": the one of that year first.
                    w.length == 4 && w.toIntOrNull()?.let(m::sold) == true -> -1
                    m.words.any { it.startsWith(w) } -> 1
                    w.length > 1 && m.words.any { w in it } -> 4
                    else -> null
                }
                if (points == null) {
                    // "rav 4": the pieces say little, but together they are a name.
                    if (m.words.none { it.startsWith(whole) } && whole !in plain(m.title)) return@mapIndexedNotNull null
                    score = 1
                    break
                }
                score += points
            }
            val exact = plain(m.name) == whole || plain(m.title) == whole
            if (!exact) score += 2
            if (!m.common) score += 2
            if (m.type != type) score += if (exact && m.common) 1 else 100
            Triple(score, i, m)
        }.sortedWith(compareBy({ it.first }, { it.second })).take(limit).map { it.third }
    }

    /**
     * The model a vehicle was chosen as, while its typed make and model still say so. "Hilux SR 2.4" is still a
     * Hilux; "Corolla Cross" is a model of its own and no longer a Corolla.
     */
    fun linked(id: String?, type: String, make: String, model: String): CatalogModel? {
        val m = model(id) ?: return null
        if (m.type != type || plain(m.brand) != plain(make)) return null
        val typed = " ${model.trim().lowercase()} "
        fun matches(o: CatalogModel) = typed.startsWith(" ${o.name.lowercase()} ")
        if (!matches(m)) return null
        val closer = models.any { it.type == type && it.brand == m.brand && it.name.length > m.name.length && matches(it) }
        return if (closer) null else m
    }

    companion object {
        private const val DIR = "catalog"
        private val lock = Mutex()
        @Volatile private var loaded: Catalog? = null
        @Volatile private var creditList: List<PictureCredit>? = null
        private val MARKS = Regex("\\p{Mn}+")
        private val BREAK = Regex("[^a-z0-9+]+")

        /** The list if it has been read already. */
        val ready: Catalog? get() = loaded

        suspend fun get(ctx: Context): Catalog = loaded ?: lock.withLock {
            loaded ?: withContext(Dispatchers.IO) {
                try {
                    Catalog(lines(ctx, "models.tsv").mapNotNull(::parse).toList())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Catalog(emptyList()) // typing by hand still works
                }
            }.also { loaded = it }
        }

        /** Who made the pictures, in the order of the list. */
        suspend fun credits(ctx: Context): List<PictureCredit> {
            val catalog = get(ctx)
            return creditList ?: withContext(Dispatchers.IO) {
                try {
                    lines(ctx, "credits.tsv").mapNotNull { line ->
                        val f = line.split('\t')
                        val model = catalog.model(f[0])?.takeIf { it.picture != null }
                        if (model == null || f.size < 3) null else PictureCredit(model, f[1], f[2])
                    }.toList()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }.also { creditList = it }
        }

        suspend fun credit(ctx: Context, id: String): PictureCredit? = credits(ctx).firstOrNull { it.model.id == id }

        private fun lines(ctx: Context, name: String): Sequence<String> =
            ctx.assets.open("$DIR/$name").bufferedReader().use { it.readLines() }.asSequence()
                .filter { it.isNotBlank() && !it.startsWith("#") }

        internal fun parse(line: String): CatalogModel? {
            val f = line.split('\t')
            if (f.size < 11) return null
            return CatalogModel(
                id = f[0], type = if (f[1] == "m") "motorcycle" else "car", brand = f[2], name = f[3], body = f[4],
                otherNames = f[5].split('|').filter { it.isNotEmpty() }, common = '*' in f[6], bundled = '+' in f[6],
                picture = f[7].ifEmpty { null }, pictureWidth = f[8].toIntOrNull() ?: 0, pictureHeight = f[9].toIntOrNull() ?: 0,
                years = f[10],
            )
        }

        private fun simple(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

        /** For comparing: "Citroën C-Élysée" and "citroen c elysee" come out the same. */
        fun plain(text: String) = simple(text).replace(BREAK, "")

        fun words(text: String) = simple(text).split(BREAK).filter { it.isNotEmpty() }
    }
}
