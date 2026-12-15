package com.willykez.nexusforge.data

import com.willykez.nexusforge.attachments.MultimodalContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.Base64

/**
 * Turns a ChatRequest into the JSON body sent to the provider. Requests without pictures take the unchanged
 * path. For a message with pictures, `content` becomes the OpenAI-style array
 * ([{image_url data:…}, {text}]), which Gemini's OpenAI endpoint and OpenRouter both accept, and the internal
 * `images` field is removed so providers never see it. Reads picture files, so call it off the main thread.
 */
object RequestEncoder {
    const val MISSING_NOTE = "[a picture attached here is no longer available on this device]"

    fun encode(json: Json, request: ChatRequest): String {
        if (request.messages.none { !it.images.isNullOrEmpty() }) return json.encodeToString(ChatRequest.serializer(), request)
        val root = json.encodeToJsonElement(ChatRequest.serializer(), request).jsonObject
        val encoded = root["messages"] as JsonArray
        val messages = encoded.mapIndexed { i, el ->
            val obj = el.jsonObject.toMutableMap()
            obj.remove("images")
            val imgs = request.messages[i].images
            if (!imgs.isNullOrEmpty()) {
                val parts = imgs.mapNotNull { a ->
                    runCatching { File(a.path).readBytes() }.getOrNull()?.let { bytes -> a.mime to Base64.getEncoder().encodeToString(bytes) }
                }
                var text = request.messages[i].content.orEmpty()
                if (parts.size < imgs.size) text = (text + "\n" + MISSING_NOTE).trim()
                obj["content"] = json.parseToJsonElement(MultimodalContent.arrayJson(text, parts))
            }
            JsonObject(obj)
        }
        return json.encodeToString(JsonObject.serializer(), JsonObject(root + ("messages" to JsonArray(messages))))
    }
}
