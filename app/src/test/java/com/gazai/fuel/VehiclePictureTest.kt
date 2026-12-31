package com.gazai.fuel

import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.gazai.fuel.data.PhotoFrame
import com.gazai.fuel.data.Vehicle
import com.gazai.fuel.data.VehiclePhotos
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** People's own pictures, from picking one to the files left on the phone. */
@RunWith(RobolectricTestRunner::class)
class VehiclePictureTest : AppTestBase() {
    private fun vehicle(id: Long) = runBlocking { dao.vehicle(id) }

    private fun pickFromPhone() {
        compose.onNodeWithText("Choose from the phone").performClick()
        settle()
    }

    @Test
    fun cancelledFormLeavesNoPictureBehind() {
        insert(Vehicle(name = "Car", type = "car"))
        val app = open(3)
        compose.onNodeWithText("Add a vehicle").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Add a picture").performClick()
        settle()
        pickFromPhone()
        app.answer(samplePicture("car", 800, 600))
        compose.onNodeWithText("Use picture").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Change picture").assertExists()
        assertEquals(1, draftPictures().size)

        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        settle()
        assertEquals(emptyList<File>(), draftPictures())
        assertEquals(emptyList<File>(), keptPictures())
    }

    @Test
    fun pictureSurvivesARecreatedScreenAndIsKeptWithTheVehicle() {
        insert(Vehicle(name = "Car", type = "car"))
        val app = open(3)
        compose.onNodeWithText("Add a vehicle").performScrollTo().performClick()
        settle()
        compose.onNodeWithText("Nickname").performScrollTo().performTextInput("Van")
        compose.onNodeWithText("Add a picture").performScrollTo().performClick()
        settle()
        pickFromPhone()
        app.answer(samplePicture("car", 800, 600))
        app.recreate() // while adjusting, as when the phone is turned
        settle()
        compose.onNodeWithText("Use picture").performScrollTo().performClick()
        settle()
        app.recreate()
        settle()
        compose.onNodeWithText("Change picture").assertExists()
        compose.onNodeWithText("Add vehicle").performScrollTo().performClick()
        settle()

        val van = runBlocking { dao.vehicleList() }.single { it.name == "Van" }
        assertEquals(listOf(van.photoPath), keptPictures().map { it.path })
        assertEquals(emptyList<File>(), draftPictures())
    }

    @Test
    fun replacingAndRemovingDeletesTheOldFile() {
        val (id) = insert(Vehicle(name = "Car", type = "car"))
        val app = open(3)
        compose.onNodeWithText("Add a picture").performClick()
        settle()
        pickFromPhone()
        app.answer(samplePicture("one", 800, 600))
        compose.onNodeWithText("Use picture").performScrollTo().performClick()
        settle()
        val first = vehicle(id)!!.photoPath!!
        assertEquals(listOf(first), keptPictures().map { it.path })

        compose.onNodeWithContentDescription("Change picture").performClick()
        settle()
        compose.onNodeWithText("Choose another from the phone").performClick()
        settle()
        app.answer(samplePicture("two", 900, 600))
        compose.onNodeWithText("Use picture").performScrollTo().performClick()
        settle()
        val second = vehicle(id)!!.photoPath!!
        assertFalse(File(first).exists())
        assertEquals(listOf(second), keptPictures().map { it.path })

        compose.onNodeWithContentDescription("Change picture").performClick()
        settle()
        compose.onNodeWithText("Remove the picture").performClick()
        settle()
        assertNull(vehicle(id)!!.photoPath)
        assertEquals(emptyList<File>(), keptPictures())
        assertEquals(emptyList<File>(), draftPictures())
    }

    @Test
    fun closingTheAdjustScreenKeepsTheOldPicture() {
        val (id) = insert(Vehicle(name = "Car", type = "car"))
        val kept = VehiclePhotos.keep(ctx, VehiclePhotos.importDraft(ctx, Uri.fromFile(samplePicture("one", 800, 600))))
        runBlocking { dao.setVehiclePhoto(id, kept) }
        open(3)
        compose.onNodeWithContentDescription("Change picture").performClick()
        settle()
        compose.onNodeWithText("Adjust what shows").performClick()
        settle()
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        settle()
        assertEquals(kept, vehicle(id)!!.photoPath)
        assertTrue(File(kept).exists())
    }

    @Test
    fun largePhotoIsScaledDownAndTurnedUpright() {
        // A phone held upright saves the sensor's sideways picture plus "turn it 90 degrees" (EXIF orientation 6).
        val sideways = samplePicture("large", 2400, 1200)
        val jpeg = sideways.readBytes()
        val exif = byteArrayOf(
            0xFF.toByte(), 0xE1.toByte(), 0, 34, 'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0,
            'M'.code.toByte(), 'M'.code.toByte(), 0, 42, 0, 0, 0, 8, // big-endian TIFF, first directory at 8
            0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, // one entry: orientation, a short, 6
            0, 0, 0, 0,
        )
        sideways.writeBytes(jpeg.copyOfRange(0, 2) + exif + jpeg.copyOfRange(2, jpeg.size))

        val result = BitmapFactory.decodeFile(VehiclePhotos.importDraft(ctx, Uri.fromFile(sideways)))
        assertEquals(800, result.width)
        assertEquals(1600, result.height)
        // Turned clockwise: the sky, at the top of the sideways picture, is now on the right and the road on the left.
        assertTrue(Color.blue(result.getPixel(780, 20)) > Color.blue(result.getPixel(20, 20)) + 40)
    }

    @Test
    fun adjustingIsRememberedInTheFileName() {
        val draft = VehiclePhotos.importDraft(ctx, Uri.fromFile(samplePicture("one", 800, 600)))
        val frame = PhotoFrame(0.42f, 0.5f, 1.75f)
        assertEquals(frame, PhotoFrame.fromPath(VehiclePhotos.keep(ctx, VehiclePhotos.reframe(ctx, draft, frame))))
    }
}
