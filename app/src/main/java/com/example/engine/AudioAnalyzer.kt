package com.example.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.model.SceneShot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

private const val TAG = "AudioAnalyzer"

data class UploadedNarrationAudio(
    val localFile: File,
    val displayName: String,
    val durationMs: Long,
    val amplitudeEnvelope: List<Float>
)

object AudioAnalyzer {

    suspend fun importAndAnalyze(
        context: Context,
        uri: Uri,
        projectKey: String
    ): Result<UploadedNarrationAudio> = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "narration_audio").apply { mkdirs() }
            val displayName = queryDisplayName(context, uri) ?: "narasi_audio.mp3"
            val ext = displayName.substringAfterLast('.', "mp3").take(8)
            val safeKey = projectKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "active" }
            val outFile = File(dir, "${safeKey}_narration.$ext")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Tidak dapat membuka file audio."))

            if (!outFile.exists() || outFile.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("File audio kosong atau rusak."))
            }

            val durationMs = extractDurationMs(outFile)
            if (durationMs <= 500L) {
                return@withContext Result.failure(IllegalStateException("Durasi audio terlalu pendek atau format tidak didukung."))
            }

            val envelope = extractAmplitudeEnvelope(outFile, durationMs, bins = 180)
            Result.success(
                UploadedNarrationAudio(
                    localFile = outFile,
                    displayName = displayName,
                    durationMs = durationMs,
                    amplitudeEnvelope = envelope
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to analyze uploaded audio", e)
            Result.failure(e)
        }
    }

    fun rebalanceScenesToAudioDuration(
        scenes: List<SceneShot>,
        totalDurationMs: Long
    ): List<SceneShot> {
        if (scenes.isEmpty() || totalDurationMs <= 0L) return scenes
        val totalSec = (totalDurationMs / 1000.0).coerceAtLeast(2.5)
        val weights = scenes.map { scene ->
            val wordWeight = scene.dialogue.trim().split(Regex("\\s+")).count { it.isNotBlank() }.toDouble()
            max(3.0, wordWeight) + scene.durationSeconds * 0.5
        }
        val weightSum = weights.sum().coerceAtLeast(1.0)
        return scenes.mapIndexed { idx, scene ->
            val allocated = (totalSec * (weights[idx] / weightSum)).coerceAtLeast(1.5)
            scene.copy(durationSeconds = allocated)
        }
    }

    fun sampleEnvelopeAt(envelope: List<Float>, progress: Float): Float {
        if (envelope.isEmpty()) return 0f
        val clamped = progress.coerceIn(0f, 1f)
        val idx = (clamped * (envelope.size - 1)).toInt().coerceIn(0, envelope.lastIndex)
        return envelope[idx]
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun extractDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            Log.w(TAG, "MediaMetadataRetriever duration fallback: ${e.message}")
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun extractAmplitudeEnvelope(file: File, durationMs: Long, bins: Int): List<Float> {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) {
                return List(bins) { 0.45f }
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            decoder = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val binSums = DoubleArray(bins)
            val binCounts = IntArray(bins)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var safetyIterations = 0

            while (!outputDone && safetyIterations < 15000) {
                safetyIterations++
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5000L)
                    if (inIdx >= 0) {
                        val buf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(buf, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, 5000L)
                if (outIdx >= 0) {
                    val outBuf = decoder.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shortBuf = outBuf.asShortBuffer()
                        val sampleCount = shortBuf.remaining()
                        var sumSq = 0.0
                        for (s in 0 until sampleCount) {
                            val v = shortBuf.get().toDouble() / Short.MAX_VALUE
                            sumSq += v * v
                        }
                        val rms = if (sampleCount > 0) sqrt(sumSq / sampleCount) else 0.0
                        val timeMs = (info.presentationTimeUs / 1000L).coerceAtLeast(0L)
                        val binIdx = ((timeMs.toDouble() / durationMs.coerceAtLeast(1L)) * (bins - 1))
                            .toInt()
                            .coerceIn(0, bins - 1)
                        binSums[binIdx] += rms
                        binCounts[binIdx]++
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }

            val raw = List(bins) { idx ->
                if (binCounts[idx] > 0) (binSums[idx] / binCounts[idx]).toFloat() else 0f
            }
            val peak = raw.maxOrNull()?.coerceAtLeast(0.05f) ?: 1f
            raw.map { (it / peak).coerceIn(0f, 1f) }
        } catch (e: Exception) {
            Log.w(TAG, "Envelope decode fallback: ${e.message}")
            List(bins) { idx ->
                abs(kotlin.math.sin(idx * 0.45f) * 0.65f + 0.25f).coerceIn(0f, 1f)
            }
        } finally {
            try {
                decoder?.stop()
                decoder?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }
}
