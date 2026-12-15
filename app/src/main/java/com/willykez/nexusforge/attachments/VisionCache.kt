package com.willykez.nexusforge.attachments

import java.util.concurrent.ConcurrentHashMap

/**
 * What providers have told us about image input, per base URL + model. Filled from OpenRouter's /models list;
 * read when attaching a picture and when a request is built. Process-wide and in memory: it is only a cache of a
 * cheap lookup, so nothing needs persisting.
 */
object VisionCache {
    private val reported = ConcurrentHashMap<String, Boolean>()

    fun key(baseUrl: String, model: String) = baseUrl.trim().trimEnd('/').lowercase() + "|" + model.trim().lowercase()

    fun report(baseUrl: String, model: String, acceptsImages: Boolean) { reported[key(baseUrl, model)] = acceptsImages }

    fun reported(baseUrl: String, model: String): Boolean? = reported[key(baseUrl, model)]

    fun vision(baseUrl: String, model: String): Vision = VisionSupport.resolve(model, reported(baseUrl, model))

    /** Only an explicit NO blocks images; UNKNOWN lets the request try. */
    fun allowsImages(baseUrl: String, model: String): Boolean = vision(baseUrl, model) != Vision.NO

    fun isOpenRouter(baseUrl: String) = "openrouter.ai" in baseUrl.lowercase()

    fun clear() = reported.clear()
}
