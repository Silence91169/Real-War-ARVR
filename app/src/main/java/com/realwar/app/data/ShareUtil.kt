package com.realwar.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object ShareUtil {
    fun shareFile(context: Context, file: File, mime: String, title: String = "Share Real War file") {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun copyAssetToCache(context: Context, assetPath: String, name: String): File? = try {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val out = File(dir, name)
        context.assets.open(assetPath).use { input -> out.outputStream().use { output -> input.copyTo(output) } }
        out
    } catch (_: Exception) { null }
}
