package com.willykez.nexusforge.attachments

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.willykez.nexusforge.data.FileAttachment
import com.willykez.nexusforge.data.ImageAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Turns a picture the user chose into a small, private, metadata-free JPEG that is safe to send to a model.
 *
 *  - decodes with a sample size first, so a 48 MP photo never has to fit in memory at full size;
 *  - applies the EXIF orientation, then drops ALL metadata (location, camera, time) by re-encoding;
 *  - scales the long edge to [ImageRules.MAX_EDGE] and steps the JPEG quality down until it fits the budget;
 *  - stores it in app-private storage; history keeps only the reference.
 */
class AttachmentStore(private val context: Context) {
    private val dir: File = File(context.filesDir, "attachments").apply { mkdirs() }

    suspend fun importImage(uri: Uri): Result<ImageAttachment> = withContext(Dispatchers.IO) { runCatching { import(uri) } }

    fun delete(a: ImageAttachment) {
        runCatching {
            val f = File(a.path).canonicalFile
            if (f.path.startsWith(dir.canonicalPath + File.separator)) f.delete()
        }
    }

    /** What the picker told us about a file, plus its first bytes for the text/binary decision. */
    class Source(val name: String, val size: Long, val mime: String?, val head: ByteArray?)

    suspend fun inspect(uri: Uri): Source = withContext(Dispatchers.IO) {
        var name: String? = null
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { name = c.getString(0); size = if (c.isNull(1)) -1L else c.getLong(1) }
        }
        val head = runCatching {
            context.contentResolver.openInputStream(uri)?.use { s ->
                val buf = ByteArray(FileRules.SNIFF_BYTES); var n = 0
                while (n < buf.size) { val r = s.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                buf.copyOf(n)
            }
        }.getOrNull()
        Source(FileRules.baseName(name ?: uri.lastPathSegment ?: "file"), size, context.contentResolver.getType(uri), head)
    }

    /** Copies a code/text file into app storage as clean UTF-8, so it can be put in the prompt later even if the source disappears. */
    suspend fun importText(uri: Uri, displayName: String): Result<FileAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { s ->
                val out = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024); var total = 0
                while (true) {
                    val n = s.read(buf); if (n < 0) break
                    total += n
                    if (total > FileRules.MAX_TEXT_BYTES) throw IllegalArgumentException("it is larger than ${ImageRules.describeBytes(FileRules.MAX_TEXT_BYTES.toLong())}; put big projects in a .zip")
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            } ?: throw IllegalArgumentException("couldn't open it")
            val decoded = FileRules.decode(bytes) ?: throw IllegalArgumentException("it doesn't look like a text file")
            val id = UUID.randomUUID().toString()
            val file = File(dir, "$id.txt")
            file.writeText(decoded.text, Charsets.UTF_8)
            FileAttachment(
                id = id, name = displayName, kind = "text", path = file.absolutePath, bytes = bytes.size.toLong(),
                lines = decoded.text.count { it == '\n' } + 1, language = FileRules.languageFor(displayName),
                shortened = decoded.text.length > FilePrompt.PER_FILE_CHARS, warnings = SecretScan.scan(displayName, decoded.text)
            )
        }
    }

    fun loadText(f: FileAttachment): String? = runCatching { File(f.path).readText(Charsets.UTF_8) }.getOrNull()

    fun delete(f: FileAttachment) {
        if (f.kind != "text" || f.path.isBlank()) return
        runCatching {
            val file = File(f.path).canonicalFile
            if (file.path.startsWith(dir.canonicalPath + File.separator)) file.delete()
        }
    }

    private fun import(uri: Uri): ImageAttachment {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)
        if (mime != null && !ImageRules.isAcceptedMime(mime)) throw IllegalArgumentException("that file type isn't a supported picture ($mime)")
        var displayName: String? = null
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { displayName = c.getString(0); size = if (c.isNull(1)) -1L else c.getLong(1) }
        }
        if (size > ImageRules.MAX_SOURCE_BYTES) throw IllegalArgumentException("that picture is too large (${ImageRules.describeBytes(size)})")

        val (decoded, rotatedAlready) = decodeScaled(uri)
        var bmp = decoded

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        if (!rotatedAlready) bmp = oriented(bmp, orientation)

        val (tw, th) = ImageRules.targetSize(bmp.width, bmp.height)
        if (tw != bmp.width || th != bmp.height) bmp = Bitmap.createScaledBitmap(bmp, tw, th, true)
        if (bmp.hasAlpha()) bmp = flattenOnWhite(bmp)   // JPEG has no transparency

        var bytes = encode(bmp)
        var shrink = 0
        while (bytes == null && shrink < 3) {            // still over budget at the lowest quality: reduce the pixels
            bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * 0.75f).toInt().coerceAtLeast(1), (bmp.height * 0.75f).toInt().coerceAtLeast(1), true)
            bytes = encode(bmp); shrink++
        }
        val data = bytes ?: throw IllegalArgumentException("couldn't make it small enough to send")

        val id = UUID.randomUUID().toString()
        val file = File(dir, "$id.jpg")
        file.writeBytes(data)
        val base = ImageRules.safeName(displayName).substringBeforeLast('.', ImageRules.safeName(displayName))
        return ImageAttachment(id = id, name = "$base.jpg", path = file.absolutePath, mime = "image/jpeg", width = bmp.width, height = bmp.height, bytes = data.size.toLong())
    }

    /**
     * Decodes at roughly [ImageRules.MAX_EDGE]. NOTE: BitmapFactory returns null when inJustDecodeBounds is set, so the
     * bounds pass must not be treated as "couldn't open" (that bug made every picture fail). If BitmapFactory can't
     * decode the file (e.g. HEIC on some devices) and the OS has ImageDecoder (API 28+), that is tried next.
     * Returns the bitmap and whether the rotation from EXIF has already been applied.
     */
    private fun decodeScaled(uri: Uri): Pair<Bitmap, Boolean> {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = resolver.openInputStream(uri) ?: throw IllegalArgumentException("Android didn't give the app access to that file; try picking it again")
        stream.use { BitmapFactory.decodeStream(it, null, bounds) }          // result is null by design; the size is in [bounds]
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            val opts = BitmapFactory.Options().apply { inSampleSize = ImageRules.sampleSize(bounds.outWidth, bounds.outHeight) }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (decoded != null) return decoded to false
        }
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            val bmp = runCatching {
                val source = android.graphics.ImageDecoder.createSource(resolver, uri)
                android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE   // software bitmaps can be re-compressed
                    val (w, h) = ImageRules.targetSize(info.size.width, info.size.height)
                    if (w > 0 && h > 0) decoder.setTargetSize(w, h)
                }
            }.getOrNull()
            if (bmp != null) return bmp to true       // ImageDecoder already applied the EXIF rotation
        }
        throw IllegalArgumentException("couldn't decode it as a picture")
    }

    /** JPEG bytes within the size budget, or null when even the lowest quality is too big. */
    private fun encode(bmp: Bitmap): ByteArray? {
        var q: Int? = ImageRules.nextQuality(null)
        while (q != null) {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, q, out)
            if (ImageRules.fitsBudget(out.size())) return out.toByteArray()
            q = ImageRules.nextQuality(q)
        }
        return null
    }

    private fun flattenOnWhite(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(src, 0f, 0f, null) }
        return out
    }

    private fun oriented(src: Bitmap, orientation: Int): Bitmap {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            else -> return src
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }
}
