package com.willykez.nexusforge.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.willykez.nexusforge.attachments.ImageRules
import com.willykez.nexusforge.data.FileAttachment
import com.willykez.nexusforge.data.ImageAttachment
import com.willykez.nexusforge.richcontent.ImageItem
import com.willykez.nexusforge.ui.richcontent.ImageViewer
import java.io.File

private fun ImageAttachment.asViewerItem() = ImageItem(Uri.fromFile(File(path)).toString(), name, "")

/** Thumbnails of the pictures waiting to be sent, each with a remove button. Sits above the composer. */
@Composable
fun PendingImageStrip(images: List<ImageAttachment>, onRemove: (String) -> Unit, modifier: Modifier = Modifier) {
    var viewer by remember { mutableStateOf<Int?>(null) }
    Row(modifier.padding(start = 4.dp, bottom = 8.dp).horizontalScroll(rememberScrollState()).testTag("pending-images"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        images.forEachIndexed { i, img ->
            Box(Modifier.size(64.dp)) {
                AsyncImage(
                    model = File(img.path), contentDescription = img.name, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { viewer = i }
                )
                Box(
                    Modifier.align(Alignment.TopEnd).padding(2.dp).size(22.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f))
                        .clickable { onRemove(img.id) }.testTag("remove-image-${img.id}"),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Close, "Remove ${img.name}", tint = Color.White, modifier = Modifier.size(14.dp)) }
            }
        }
    }
    viewer?.let { ImageViewer(images.map { it.asViewerItem() }, it) { viewer = null } }
}

/** The pictures of a sent message, inside its bubble. A single picture is shown larger; tap opens the zoomable viewer. */
@Composable
fun SentImageStrip(images: List<ImageAttachment>, modifier: Modifier = Modifier) {
    if (images.isEmpty()) return
    var viewer by remember { mutableStateOf<Int?>(null) }
    if (images.size == 1) {
        val a = images[0]
        val ratio = if (a.width > 0 && a.height > 0) (a.width.toFloat() / a.height).coerceIn(0.6f, 1.8f) else 4f / 3f
        AsyncImage(
            model = File(a.path), contentDescription = a.name, contentScale = ContentScale.Crop,
            modifier = modifier.widthIn(max = 240.dp).aspectRatio(ratio).clip(RoundedCornerShape(12.dp)).clickable { viewer = 0 }.testTag("sent-image-0")
        )
    } else {
        Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            images.forEachIndexed { i, a ->
                AsyncImage(
                    model = File(a.path), contentDescription = a.name, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(96.dp).clip(RoundedCornerShape(10.dp)).clickable { viewer = i }.testTag("sent-image-$i")
                )
            }
        }
    }
    viewer?.let { ImageViewer(images.map { it.asViewerItem() }, it) { viewer = null } }
}

private fun fileDetail(f: FileAttachment): String = when (f.kind) {
    "zip" -> "${f.fileCount} files · opened as project"
    else -> buildString {
        append("${f.lines} line${if (f.lines == 1) "" else "s"} · ${ImageRules.describeBytes(f.bytes)}")
        if (f.shortened) append(" · will be shortened")
    }
}

@Composable
private fun FileChip(f: FileAttachment, onRemove: (() -> Unit)?) {
    val warn = f.warnings.isNotEmpty()
    val tint = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (warn) MaterialTheme.colorScheme.error.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier.widthIn(max = 240.dp).testTag("file-chip-${f.id}")
    ) {
        Row(Modifier.padding(start = 10.dp, end = if (onRemove != null) 4.dp else 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (f.kind == "zip") Icons.Default.FolderZip else if (warn) Icons.Default.Warning else Icons.Default.Description, null, tint = tint, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(f.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(fileDetail(f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (warn) Text("May contain ${f.warnings.first()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("file-warning-${f.id}"))
            }
            if (onRemove != null) {
                Box(Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onRemove).testTag("remove-file-${f.id}"), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Close, "Remove ${f.name}", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** Files waiting to be sent: name, size, a warning if they look like they hold secrets, and a remove button. */
@Composable
fun PendingFileStrip(files: List<FileAttachment>, onRemove: (String) -> Unit, modifier: Modifier = Modifier) {
    if (files.isEmpty()) return
    Row(modifier.padding(start = 4.dp, bottom = 8.dp).horizontalScroll(rememberScrollState()).testTag("pending-files"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        files.forEach { f -> FileChip(f) { onRemove(f.id) } }
    }
}

/** The files of a sent message, as chips inside its bubble. */
@Composable
fun SentFileChips(files: List<FileAttachment>, modifier: Modifier = Modifier) {
    if (files.isEmpty()) return
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        files.forEach { f -> FileChip(f, null) }
    }
}
