package com.willykez.nexusforge.attachments

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Limits and arithmetic for pictures attached to a message. Pure, so it is unit-tested without Android. */
object ImageRules {
    /** Long edge sent to the model. Larger pictures cost more tokens and are downscaled by providers anyway. */
    const val MAX_EDGE = 1568
    /** Per message. */
    const val MAX_IMAGES = 4
    /** Compressed size budget per picture. */
    const val MAX_BYTES = 1_800_000
    /** Refuse to even decode sources above this (a 100 MB TIFF would exhaust memory). */
    const val MAX_SOURCE_BYTES = 40L * 1024 * 1024
    /** JPEG qualities tried in order until the result fits [MAX_BYTES]. */
    val QUALITIES = listOf(85, 75, 65, 55, 45)

    private val ACCEPTED = setOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif", "image/gif", "image/bmp")

    fun isAcceptedMime(mime: String?): Boolean = mime?.lowercase()?.substringBefore(';')?.trim() in ACCEPTED

    /** BitmapFactory.inSampleSize: the biggest power of two that still leaves the long edge >= [maxEdge]. */
    fun sampleSize(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Int {
        var s = 1
        while (max(width, height) / (s * 2) >= maxEdge) s *= 2
        return s
    }

    /** Final pixel size: unchanged when already small, otherwise scaled so the long edge is [maxEdge]. */
    fun targetSize(width: Int, height: Int, maxEdge: Int = MAX_EDGE): Pair<Int, Int> {
        val longEdge = max(width, height)
        if (longEdge <= maxEdge || width <= 0 || height <= 0) return width to height
        val k = maxEdge.toFloat() / longEdge
        return max(1, (width * k).roundToInt()) to max(1, (height * k).roundToInt())
    }

    /** Next quality to try, or null when even the lowest was too big. */
    fun nextQuality(current: Int?): Int? {
        if (current == null) return QUALITIES.first()
        val i = QUALITIES.indexOf(current)
        return QUALITIES.getOrNull(i + 1)
    }

    fun fitsBudget(bytes: Int) = bytes <= MAX_BYTES

    /** A file name safe to show and to store: no path parts, no control characters, bounded length. */
    fun safeName(raw: String?): String {
        val base = (raw ?: "").substringAfterLast('/').substringAfterLast('\\')
            .filter { it.code >= 32 && it !in "<>:\"|?*" }.trim().take(60)
        return base.ifEmpty { "image" }
    }

    /** How many more pictures can be added to a message that already holds [have]. */
    fun room(have: Int): Int = (MAX_IMAGES - have).coerceAtLeast(0)

    fun describeBytes(b: Long): String = when {
        b < 1024 -> "$b B"
        b < 1024 * 1024 -> "${min(b / 1024, 9999)} KB"
        else -> "%.1f MB".format(b / 1024.0 / 1024.0)
    }
}

enum class Vision { YES, NO, UNKNOWN }

/**
 * Can this model look at pictures?
 *  - OpenRouter says so itself: its /models list carries `architecture.input_modalities` (or `modality`).
 *  - Gemini models are multimodal; recognised by name.
 *  - Anything else is UNKNOWN: we let the request try rather than block a model that might accept images.
 */
object VisionSupport {
    /** `input_modalities` / `modality` as reported by a provider; null when it says nothing. */
    fun fromModalities(inputModalities: List<String>?, modality: String?): Boolean? {
        if (!inputModalities.isNullOrEmpty()) return inputModalities.any { it.equals("image", ignoreCase = true) }
        val left = modality?.substringBefore("->")?.lowercase() ?: return null
        return if (left.isBlank()) null else left.contains("image")
    }

    fun byName(modelId: String): Vision {
        val id = modelId.lowercase()
        return when {
            "embedding" in id || "embed-" in id -> Vision.NO
            "gemini" in id -> Vision.YES
            else -> Vision.UNKNOWN
        }
    }

    /** A provider-reported answer wins over the name heuristic. */
    fun resolve(modelId: String, reported: Boolean?): Vision = when (reported) { true -> Vision.YES; false -> Vision.NO; null -> byName(modelId) }
}

/** Builds the OpenAI-style multimodal `content` array. Pure string building, so it can be tested and reused. */
object MultimodalContent {
    private val MIME_OK = Regex("^[a-z0-9]+/[a-z0-9.+-]+$")
    private val B64_OK = Regex("^[A-Za-z0-9+/=]+$")

    /** [images] = (mime, base64). Pictures come first, then the text, which works across providers. Invalid parts are skipped. */
    fun arrayJson(text: String, images: List<Pair<String, String>>): String {
        val parts = ArrayList<String>()
        for ((mime, b64) in images) {
            if (!MIME_OK.matches(mime) || !B64_OK.matches(b64)) continue
            parts += """{"type":"image_url","image_url":{"url":"data:$mime;base64,$b64"}}"""
        }
        if (text.isNotEmpty() || parts.isEmpty()) parts += """{"type":"text","text":${quote(text)}}"""
        return parts.joinToString(",", "[", "]")
    }

    fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when {
            c == '"' -> sb.append("\\\"")
            c == '\\' -> sb.append("\\\\")
            c == '\n' -> sb.append("\\n")
            c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t")
            c.code < 32 -> sb.append("\\u%04x".format(c.code))
            else -> sb.append(c)
        }
        return sb.append('"').toString()
    }
}

/** Which messages keep their pictures in the request. Pictures are expensive, so only the most recent ones are resent. */
object ImageContextPolicy {
    const val MAX_IMAGES_IN_CONTEXT = 6

    /** [counts] = pictures per message, oldest first. Returns the message indices whose pictures are kept (newest first, within budget). */
    fun keep(counts: List<Int>, budget: Int = MAX_IMAGES_IN_CONTEXT): Set<Int> {
        var left = budget
        val keep = HashSet<Int>()
        for (i in counts.indices.reversed()) {
            val n = counts[i]
            if (n <= 0) continue
            if (n > left) break
            keep += i; left -= n
        }
        return keep
    }

    fun omittedNote(names: List<String>): String =
        "[${names.size} earlier picture${if (names.size == 1) "" else "s"} not resent to save context: ${names.take(4).joinToString(", ")}]"

    fun unsupportedNote(count: Int): String =
        "[$count picture${if (count == 1) " was" else "s were"} attached, but the selected model cannot view images. Say so briefly if the picture matters, and suggest switching to a vision-capable model.]"
}
