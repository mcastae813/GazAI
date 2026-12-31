package com.gazai.fuel

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.gazai.fuel.data.AppDb
import com.gazai.fuel.data.CatalogPictures
import com.gazai.fuel.data.FuelEntry
import com.gazai.fuel.data.MaintenanceRecord
import com.gazai.fuel.data.PictureReply
import com.gazai.fuel.data.Settings
import com.gazai.fuel.data.SettingsStore
import com.gazai.fuel.data.Vehicle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Runs the real app on a 360 dp wide phone with made-up data. Nothing here ends up in the app itself. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-port-notnight-xhdpi")
abstract class AppTestBase {
    @get:Rule val compose = createEmptyComposeRule()
    protected val ctx: Context = ApplicationProvider.getApplicationContext()
    protected val dao get() = AppDb.get(ctx).dao()
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun freshApp() {
        closeDb()
        showSystemBars()
        saveSettings(Settings())
        // Tests never use the internet: as if Wikimedia had nothing.
        CatalogPictures.reset()
        CatalogPictures.fetch = { _, _ -> PictureReply(404, null, null) }
    }

    @After
    fun closeApp() {
        CatalogPictures.reset()
        scenario?.close()
        closeDb()
    }

    /** The database is kept for as long as the app runs, but every test gets an empty phone. */
    private fun closeDb() {
        val instance = AppDb::class.java.getDeclaredField("instance").apply { isAccessible = true }
        (instance.get(null) as AppDb?)?.close()
        instance.set(null, null)
    }

    /** Gives the simulated phone a status bar and gesture navigation. Robolectric has it, but not as public API. */
    private fun showSystemBars() {
        val ui = Class.forName("org.robolectric.shadows.SystemUi")
        fun constant(name: String) = ui.getDeclaredField(name).apply { isAccessible = true }.get(null)
        val phone = ui.getDeclaredMethod("systemUiForDefaultDisplay").apply { isAccessible = true }.invoke(null)
        ui.declaredMethods.first { it.name == "setBehavior" }.apply { isAccessible = true }
            .invoke(phone, constant("STANDARD_STATUS_BAR"), constant("GESTURAL_NAVIGATION"))
    }

    /** With a key, so no screen asks for one, and without the camera opening by itself. */
    protected fun saveSettings(s: Settings) =
        SettingsStore(ctx).save(s.copy(apiKey = "test", openCameraOnStart = false))

    protected fun open(tab: Int): ActivityScenario<MainActivity> {
        val s = ActivityScenario.launch(MainActivity::class.java)
        scenario = s
        s.onActivity { vm(it).tab = tab }
        settle()
        return s
    }

    protected fun vm(a: MainActivity) = ViewModelProvider(a)[AppViewModel::class.java]

    /** Lets the database, the picture loading and the animations finish. */
    protected fun settle() = repeat(6) {
        Thread.sleep(40)
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    /** For what takes longer the first time, such as reading the list of models. */
    protected fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(30_000) { settle(); compose.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }
        settle()
    }

    /** Opens the drop-down called [field] and waits until [text] is there. */
    protected fun openDrop(field: String, text: String, substring: Boolean = false) {
        compose.onNodeWithContentDescription("$field, ", substring = true).performScrollTo().performClick()
        waitForText(text, substring)
    }

    protected fun scrollListTo(text: String) {
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText(text))
        settle()
    }

    /** Answers the camera or photo picker that the app just opened. */
    protected fun ActivityScenario<MainActivity>.answer(picture: File?) {
        onActivity { a ->
            val request = shadowOf(a).nextStartedActivityForResult
            val data = picture?.let { Intent().setData(Uri.fromFile(it)) }
            shadowOf(a).receiveResult(request.intent, if (picture == null) Activity.RESULT_CANCELED else Activity.RESULT_OK, data)
        }
        settle()
    }

    protected fun insert(vararg vehicles: Vehicle): List<Long> = runBlocking { vehicles.map { dao.insertVehicle(it) } }

    protected fun daysAgo(days: Long) =
        LocalDate.now().minusDays(days).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Regular full tanks, about [every] days apart, ending two days ago. */
    protected fun addFillUps(vehicleId: Long, lastKm: Double, stepKm: Double, liters: List<Double>, price: Double, every: Long = 19) = runBlocking {
        liters.forEachIndexed { i, l ->
            val back = liters.lastIndex - i
            dao.insertEntry(
                FuelEntry(
                    vehicleId = vehicleId, dateMillis = daysAgo(2 + back * every), odometerKm = lastKm - back * stepKm,
                    liters = l, totalCost = l * price, station = if (i % 3 == 0) "Main Street" else null,
                    source = if (i % 2 == 0) "ai" else "manual",
                ),
            )
        }
    }

    protected fun addService(vehicleId: Long, type: String, odo: Double, nextDue: Double?, days: Long = 74) = runBlocking {
        dao.insertMaintenance(
            MaintenanceRecord(
                vehicleId = vehicleId, dateMillis = daysAgo(days), odometerKm = odo, type = type, cost = 58.0,
                notes = "Synthetic 5W-30", nextDueKm = nextDue,
            ),
        )
    }

    /** A drawn picture of a car or motorcycle, standing in for a photo. */
    protected fun samplePicture(name: String, width: Int, height: Int, bike: Boolean = false): File {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val ground = height * 0.66f
        p.shader = LinearGradient(0f, 0f, 0f, ground, Color.rgb(150, 190, 214), Color.rgb(236, 232, 214), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width.toFloat(), ground, p)
        p.shader = null
        p.color = Color.rgb(98, 132, 104)
        c.drawOval(-width * 0.3f, ground * 0.62f, width * 0.6f, ground * 1.5f, p)
        p.color = Color.rgb(74, 108, 84)
        c.drawOval(width * 0.35f, ground * 0.7f, width * 1.4f, ground * 1.5f, p)
        p.color = Color.rgb(120, 118, 112)
        c.drawRect(0f, ground, width.toFloat(), height.toFloat(), p)
        // Drawn on a 100 x 50 field standing on the road, across 88% of the picture.
        val u = width * 0.0088f
        c.translate(width * 0.06f, ground + 5 * u - 44 * u)
        c.scale(u, u)
        val body = Path()
        if (bike) {
            p.color = Color.rgb(30, 32, 34)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 4.5f
            c.drawCircle(20f, 33f, 13f, p)
            c.drawCircle(80f, 33f, 13f, p)
            p.strokeWidth = 3f
            c.drawLine(80f, 33f, 66f, 6f, p)
            c.drawLine(60f, 5f, 70f, 5f, p)
            c.drawLine(20f, 33f, 44f, 30f, p)
            p.style = Paint.Style.FILL
            c.drawRoundRect(36f, 20f, 60f, 38f, 4f, 4f, p)
            p.color = Color.rgb(196, 52, 40)
            body.moveTo(12f, 12f); body.lineTo(40f, 17f); body.quadTo(50f, 4f, 66f, 10f); body.lineTo(62f, 22f)
            body.lineTo(36f, 24f); body.close()
            c.drawPath(body, p)
        } else {
            p.color = Color.rgb(38, 84, 124)
            body.moveTo(3f, 34f); body.lineTo(4f, 20f); body.lineTo(20f, 17f); body.lineTo(33f, 4f); body.lineTo(70f, 4f)
            body.lineTo(82f, 17f); body.lineTo(96f, 21f); body.lineTo(97f, 34f); body.close()
            c.drawPath(body, p)
            p.color = Color.rgb(206, 224, 232)
            val glass = Path()
            glass.moveTo(26f, 17f); glass.lineTo(35f, 7f); glass.lineTo(50f, 7f); glass.lineTo(50f, 17f); glass.close()
            glass.moveTo(53f, 17f); glass.lineTo(53f, 7f); glass.lineTo(68f, 7f); glass.lineTo(77f, 17f); glass.close()
            c.drawPath(glass, p)
            p.color = Color.rgb(250, 236, 190)
            c.drawRoundRect(91f, 22f, 97f, 26f, 1f, 1f, p)
            for (x in listOf(23f, 77f)) {
                p.color = Color.rgb(28, 30, 32)
                c.drawCircle(x, 35f, 9.5f, p)
                p.color = Color.rgb(190, 194, 196)
                c.drawCircle(x, 35f, 5f, p)
            }
        }
        val file = File(ctx.filesDir, "sample/$name.jpg").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return file
    }

    protected fun keptPictures() = File(ctx.filesDir, "vehicles").listFiles().orEmpty().toList()

    protected fun draftPictures() = File(ctx.cacheDir, "vehicle_drafts").listFiles().orEmpty().toList()
}
