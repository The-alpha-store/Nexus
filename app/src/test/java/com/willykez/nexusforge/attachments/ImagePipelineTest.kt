package com.willykez.nexusforge.attachments

import com.willykez.nexusforge.data.ChatMessage
import com.willykez.nexusforge.data.ChatRequest
import com.willykez.nexusforge.data.ImageAttachment
import com.willykez.nexusforge.data.ProviderCompat
import com.willykez.nexusforge.data.RequestEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** JVM tests of the wire format and the context policy (these need kotlinx.serialization, so they run in Gradle). */
class ImagePipelineTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    private fun picture(name: String, bytes: ByteArray = byteArrayOf(1, 2, 3, 4)): ImageAttachment {
        val f = File.createTempFile("pic", ".jpg").apply { writeBytes(bytes); deleteOnExit() }
        return ImageAttachment(id = name, name = name, path = f.absolutePath, mime = "image/jpeg", bytes = bytes.size.toLong())
    }

    private fun messagesOf(body: String): JsonArray = json.parseToJsonElement(body).jsonObject["messages"]!!.jsonArray

    @Test fun requestsWithoutPicturesAreUnchanged() {
        val req = ChatRequest("m", listOf(ChatMessage("user", "hi")))
        assertEquals(json.encodeToString(ChatRequest.serializer(), req), RequestEncoder.encode(json, req))
    }

    @Test fun aPictureBecomesAnImageUrlPartAndTheInternalFieldIsRemoved() {
        val req = ChatRequest("m", listOf(ChatMessage("system", "sys"), ChatMessage("user", "what is this?", images = listOf(picture("a.jpg")))))
        val body = RequestEncoder.encode(json, req)
        assertFalse("images key leaked to the provider", body.contains("\"images\""))
        val user = messagesOf(body)[1].jsonObject
        val parts = user["content"]!!.jsonArray
        assertEquals("image_url", parts[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("data:image/jpeg;base64,AQIDBA==", parts[0].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        assertEquals("what is this?", parts[1].jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals("sys", messagesOf(body)[0].jsonObject["content"]!!.jsonPrimitive.content)   // other messages untouched
    }

    @Test fun aMissingFileDegradesToATextNoteInsteadOfFailingTheRequest() {
        val gone = picture("gone.jpg").also { File(it.path).delete() }
        val body = RequestEncoder.encode(json, ChatRequest("m", listOf(ChatMessage("user", "look", images = listOf(gone)))))
        val parts = messagesOf(body)[0].jsonObject["content"]!!.jsonArray
        assertEquals(1, parts.size)
        assertTrue(parts[0].jsonObject["text"]!!.jsonPrimitive.content.contains(RequestEncoder.MISSING_NOTE))
    }

    @Test fun conversationsWithPicturesSurviveSerialization() {
        val m = ChatMessage("user", "x", images = listOf(picture("a.jpg")))
        val back = json.decodeFromString(ChatMessage.serializer(), json.encodeToString(ChatMessage.serializer(), m))
        assertEquals(m, back)
    }

    @Test fun oldHistoryWithoutTheFieldStillLoads() {
        val m = json.decodeFromString(ChatMessage.serializer(), """{"role":"user","content":"hi"}""")
        assertNull(m.images)
    }

    @Test fun aModelWithoutVisionGetsANoteAndNoPictures() {
        val msgs = listOf(ChatMessage("system", "s"), ChatMessage("user", "see this", images = listOf(picture("a.jpg"))))
        val out = ProviderCompat.applyImagePolicy(msgs, supportsImages = false)
        assertNull(out[1].images)
        assertTrue(out[1].content!!.contains("cannot view images"))
    }

    @Test fun onlyRecentPicturesAreResent() {
        val msgs = listOf(
            ChatMessage("user", "old", images = List(3) { picture("o$it.jpg") }),
            ChatMessage("assistant", "ok"),
            ChatMessage("user", "newer", images = List(4) { picture("n$it.jpg") })
        )
        val out = ProviderCompat.applyImagePolicy(msgs, supportsImages = true)
        assertNull(out[0].images)
        assertTrue(out[0].content!!.contains("earlier pictures not resent"))
        assertEquals(4, out[2].images!!.size)
    }

    @Test fun anImageOnlyMessageStillProducesAValidRequest() {
        val body = RequestEncoder.encode(json, ChatRequest("m", listOf(ChatMessage("user", "", images = listOf(picture("a.jpg"))))))
        assertEquals(2, messagesOf(body)[0].jsonObject["content"]!!.jsonArray.size)   // picture + (empty) text part
    }
}
