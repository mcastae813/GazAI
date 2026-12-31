package com.gazai.fuel

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Collections

/** Choosing a vehicle from the list, typing it by hand, and what is saved. */
@RunWith(RobolectricTestRunner::class)
class CatalogPickerTest : AppTestBase() {
    private fun vehicles() = runBlocking { dao.vehicleList() }

    private fun openForm() {
        insert(Vehicle(name = "Old car", type = "car"))
        open(3)
        compose.onNodeWithText("Add a vehicle").performScrollTo().performClick()
        settle()
    }

    private fun openList() {
        compose.onNodeWithText("Choose it from the list").performScrollTo().performClick()
        waitForText("Common models")
    }

    private fun search(text: String) = compose.onNode(hasSetTextAction() and hasText("Search, e.g. Hilux or Pulsar")).performTextInput(text)

    private fun save(button: String = "Add vehicle") {
        compose.onNodeWithText(button).performScrollTo().performClick()
        settle()
    }

    @Test
    fun choosingBySearchFillsInTheFormAndGivesItAPicture() {
        openForm()
        openList()
        search("fz250") // while "Car" is chosen
        waitForText("Yamaha FZ250")
        compose.onNodeWithText("Yamaha FZ250").performClick()
        waitForText("Add your own picture")
        save()
        val v = vehicles().last()
        assertEquals(listOf("motorcycle", "Yamaha", "FZ250", "Yamaha FZ250", "x-yamaha-fz250"), listOf(v.type, v.make, v.model, v.name, v.catalogId))
        assertNull(v.photoPath)
    }

    @Test
    fun choosingByBrand() {
        openForm()
        openList()
        compose.onNodeWithText("Toyota").performClick()
        waitForText("Pick your Toyota")
        compose.onNodeWithText("Corolla").performClick()
        settle()
        save()
        assertEquals("Toyota Corolla", vehicles().last().name)
        assertTrue(vehicles().last().catalogId != null)
    }

    @Test
    fun typingByHandWorksAsBefore() {
        openForm()
        openList()
        compose.onNodeWithText("My model isn't here, I'll type it").performClick()
        settle()
        compose.onNodeWithText("Make, e.g. Honda").performScrollTo().performTextInput("Toyota")
        compose.onNodeWithText("Model, e.g. Civic or CB500F").performScrollTo().performTextInput("Hilux")
        save()
        assertEquals("Toyota Hilux", vehicles().last().name)
        assertNull(vehicles().last().catalogId)
    }

    @Test
    fun anotherModelTypedOverTheChosenOneIsNoLongerIt() {
        val (id) = insert(Vehicle(name = "Toyota RAV4", type = "car", make = "Toyota", model = "RAV4", catalogId = "Q819982"))
        open(3)
        fun edit(model: String) {
            compose.onNodeWithContentDescription("More for ${vehicles().single().name}").performClick()
            settle()
            compose.onNodeWithText("Edit details").performClick()
            settle()
            compose.onNode(hasSetTextAction() and hasText("Model, e.g. Civic or CB500F")).performScrollTo().performTextReplacement(model)
            settle()
            save("Save changes")
        }
        edit("RAV4 Limited")
        assertEquals("Q819982", vehicles().single { it.id == id }.catalogId)
        edit("Rush")
        assertNull(vehicles().single { it.id == id }.catalogId)
    }

    @Test
    fun aModelThatLeftTheListStaysWithItsVehicle() {
        insert(Vehicle(name = "Toyota X", type = "car", make = "Toyota", model = "X", catalogId = "Q0"))
        open(3)
        compose.onNodeWithContentDescription("More for Toyota X").performClick()
        settle()
        compose.onNodeWithText("Edit details").performClick()
        settle()
        save("Save changes")
        assertEquals("Q0", vehicles().single().catalogId)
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
        app.onActivity { vm(it).updateSettings(vm(it).settings.copy(downloadPictures = true)) }
        compose.waitUntil(20_000) { settle(); asked.isNotEmpty() }
        assertTrue(asked.single(), asked.single().contains("/960px-"))
    }
}
