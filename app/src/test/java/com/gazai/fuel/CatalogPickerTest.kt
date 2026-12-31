package com.gazai.fuel

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.gazai.fuel.data.CatalogPictures
import com.gazai.fuel.data.PictureReply
import com.gazai.fuel.data.Settings
import com.gazai.fuel.data.Vehicle
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.util.Collections

/** The drop-downs for brand, model and year, typing what isn't in them, and what is saved. */
@RunWith(RobolectricTestRunner::class)
class CatalogPickerTest : AppTestBase() {
    private fun vehicles() = runBlocking { dao.vehicleList() }

    private fun Vehicle.chosen() = listOf(type, make, model, year, catalogId)

    private fun openForm() {
        insert(Vehicle(name = "Old car", type = "car"))
        open(3)
        compose.onNodeWithText("Add a vehicle").performScrollTo().performClick()
        settle()
    }

    /** Opens the form of a vehicle: by the button on the large picture, or by tapping its whole card. */
    private fun edit(name: String) {
        val button = hasContentDescription("More for $name")
        val large = compose.onAllNodes(button).fetchSemanticsNodes().isNotEmpty()
        compose.onNode(if (large) button else hasText(name)).performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Edit details").performClick()
        settle()
    }

    private fun pick(row: String) {
        scrollListTo(row)
        compose.onNodeWithText(row).performClick()
        settle()
    }

    private fun search(label: String, text: String) {
        compose.onNode(hasSetTextAction() and hasText(label)).performTextInput(text)
        settle()
    }

    private fun typeIt(label: String, text: String) {
        compose.onNode(hasSetTextAction() and hasText(label)).performTextReplacement(text)
        settle()
        compose.onNodeWithText("Use it").performClick()
        settle()
    }

    private fun assertField(description: String) {
        compose.onNodeWithContentDescription(description).assertExists()
    }

    private fun save(button: String = "Add vehicle") {
        compose.onNodeWithText(button).performScrollTo().performClick()
        settle()
    }

    @Test
    fun brandThenModelThenYear() {
        openForm()
        compose.onNodeWithContentDescription("Model, nothing chosen, Choose the brand first").assertIsNotEnabled()
        openDrop("Brand", "Common brands")
        pick("Toyota")
        openDrop("Model", "Common models")
        assertEquals(0, compose.onAllNodesWithText("Civic").fetchSemanticsNodes().size)
        pick("RAV4")
        openDrop("Year", "The years the Toyota RAV4 was sold", substring = true)
        pick("2006")
        assertField("Brand, Toyota")
        assertField("Model, RAV4")
        assertField("Year, 2006, Optional")
        // The picture is the one of that year.
        waitForText("Picture of a 2006–2008 model", substring = true)
        save()
        assertEquals(listOf("car", "Toyota", "RAV4", 2006, "Q819982"), vehicles().last().chosen())
        assertEquals("2006 Toyota RAV4", vehicles().last().name)
    }

    @Test
    fun searchingTheBrandsAlsoFindsModels() {
        openForm()
        openDrop("Brand", "Common brands")
        search("Brand or model, e.g. Hilux", "fz250") // while "Car" is chosen
        waitForText("Yamaha FZ250")
        compose.onNodeWithText("Yamaha FZ250").performClick()
        waitForText("Add your own picture")
        save()
        assertEquals(listOf("motorcycle", "Yamaha", "FZ250", null, "x-yamaha-fz250"), vehicles().last().chosen())
        assertNull(vehicles().last().photoPath)
    }

    @Test
    fun aBrandModelAndYearThatAreNotInTheLists() {
        openForm()
        openDrop("Brand", "Common brands")
        search("Brand or model, e.g. Hilux", "Zzyzx")
        waitForText("Nothing called", substring = true)
        compose.onNodeWithText("Use \"Zzyzx\" as the brand").performClick()
        settle()
        // There is no list for this brand, so its model is typed.
        openDrop("Model", "Type the model")
        typeIt("Model", "One Turbo")
        openDrop("Year", "My year isn't here")
        compose.onNodeWithText("My year isn't here").performClick()
        settle()
        typeIt("Year", "3000")
        waitForText("Enter a year from 1900", substring = true)
        typeIt("Year", "1931")
        save()
        assertEquals(listOf("car", "Zzyzx", "One Turbo", 1931, null), vehicles().last().chosen())

        edit("Zzyzx One Turbo")
        assertField("Brand, Zzyzx")
        assertField("Model, One Turbo")
        assertField("Year, 1931, Optional")
        save("Save changes")
        assertEquals(listOf("car", "Zzyzx", "One Turbo", 1931, null), vehicles().last().chosen())
    }

    @Test
    fun aTypedModelOfAKnownBrand() {
        openForm()
        openDrop("Brand", "Common brands")
        pick("Toyota")
        openDrop("Model", "Common models")
        search("Search Toyota", "RAV4 Limited")
        waitForText("No Toyota called", substring = true)
        compose.onNodeWithText("Use \"RAV4 Limited\" as the model").performClick()
        settle()
        save()
        // Still a RAV4, so it has its picture.
        assertEquals(listOf("car", "Toyota", "RAV4 Limited", null, "Q819982"), vehicles().last().chosen())
    }

    @Test
    fun anotherBrandClearsTheModelThatNoLongerFits() {
        val (id) = insert(Vehicle(name = "Toyota RAV4", type = "car", make = "Toyota", model = "RAV4", catalogId = "Q819982"))
        open(3)
        edit("Toyota RAV4")
        openDrop("Brand", "Common brands")
        pick("Honda")
        assertField("Brand, Honda")
        assertField("Model, nothing chosen")
        openDrop("Model", "Common models")
        pick("Civic")
        // Honda makes both, but the Civic is a car.
        compose.onNodeWithText("Motorcycle").performScrollTo().performClick()
        settle()
        assertField("Brand, Honda")
        assertField("Model, nothing chosen")
        compose.onNodeWithText("Car").performScrollTo().performClick()
        settle()
        save("Save changes")
        val v = vehicles().single { it.id == id }
        assertEquals(listOf("car", "Honda", null, null, null), v.chosen())
    }

    @Test
    fun savingAnOldVehicleChangesNothing() {
        val old = arrayOf(
            // Typed before there was a list, one of a model that is in it now.
            Vehicle(name = "Mine", type = "car", make = "toyota", model = "corolla xei", year = 2015),
            Vehicle(name = "Other", type = "motorcycle", make = "Homemade", model = "No. 5", year = 1950),
            Vehicle(name = "Only a model", type = "car", model = "Sedan"),
            // Chosen from a list that no longer has it.
            Vehicle(name = "Gone", type = "car", make = "Toyota", model = "X", catalogId = "Q0"),
        )
        insert(*old)
        open(3)
        for (v in old) {
            edit(v.name)
            save("Save changes")
        }
        assertEquals(old.map { it.chosen() + it.name }, vehicles().sortedBy { it.id }.map { it.chosen() + it.name })
    }

    @Test
    fun theYearCanBeNextYearOrLeftEmpty() {
        openForm()
        openDrop("Year", "My year isn't here")
        pick("${LocalDate.now().year + 1}")
        openDrop("Year", "My year isn't here")
        scrollListTo("No year")
        compose.onNodeWithText("No year").performClick()
        settle()
        assertField("Year, nothing chosen, Optional")
    }

    @Test
    fun nothingIsDownloadedWhenSwitchedOff() {
        val asked = Collections.synchronizedList(ArrayList<String>())
        CatalogPictures.fetch = { _, address -> asked += address; PictureReply(404, null, null) }
        insert(Vehicle(name = "Toyota RAV4", type = "car", make = "Toyota", model = "RAV4", catalogId = "Q819982"))
        saveSettings(Settings(downloadPictures = false))
        val app = open(3)
        compose.waitUntil(20_000) { settle(); com.gazai.fuel.data.Catalog.ready != null }
        settle()
        assertEquals(emptyList<String>(), asked)
        assertNotNull(com.gazai.fuel.data.Catalog.ready)
        app.onActivity { vm(it).updateSettings(vm(it).settings.copy(downloadPictures = true)) }
        compose.waitUntil(20_000) { settle(); asked.isNotEmpty() }
        assertTrue(asked.single(), asked.single().contains("/960px-"))
    }
}
