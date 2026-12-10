package com.example.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

object MediaExportHelper {
    const val PKG_WHATSAPP = "com.whatsapp"
    const val PKG_INSTAGRAM = "com.instagram.android"
    const val PKG_YOUTUBE = "com.google.android.youtube"

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun decodeBitmapForAi(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sampleSize = 1
            while (maxDim / sampleSize > 1024) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }.getOrNull()
    }

    suspend fun encodeImageBase64(context: Context, uri: Uri): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            val bitmap = decodeBitmapForAi(context, uri) ?: return@withContext null
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
            val encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            encoded to "image/jpeg"
        }

    fun createCameraCaptureUri(context: Context): Uri {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val file = File(dir, "ref_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    suspend fun saveVideoToGallery(
        context: Context,
        videoUrl: String,
        title: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = title
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(36)
                .ifBlank { "clipforge_video" }
            val fileName = "${safeName}_${System.currentTimeMillis()}.mp4"

            val request = Request.Builder().url(videoUrl).build()
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Failed to download MP4 (HTTP ${response.code})")
                }
                val body = response.body ?: error("Empty video download body")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(
                            MediaStore.Video.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_MOVIES}/ClipForgeAI"
                        )
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Could not create MediaStore entry")

                    resolver.openOutputStream(uri)?.use { out ->
                        body.byteStream().copyTo(out)
                    } ?: error("Could not open MediaStore output stream")

                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    "Saved to Movies/ClipForgeAI/$fileName"
                } else {
                    val moviesDir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_MOVIES),
                        "ClipForgeAI"
                    ).apply { mkdirs() }
                    val outFile = File(moviesDir, fileName)
                    FileOutputStream(outFile).use { out ->
                        body.byteStream().copyTo(out)
                    }
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(outFile.absolutePath),
                        arrayOf("video/mp4"),
                        null
                    )
                    "Saved to ${outFile.name}"
                }
            }
        }
    }

    suspend fun shareVideoToApp(
        context: Context,
        videoUrl: String,
        prompt: String,
        targetPackage: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sharedDir = File(context.cacheDir, "shared_videos").apply { mkdirs() }
            val outFile = File(sharedDir, "clipforge_share_${System.currentTimeMillis()}.mp4")
            val request = Request.Builder().url(videoUrl).build()
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Unable to fetch video for sharing (HTTP ${response.code})")
                }
                val body = response.body ?: error("Empty video stream")
                FileOutputStream(outFile).use { out ->
                    body.byteStream().copyTo(out)
                }
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )

            withContext(Dispatchers.Main) {
                val baseIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    putExtra(Intent.EXTRA_TEXT, "Created with ClipForge AI: ${prompt.take(140)}")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                val isTargetInstalled = targetPackage != null && runCatching {
                    context.packageManager.getPackageInfo(
                        targetPackage,
                        PackageManager.PackageInfoFlags.of(0)
                    )
                }.isSuccess

                if (isTargetInstalled && targetPackage != null) {
                    baseIntent.setPackage(targetPackage)
                    baseIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(baseIntent)
                } else {
                    val chooser = Intent.createChooser(baseIntent, "Share AI Video").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                }
            }
        }
    }
}
