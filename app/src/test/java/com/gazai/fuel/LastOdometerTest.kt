package com.gazai.fuel

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gazai.fuel.data.AppDb
import com.gazai.fuel.data.FuelEntry
import com.gazai.fuel.data.Vehicle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** Which reading a new odometer value is compared with (FillRules.problem). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LastOdometerTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDb::class.java).build()
    private val dao = db.dao()

    @After
    fun close() = db.close()

    private fun startOf(day: LocalDate) = day.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private suspend fun fill(vehicle: Long, day: LocalDate, odometer: Double?) =
        dao.insertEntry(FuelEntry(vehicleId = vehicle, dateMillis = startOf(day), odometerKm = odometer, liters = 40.0, totalCost = 80.0))

    /** As AppViewModel asks for a fill-up dated [day]. */
    private suspend fun last(vehicle: Long, day: LocalDate) = dao.lastOdometer(vehicle, startOf(day.plusDays(1)))

    @Test
    fun lastReadingIsTheNewestOneUpToThatDay() = runBlocking {
        val car = dao.insertVehicle(Vehicle(name = "Car", type = "car"))
        val bike = dao.insertVehicle(Vehicle(name = "Bike", type = "motorcycle"))
        val day = LocalDate.of(2026, 11, 10)
        // Not entered in date order.
        fill(car, day.plusDays(10), 13_000.0)
        fill(car, day, 12_000.0)
        fill(car, day.minusDays(10), 11_000.0)
        fill(car, day.plusDays(12), null)
        fill(bike, day.plusDays(12), 500.0)

        assertEquals(13_000.0, last(car, day.plusDays(20))!!, 0.0) // the newer fill-up has no odometer
        assertEquals(12_000.0, last(car, day.plusDays(9))!!, 0.0) // entered late: newer readings don't count
        assertEquals(12_000.0, last(car, day)!!, 0.0) // the same day counts
        assertEquals(11_000.0, last(car, day.minusDays(1))!!, 0.0)
        assertNull(last(car, day.minusDays(11)))
        assertNull(last(bike, day))
    }

    @Test
    fun twoReadingsOnOneDayCompareWithTheHigher() = runBlocking {
        val car = dao.insertVehicle(Vehicle(name = "Car", type = "car"))
        val day = LocalDate.of(2026, 11, 10)
        fill(car, day, 12_300.0)
        fill(car, day, 12_000.0)
        assertEquals(12_300.0, last(car, day)!!, 0.0)
    }
}
