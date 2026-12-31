package com.gazai.fuel

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.gazai.fuel.data.Catalog
import com.gazai.fuel.data.CatalogModel
import com.gazai.fuel.data.CatalogPictures
import com.gazai.fuel.data.PictureReply
import com.gazai.fuel.data.Vehicle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

/** The list of models that comes with the app, and getting its pictures. Uses the real files, never the internet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val catalog by lazy { runBlocking { Catalog.get(ctx) } }
    private val asked = ArrayList<String>()

    @Before
    fun noInternet() {
        CatalogPictures.reset()
        answer { PictureReply(404, null, null) }
    }

    @After fun reset() = CatalogPictures.reset()

    private fun answer(reply: () -> PictureReply) {
        CatalogPictures.fetch = { _, address -> synchronized(asked) { asked += address }; reply() }
    }

    private val jpeg = ByteArrayOutputStream().also {
        Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
    }.toByteArray().let { if (it.size > 100) it else it + ByteArray(100) }

    private fun search(query: String, type: String = "car", brand: String? = null) = catalog.search(query, type, brand)

    private fun model(brand: String, name: String) = catalog.models.first { it.brand == brand && it.name == name }

    /** Of any model whose picture is not in the app. */
    private val far get() = catalog.models.first { !it.bundled && it.picture != null && it.pictureWidth > 1000 }

    @Test
    fun theListIsCompleteAndConsistent() {
        assertTrue(catalog.models.size > 5000)
        assertEquals(catalog.all.size, catalog.all.map { it.id }.toSet().size)
        assertTrue(catalog.models.none { it.brand.isBlank() || it.name.isBlank() })
        for (type in listOf("car", "motorcycle")) {
            assertTrue(catalog.brands(type).size > 50)
            // Common brands first, the rest from A to Z.
            val rest = catalog.brands(type).dropWhile { it.common }
            assertTrue(rest.none { it.common })
            assertEquals(rest.sortedBy { Catalog.plain(it.name) }, rest)
        }
    }

    @Test
    fun everyPictureHasAFreeLicenceAndAnAuthor() = runBlocking {
        val credits = Catalog.credits(ctx).associateBy { it.model.id }
        val allowed = Regex("CC0|Public domain|CC BY(-SA)? \\d\\.\\d( [a-z]{2})?")
        for (m in catalog.all.filter { it.picture != null }) {
            val c = credits[m.id]
            assertNotNull("${m.title} has no credit", c)
            assertTrue("${m.title}: ${c!!.licence}", allowed.matches(c.licence))
            if (c.licence.startsWith("CC BY")) assertTrue("${m.title} has no author", c.author.isNotBlank())
            if (c.licence.startsWith("CC")) assertNotNull(c.licencePage)
            assertTrue(m.pictureWidth > 0 && m.pictureHeight > 0)
        }
    }

    @Test
    fun everyPictureInTheAppIsThereAndNoOther() {
        val files = ctx.assets.list("catalog/pictures")!!.toSet()
        assertEquals(files, catalog.all.filter { it.bundled }.map { "${it.id}.webp" }.toSet())
        assertTrue(catalog.all.filter { it.bundled }.all { it.common && it.picture != null })
    }

    @Test
    fun searchFindsModelsWithoutTheBrand() {
        assertEquals("Toyota Hilux", search("hilux").first().title)
        assertEquals("Bajaj Pulsar", search("pulsar").first().title) // although "Car" is chosen
        assertEquals("Yamaha MT-07", search("mt07", "motorcycle").first().title)
        assertEquals("Yamaha MT-07", search("yamaha mt 07").first().title)
        assertEquals("Citroën C3", search("citroen c3").first().title)
        assertEquals(emptyList<CatalogModel>(), search("no such thing"))
        assertEquals(emptyList<CatalogModel>(), search("  -"))
        assertTrue(search("c", brand = "Honda").all { it.brand == "Honda" && it.type == "car" })
    }

    @Test
    fun theOwnersVehiclesAreFoundAndHaveTheirPicture() {
        for (q in listOf("rav4", "RAV 4", "toyota rav4")) assertEquals("Toyota RAV4", search(q).first().title)
        for (q in listOf("fz250", "FZ 250", "fz25", "FZ 25", "yamaha fz25")) {
            assertEquals(q, "Yamaha FZ250", search(q, "motorcycle").first().title)
        }
        assertTrue(model("Toyota", "RAV4").bundled && model("Yamaha", "FZ250").bundled)
        assertEquals("Fazer 250", model("Yamaha", "FZ250").otherNameFor("fazer 250"))
        assertNull(model("Yamaha", "FZ250").otherNameFor("fz25")) // the name on the screen says so already
    }

    @Test
    fun aYearDoesNotHideTheModel() {
        val rav4 = search("rav4 2006").first()
        assertEquals("Toyota RAV4", rav4.title)
        assertEquals(2006, Catalog.yearIn("rav4 2006", rav4))
        assertNull(Catalog.yearIn("rav4", rav4))
        val peugeot = search("peugeot 2008").first()
        assertEquals("Peugeot 2008", peugeot.title)
        assertNull(Catalog.yearIn("peugeot 2008", peugeot))
    }

    @Test
    fun thePictureFollowsTheYear() {
        val id = model("Toyota", "RAV4").id
        fun years(year: Int?) = catalog.pictured(id, year)!!.years
        assertEquals("", years(null))
        assertEquals("2001–2005", years(2005))
        assertEquals("2006–2008", years(2006))
        assertEquals("2009–2012", years(2009))
        assertEquals("2026–", years(2030))
        assertEquals("1996–2000", years(1994)) // the nearest there is
        val fz = model("Yamaha", "FZ250")
        assertEquals(fz, catalog.pictured(fz.id, 2020))
        assertNull(catalog.pictured("gone", 2020))
        assertNull(catalog.pictured(null, 2020))
        // Every one of them belongs to a model and comes with the app.
        val byYears = catalog.all.filter { it.years.isNotEmpty() }
        assertTrue(byYears.size > 80)
        for (m in byYears) {
            assertEquals(m.title, catalog.model(m.id.substringBeforeLast('-'))?.title)
            assertTrue(m.title, m.bundled && Regex("\\d{4}–(\\d{4})?").matches(m.years))
        }
    }

    @Test
    fun yearsToChooseFrom() {
        val rav4 = model("Toyota", "RAV4").yearsSold(2027)!!
        assertEquals(2027, rav4.first())
        assertEquals(1994, rav4.last())
        val tercel = model("Toyota", "Tercel").yearsSold(2027)!!
        assertEquals(2004, tercel.first()) // the last ones are sold a year later
        assertNull(model("Yamaha", "FZ250").yearsSold(2027))
        for (m in catalog.models) m.yearsSold(2027)?.let { assertTrue("${m.title} ${m.sold}", it.isNotEmpty() && it.last() > 1880) }
    }

    @Test
    fun findsTheModelOfATypedName() {
        fun find(make: String, model: String, type: String = "car") = catalog.find(type, make, model)?.name
        assertEquals("Corolla", find("Toyota", "Corolla"))
        assertEquals("Corolla", find("toyota ", "corolla XEi 2.0"))
        assertEquals("Corolla Cross", find("Toyota", "Corolla Cross XEi"))
        assertNull(find("Toyota", "Corollas"))
        assertNull(find("Honda", "Corolla"))
        assertNull(find("Toyota", "Corolla", "motorcycle"))
        assertNull(find("", ""))
    }

    @Test
    fun searchesBrands() {
        assertEquals("Toyota", catalog.searchBrands("toy", "car").first().name)
        assertEquals("Mercedes-Benz", catalog.searchBrands("benz", "car").first().name)
        assertEquals("Citroën", catalog.searchBrands("citroen", "car").first().name)
        assertTrue(catalog.searchBrands("toyota", "motorcycle").isEmpty())
        assertTrue(catalog.searchBrands("-", "car").isEmpty())
        assertEquals("Toyota", catalog.brand("car", "TOYOTA")?.name)
        assertNull(catalog.brand("car", ""))
    }

    @Test
    fun picturesInTheAppNeedNoDownloadForTheList() = runBlocking {
        val m = model("Toyota", "Hilux")
        assertEquals("asset:catalog/pictures/${m.id}.webp", CatalogPictures.local(ctx, m))
        assertNull(CatalogPictures.download(ctx, m, keep = false))
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun aDownloadedPictureIsKeptAndNotAskedForAgain() = runBlocking {
        answer { PictureReply(200, null, jpeg) }
        val m = far
        assertNull(CatalogPictures.local(ctx, m))
        val small = CatalogPictures.download(ctx, m, keep = false)
        assertEquals(small, CatalogPictures.local(ctx, m))
        assertNull(CatalogPictures.download(ctx, m, keep = false))
        val large = CatalogPictures.download(ctx, m, keep = true)
        assertEquals(large, CatalogPictures.local(ctx, m))
        assertEquals(2, asked.size)
        assertTrue(asked[0], asked[0].startsWith("https://thumb.wikimedia.org/") && "/330px-" in asked[0])
        assertTrue(asked[1], "/960px-" in asked[1])

        CatalogPictures.forgetUnused(ctx, listOf(Vehicle(name = "x", type = "car", catalogId = m.id)))
        assertTrue(File(large!!).exists())
        // The picture of a model for some of its years stays with a vehicle of that model.
        val some = catalog.pictured(model("Toyota", "RAV4").id, 2006)!!
        val years = CatalogPictures.download(ctx, some, keep = true)
        CatalogPictures.forgetUnused(ctx, listOf(Vehicle(name = "x", type = "car", catalogId = m.id), Vehicle(name = "y", type = "car", catalogId = "Q819982")))
        assertTrue(File(years!!).exists())
        CatalogPictures.forgetUnused(ctx, emptyList())
        assertFalse(File(years).exists())
        assertFalse(File(large).exists())
    }

    @Test
    fun aFailedDownloadIsNoPictureAndIsNotRepeatedAtOnce() = runBlocking {
        val m = far
        assertNull(CatalogPictures.download(ctx, m, keep = true))
        assertNull(CatalogPictures.download(ctx, m, keep = true))
        assertEquals(1, asked.size)
        CatalogPictures.reset()
        answer { throw IOException("no connection") }
        assertNull(CatalogPictures.download(ctx, m, keep = true))
        CatalogPictures.reset()
        answer { PictureReply(200, null, "<html>".toByteArray() + ByteArray(200)) } // the login page of a hotel
        assertNull(CatalogPictures.download(ctx, m, keep = true))
        assertNull(CatalogPictures.local(ctx, m))
    }

    @Test
    fun tooManyRequestsPausesAllDownloads() = runBlocking {
        answer { PictureReply(429, 120, null) }
        val (a, b) = catalog.models.filter { !it.bundled && it.picture != null }.take(2)
        assertNull(CatalogPictures.download(ctx, a, keep = true))
        answer { PictureReply(200, null, jpeg) }
        assertNull(CatalogPictures.download(ctx, b, keep = true))
        assertEquals(1, asked.size)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(121))
        assertNotNull(CatalogPictures.download(ctx, b, keep = true))
        assertNotNull(CatalogPictures.download(ctx, a, keep = true))
    }

    @Test
    fun atMostThreeDownloadsAtATime() = runBlocking {
        val now = AtomicInteger()
        val most = AtomicInteger()
        CatalogPictures.fetch = { _, _ ->
            most.accumulateAndGet(now.incrementAndGet(), ::maxOf)
            kotlinx.coroutines.delay(20)
            now.decrementAndGet()
            PictureReply(200, null, jpeg)
        }
        catalog.models.filter { !it.bundled && it.picture != null }.take(12).map { async { CatalogPictures.download(ctx, it, keep = true) } }.awaitAll()
        assertEquals(3, most.get())
    }

    @Test
    fun tellsWikimediaOnlyWhichAppItIs() {
        assertTrue(Regex("GazAI/[\\w.-]+ \\(https://github.com/mcastae813/GazAI\\)").matches(CatalogPictures.userAgent(ctx)))
    }
}
