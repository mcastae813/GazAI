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
    /** The model years its picture is of, "2013–2018" or "2026–". Only for the pictures a model has besides its own. */
    val years: String = "",
    /** The years it was sold, written the same way, or empty when that isn't known for sure. */
    val sold: String = "",
) {
    val title get() = "$brand $name"

    /** The other name that [query] found it by, when the name on the screen doesn't explain it. */
    fun otherNameFor(query: String): String? {
        val q = Catalog.plain(query)
        return if (q.isEmpty() || q in Catalog.plain(title)) null else otherNames.firstOrNull { q in Catalog.plain(it) }
    }

    /** Years to choose from, newest first, or null when it isn't known when it was sold. The last ones are sold a year later. */
    fun yearsSold(latest: Int): List<Int>? = yearRange(sold)?.let { (minOf(latest, if (it.last > latest) latest else it.last + 1) downTo it.first).toList() }

    /** How many years [year] is away from the ones on the picture. */
    internal fun yearsAway(year: Int): Int = yearRange(years)?.let { maxOf(it.first - year, year - it.last, 0) } ?: Int.MAX_VALUE

    val pictureAspect: Float? get() = if (picture == null || pictureHeight <= 0) null else pictureWidth.toFloat() / pictureHeight

    /** The words of the names, and the names written without spaces, so "mt07", "mt 07" and "MT-07" all find it. */
    internal val words: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        (listOf(brand, name) + otherNames).flatMap { n -> Catalog.words(n) + Catalog.plain(n) }.distinct()
    }
}

/** "2013–2018" as numbers, "2026–" without an end; null for anything else. */
private fun yearRange(text: String): IntRange? {
    val (from, to) = text.split('–').takeIf { it.size == 2 } ?: return null
    return (from.toIntOrNull() ?: return null)..(to.toIntOrNull() ?: Int.MAX_VALUE)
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
}

/**
 * The cars and motorcycles people can choose from. Made by tools/catalog from Wikidata and shipped as a file, so
 * searching needs no internet. Common brands and models come first, as they do in the file.
 */
class Catalog(internal val all: List<CatalogModel>) {
    val models = all.filter { it.years.isEmpty() }

    /** Pictures by years, for models that looked very different over time. Their number is the model's with the first year. */
    private val byYears = all.filter { it.years.isNotEmpty() }.groupBy { it.id.substringBeforeLast('-') }
    private val byId = all.associateBy { it.id }
    private val brands = models.groupBy { it.type }.mapValues { (_, models) ->
        val list = models.groupBy { it.brand }.map { CatalogBrand(it.key, it.value) }
        list.filter { it.common } + list.filter { !it.common }.sortedBy { plain(it.name) }
    }

    fun model(id: String?): CatalogModel? = id?.let { byId[it] }

    /** The model to take the picture from: the one of that [year] when there are several. */
    fun pictured(id: String?, year: Int?): CatalogModel? {
        val m = model(id) ?: return null
        return if (year == null) m else byYears[m.id]?.minByOrNull { it.yearsAway(year) } ?: m
    }

    fun brands(type: String): List<CatalogBrand> = brands[type].orEmpty()

    fun brand(type: String, name: String): CatalogBrand? = plain(name).let { n -> brands(type).firstOrNull { plain(it.name) == n } }

    /** Brands with a word starting like [query], in the order of the list. */
    fun searchBrands(query: String, type: String): List<CatalogBrand> {
        val q = plain(query)
        return if (q.isEmpty()) emptyList() else brands(type).filter { b -> plain(b.name).startsWith(q) || words(b.name).any { it.startsWith(q) } }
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
                    m.words.any { it.startsWith(w) } -> 1
                    w.length > 1 && m.words.any { w in it } -> 4
                    // "rav4 2006" is a RAV4; the year is for the form.
                    wanted.size > 1 && isYear(w) -> 2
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
     * The model that a typed name belongs to: "Hilux SR 2.4" is a Hilux and "Corolla Cross XEi" a Corolla Cross.
     * Null when no model is called that.
     */
    fun find(type: String, make: String, model: String): CatalogModel? {
        val typed = " ${model.trim().lowercase()} "
        return brand(type, make)?.models?.filter { typed.startsWith(" ${it.name.lowercase()} ") }?.maxByOrNull { it.name.length }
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
            if (f.size < 12) return null
            return CatalogModel(
                id = f[0], type = if (f[1] == "m") "motorcycle" else "car", brand = f[2], name = f[3], body = f[4],
                otherNames = f[5].split('|').filter { it.isNotEmpty() }, common = '*' in f[6], bundled = '+' in f[6],
                picture = f[7].ifEmpty { null }, pictureWidth = f[8].toIntOrNull() ?: 0, pictureHeight = f[9].toIntOrNull() ?: 0,
                years = f[10], sold = f[11],
            )
        }

        private fun isYear(word: String) = word.length == 4 && word.toIntOrNull() in 1950..2099

        /** The year someone typed with a model's name, as in "rav4 2006". The Peugeot 2008 is no year. */
        fun yearIn(query: String, model: CatalogModel): Int? =
            words(query).filter { isYear(it) && it !in model.words }.singleOrNull()?.toInt()

        private fun simple(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

        /** For comparing: "Citroën C-Élysée" and "citroen c elysee" come out the same. */
        fun plain(text: String) = simple(text).replace(BREAK, "")

        fun words(text: String) = simple(text).split(BREAK).filter { it.isNotEmpty() }
    }
}
