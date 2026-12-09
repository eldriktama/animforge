package com.example.data

import android.util.Log
import com.example.model.AnimationProject
import com.example.model.CharacterSpec
import com.example.model.DirectorReport
import com.example.model.SceneShot
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiProductionService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class AiProductionService {

    private val productionSchema: Schema by lazy {
        val characterSchema = Schema.obj(
            properties = mapOf(
                "name" to Schema.string("Character name"),
                "role" to Schema.string("Story role"),
                "silhouette" to Schema.string("Visual silhouette and costume traits"),
                "primaryColorHex" to Schema.string("Hex color like #00E5FF"),
                "secondaryColorHex" to Schema.string("Hex color like #1E293B"),
                "accentColorHex" to Schema.string("Hex color like #FFB300"),
                "actingStyle" to Schema.string("Acting style, posture, and emotion notes"),
                "secondaryPhysics" to Schema.string("Hair, cloth, squash & stretch physics notes")
            )
        )

        val sceneSchema = Schema.obj(
            properties = mapOf(
                "sceneNumber" to Schema.integer("Sequential scene index starting at 1"),
                "title" to Schema.string("Short shot title"),
                "durationSeconds" to Schema.double("Estimated duration between 3.0 and 8.0 seconds"),
                "shotType" to Schema.enumeration(
                    listOf("WIDE_SHOT", "MEDIUM_SHOT", "CLOSE_UP", "EXTREME_CLOSE_UP")
                ),
                "cameraAngle" to Schema.enumeration(
                    listOf("EYE_LEVEL", "LOW_ANGLE", "HIGH_ANGLE", "DUTCH_TILT")
                ),
                "cameraMove" to Schema.enumeration(
                    listOf("DOLLY_IN", "PAN_RIGHT", "TRACKING", "ZOOM_BURST", "TILT_UP", "STATIC_HOLD")
                ),
                "lensMm" to Schema.integer("Focal length in mm such as 24, 35, 50, or 85"),
                "characterAction" to Schema.enumeration(
                    listOf("WALK_CYCLE", "RUN_CYCLE", "JUMP_SQUASH", "HERO_POSE", "TALK_GESTURE", "VICTORY_LEAP")
                ),
                "expression" to Schema.enumeration(
                    listOf("HAPPY", "DETERMINED", "SURPRISED", "ANGRY", "SAD", "FOCUSED")
                ),
                "dialogue" to Schema.string("Exact POV narration segment for this scene in Indonesian"),
                "subtitleStyle" to Schema.enumeration(
                    listOf("KINETIC_BOLD", "CINEMATIC_SERIF", "NEON_GLITCH", "COMIC_POP")
                ),
                "bgTopHex" to Schema.string("Sky or backdrop top hex color"),
                "bgBottomHex" to Schema.string("Horizon or floor hex color"),
                "lightingHex" to Schema.string("Key/rim light hex color"),
                "vfxType" to Schema.enumeration(
                    listOf("PARTICLES", "SPEED_LINES", "FIRE_SPARKS", "RAIN_WEATHER", "ENERGY_GLOW", "IMPACT_FLASH")
                ),
                "foleySfx" to Schema.enumeration(
                    listOf("FOOTSTEPS_RUN", "IMPACT_BOOM", "ENERGY_WHOOSH", "WATER_SPLASH", "UI_CHIME")
                ),
                "ambienceSfx" to Schema.enumeration(
                    listOf("NIGHT_WIND", "CYBER_HUM", "FOREST_BIRDS", "EPIC_DRONE")
                ),
                "transitionType" to Schema.enumeration(
                    listOf("CROSS_DISSOLVE", "WHIP_PAN", "IRIS_WIPE", "HARD_CUT")
                )
            )
        )

        val directorSchema = Schema.obj(
            properties = mapOf(
                "department" to Schema.string("Department name (A-H)"),
                "specialist" to Schema.string("Specialist director role title"),
                "note" to Schema.string("Actionable production decision for this episode")
            )
        )

        Schema.obj(
            properties = mapOf(
                "title" to Schema.string("Compelling episode title"),
                "aspectRatio" to Schema.enumeration(listOf("16:9", "9:16", "1:1")),
                "pipelineType" to Schema.enumeration(listOf("2D_PUPPET", "3D_STYLIZED", "HYBRID_ANIME")),
                "genre" to Schema.string("Animation genre and style"),
                "hookLine" to Schema.string("Strong 3-second opening hook in Indonesian"),
                "ctaText" to Schema.string("Closing call-to-action in Indonesian"),
                "colorScriptMood" to Schema.string("Color scripting & lighting progression summary"),
                "musicDirection" to Schema.string("BGM, spatial mix, and audio ducking direction"),
                "qcSummary" to Schema.string("Quality control supervisor check across continuity & sync"),
                "qcScore" to Schema.integer("Quality score between 90 and 99"),
                "continuitySummary" to Schema.string("Compact bible of character appearances, colors, world rules, and how this episode ends for the next episode"),
                "narrationScript" to Schema.string("Complete natural POV narrator script ready to copy and paste into a voice generator, flowing smoothly from start to finish"),
                "characters" to Schema.array(
                    items = characterSchema,
                    description = "1 to 2 consistent animated characters"
                ),
                "scenes" to Schema.array(
                    items = sceneSchema,
                    description = "5 to 6 sequential animated shots whose dialogue segments match the narrationScript"
                ),
                "directorNotes" to Schema.array(
                    items = directorSchema,
                    description = "8 concise specialist director reports covering departments A through H"
                )
            )
        )
    }

    private fun productionConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = productionSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val systemPrompt = content {
        text(
            "Anda adalah sistem Direktur Produksi Studio Animasi Otomatis (AnimForge) yang mengoordinasikan " +
                "8 departemen (Character Design & Acting, Cinematography & Camera, Audio & Foley, Visual Design & Color, " +
                "VFX, Storytelling & Video Editing, Technical Pipeline, dan 18 Specialist Directors). " +
                "Dari 1 Master Prompt saja, Anda otomatis menentukan rasio aspek (pilih 9:16 jika prompt menyebut Reels/TikTok/Shorts/vertikal, selain itu 16:9), " +
                "menyusun Naskah Narasi POV lengkap (narrationScript) yang enak dibacakan oleh voice-over generator eksternal, " +
                "serta memecahnya menjadi 5-6 adegan animasi bergerak penuh yang bagian dialog/subtitlenya cocok urutannya dengan narrationScript. " +
                "Jika ada ringkasan episode sebelumnya, pertahankan nama karakter, warna hex kostum, sifat, dan kontinuitas cerita dengan ketat!"
        )
    }

    private val primaryProductionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = productionConfig(ThinkingLevel.LOW),
            systemInstruction = systemPrompt
        )
    }

    private val fallbackProductionModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = productionConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryProductionModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackProductionModel) }
    }

    suspend fun generateFromMasterPrompt(
        userId: String,
        masterPrompt: String,
        previousEpisode: AnimationProject?,
        onStreamProgress: (Int) -> Unit
    ): AnimationProject {
        val nextEpisodeNumber = if (previousEpisode != null) previousEpisode.episodeNumber + 1L else 1L

        val continuityBlock = if (previousEpisode != null) {
            val prevChars = previousEpisode.characters.joinToString("; ") {
                "${it.name} (${it.role}, siluet: ${it.silhouette}, warna: ${it.primaryColorHex}/${it.secondaryColorHex}/${it.accentColorHex})"
            }
            """
            MODE CERITA BERSAMBUNG — LANJUTKAN DARI EPISODE ${previousEpisode.episodeNumber}:
            Judul Sebelumnya: ${previousEpisode.title}
            Karakter yang WAJIB Konsisten: $prevChars
            Ringkasan Kontinuitas & Akhir Episode Lalu: ${previousEpisode.continuitySummary.ifBlank { previousEpisode.prompt }}
            Episode Baru Ini Adalah: Episode $nextEpisodeNumber
            """.trimIndent()
        } else {
            "Ini adalah Episode 1 (cerita baru)."
        }

        val requestPrompt = """
            MASTER PROMPT PENGGUNA:
            $masterPrompt

            $continuityBlock

            INSTRUKSI PRODUKSI OTOMATIS:
            1. Tulis `narrationScript` sebagai satu naskah narasi POV utuh siap baca (Bahasa Indonesia alami, mengalir, tanpa kode teknis/tanda kurung) agar pengguna bisa langsung menyalin dan men-generate suaranya di luar aplikasi.
            2. Bagi cerita menjadi 5 sampai 6 adegan (`scenes`) yang masing-masing `dialogue`-nya adalah penggalan kalimat dari `narrationScript` secara berurutan dari awal hingga akhir.
            3. Pastikan karakter bergerak penuh dengan variasi `characterAction`, ekspresi emosional, pergerakan kamera dinamis, warna hex kontras, dan efek VFX sesuai alur.
            4. Isi `continuitySummary` dengan ringkasan desain karakter, warna, dan akhir episode ini untuk modal episode berikutnya.
        """.trimIndent()

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(requestPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamProgress(buffer.length)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Model AI mengembalikan respons kosong.")
        }

        return parseProductionJson(
            userId = userId,
            rawPrompt = masterPrompt,
            episodeNumber = nextEpisodeNumber,
            previousProjectId = previousEpisode?.id.orEmpty(),
            jsonString = jsonString
        )
    }

    private fun parseProductionJson(
        userId: String,
        rawPrompt: String,
        episodeNumber: Long,
        previousProjectId: String,
        jsonString: String
    ): AnimationProject {
        val root = JSONObject(jsonString)

        val charactersList = mutableListOf<CharacterSpec>()
        val charArray = root.optJSONArray("characters")
        if (charArray != null) {
            for (i in 0 until minOf(charArray.length(), 8)) {
                val obj = charArray.getJSONObject(i)
                charactersList.add(
                    CharacterSpec(
                        name = obj.optString("name", "Karakter ${i + 1}").take(60),
                        role = obj.optString("role", "Protagonis").take(60),
                        silhouette = obj.optString("silhouette", "Desain dinamis").take(200),
                        primaryColorHex = sanitizeHex(obj.optString("primaryColorHex"), "#00E5FF"),
                        secondaryColorHex = sanitizeHex(obj.optString("secondaryColorHex"), "#1E293B"),
                        accentColorHex = sanitizeHex(obj.optString("accentColorHex"), "#FFB300"),
                        actingStyle = obj.optString("actingStyle", "Ekspresif").take(160),
                        secondaryPhysics = obj.optString("secondaryPhysics", "Rambut & kain bereaksi alami").take(160)
                    )
                )
            }
        }
        if (charactersList.isEmpty()) {
            charactersList.add(
                CharacterSpec(
                    name = "Kael",
                    role = "Protagonis",
                    silhouette = "Jaket panjang mengalir dengan visor cahaya",
                    primaryColorHex = "#00E5FF",
                    secondaryColorHex = "#1E293B",
                    accentColorHex = "#FFB300",
                    actingStyle = "Tegas dan ekspresif",
                    secondaryPhysics = "Syal & rambut mengikuti momentum gerak"
                )
            )
        }

        val scenesList = mutableListOf<SceneShot>()
        val scenesArray = root.optJSONArray("scenes")
        if (scenesArray != null) {
            for (i in 0 until minOf(scenesArray.length(), 16)) {
                val obj = scenesArray.getJSONObject(i)
                scenesList.add(
                    SceneShot(
                        sceneNumber = obj.optLong("sceneNumber", (i + 1).toLong()),
                        title = obj.optString("title", "Adegan ${i + 1}").take(80),
                        durationSeconds = obj.optDouble("durationSeconds", 4.5).coerceIn(2.5, 10.0),
                        shotType = obj.optString("shotType", "MEDIUM_SHOT"),
                        cameraAngle = obj.optString("cameraAngle", "EYE_LEVEL"),
                        cameraMove = obj.optString("cameraMove", "DOLLY_IN"),
                        lensMm = obj.optLong("lensMm", 35L).coerceIn(16L, 135L),
                        characterAction = obj.optString("characterAction", "WALK_CYCLE"),
                        expression = obj.optString("expression", "DETERMINED"),
                        dialogue = obj.optString("dialogue", "").take(220),
                        subtitleStyle = obj.optString("subtitleStyle", "KINETIC_BOLD"),
                        bgTopHex = sanitizeHex(obj.optString("bgTopHex"), "#0B132B"),
                        bgBottomHex = sanitizeHex(obj.optString("bgBottomHex"), "#1C2541"),
                        lightingHex = sanitizeHex(obj.optString("lightingHex"), "#00E5FF"),
                        vfxType = obj.optString("vfxType", "PARTICLES"),
                        foleySfx = obj.optString("foleySfx", "FOOTSTEPS_RUN"),
                        ambienceSfx = obj.optString("ambienceSfx", "NIGHT_WIND"),
                        transitionType = obj.optString("transitionType", "CROSS_DISSOLVE")
                    )
                )
            }
        }
        if (scenesList.isEmpty()) {
            throw IllegalStateException("AI tidak menghasilkan daftar adegan yang valid.")
        }

        val notesList = mutableListOf<DirectorReport>()
        val notesArray = root.optJSONArray("directorNotes")
        if (notesArray != null) {
            for (i in 0 until minOf(notesArray.length(), 20)) {
                val obj = notesArray.getJSONObject(i)
                notesList.add(
                    DirectorReport(
                        department = obj.optString("department", "Department").take(80),
                        specialist = obj.optString("specialist", "Specialist Director").take(80),
                        note = obj.optString("note", "Terverifikasi.").take(280)
                    )
                )
            }
        }

        val narrationFromJson = root.optString("narrationScript", "").trim()
        val combinedFallbackNarration = scenesList.mapNotNull { it.dialogue.takeIf(String::isNotBlank) }.joinToString(" ")
        val finalNarration = narrationFromJson.ifBlank { combinedFallbackNarration }.take(6000)

        val aspectRatio = root.optString("aspectRatio", "16:9")
            .takeIf { it in listOf("16:9", "9:16", "1:1") } ?: "16:9"
        val pipelineType = root.optString("pipelineType", "HYBRID_ANIME")
            .takeIf { it in listOf("2D_PUPPET", "3D_STYLIZED", "HYBRID_ANIME") } ?: "HYBRID_ANIME"

        return AnimationProject(
            userId = userId,
            title = root.optString("title", "Episode $episodeNumber").ifBlank { "Episode $episodeNumber" }.take(120),
            prompt = rawPrompt.take(2000),
            pipelineType = pipelineType,
            aspectRatio = aspectRatio,
            fps = 30L,
            genre = root.optString("genre", "Animasi Sinematik").take(80),
            hookLine = root.optString("hookLine", "").take(300),
            ctaText = root.optString("ctaText", "").take(200),
            colorScriptMood = root.optString("colorScriptMood", "").take(250),
            musicDirection = root.optString("musicDirection", "").take(250),
            qcSummary = root.optString("qcSummary", "").take(600),
            qcScore = root.optLong("qcScore", 96L).coerceIn(0L, 100L),
            episodeNumber = episodeNumber.coerceIn(1L, 999L),
            previousProjectId = previousProjectId.take(128),
            continuitySummary = root.optString("continuitySummary", "").take(800),
            narrationScript = finalNarration,
            audioDurationMs = 0L,
            characters = charactersList,
            scenes = scenesList,
            directorNotes = notesList
        )
    }

    private fun sanitizeHex(raw: String?, fallback: String): String {
        val candidate = raw?.trim().orEmpty()
        return if (Regex("^#[0-9A-Fa-f]{6}$").matches(candidate)) candidate else fallback
    }
}
