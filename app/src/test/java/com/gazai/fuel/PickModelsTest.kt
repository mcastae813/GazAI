package com.gazai.fuel

import com.gazai.fuel.ai.ModelInfo
import com.gazai.fuel.ai.OpenRouter
import com.gazai.fuel.ai.Thinking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Uses the free part of OpenRouter's model list as it was on 2026-12-30, plus a few paid models. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PickModelsTest {
    private val free = OpenRouter.parseModels(
        javaClass.getResource("/openrouter-models-2026-12-30.json")!!.readText(),
    )

    private fun pick(image: Boolean, typed: String = "", limit: Int = 6, skip: Set<String> = emptySet()) =
        OpenRouter.pickModels(free, typed, image, limit, skip).map { it.id }

    @Test
    fun onlyModelsThatAreFreeAndAnswerInText() {
        val ids = free.map { it.id }
        assertEquals(12, ids.size)
        // 0 per token, but these music models have a price per request.
        assertFalse(ids.any { it.contains("lyria") })
        // Only picks tools; it can't write an answer.
        assertFalse("scaledown/toolcall:free" in ids)
        // The same models under a second name.
        assertFalse(ids.any { it.startsWith("~") })
        // Paid, and OpenRouter's paid router with its price of -1.
        assertFalse("google/gemma-4-31b-it" in ids)
        assertFalse("openrouter/auto" in ids)
    }

    @Test
    fun musicModelIsRefusedEvenWithoutAPricePerRequest() {
        val json = """{"data":[{"id":"x/music","pricing":{"prompt":"0","completion":"0"},
            "architecture":{"input_modalities":["text","image"],"output_modalities":["text","audio"]}}]}"""
        assertEquals(emptyList<ModelInfo>(), OpenRouter.parseModels(json))
    }

    @Test
    fun photoModels() = assertEquals(
        listOf(
            "particle-ai/particle-1:free",
            "nvidia/nemotron-3.5-super-vl:free",
            "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
            "google/gemma-4-26b-a4b-it:free",
            "google/gemma-4-31b-it:free",
            "openrouter/free",
        ),
        pick(image = true),
    )

    @Test
    fun textModelsThatCanSkipThinkingGoFirst() = assertEquals(
        listOf(
            "particle-ai/particle-1:free",
            "nvidia/nemotron-3.5-super-vl:free",
            "nvidia/nemotron-3.5-lightning:free",
            "nvidia/nemotron-3-ultra-550b-a55b:free",
            "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
            "openrouter/free",
        ),
        pick(image = false),
    )

    @Test
    fun modelsThatAlwaysThinkComeAfterTheOthers() {
        val all = OpenRouter.pickModels(free, "", needImage = false, limit = 99).dropLast(1)
        assertTrue(all.any { it.thinking == Thinking.Always })
        assertEquals(all.sortedBy { it.thinking == Thinking.Always }, all)
    }

    @Test
    fun typedModelGoesFirstAndOnlyOnce() {
        val typed = pick(image = true, typed = " google/gemma-4-31b-it:free ")
        assertEquals("google/gemma-4-31b-it:free", typed.first())
        assertEquals(typed.distinct(), typed)
        // One that is gone from the list is still tried, then the others.
        val gone = pick(image = true, typed = "google/gemma-3-27b-it:free")
        assertEquals(listOf("google/gemma-3-27b-it:free", "particle-ai/particle-1:free"), gone.take(2))
        assertEquals("openrouter/free", gone.last())
        assertEquals(6, gone.size)
        // The router typed in Settings isn't repeated at the end.
        assertEquals(1, pick(image = true, typed = "openrouter/free").count { it == "openrouter/free" })
    }

    @Test
    fun modelsThatFailedOnThePhotoAreNotAskedAgainForItsText() = assertEquals(
        listOf("nvidia/nemotron-3.5-lightning:free", "nvidia/nemotron-3-ultra-550b-a55b:free"),
        pick(image = false, limit = 4, skip = pick(image = true).toSet()).take(2),
    )

    @Test
    fun thinkingIsTurnedOffWhereAllowedAndKeptShortElsewhere() {
        fun reasoning(id: String): JSONObject? =
            OpenRouter.requestBody(free.first { it.id == id }, "hi").optJSONObject("reasoning")
        assertEquals(false, reasoning("particle-ai/particle-1:free")!!.get("enabled"))
        // These answer with an error if thinking is turned off.
        assertEquals("low", reasoning("z-ai/glm-5.3:free")!!.get("effort"))
        assertFalse(reasoning("z-ai/glm-5.3:free")!!.has("enabled"))
        assertEquals("low", reasoning("openrouter/free")!!.get("effort"))
        // Nothing is known about a typed model that isn't in the list, so nothing extra is sent.
        assertFalse(OpenRouter.requestBody(ModelInfo("some/model", true), "hi").has("reasoning"))
    }
}
