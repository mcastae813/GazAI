package com.gazai.fuel

import com.gazai.fuel.ai.ApiException
import com.gazai.fuel.ai.ModelInfo
import com.gazai.fuel.ai.OpenRouter
import com.gazai.fuel.ai.ReadFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** What happens when models are retired, busy or silent. No network: [read] answers in the models' place. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReadFallbackTest {
    private val answer = """{"volume": 10.0, "total_cost": 20.0}"""
    private val asked = mutableListOf<String>()

    // Newest first, so the order is a, b, c.
    private val models = listOf(
        ModelInfo("x/a:free", true, created = 3),
        ModelInfo("x/b:free", true, created = 2),
        ModelInfo("x/c:free", false, created = 1),
    )

    private fun read(
        typed: String = "", photo: String? = null, ocr: String? = null, timeLimitMs: Long = 20_000,
        ask: suspend (String) -> String,
    ) = runBlocking {
        OpenRouter.parseFillUp(
            "key", typed, typed, "note", photo, ocr, emptyList(), LocalDate.of(2026, 12, 30),
            timeLimitMs = timeLimitMs, modelLimitMs = 100, retryAfterMs = 10, loadModels = { models },
        ) { model, _ ->
            asked += model.id
            ask(model.id)
        }
    }

    private fun failure(block: () -> Unit): String = assertThrows(ReadFailure::class.java) { block() }.message!!

    @Test
    fun retiredTypedModelLeadsToTheNextOne() {
        val r = read(typed = "x/gone:free") { if (it == "x/gone:free") throw ApiException(404, "unavailable for free") else answer }
        assertEquals("x/a:free", r.model)
        assertEquals(listOf("x/gone:free", "x/a:free"), asked)
    }

    @Test
    fun silentModelLeadsToTheNextOne() {
        val r = read { if (it == "x/a:free") awaitCancellation() else answer }
        assertEquals("x/b:free", r.model)
    }

    @Test
    fun busyModelIsAskedAgainAfterTheNextOne() {
        val r = read {
            when {
                it == "x/b:free" -> throw ApiException(404, "gone")
                asked.count { a -> a == it } == 1 -> throw ApiException(429, "Provider returned error")
                else -> answer
            }
        }
        assertEquals("x/a:free", r.model)
        assertEquals(listOf("x/a:free", "x/b:free", "x/a:free"), asked)
    }

    @Test
    fun onlyTwoModelsAreAskedAgain() {
        val message = failure { read { throw ApiException(429, "Provider returned error") } }
        assertEquals(5, asked.size)
        assertTrue(message, message.startsWith("All free models are busy"))
    }

    @Test
    fun usedUpDailyLimitStopsAtOnce() {
        val message = failure { read { throw ApiException(429, "Rate limit exceeded: free-models-per-day. ") } }
        assertEquals(1, asked.size)
        assertTrue(message, message.contains("for today"))
    }

    @Test
    fun saysSoWhenNoModelAnswered() {
        val message = failure { read(photo = "data:x") { throw ApiException(404, "gone") } }
        assertTrue(message, message.startsWith("No free AI model answered"))
    }

    @Test
    fun photoFallsBackToItsTextWithModelsNotAskedYet() {
        val r = read(photo = "data:x", ocr = "20.00 10.000") { if (it == "x/c:free") answer else throw ApiException(404, "gone") }
        assertEquals("x/c:free", r.model)
        assertEquals(listOf("x/a:free", "x/b:free", "x/c:free"), asked)
    }

    @Test
    fun timeLimitStillEndsTheReading() {
        val message = failure { read(timeLimitMs = 50) { awaitCancellation() } }
        assertEquals(listOf("x/a:free"), asked)
        assertTrue(message, message.startsWith("Stopped after"))
    }

    @Test
    fun stoppingIsNotTreatedAsAFailedModel() {
        assertThrows(CancellationException::class.java) { read { throw CancellationException("stopped") } }
        assertEquals(1, asked.size)
    }
}
