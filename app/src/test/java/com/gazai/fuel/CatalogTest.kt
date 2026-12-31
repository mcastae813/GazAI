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
        assertEquals(catalog.models.size, catalog.models.map { it.id }.toSet().size)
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
        for (m in catalog.models.filter { it.picture != null }) {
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
        assertEquals(files, catalog.models.filter { it.bundled }.map { "${it.id}.webp" }.toSet())
        assertTrue(catalog.models.filter { it.bundled }.all { it.common && it.picture != null })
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
        assertEquals("FZ25", model("Yamaha", "FZ250").otherNameFor("fz25"))
        assertNull(model("Yamaha", "FZ250").otherNameFor("fz250"))
    }

    @Test
    fun aYearFindsThePictureOfThatYear() {
        assertEquals("2013–2018", search("rav4 2015").first().years)
        assertEquals("From 2026", search("rav4 2027").first().details.substringBefore(" ·"))
        assertEquals("", search("rav4").first().years)
        // They are pictures of one model, not models of their own.
        val toyota = catalog.brands("car").first { it.name == "Toyota" }
        assertEquals(toyota.models.count { it.years.isEmpty() }, toyota.count)
        assertTrue(catalog.quickPicks("car", 50).all { it.years.isEmpty() })
    }

    @Test
    fun quickPicksAreCommonModelsOfDifferentBrands() {
        for (type in listOf("car", "motorcycle")) {
            val picks = catalog.quickPicks(type, 8)
            assertEquals(8, picks.map { it.brand }.toSet().size)
            assertTrue(picks.all { it.common && it.type == type })
        }
    }

    @Test
    fun aVehicleStaysLinkedWhileItsNameSaysSo() {
        val corolla = model("Toyota", "Corolla")
        fun linked(make: String, model: String, type: String = "car") = catalog.linked(corolla.id, type, make, model)?.name
        assertEquals("Corolla", linked("Toyota", "Corolla"))
        assertEquals("Corolla", linked("toyota ", "corolla XEi 2.0"))
        assertNull(linked("Toyota", "Corolla Cross"))
        assertNull(linked("Toyota", "Yaris"))
        assertNull(linked("Honda", "Corolla"))
        assertNull(linked("Toyota", "Corolla", "motorcycle"))
        assertNull(catalog.linked(null, "car", "Toyota", "Corolla"))
        assertNull(catalog.linked("gone", "car", "Toyota", "Corolla"))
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
        CatalogPictures.forgetUnused(ctx, emptyList())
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
