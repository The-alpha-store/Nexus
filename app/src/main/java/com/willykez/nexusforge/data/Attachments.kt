package com.willykez.nexusforge.data

import kotlinx.serialization.Serializable

/**
 * A picture attached to a message. The bytes live in app storage (see AttachmentStore); history keeps only this
 * reference, so chat files stay small. [path] is absolute and private to the app.
 */
@Serializable
data class ImageAttachment(
    val id: String,
    val name: String,
    val path: String,
    val mime: String = "image/jpeg",
    val width: Int = 0,
    val height: Int = 0,
    val bytes: Long = 0
)

/**
 * A non-picture attachment. kind "text": a code/text file whose content is copied to app storage ([path]) and placed in
 * the prompt when sent. kind "zip": an archive that was extracted into a sandbox project ([projectName]); [summary]
 * is the note (with the file layout) given to the model.
 */
@Serializable
data class FileAttachment(
    val id: String,
    val name: String,
    val kind: String,
    val path: String = "",
    val bytes: Long = 0,
    val lines: Int = 0,
    val language: String = "",
    val shortened: Boolean = false,
    val warnings: List<String> = emptyList(),
    val projectName: String = "",
    val fileCount: Int = 0,
    val summary: String = ""
)
