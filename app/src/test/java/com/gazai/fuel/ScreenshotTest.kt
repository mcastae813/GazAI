package com.gazai.fuel

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.gazai.fuel.data.Settings
import com.gazai.fuel.data.Vehicle
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Pictures of every screen, for people to look at: build/outputs/screenshots, and "screenshots" on the CI run.
 * They are not compared with anything; the tests only fail when a screen can't be opened.
 */
@RunWith(RobolectricTestRunner::class)
class ScreenshotTest : AppTestBase() {
    @OptIn(ExperimentalRoborazziApi::class)
    private fun shot(name: String) {
        settle()
        captureScreenRoboImage("build/outputs/screenshots/$name.png")
    }

    private fun phone(qualifiers: String) = RuntimeEnvironment.setQualifiers("+$qualifiers")

    /** Tall enough to show a whole scrolling page in one picture. */
    private fun tall() = phone("h1500dp")

    private fun garage(pictures: Boolean = true) {
        val (car, bike) = insert(
            Vehicle(
                name = "2019 Mazda CX-5", type = "car", make = "Mazda", model = "CX-5", year = 2019, fuelType = "Regular",
                tankLiters = 56.0, plate = "TEST 123",
                photoPath = if (pictures) samplePicture("car", 1200, 1230).path else null,
            ),
            Vehicle(
                name = "2022 Yamaha MT-07", type = "motorcycle", make = "Yamaha", model = "MT-07", year = 2022,
                fuelType = "Premium", photoPath = if (pictures) samplePicture("bike", 1200, 900, bike = true).path else null,
            ),
        )
        addFillUps(car, 41250.0, 512.0, listOf(42.0, 40.6, 39.7, 41.3, 38.5, 39.4, 37.7, 40.0, 38.8, 37.1), 0.94)
        addService(car, "Oil change", 37800.0, 42800.0)
        addFillUps(bike, 8420.0, 240.0, listOf(9.1, 9.4, 8.8, 9.0), 1.02, every = 24)
    }

    @Test fun garageLight() { garage(); open(3); shot("01-garage-light") }

    @Test fun garageDark() { garage(); phone("night"); open(3); shot("01-garage-dark") }

    @Test
    fun garageSidewaysAndScrolledLight() {
        garage()
        val app = open(3)
        phone("w740dp-h360dp-land")
        app.recreate()
        shot("01-garage-sideways-light")
        compose.onNodeWithText("Add a vehicle").performScrollTo()
        shot("01-garage-sideways-scrolled-light")
    }

    @Test
    fun garageSheets() {
        garage()
        open(3)
        compose.onNodeWithText("Yamaha MT-07").performClick()
        shot("02-garage-vehicle-actions-light")
        compose.onNodeWithText("Change picture").performClick()
        shot("02-garage-picture-choices-light")
        compose.onNodeWithText("Adjust what shows").performClick()
        shot("02-adjust-picture-light")
    }

    @Test
    fun garageDialogsDark() {
        garage()
        phone("night")
        open(3)
        compose.onNodeWithContentDescription("More for 2019 Mazda CX-5").performClick()
        shot("02-garage-vehicle-actions-dark")
        compose.onNodeWithText("Delete").performClick()
        shot("02-garage-delete-dark")
        compose.onNodeWithText("Cancel").performClick()
        settle()
        compose.onNodeWithContentDescription("Change picture").performClick()
        settle()
        compose.onNodeWithText("Adjust what shows").performClick()
        shot("02-adjust-picture-dark")
    }

    @Test fun garageWithoutPicturesLight() { garage(pictures = false); open(3); shot("03-garage-no-pictures-light") }

    @Test fun garageWithoutPicturesDark() { garage(pictures = false); phone("night"); open(3); shot("03-garage-no-pictures-dark") }

    @Test
    fun oneNewVehicleLight() {
        insert(Vehicle(name = "2019 Mazda CX-5", type = "car", make = "Mazda", model = "CX-5", year = 2019))
        val app = open(3)
        shot("03-garage-too-little-data-light")
        for ((tab, name) in listOf(1 to "stats", 2 to "log")) {
            app.onActivity { vm(it).tab = tab }
            shot("03-$name-too-little-data-light")
        }
    }

    @Test
    fun nothingYetLight() {
        val app = open(3)
        shot("04-garage-empty-light")
        for ((tab, name) in listOf(1 to "stats", 2 to "log")) {
            app.onActivity { vm(it).tab = tab }
            shot("04-$name-empty-light")
        }
    }

    @Test fun statsLight() { garage(); open(1); shot("05-stats-light") }

    @Test fun statsDark() { garage(); phone("night"); open(1); shot("05-stats-dark") }

    @Test
    fun statsWholePageLight() {
        garage()
        tall()
        open(1)
        shot("05-stats-whole-page-light")
        compose.onAllNodesWithText("Mazda CX-5").onFirst().performClick()
        shot("05-stats-choose-vehicle-light")
    }

    @Test fun logLight() { garage(); open(2); shot("06-log-light") }

    @Test
    fun logDark() {
        garage()
        phone("night")
        open(2)
        shot("06-log-dark")
        compose.onNodeWithText("Service").performClick()
        shot("06-service-dark")
    }

    @Test
    fun serviceLight() {
        garage()
        tall()
        open(2)
        compose.onNodeWithText("Service").performClick()
        settle()
        compose.onNodeWithText("Add a service").performClick()
        shot("06-service-form-whole-page-light")
    }

    @Test fun fuelUpLight() { garage(); open(0); shot("07-fuel-up-light") }

    @Test fun fuelUpDark() { garage(); phone("night"); open(0); shot("07-fuel-up-dark") }

    @Test
    fun fuelUpSavedLight() {
        garage()
        tall()
        val app = open(0)
        compose.onNodeWithText("Write note").performClick()
        shot("07-fuel-up-note-whole-page-light")
        app.onActivity { vm(it).apply { volume = "38.4"; cost = "36.10"; save() } }
        shot("07-fuel-up-saved-light")
    }

    @Test fun settingsLight() { garage(); tall(); open(4); shot("08-settings-whole-page-light") }

    @Test fun settingsDark() { garage(); tall(); phone("night"); open(4); shot("08-settings-whole-page-dark") }

    @Test fun welcomeLight() { tall(); open(0); shot("09-welcome-whole-page-light") }

    @Test fun welcomeDark() { phone("night"); open(0); shot("09-welcome-dark") }

    @Test
    fun vehicleFormLight() {
        garage()
        tall()
        open(3)
        compose.onNodeWithContentDescription("More for 2019 Mazda CX-5").performClick()
        settle()
        compose.onNodeWithText("Edit details").performClick()
        shot("10-edit-vehicle-whole-page-light")
        compose.onNodeWithContentDescription("Back").performClick()
        settle()
        compose.onNodeWithText("Add a vehicle").performScrollTo().performClick()
        shot("10-add-vehicle-whole-page-light")
    }

    /** The vehicles chosen from the list, with the pictures that come with the app. */
    private fun chosenGarage() {
        val (car, bike) = insert(
            Vehicle(
                name = "2006 Toyota RAV4", type = "car", make = "Toyota", model = "RAV4", year = 2006, fuelType = "Regular", tankLiters = 55.0,
                catalogId = "Q819982",
            ),
            Vehicle(name = "Yamaha FZ250", type = "motorcycle", make = "Yamaha", model = "FZ250", fuelType = "Premium", catalogId = "x-yamaha-fz250"),
            Vehicle(name = "Pickup", type = "car", make = "Toyota", model = "Hilux", year = 2008, catalogId = "Q848607"),
        )
        addFillUps(car, 41250.0, 512.0, listOf(42.0, 40.6, 39.7, 41.3, 38.5, 39.4, 37.7, 40.0, 38.8, 37.1), 0.94)
        addFillUps(bike, 8420.0, 240.0, listOf(9.1, 9.4, 8.8, 9.0), 1.02, every = 24)
    }

    private fun catalogueScreens(theme: String) {
        chosenGarage()
        val app = open(3)
        waitForText("Picture of a 2006–2008 model", substring = true)
        shot("12-garage-models-$theme")
        for ((tab, name) in listOf(1 to "stats", 2 to "log")) {
            app.onActivity { vm(it).tab = tab }
            shot("12-$name-models-$theme")
        }
        app.onActivity { vm(it).tab = 3 }
        settle()
        compose.onNodeWithText("Picture of a 2006–2008 model", substring = true).performScrollTo().performClick()
        shot("12-picture-credit-$theme")
        compose.onNodeWithText("Close").performClick()
        settle()
        compose.onNodeWithText("Add a vehicle").performScrollTo().performClick()
        shot("13-form-new-$theme")
        openDrop("Brand", "Common brands")
        shot("13-list-brands-$theme")
        for (q in listOf("rav4", "zzz")) {
            compose.onNode(hasSetTextAction() and hasText("Brand or model", substring = true)).performTextReplacement(q)
            Thread.sleep(1500)
            shot("13-list-brands-search-$q-$theme")
            compose.onNodeWithContentDescription("Clear the search").performClick()
            settle()
        }
        compose.onNodeWithText("My brand isn't here").performClick()
        shot("13-type-brand-$theme")
        // The form behind the list has a Back too.
        compose.onAllNodesWithContentDescription("Back").onLast().performClick()
        settle()
        scrollListTo("Toyota")
        compose.onNodeWithText("Toyota").performClick()
        shot("13-form-brand-chosen-$theme")
        openDrop("Model", "Common models")
        shot("13-list-models-$theme")
        compose.onNode(hasSetTextAction() and hasText("Search Toyota")).performTextReplacement("RAV4 Limited")
        waitForText("No Toyota called", substring = true)
        shot("13-list-models-custom-$theme")
        compose.onNodeWithContentDescription("Clear the search").performClick()
        settle()
        scrollListTo("RAV4")
        compose.onNodeWithText("RAV4").performClick()
        settle()
        openDrop("Year", "My year isn't here")
        shot("13-list-years-$theme")
        compose.onNodeWithText("My year isn't here").performClick()
        shot("13-type-year-$theme")
        compose.onAllNodesWithContentDescription("Back").onLast().performClick()
        settle()
        scrollListTo("2006")
        compose.onNodeWithText("2006").performClick()
        waitForText("Picture of a 2006–2008 model", substring = true)
        shot("13-form-rav4-$theme")
        openDrop("Year", "2006")
        shot("13-list-years-2006-$theme")
        compose.onAllNodesWithContentDescription("Back").onLast().performClick()
        settle()
        compose.onNodeWithText("Motorcycle").performScrollTo().performClick()
        settle()
        openDrop("Brand", "Common brands")
        shot("13-list-motorcycle-brands-$theme")
        scrollListTo("Yamaha")
        compose.onNodeWithText("Yamaha").performClick()
        settle()
        openDrop("Model", "Common models")
        compose.onNode(hasSetTextAction() and hasText("Search Yamaha")).performTextReplacement("fz25")
        waitForText("FZ250")
        Thread.sleep(1000)
        shot("13-list-models-search-fz25-$theme")
        compose.onNodeWithText("FZ250").performClick()
        waitForText("Picture of the model", substring = true)
        shot("13-form-fz250-$theme")
    }

    @Test fun catalogueLight() = catalogueScreens("light")

    @Test fun catalogueDark() { phone("night"); catalogueScreens("dark") }

    @Test
    fun catalogueLargeFont() {
        phone("h640dp")
        RuntimeEnvironment.setFontScale(1.8f)
        catalogueScreens("large-font")
    }

    @Test
    fun pictureCreditsLight() {
        garage()
        tall()
        open(4)
        compose.onNodeWithText("Picture credits").performScrollTo().performClick()
        waitForText("Toyota Hilux")
        shot("14-picture-credits-light")
    }

    /** Miles, gallons and mpg, a four-letter currency, a long name, a small phone, and the system font at 1.8. */
    @Test
    fun everythingLong() {
        val (car, bike) = insert(
            Vehicle(
                name = "Grandmother's Mercedes-Benz Sprinter camper van", type = "car", make = "Mercedes-Benz",
                model = "Sprinter 319 CDI 4x4 Extra Long", year = 2021, fuelType = "Diesel",
                photoPath = samplePicture("wide", 1600, 1200).path,
            ),
            Vehicle(
                name = "2023 Harley-Davidson Road Glide Special", type = "motorcycle", make = "Harley-Davidson",
                model = "Road Glide Special", year = 2023,
            ),
        )
        addFillUps(car, 241250.0, 512.0, listOf(62.0, 60.6, 59.7, 61.3, 58.5), 612.0)
        addFillUps(bike, 8420.0, 240.0, listOf(9.1, 9.4, 8.8, 9.0), 640.0)
        addService(car, "Timing belt and water pump", 230000.0, 238000.0)
        saveSettings(Settings(imperial = true, effUnit = "mpg", currency = "CRC "))
        phone("h640dp")
        for ((scale, name) in listOf(1f to "normal-font", 1.8f to "large-font")) {
            RuntimeEnvironment.setFontScale(scale)
            val app = open(3)
            shot("11-long-garage-$name")
            for ((tab, screen) in listOf(0 to "fuel-up", 1 to "stats", 2 to "log", 4 to "settings")) {
                app.onActivity { vm(it).tab = tab }
                shot("11-long-$screen-$name")
            }
            app.onActivity { vm(it).tab = 0 }
            settle()
            compose.onNode(hasSetTextAction() and hasText("Odometer (mi)")).performScrollTo()
            shot("11-long-fuel-up-form-$name")
            app.onActivity { vm(it).tab = 3 }
            settle()
            compose.onNodeWithText("Add a vehicle").performScrollTo()
            shot("11-long-garage-lower-$name")
            app.close()
        }
    }
}
