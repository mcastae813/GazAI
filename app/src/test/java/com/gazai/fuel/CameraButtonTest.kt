package com.gazai.fuel

import android.provider.MediaStore
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.gazai.fuel.data.Vehicle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** What the camera button in the bottom bar does. */
@RunWith(RobolectricTestRunner::class)
class CameraButtonTest : AppTestBase() {
    @Test
    fun opensTheCameraWithTheFormBehindIt() {
        insert(Vehicle(name = "Car", type = "car"))
        val app = open(3)
        compose.onNodeWithContentDescription("Fuel up").performClick()
        settle()
        app.onActivity { assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, shadowOf(it).peekNextStartedActivity()?.action) }
        app.answer(null) // closed the camera: the form is there to type in
        compose.onNodeWithText("Or type it in").assertExists()
    }

    @Test
    fun goesBackToAFormThatWasStartedInsteadOfReplacingIt() {
        insert(Vehicle(name = "Car", type = "car"))
        val app = open(3)
        app.onActivity { vm(it).cost = "12.50" }
        compose.onNodeWithContentDescription("Fuel up").performClick()
        settle()
        app.onActivity {
            assertNull(shadowOf(it).peekNextStartedActivity())
            assertEquals(0, vm(it).tab)
            assertEquals("12.50", vm(it).cost)
        }
    }

    @Test
    fun withoutAVehicleItOnlyOpensTheWelcome() {
        val app = open(3)
        compose.onNodeWithContentDescription("Fuel up").performClick()
        settle()
        app.onActivity { assertNull(shadowOf(it).peekNextStartedActivity()) }
        compose.onNodeWithText("Welcome to GazAI").assertExists()
    }
}
