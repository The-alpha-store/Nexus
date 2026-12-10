package com.willykez.nexusforge.data.workspace

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import java.io.File

/**
 * "All files access" (MANAGE_EXTERNAL_STORAGE). When the user grants it, a folder they picked with the system
 * chooser is opened as a plain directory instead of through the Storage Access Framework: no per-file provider
 * round trips, no ".bin" suffix surprises, symlinks and hidden files behave normally, and listing is much faster.
 * Without the permission everything keeps working through the chooser exactly as before.
 */
object FullAccess {

    fun isGranted(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    /** The real directory behind a picked tree URI, or null when it can't (or shouldn't) be opened directly. */
    fun directFolder(treeUri: Uri): File? {
        if (!isGranted()) return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val volume = docId.substringBefore(':')
        val relative = docId.substringAfter(':', "")
        val base = if (volume.equals("primary", ignoreCase = true)) Environment.getExternalStorageDirectory() else File("/storage/$volume")
        val dir = if (relative.isEmpty()) base else File(base, relative)
        return dir.takeIf { it.isDirectory && it.canRead() && it.canWrite() }
    }

    /** The system screen where the user flips the switch for this app. */
    fun settingsIntent(context: Context): Intent {
        val pkg = Uri.parse("package:${context.packageName}")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
    }
}
