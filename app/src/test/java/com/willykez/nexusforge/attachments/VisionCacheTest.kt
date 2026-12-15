package com.willykez.nexusforge.attachments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionCacheTest {
    private val or = "https://openrouter.ai/api/v1"

    @Test fun reportedAnswersWinAndKeysAreNormalised() {
        VisionCache.clear()
        VisionCache.report("$or/", "Meta/Llama-3.2-11b-vision-instruct:free", true)
        assertEquals(Vision.YES, VisionCache.vision(or, "meta/llama-3.2-11b-vision-instruct:free"))
        VisionCache.report(or, "deepseek/deepseek-chat:free", false)
        assertEquals(Vision.NO, VisionCache.vision(or, "deepseek/deepseek-chat:free"))
        assertFalse(VisionCache.allowsImages(or, "deepseek/deepseek-chat:free"))
    }

    @Test fun unknownModelsAreAllowedToTry() {
        VisionCache.clear()
        assertEquals(Vision.UNKNOWN, VisionCache.vision(or, "some/new-model:free"))
        assertTrue(VisionCache.allowsImages(or, "some/new-model:free"))
    }

    @Test fun geminiWorksWithoutAnyLookup() {
        VisionCache.clear()
        assertTrue(VisionCache.allowsImages("https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"))
    }

    @Test fun answersAreKeptPerProvider() {
        VisionCache.clear()
        VisionCache.report(or, "x/y", false)
        assertEquals(Vision.UNKNOWN, VisionCache.vision("https://api.groq.com/openai/v1", "x/y"))
    }

    @Test fun recognisesOpenRouter() {
        assertTrue(VisionCache.isOpenRouter("https://OpenRouter.ai/api/v1"))
        assertFalse(VisionCache.isOpenRouter("https://api.openai.com/v1"))
    }
}
