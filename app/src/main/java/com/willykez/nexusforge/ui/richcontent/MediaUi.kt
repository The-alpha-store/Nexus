package com.willykez.nexusforge.ui.richcontent

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import com.willykez.nexusforge.richcontent.GalleryModel
import com.willykez.nexusforge.richcontent.ImageItem
import com.willykez.nexusforge.richcontent.RcComponent
import com.willykez.nexusforge.richcontent.SafeUrl

/** Markdown `![alt](url)` and the `image` component. Only http(s) URLs are ever loaded. */
@Composable
fun ImageView(c: RcComponent) {
    ImageList(listOf(ImageItem(c.str("url"), c.str("alt"), c.str("caption"))))
}

@Composable
fun GalleryView(c: RcComponent) {
    val g = c.data as? GalleryModel ?: return InvalidView("gallery has no images", "gallery")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (g.title.isNotBlank()) Text(g.title, style = MaterialTheme.typography.labelLarge)
        ImageList(g.images)
    }
}

/** One image fills the width; several become a swipeable gallery. Tapping any image opens the zoomable viewer. */
@Composable
fun ImageList(images: List<ImageItem>, modifier: Modifier = Modifier) {
    val safe = remember(images) { images.mapNotNull { img -> SafeUrl.image(img.url)?.let { img.copy(url = it) } } }
    if (safe.isEmpty()) { InvalidView("the image address is not a safe http(s) URL", "image"); return }
    var viewer by remember { mutableStateOf<Int?>(null) }
    if (safe.size == 1) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Thumb(safe[0], Modifier.fillMaxWidth().aspectRatio(16f / 9f).testTag("image-0")) { viewer = 0 }
            Caption(safe[0])
        }
    } else {
        val itemWidth = (LocalConfiguration.current.screenWidthDp * 0.62f).dp
        Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            safe.forEachIndexed { i, img ->
                Column(Modifier.width(itemWidth), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Thumb(img, Modifier.fillMaxWidth().aspectRatio(4f / 3f).testTag("image-$i")) { viewer = i }
                    Caption(img)
                }
            }
        }
    }
    viewer?.let { ImageViewer(safe, it) { viewer = null } }
}

@Composable
private fun Caption(img: ImageItem) {
    val text = img.caption.ifBlank { img.alt }
    if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Thumb(img: ImageItem, modifier: Modifier, onClick: () -> Unit) {
    var state by remember(img.url) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        AsyncImage(model = img.url, contentDescription = img.alt.ifBlank { img.caption }, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), onState = { state = it })
        when (state) {
            is AsyncImagePainter.State.Loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            is AsyncImagePainter.State.Error -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
                Icon(Icons.Default.BrokenImage, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Image unavailable", style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
            }
            else -> {}
        }
    }
}

/** Full-screen swipeable viewer; pinch to zoom, drag to pan once zoomed. */
@Composable
fun ImageViewer(images: List<ImageItem>, start: Int, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pager = rememberPagerState(initialPage = start.coerceIn(0, images.lastIndex)) { images.size }
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("image-viewer")) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), userScrollEnabled = true) { page ->
                var scale by remember(page) { mutableFloatStateOf(1f) }
                var offset by remember(page) { mutableStateOf(Offset.Zero) }
                Box(
                    Modifier.fillMaxSize().pointerInput(page) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale > 1f) offset + pan else Offset.Zero
                        }
                    },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = images[page].url, contentDescription = images[page].alt, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
                    )
                }
            }
            val cap = images[pager.currentPage].let { it.caption.ifBlank { it.alt } }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(12.dp)) {
                if (cap.isNotBlank()) Text(cap, color = Color.White, style = MaterialTheme.typography.bodySmall)
                if (images.size > 1) Text("${pager.currentPage + 1} / ${images.size}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).testTag("image-viewer-close")) { Icon(Icons.Default.Close, "Close", tint = Color.White) }
        }
    }
}
