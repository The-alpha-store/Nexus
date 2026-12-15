package com.willykez.nexusforge

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.willykez.nexusforge.data.ImageAttachment
import com.willykez.nexusforge.ui.components.PendingImageStrip
import com.willykez.nexusforge.ui.components.SentImageStrip
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class AttachmentUiTest {
    @get:Rule val rule = createComposeRule()

    private fun picture(id: String): ImageAttachment {
        val f = File.createTempFile("pic-$id", ".jpg")
        FileOutputStream(f).use { out -> Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.compress(Bitmap.CompressFormat.JPEG, 80, out) }
        return ImageAttachment(id = id, name = "$id.jpg", path = f.absolutePath, width = 40, height = 30, bytes = f.length())
    }

    @Test fun pendingPicturesCanBeRemoved() {
        val removed = mutableListOf<String>()
        val pics = listOf(picture("a"), picture("b"))
        rule.setContent { MaterialTheme { Column { PendingImageStrip(pics, onRemove = { removed += it }) } } }
        rule.onNodeWithTag("pending-images").assertIsDisplayed()
        rule.onNodeWithTag("remove-image-b").performClick()
        assertEquals(listOf("b"), removed)
    }

    @Test fun sentPictureOpensTheViewer() {
        rule.setContent { MaterialTheme { Column { SentImageStrip(listOf(picture("a"))) } } }
        rule.onNodeWithTag("sent-image-0").assertIsDisplayed().performClick()
        rule.onNodeWithTag("image-viewer").assertIsDisplayed()
        rule.onNodeWithTag("image-viewer-close").performClick()
    }

    @Test fun severalSentPicturesAreEachTappable() {
        rule.setContent { MaterialTheme { Column { SentImageStrip(listOf(picture("a"), picture("b"), picture("c"))) } } }
        rule.onNodeWithTag("sent-image-2").assertIsDisplayed().performClick()
        rule.onNodeWithTag("image-viewer").assertIsDisplayed()
    }
}

class FileChipUiTest {
    @get:Rule val rule = createComposeRule()

    private val kt = com.willykez.nexusforge.data.FileAttachment(id = "k", name = "Main.kt", kind = "text", path = "/x", bytes = 2048, lines = 80, language = "kotlin")
    private val risky = kt.copy(id = "r", name = "keystore.properties", warnings = listOf("a hard-coded storepassword value"))
    private val zip = com.willykez.nexusforge.data.FileAttachment(id = "z", name = "app.zip", kind = "zip", projectName = "app", fileCount = 42)

    @Test fun pendingFilesShowDetailsAndCanBeRemoved() {
        val removed = mutableListOf<String>()
        rule.setContent { MaterialTheme { Column { com.willykez.nexusforge.ui.components.PendingFileStrip(listOf(kt, zip), onRemove = { removed += it }) } } }
        rule.onNodeWithTag("file-chip-k").assertIsDisplayed()
        rule.onNodeWithTag("file-chip-k").assertTextContains("80 lines", substring = true)
        rule.onNodeWithTag("file-chip-z").assertTextContains("42 files", substring = true)
        rule.onNodeWithTag("remove-file-k").performClick()
        assertEquals(listOf("k"), removed)
    }

    @Test fun aFileThatLooksLikeItHoldsSecretsShowsAWarning() {
        rule.setContent { MaterialTheme { Column { com.willykez.nexusforge.ui.components.PendingFileStrip(listOf(risky), onRemove = {}) } } }
        rule.onNodeWithTag("file-warning-r").assertIsDisplayed()
    }

    @Test fun sentFilesAreShownWithoutARemoveButton() {
        rule.setContent { MaterialTheme { Column { com.willykez.nexusforge.ui.components.SentFileChips(listOf(kt)) } } }
        rule.onNodeWithTag("file-chip-k").assertIsDisplayed()
        rule.onAllNodesWithTag("remove-file-k").assertCountEquals(0)
    }
}
