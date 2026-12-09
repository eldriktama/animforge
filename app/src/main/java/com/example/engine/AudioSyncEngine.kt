package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.util.Log
import com.example.model.SceneShot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

private const val TAG = "AudioSyncEngine"
private const val SAMPLE_RATE = 22050

class AudioSyncEngine(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var audioLoopJob: Job? = null
    private var isMuted = false
    private var isSpeaking = false

    init {
        try {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val indonesian = Locale("id", "ID")
                    val res = tts?.setLanguage(indonesian)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.setLanguage(Locale.US)
                    }
                    tts?.setSpeechRate(1.05f)
                    ttsReady = true
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "TextToSpeech init skipped: ${e.message}")
        }
    }

    fun setMuted(muted: Boolean) {
        isMuted = muted
        if (muted) {
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            isSpeaking = false
        }
    }

    fun onSceneStarted(scene: SceneShot) {
        if (isMuted) return
        // Voice-over integration & dialogue ducking
        if (ttsReady && scene.dialogue.isNotBlank()) {
            try {
                isSpeaking = true
                tts?.speak(
                    scene.dialogue,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "scene_${scene.sceneNumber}"
                )
            } catch (e: Exception) {
                Log.w(TAG, "TTS speak error: ${e.message}")
                isSpeaking = false
            }
        } else {
            isSpeaking = false
        }

        // Trigger shot foley SFX on scene entry
        playFoleyCue(scene.foleySfx)
    }

    fun startPlaybackLoop(
        scope: CoroutineScope,
        currentSceneProvider: () -> SceneShot?
    ) {
        stopPlaybackLoop()
        audioLoopJob = scope.launch(Dispatchers.Default) {
            var beat = 0
            while (isActive) {
                val scene = currentSceneProvider()
                if (!isMuted && scene != null) {
                    val duckFactor = if (tts?.isSpeaking == true) 0.35f else 0.85f
                    // Sync footsteps with walk/run cycle
                    if (scene.characterAction == "WALK_CYCLE" || scene.characterAction == "RUN_CYCLE") {
                        if (beat % 2 == 0) {
                            playToneBurst(
                                freqStart = 110f,
                                freqEnd = 55f,
                                durationMs = 70,
                                volume = 0.22f * duckFactor,
                                noiseMix = 0.35f
                            )
                        }
                    }
                    // Subtle rhythmic BGM pulse every 2 beats
                    val baseNote = when (beat % 8) {
                        0 -> 130.81f
                        2 -> 164.81f
                        4 -> 196.00f
                        6 -> 174.61f
                        else -> 146.83f
                    }
                    playToneBurst(
                        freqStart = baseNote,
                        freqEnd = baseNote * 0.98f,
                        durationMs = 150,
                        volume = 0.10f * duckFactor,
                        noiseMix = 0.02f
                    )
                }
                beat++
                delay(280L)
            }
        }
    }

    fun stopPlaybackLoop() {
        audioLoopJob?.cancel()
        audioLoopJob = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        isSpeaking = false
    }

    fun playFoleyCue(foleySfx: String) {
        if (isMuted) return
        Thread {
            when (foleySfx) {
                "IMPACT_BOOM" -> playToneBurst(160f, 38f, 240, 0.45f, 0.4f)
                "ENERGY_WHOOSH" -> playToneBurst(480f, 140f, 220, 0.32f, 0.55f)
                "WATER_SPLASH" -> playToneBurst(650f, 240f, 180, 0.28f, 0.7f)
                "UI_CHIME" -> playToneBurst(587.33f, 880f, 160, 0.25f, 0.0f)
                else -> playToneBurst(140f, 65f, 95, 0.30f, 0.3f)
            }
        }.start()
    }

    private fun playToneBurst(
        freqStart: Float,
        freqEnd: Float,
        durationMs: Int,
        volume: Float,
        noiseMix: Float
    ) {
        val sampleCount = (SAMPLE_RATE * durationMs) / 1000
        if (sampleCount <= 0) return
        val buffer = ShortArray(sampleCount)
        var phase = 0.0
        for (i in 0 until sampleCount) {
            val t = i.toFloat() / sampleCount
            val freq = freqStart + (freqEnd - freqStart) * t
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val env = exp(-4.2 * t).toFloat()
            val tone = sin(phase).toFloat()
            val noise = (Random.nextFloat() * 2f - 1f)
            val mixed = tone * (1f - noiseMix) + noise * noiseMix
            val sample = (mixed * env * volume * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            buffer[i] = sample.toShort()
        }

        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(buffer.size * 2)
                .build()
            track.write(buffer, 0, buffer.size)
            track.play()
            Thread.sleep(durationMs.toLong() + 20L)
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack playback skipped: ${e.message}")
        } finally {
            try {
                track?.stop()
                track?.release()
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        stopPlaybackLoop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }
}
