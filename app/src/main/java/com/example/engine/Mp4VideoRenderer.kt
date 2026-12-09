package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import androidx.core.content.FileProvider
import com.example.model.AnimationProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import kotlin.math.roundToInt

private const val TAG = "Mp4VideoRenderer"

object Mp4VideoRenderer {

    suspend fun renderToMp4(
        context: Context,
        project: AnimationProject,
        audioFile: File?,
        amplitudeEnvelope: List<Float>,
        onProgress: (Float, String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        var videoEncoder: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null

        try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val slug = project.title
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "animforge_video" }
                .take(36)
            val outputMp4 = File(exportDir, "${slug}_ep${project.episodeNumber}.mp4")
            if (outputMp4.exists()) outputMp4.delete()

            val (vidW, vidH) = when (project.aspectRatio) {
                "9:16" -> 720 to 1280
                "1:1" -> 720 to 720
                else -> 1280 to 720
            }
            val fps = 30
            val totalDurationSec = project.scenes.sumOf { it.durationSeconds }.coerceAtLeast(3.0)
            val totalFrames = (totalDurationSec * fps).roundToInt().coerceAtLeast(fps)

            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, vidW, vidH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 3_500_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = createInputSurface()
                start()
            }

            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            // If user uploaded audio, prepare AAC encoder/decoder info OR transcode cleanly
            val hasAudio = audioFile != null && audioFile.exists() && audioFile.length() > 0L
            onProgress(0.05f, "Menyiapkan encoder video ${vidW}x${vidH} @ ${fps}FPS...")

            if (hasAudio) {
                renderMuxedVideoAndAudio(
                    project = project,
                    audioFile = audioFile!!,
                    amplitudeEnvelope = amplitudeEnvelope,
                    videoEncoder = videoEncoder,
                    inputSurface = inputSurface!!,
                    muxer = muxer,
                    vidW = vidW,
                    vidH = vidH,
                    fps = fps,
                    totalFrames = totalFrames,
                    totalDurationSec = totalDurationSec,
                    onProgress = onProgress
                )
            } else {
                renderVideoOnly(
                    project = project,
                    amplitudeEnvelope = amplitudeEnvelope,
                    videoEncoder = videoEncoder,
                    inputSurface = inputSurface!!,
                    muxer = muxer,
                    vidW = vidW,
                    vidH = vidH,
                    fps = fps,
                    totalFrames = totalFrames,
                    totalDurationSec = totalDurationSec,
                    onProgress = onProgress
                )
            }

            onProgress(1f, "Video MP4 selesai dirender!")
            Result.success(outputMp4)
        } catch (e: Exception) {
            Log.e(TAG, "MP4 render failed", e)
            Result.failure(e)
        } finally {
            try {
                videoEncoder?.stop()
            } catch (_: Exception) {
            }
            try {
                videoEncoder?.release()
            } catch (_: Exception) {
            }
            try {
                inputSurface?.release()
            } catch (_: Exception) {
            }
            try {
                muxer?.stop()
            } catch (_: Exception) {
            }
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun renderVideoOnly(
        project: AnimationProject,
        amplitudeEnvelope: List<Float>,
        videoEncoder: MediaCodec,
        inputSurface: Surface,
        muxer: MediaMuxer,
        vidW: Int,
        vidH: Int,
        fps: Int,
        totalFrames: Int,
        totalDurationSec: Double,
        onProgress: (Float, String) -> Unit
    ) {
        val bufferInfo = MediaCodec.BufferInfo()
        var videoTrackIndex = -1
        var muxerStarted = false

        for (frame in 0 until totalFrames) {
            drawProjectFrameToSurface(
                inputSurface = inputSurface,
                vidW = vidW,
                vidH = vidH,
                project = project,
                frame = frame,
                fps = fps,
                totalDurationSec = totalDurationSec,
                amplitudeEnvelope = amplitudeEnvelope
            )
            drainVideoEncoder(
                encoder = videoEncoder,
                bufferInfo = bufferInfo,
                endOfStream = false,
                onFormatChanged = { format ->
                    if (!muxerStarted) {
                        videoTrackIndex = muxer.addTrack(format)
                        muxer.start()
                        muxerStarted = true
                    }
                },
                onEncodedSample = { data, info ->
                    if (muxerStarted && videoTrackIndex >= 0) {
                        muxer.writeSampleData(videoTrackIndex, data, info)
                    }
                }
            )
            if (frame % 10 == 0) {
                val p = 0.08f + 0.88f * (frame.toFloat() / totalFrames)
                onProgress(p, "Merender frame ${frame + 1}/$totalFrames...")
            }
        }

        videoEncoder.signalEndOfInputStream()
        drainVideoEncoder(
            encoder = videoEncoder,
            bufferInfo = bufferInfo,
            endOfStream = true,
            onFormatChanged = { format ->
                if (!muxerStarted) {
                    videoTrackIndex = muxer.addTrack(format)
                    muxer.start()
                    muxerStarted = true
                }
            },
            onEncodedSample = { data, info ->
                if (muxerStarted && videoTrackIndex >= 0) {
                    muxer.writeSampleData(videoTrackIndex, data, info)
                }
            }
        )
    }

    private fun renderMuxedVideoAndAudio(
        project: AnimationProject,
        audioFile: File,
        amplitudeEnvelope: List<Float>,
        videoEncoder: MediaCodec,
        inputSurface: Surface,
        muxer: MediaMuxer,
        vidW: Int,
        vidH: Int,
        fps: Int,
        totalFrames: Int,
        totalDurationSec: Double,
        onProgress: (Float, String) -> Unit
    ) {
        // First encode AAC audio frames in memory buffers so both video & audio tracks
        // can be registered on MediaMuxer cleanly before writing samples!
        onProgress(0.08f, "Menyelaraskan audio narator ke AAC...")
        val audioResult = transcodeAudioToAac(audioFile)
        val aacFormat = audioResult?.format
        val aacSamples = audioResult?.samples.orEmpty()

        val videoPackets = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
        var videoOutputFormat: MediaFormat? = null
        val vInfo = MediaCodec.BufferInfo()

        for (frame in 0 until totalFrames) {
            drawProjectFrameToSurface(
                inputSurface = inputSurface,
                vidW = vidW,
                vidH = vidH,
                project = project,
                frame = frame,
                fps = fps,
                totalDurationSec = totalDurationSec,
                amplitudeEnvelope = amplitudeEnvelope
            )
            drainVideoEncoder(
                encoder = videoEncoder,
                bufferInfo = vInfo,
                endOfStream = false,
                onFormatChanged = { videoOutputFormat = it },
                onEncodedSample = { buf, info ->
                    val copy = ByteArray(info.size)
                    buf.position(info.offset)
                    buf.get(copy)
                    val clonedInfo = MediaCodec.BufferInfo().apply {
                        set(0, copy.size, (frame * 1_000_000L) / fps, info.flags)
                    }
                    videoPackets.add(copy to clonedInfo)
                }
            )
            if (frame % 10 == 0) {
                val p = 0.12f + 0.72f * (frame.toFloat() / totalFrames)
                onProgress(p, "Merender animasi frame ${frame + 1}/$totalFrames...")
            }
        }

        videoEncoder.signalEndOfInputStream()
        drainVideoEncoder(
            encoder = videoEncoder,
            bufferInfo = vInfo,
            endOfStream = true,
            onFormatChanged = { videoOutputFormat = it },
            onEncodedSample = { buf, info ->
                val copy = ByteArray(info.size)
                buf.position(info.offset)
                buf.get(copy)
                val pts = if (info.presentationTimeUs > 0) info.presentationTimeUs else (totalFrames * 1_000_000L) / fps
                val clonedInfo = MediaCodec.BufferInfo().apply {
                    set(0, copy.size, pts, info.flags)
                }
                videoPackets.add(copy to clonedInfo)
            }
        )

        onProgress(0.88f, "Menggabungkan video & audio narasi ke MP4...")
        val finalVideoFormat = videoOutputFormat
            ?: throw IllegalStateException("Encoder video tidak menghasilkan format output.")

        val videoTrackIdx = muxer.addTrack(finalVideoFormat)
        val audioTrackIdx = if (aacFormat != null && aacSamples.isNotEmpty()) {
            muxer.addTrack(aacFormat)
        } else {
            -1
        }
        muxer.start()

        // Ensure strictly monotonic timestamps per track
        var lastVideoPts = -1L
        for ((bytes, info) in videoPackets) {
            if (info.size <= 0) continue
            val pts = if (info.presentationTimeUs <= lastVideoPts) lastVideoPts + 33_333L else info.presentationTimeUs
            lastVideoPts = pts
            info.presentationTimeUs = pts
            muxer.writeSampleData(videoTrackIdx, ByteBuffer.wrap(bytes), info)
        }

        if (audioTrackIdx >= 0) {
            var lastAudioPts = -1L
            for ((bytes, info) in aacSamples) {
                if (info.size <= 0) continue
                val pts = if (info.presentationTimeUs <= lastAudioPts) lastAudioPts + 21_333L else info.presentationTimeUs
                lastAudioPts = pts
                info.presentationTimeUs = pts
                muxer.writeSampleData(audioTrackIdx, ByteBuffer.wrap(bytes), info)
            }
        }
    }

    private fun drawProjectFrameToSurface(
        inputSurface: Surface,
        vidW: Int,
        vidH: Int,
        project: AnimationProject,
        frame: Int,
        fps: Int,
        totalDurationSec: Double,
        amplitudeEnvelope: List<Float>
    ) {
        val elapsedSec = frame.toDouble() / fps
        val globalProgress = (elapsedSec / totalDurationSec).toFloat().coerceIn(0f, 1f)
        val voiceLevel = AudioAnalyzer.sampleEnvelopeAt(amplitudeEnvelope, globalProgress)

        var accum = 0.0
        var activeScene = project.scenes.last()
        var sceneProgress = 1f
        for (scene in project.scenes) {
            val dur = scene.durationSeconds.coerceAtLeast(1.5)
            if (elapsedSec <= accum + dur) {
                activeScene = scene
                sceneProgress = ((elapsedSec - accum) / dur).toFloat().coerceIn(0f, 1f)
                break
            }
            accum += dur
        }

        val canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            inputSurface.lockHardwareCanvas()
        } else {
            inputSurface.lockCanvas(null)
        }
        try {
            SceneCanvasDrawer.drawFrame(
                canvas = canvas,
                width = vidW.toFloat(),
                height = vidH.toFloat(),
                project = project,
                scene = activeScene,
                sceneProgress = sceneProgress,
                totalElapsedSec = elapsedSec.toFloat(),
                voiceLevel = voiceLevel,
                showDirectorHud = false
            )
        } finally {
            inputSurface.unlockCanvasAndPost(canvas)
        }
    }

    private fun drainVideoEncoder(
        encoder: MediaCodec,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onFormatChanged: (MediaFormat) -> Unit,
        onEncodedSample: (ByteBuffer, MediaCodec.BufferInfo) -> Unit
    ) {
        val timeoutUs = if (endOfStream) 10_000L else 0L
        var loops = 0
        while (loops < 250) {
            loops++
            val outIdx = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatChanged(encoder.outputFormat)
                }
                outIdx >= 0 -> {
                    val outBuf = encoder.getOutputBuffer(outIdx)
                    if (outBuf != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0) {
                        onEncodedSample(outBuf, bufferInfo)
                    }
                    encoder.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private data class AacTranscodeResult(
        val format: MediaFormat,
        val samples: List<Pair<ByteArray, MediaCodec.BufferInfo>>
    )

    private fun transcodeAudioToAac(audioFile: File): AacTranscodeResult? {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        return try {
            extractor.setDataSource(audioFile.absolutePath)
            var trackIdx = -1
            var inFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    trackIdx = i
                    inFormat = f
                    break
                }
            }
            if (trackIdx < 0 || inFormat == null) return null

            extractor.selectTrack(trackIdx)
            val inMime = inFormat.getString(MediaFormat.KEY_MIME)!!
            val sampleRate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channelCount = inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)

            // Fast path if input is already AAC in M4A/MP4 container!
            if (inMime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                val samples = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
                val buf = ByteBuffer.allocate(64 * 1024)
                while (true) {
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) break
                    val bytes = ByteArray(size)
                    buf.position(0)
                    buf.get(bytes)
                    val info = MediaCodec.BufferInfo().apply {
                        set(0, size, extractor.sampleTime, extractor.sampleFlags)
                    }
                    samples.add(bytes to info)
                    extractor.advance()
                }
                if (samples.isNotEmpty()) {
                    return AacTranscodeResult(inFormat, samples)
                }
            }

            // General PCM transcode path (handles MP3, WAV, OGG, etc.)
            decoder = MediaCodec.createDecoderByType(inMime).apply {
                configure(inFormat, null, null, 0)
                start()
            }
            val outAudioFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                sampleRate,
                channelCount
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(outAudioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            var decInputDone = false
            var decOutputDone = false
            var encOutputDone = false
            var aacFinalFormat: MediaFormat? = null
            val aacPackets = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
            var totalSamplesWritten = 0L
            var iter = 0

            while (!encOutputDone && iter < 40_000) {
                iter++
                if (!decInputDone) {
                    val idx = decoder.dequeueInputBuffer(3000L)
                    if (idx >= 0) {
                        val buf = decoder.getInputBuffer(idx)!!
                        val sz = extractor.readSampleData(buf, 0)
                        if (sz < 0) {
                            decoder.queueInputBuffer(idx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            decInputDone = true
                        } else {
                            decoder.queueInputBuffer(idx, 0, sz, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                if (!decOutputDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, 3000L)
                    if (outIdx >= 0) {
                        val pcmBuf = decoder.getOutputBuffer(outIdx)
                        if (pcmBuf != null && decInfo.size > 0) {
                            pcmBuf.position(decInfo.offset)
                            pcmBuf.limit(decInfo.offset + decInfo.size)
                            while (pcmBuf.hasRemaining()) {
                                val encInIdx = encoder.dequeueInputBuffer(5000L)
                                if (encInIdx >= 0) {
                                    val encInBuf = encoder.getInputBuffer(encInIdx)!!
                                    encInBuf.clear()
                                    val toCopy = minOf(pcmBuf.remaining(), encInBuf.remaining())
                                    val slice = ByteArray(toCopy)
                                    pcmBuf.get(slice)
                                    encInBuf.put(slice)
                                    val ptsUs = (totalSamplesWritten * 1_000_000L) / (sampleRate * channelCount * 2)
                                    totalSamplesWritten += toCopy
                                    encoder.queueInputBuffer(encInIdx, 0, toCopy, ptsUs, 0)
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            decOutputDone = true
                            val encInIdx = encoder.dequeueInputBuffer(5000L)
                            if (encInIdx >= 0) {
                                encoder.queueInputBuffer(encInIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            }
                        }
                    }
                }

                val encOutIdx = encoder.dequeueOutputBuffer(encInfo, 3000L)
                when {
                    encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        aacFinalFormat = encoder.outputFormat
                    }
                    encOutIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(encOutIdx)
                        if (outBuf != null && (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && encInfo.size > 0) {
                            val copy = ByteArray(encInfo.size)
                            outBuf.position(encInfo.offset)
                            outBuf.get(copy)
                            val cloned = MediaCodec.BufferInfo().apply {
                                set(0, copy.size, encInfo.presentationTimeUs, encInfo.flags)
                            }
                            aacPackets.add(copy to cloned)
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                        if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encOutputDone = true
                        }
                    }
                }
            }

            if (aacFinalFormat != null && aacPackets.isNotEmpty()) {
                AacTranscodeResult(aacFinalFormat, aacPackets)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio AAC transcode skipped: ${e.message}")
            null
        } finally {
            try {
                decoder?.stop()
                decoder?.release()
            } catch (_: Exception) {
            }
            try {
                encoder?.stop()
                encoder?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    fun saveMp4ToGallery(context: Context, mp4File: File): Result<String> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, mp4File.name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/AnimForge")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("Gagal membuat entri MediaStore."))
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(mp4File).use { input -> input.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                Result.success("Disimpan ke Galeri/Movies/AnimForge/${mp4File.name}")
            } else {
                shareMp4(context, mp4File)
                Result.success("Membuka dialog simpan/bagikan ${mp4File.name}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareMp4(context: Context, mp4File: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", mp4File)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, "Bagikan Video Animasi MP4")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
