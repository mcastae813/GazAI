package com.gazai.fuel

import com.gazai.fuel.ai.ModelInfo
import com.gazai.fuel.ai.OpenRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class FreeModelsTest {
    private val hour = 60 * 60_000L
    private val old = listOf(ModelInfo("old:free", acceptsImages = true))
    private val new = listOf(ModelInfo("new:free", acceptsImages = false))

    private fun models(now: Long, force: Boolean = false, download: suspend () -> List<ModelInfo>) =
        runBlocking { OpenRouter.freeModels(force, now, download) }

    // One test, in order: OpenRouter keeps the list for the whole process.
    @Test
    fun storedListIsUsedWhenItCannotBeRefreshed() {
        val t = 1_000 * hour
        val offline: suspend () -> List<ModelInfo> = { throw IOException("offline") }

        // Nothing stored yet: the failure is reported.
        assertThrows(IOException::class.java) { models(t, download = offline) }

        assertEquals(old, models(t) { old })
        // Within the hour nothing is downloaded.
        assertEquals(old, models(t + hour - 1) { throw AssertionError("downloaded a fresh list") })

        // After the hour the download is tried; if it fails, the stored list is returned.
        assertEquals(old, models(t + hour, download = offline))
        // A clock set back counts as old too.
        assertEquals(old, models(t - 1, download = offline))
        // A cancelled read stays cancelled instead of going on with the stored list.
        assertThrows(CancellationException::class.java) { models(t + hour) { throw CancellationException("stopped") } }
        // Settings > Test AI connection asks for a new list, so it must see the failure.
        assertThrows(IOException::class.java) { models(t + hour, force = true, download = offline) }

        // The failures above didn't renew the stored list: the next call downloads again.
        assertEquals(new, models(t + hour) { new })
        assertEquals(new, models(t + hour + 1, download = offline))
    }
}
