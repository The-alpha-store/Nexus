package com.willykez.nexusforge.attachments

import com.willykez.nexusforge.richcontent.Jv
import com.willykez.nexusforge.richcontent.LenientJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageRulesTest {
    @Test fun smallImagesAreNotScaled() {
        assertEquals(800 to 600, ImageRules.targetSize(800, 600))
        assertEquals(1568 to 1000, ImageRules.targetSize(1568, 1000))
    }

    @Test fun largeImagesScaleToTheLongEdgeKeepingAspect() {
        assertEquals(1568 to 882, ImageRules.targetSize(4000, 2250))
        assertEquals(882 to 1568, ImageRules.targetSize(2250, 4000))
        assertEquals(1568 to 1, ImageRules.targetSize(100_000, 1))
    }

    @Test fun degenerateSizesAreReturnedAsIs() {
        assertEquals(0 to 0, ImageRules.targetSize(0, 0))
    }

    @Test fun sampleSizeIsAPowerOfTwoThatKeepsEnoughPixels() {
        assertEquals(1, ImageRules.sampleSize(1600, 1200))
        assertEquals(2, ImageRules.sampleSize(3200, 2400))
        assertEquals(4, ImageRules.sampleSize(6400, 4800))
        assertEquals(8, ImageRules.sampleSize(12_800, 9_600))
        for (w in listOf(1000, 3200, 4032, 8000)) assertTrue(w / ImageRules.sampleSize(w, w / 2) >= minOf(w, ImageRules.MAX_EDGE))
    }

    @Test fun qualityStepsDownThenGivesUp() {
        var q: Int? = null
        val seen = ArrayList<Int>()
        while (true) { q = ImageRules.nextQuality(q) ?: break; seen += q }
        assertEquals(listOf(85, 75, 65, 55, 45), seen)
    }

    @Test fun mimeAcceptance() {
        assertTrue(ImageRules.isAcceptedMime("image/jpeg"))
        assertTrue(ImageRules.isAcceptedMime("IMAGE/PNG; charset=x"))
        assertFalse(ImageRules.isAcceptedMime("application/pdf"))
        assertFalse(ImageRules.isAcceptedMime("image/svg+xml"))   // can carry script; never sent
        assertFalse(ImageRules.isAcceptedMime(null))
    }

    @Test fun namesAreSanitised() {
        assertEquals("photo.jpg", ImageRules.safeName("/storage/emulated/0/DCIM/photo.jpg"))
        assertEquals("a.png", ImageRules.safeName("..\\..\\a.png"))
        assertEquals("image", ImageRules.safeName(""))
        assertEquals("image", ImageRules.safeName(null))
        assertEquals("ab", ImageRules.safeName("a\u0000b"))
        assertEquals(60, ImageRules.safeName("x".repeat(500)).length)
    }

    @Test fun roomLeftInAMessage() {
        assertEquals(4, ImageRules.room(0))
        assertEquals(1, ImageRules.room(3))
        assertEquals(0, ImageRules.room(9))
    }

    @Test fun byteDescriptions() {
        assertEquals("12 B", ImageRules.describeBytes(12))
        assertEquals("2 KB", ImageRules.describeBytes(2048))
        assertEquals("1.5 MB", ImageRules.describeBytes(1_572_864))
    }
}

class VisionSupportTest {
    @Test fun openRouterInputModalities() {
        assertEquals(true, VisionSupport.fromModalities(listOf("text", "image"), null))
        assertEquals(false, VisionSupport.fromModalities(listOf("text"), "text+image->text"))   // the list wins
        assertNull(VisionSupport.fromModalities(null, null))
    }

    @Test fun openRouterModalityString() {
        assertEquals(true, VisionSupport.fromModalities(null, "text+image->text"))
        assertEquals(false, VisionSupport.fromModalities(null, "text->text"))
        assertNull(VisionSupport.fromModalities(emptyList(), ""))
    }

    @Test fun geminiIsRecognisedByName() {
        assertEquals(Vision.YES, VisionSupport.byName("gemini-2.5-flash"))
        assertEquals(Vision.YES, VisionSupport.byName("google/gemini-2.0-flash-exp:free"))
        assertEquals(Vision.NO, VisionSupport.byName("gemini-embedding-001"))
        assertEquals(Vision.UNKNOWN, VisionSupport.byName("deepseek/deepseek-chat:free"))
    }

    @Test fun aProviderReportedAnswerBeatsTheNameGuess() {
        assertEquals(Vision.NO, VisionSupport.resolve("google/gemini-x", false))
        assertEquals(Vision.YES, VisionSupport.resolve("qwen/qwen2.5-vl-72b-instruct:free", true))
        assertEquals(Vision.YES, VisionSupport.resolve("gemini-2.5-pro", null))
        assertEquals(Vision.UNKNOWN, VisionSupport.resolve("llama-3.3-70b", null))
    }
}

class MultimodalContentTest {
    private fun parse(s: String) = LenientJson.parse(s).also { assertTrue(it.error.toString(), it.error == null && it.complete) }.value as Jv.Arr

    @Test fun picturesComeFirstThenText() {
        val a = parse(MultimodalContent.arrayJson("what is this?", listOf("image/jpeg" to "QUJD")))
        assertEquals(2, a.items.size)
        val img = a.items[0] as Jv.Obj
        assertEquals("image_url", img.str("type"))
        assertEquals("data:image/jpeg;base64,QUJD", img.obj("image_url")!!.str("url"))
        assertEquals("text", (a.items[1] as Jv.Obj).str("type"))
        assertEquals("what is this?", (a.items[1] as Jv.Obj).str("text"))
    }

    @Test fun textIsEscapedProperly() {
        val tricky = "quote \" backslash \\ newline \n tab \t bell \u0007 unicode ✓ emoji 😀"
        val a = parse(MultimodalContent.arrayJson(tricky, emptyList()))
        assertEquals(tricky, (a.items[0] as Jv.Obj).str("text"))
    }

    @Test fun invalidPartsAreSkippedNotInjected() {
        val evil = MultimodalContent.arrayJson("hi", listOf("image/png" to "AAA\"},{\"type\":\"x", "text/html<" to "AAAA", "image/png" to "AAAA"))
        val a = parse(evil)
        assertEquals(2, a.items.size)            // one valid picture + the text
    }

    @Test fun anEmptyMessageStillHasATextPart() {
        val a = parse(MultimodalContent.arrayJson("", emptyList()))
        assertEquals(1, a.items.size)
    }

    @Test fun severalPictures() {
        val a = parse(MultimodalContent.arrayJson("compare", listOf("image/jpeg" to "QQ==", "image/png" to "Qg==")))
        assertEquals(listOf("image_url", "image_url", "text"), a.items.map { (it as Jv.Obj).str("type") })
    }
}

class ImageContextPolicyTest {
    @Test fun newestPicturesAreKeptWithinTheBudget() {
        // oldest -> newest: 3, 0, 2, 4  with budget 6  => keep newest (4) and the one before (2); the oldest 3 would exceed
        assertEquals(setOf(2, 3), ImageContextPolicy.keep(listOf(3, 0, 2, 4), 6))
    }

    @Test fun nothingKeptWhenTheNewestAloneExceedsTheBudget() {
        assertEquals(emptySet<Int>(), ImageContextPolicy.keep(listOf(2, 5), 4))
    }

    @Test fun messagesWithoutPicturesAreIgnored() {
        assertEquals(emptySet<Int>(), ImageContextPolicy.keep(listOf(0, 0, 0)))
        assertEquals(setOf(1), ImageContextPolicy.keep(listOf(0, 1, 0)))
    }

    @Test fun notesMentionTheNames() {
        assertTrue(ImageContextPolicy.omittedNote(listOf("a.jpg", "b.jpg")).contains("2 earlier pictures"))
        assertTrue(ImageContextPolicy.unsupportedNote(1).contains("1 picture was"))
    }
}
