package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import com.example.model.RecordingItem
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RecordingThumbnailExtractor {
  suspend fun getOrExtractThumbnailPath(
    context: Context,
    recording: RecordingItem,
  ): String? =
    withContext(Dispatchers.IO) {
      val thumbDir = File(context.cacheDir, "rec_thumbs").apply { mkdirs() }
      val thumbFile = File(thumbDir, "${recording.id}.jpg")
      if (thumbFile.exists() && thumbFile.length() > 0L) {
        return@withContext thumbFile.absolutePath
      }
      val videoFile = File(recording.filePath)
      if (!videoFile.exists() || videoFile.length() <= 0L) {
        return@withContext null
      }

      val retriever = MediaMetadataRetriever()
      var rawBitmap: Bitmap? = null
      var scaledBitmap: Bitmap? = null
      try {
        retriever.setDataSource(videoFile.absolutePath)
        val probeTimesUs = listOf(3_000_000L, 1_000_000L, 0L)
        for (timeUs in probeTimesUs) {
          rawBitmap =
            runCatching {
              retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }.getOrNull()
          if (rawBitmap != null) break
        }
        val sourceBitmap = rawBitmap ?: return@withContext null

        val maxWidth = 480
        val outBitmap =
          if (sourceBitmap.width > maxWidth && sourceBitmap.height > 0) {
            val targetH = ((sourceBitmap.height.toFloat() / sourceBitmap.width.toFloat()) * maxWidth)
              .toInt()
              .coerceAtLeast(1)
            scaledBitmap = Bitmap.createScaledBitmap(sourceBitmap, maxWidth, targetH, true)
            scaledBitmap!!
          } else {
            sourceBitmap
          }

        FileOutputStream(thumbFile).use { fos ->
          outBitmap.compress(Bitmap.CompressFormat.JPEG, 82, fos)
          fos.flush()
        }
        thumbFile.takeIf { it.exists() && it.length() > 0L }?.absolutePath
      } catch (t: Throwable) {
        AppLogger.logError("RecordingThumbnailExtractor", t)
        null
      } finally {
        runCatching { retriever.release() }
        if (scaledBitmap != null && scaledBitmap !== rawBitmap) {
          runCatching { scaledBitmap.recycle() }
        }
        runCatching { rawBitmap?.recycle() }
      }
    }
}
