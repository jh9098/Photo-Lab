package com.photolab.personal.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// Result of one finished compression: the NEW file saved under Movies/PhotoLabCompressed/.
data class CompressOutcome(
    val outputUri: String,
    val displayName: String,
    val relativePath: String,
    val compressedBytes: Long,
    val codecMime: String
) {
    val codecLabel: String
        get() = when (codecMime) {
            VIDEO_MIME_HEVC -> "H.265"
            VIDEO_MIME_H264 -> "H.264 (폴백)"
            else -> codecMime
        }
}

// DEV16: completely offline video compression with Media3 Transformer (no INTERNET permission).
// The source video is ONLY READ. The result is transcoded into an app cache file with hardware H.265/HEVC
// (falling back to H.264 when HEVC is unavailable) and then inserted into MediaStore as a NEW pending file
// under Movies/PhotoLabCompressed/ — the original file is never overwritten or modified here.
// Moving the original to the trash stays a separate, user-confirmed OS trash request in MainActivity.
// Media3 Transformer is marked @UnstableApi; this class is the single place that touches it.
@androidx.annotation.OptIn(UnstableApi::class)
class VideoCompressor(private val context: Context) {

    // Reads resolution, rotation, duration and bitrate of a video (content:// URI from MediaStore).
    fun probe(uri: Uri): VideoMeta? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            if (width <= 0 || height <= 0) return@runCatching null
            VideoMeta(
                width = width,
                height = height,
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                rotationDegrees = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0,
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            )
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    // Transcodes `uri` with the preset and saves the result as a new file in Movies/PhotoLabCompressed/.
    // Progress callbacks (0..100) are delivered on the main thread. Cancelling the coroutine cancels the
    // Transformer export and deletes the temporary cache file; nothing is saved to MediaStore.
    suspend fun compress(
        uri: Uri,
        originalName: String,
        preset: VideoCompressPreset,
        onProgress: (Int) -> Unit
    ): CompressOutcome {
        val meta = withContext(Dispatchers.IO) { probe(uri) }
            ?: throw IllegalStateException("동영상 정보를 읽을 수 없습니다")
        val scale = VideoCompressCore.scaleFactor(meta, preset)
        val outputName = VideoCompressCore.outputFileName(originalName, preset)
        val tempFile = File(context.cacheDir, "compress_${System.nanoTime()}.mp4")
        try {
            var usedCodec = VIDEO_MIME_HEVC
            try {
                runTransformation(uri, tempFile, preset, scale, usedCodec, onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // HEVC/HEVC 인코더가 없거나 이 기기에서 실패하면 H.264로 한 번 더 시도한다.
                runCatching { tempFile.delete() }
                usedCodec = VIDEO_MIME_H264
                runTransformation(uri, tempFile, preset, scale, usedCodec, onProgress)
            }
            if (!tempFile.exists() || tempFile.length() <= 0L) {
                throw IllegalStateException("압축 파일이 만들어지지 않았습니다")
            }
            return withContext(Dispatchers.IO) { saveToMediaStore(tempFile, outputName, usedCodec) }
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private suspend fun runTransformation(
        uri: Uri,
        outputFile: File,
        preset: VideoCompressPreset,
        scale: Float,
        videoMime: String,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.Main.immediate) {
        coroutineScope {
            val done = CompletableDeferred<Unit>()
            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder()
                        .setBitrate(preset.bitrateTarget)
                        .build()
                )
                .build()
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(videoMime)
                .setAudioMimeType(VIDEO_MIME_AUDIO_AAC)
                .setEncoderFactory(encoderFactory)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (!done.isCompleted) done.complete(Unit)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (!done.isCompleted) done.completeExceptionally(exportException)
                    }
                })
                .build()
            val videoEffects: List<Effect> = if (scale < 1f) {
                listOf(ScaleAndRotateTransformation.Builder().setScale(scale, scale).setRotationDegrees(0f).build())
            } else {
                emptyList()
            }
            val edited = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            val poller = launch {
                val holder = ProgressHolder()
                while (isActive) {
                    delay(PROGRESS_POLL_MS)
                    if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(holder.progress.coerceIn(0, 100))
                    }
                }
            }
            try {
                transformer.start(edited, outputFile.absolutePath)
                done.await()
            } catch (e: CancellationException) {
                runCatching { transformer.cancel() }
                throw e
            } finally {
                poller.cancel()
            }
        }
    }

    // Copies the finished cache file into MediaStore as a NEW pending video and publishes it.
    private fun saveToMediaStore(temp: File, displayName: String, codecMime: String): CompressOutcome {
        val resolver = context.contentResolver
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, COMPRESS_OUTPUT_MIME_TYPE)
            put(MediaStore.Video.Media.RELATIVE_PATH, COMPRESS_OUTPUT_RELATIVE_PATH)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("압축본을 저장할 위치를 만들 수 없습니다")
        try {
            val stream = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("압축본 저장 스트림을 열 수 없습니다")
            stream.use { out -> temp.inputStream().use { input -> input.copyTo(out) } }
            val published = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            resolver.update(uri, published, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        var savedName = displayName
        var savedBytes = temp.length()
        runCatching {
            resolver.query(
                uri,
                arrayOf(MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    if (!cursor.isNull(0)) cursor.getString(0)?.takeIf { it.isNotBlank() }?.let { savedName = it }
                    if (!cursor.isNull(1)) cursor.getLong(1).takeIf { it > 0L }?.let { savedBytes = it }
                }
            }
        }
        return CompressOutcome(
            outputUri = uri.toString(),
            displayName = savedName,
            relativePath = COMPRESS_OUTPUT_RELATIVE_PATH,
            compressedBytes = savedBytes,
            codecMime = codecMime
        )
    }

    companion object {
        const val PROGRESS_POLL_MS = 250L

        // Plain Korean guidance for a failed run (ExportException codes are stable Media3 constants).
        fun describeError(error: Throwable): String = when (error) {
            is ExportException -> when (error.errorCode) {
                ExportException.ERROR_CODE_IO_NO_PERMISSION -> "원본 동영상을 읽을 권한이 없습니다"
                ExportException.ERROR_CODE_IO_FILE_NOT_FOUND -> "원본 동영상을 찾을 수 없습니다"
                ExportException.ERROR_CODE_DECODER_INIT_FAILED,
                ExportException.ERROR_CODE_DECODING_FAILED,
                ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "이 동영상 형식은 기기에서 변환할 수 없습니다"
                ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
                ExportException.ERROR_CODE_ENCODING_FAILED,
                ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED -> "이 기기의 동영상 인코더(H.265/H.264)를 사용할 수 없습니다"
                ExportException.ERROR_CODE_MUXING_FAILED,
                ExportException.ERROR_CODE_MUXING_TIMEOUT,
                ExportException.ERROR_CODE_MUXING_APPEND -> "압축 파일을 저장하지 못했습니다"
                ExportException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED -> "영상 변환 처리에 실패했습니다"
                ExportException.ERROR_CODE_AUDIO_PROCESSING_FAILED -> "오디오 변환 처리에 실패했습니다"
                else -> "동영상 압축에 실패했습니다 (${error.errorCodeName})"
            }
            else -> error.message?.takeIf { it.isNotBlank() } ?: "동영상 압축에 실패했습니다"
        }
    }
}
