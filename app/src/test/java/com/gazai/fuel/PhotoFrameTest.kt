package com.gazai.fuel

import com.gazai.fuel.data.Crop
import com.gazai.fuel.data.PhotoFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoFrameTest {
    @Test
    fun aNormalPhonePhotoShowsWholeWhenLargeAndWhenSmall() {
        assertEquals(Crop(0f, 0f, 1600f, 1200f), PhotoFrame().region(1600, 1200))
        assertEquals(Crop(0f, 0f, 1600f, 1200f), PhotoFrame().cropFor(1600, 1200, 4f / 3f))
    }

    @Test
    fun smallVersionShowsEverythingInTheLargeOneWhenThePictureHasRoom() {
        // Zoomed in on a nearly square picture, then shown in a wider box.
        val frame = PhotoFrame(0.5f, 0.5f, 2f)
        val large = frame.region(1000, 1000)
        val small = frame.cropFor(1000, 1000, 4f / 3f)
        assertTrue(small.left <= large.left && small.top <= large.top)
        assertTrue(small.left + small.width >= large.left + large.width)
        assertTrue(small.top + small.height >= large.top + large.height)
        assertEquals(4f / 3f, small.width / small.height, 0.001f)
    }

    @Test
    fun cropNeverLeavesThePicture() {
        for (size in listOf(1600 to 900, 900 to 1600, 1000 to 1000)) {
            for (at in listOf(0f, 0.3f, 1f)) for (zoom in listOf(1f, 2.5f, 9f)) for (aspect in listOf(0.7f, 1f, 1.35f, 3f)) {
                val c = PhotoFrame(at, at, zoom).cropFor(size.first, size.second, aspect)
                assertTrue("$size $at $zoom $aspect: $c", c.left >= 0 && c.top >= 0 && c.width > 1 && c.height > 1)
                assertTrue("$size $at $zoom $aspect: $c", c.left + c.width <= size.first + 0.01f && c.top + c.height <= size.second + 0.01f)
            }
        }
    }

    @Test
    fun draggingPastTheEdgeStopsThere() {
        val atEdge = PhotoFrame(zoom = 2f).moved(1600, 1200, 5000f, 0f)
        assertEquals(1600f, atEdge.region(1600, 1200).let { it.left + it.width }, 0.5f)
        // Coming back moves at once, with no dead stretch to undo first.
        assertTrue(atEdge.moved(1600, 1200, -10f, 0f).region(1600, 1200).left < atEdge.region(1600, 1200).left - 9f)
    }

    @Test
    fun pictureFromAnOlderVersionIsShownFromTheMiddle() {
        assertEquals(PhotoFrame(), PhotoFrame.fromPath("/data/user/0/com.gazai.fuel/files/vehicles/vehicle_1766000000000.jpg"))
        assertEquals(PhotoFrame(0.25f, 0.6f, 1.5f), PhotoFrame.fromPath("/x/vehicle_1766000000000_ab12_f250_600_150.jpg"))
    }
}
