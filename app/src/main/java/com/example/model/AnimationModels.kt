package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CharacterSpec(
    val name: String = "",
    val role: String = "",
    val silhouette: String = "",
    val primaryColorHex: String = "#00E5FF",
    val secondaryColorHex: String = "#1E293B",
    val accentColorHex: String = "#FFB300",
    val actingStyle: String = "",
    val secondaryPhysics: String = ""
) {
    fun toMap(): Map<String, Any> = mapOf(
        "name" to name,
        "role" to role,
        "silhouette" to silhouette,
        "primaryColorHex" to primaryColorHex,
        "secondaryColorHex" to secondaryColorHex,
        "accentColorHex" to accentColorHex,
        "actingStyle" to actingStyle,
        "secondaryPhysics" to secondaryPhysics
    )
}

@Keep
@IgnoreExtraProperties
data class SceneShot(
    val sceneNumber: Long = 1L,
    val title: String = "",
    val durationSeconds: Double = 4.0,
    val shotType: String = "MEDIUM_SHOT",
    val cameraAngle: String = "EYE_LEVEL",
    val cameraMove: String = "DOLLY_IN",
    val lensMm: Long = 35L,
    val characterAction: String = "WALK_CYCLE",
    val expression: String = "HAPPY",
    val dialogue: String = "",
    val subtitleStyle: String = "KINETIC_BOLD",
    val bgTopHex: String = "#0B132B",
    val bgBottomHex: String = "#1C2541",
    val lightingHex: String = "#00E5FF",
    val vfxType: String = "PARTICLES",
    val foleySfx: String = "FOOTSTEPS_RUN",
    val ambienceSfx: String = "NIGHT_WIND",
    val transitionType: String = "CROSS_DISSOLVE"
) {
    fun toMap(): Map<String, Any> = mapOf(
        "sceneNumber" to sceneNumber,
        "title" to title,
        "durationSeconds" to durationSeconds,
        "shotType" to shotType,
        "cameraAngle" to cameraAngle,
        "cameraMove" to cameraMove,
        "lensMm" to lensMm,
        "characterAction" to characterAction,
        "expression" to expression,
        "dialogue" to dialogue,
        "subtitleStyle" to subtitleStyle,
        "bgTopHex" to bgTopHex,
        "bgBottomHex" to bgBottomHex,
        "lightingHex" to lightingHex,
        "vfxType" to vfxType,
        "foleySfx" to foleySfx,
        "ambienceSfx" to ambienceSfx,
        "transitionType" to transitionType
    )
}

@Keep
@IgnoreExtraProperties
data class DirectorReport(
    val department: String = "",
    val specialist: String = "",
    val note: String = ""
) {
    fun toMap(): Map<String, Any> = mapOf(
        "department" to department,
        "specialist" to specialist,
        "note" to note
    )
}

@Keep
@IgnoreExtraProperties
data class AnimationProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val prompt: String = "",
    val pipelineType: String = "HYBRID_ANIME",
    val aspectRatio: String = "16:9",
    val fps: Long = 30L,
    val genre: String = "Animasi Sinematik",
    val hookLine: String = "",
    val ctaText: String = "",
    val colorScriptMood: String = "",
    val musicDirection: String = "",
    val qcSummary: String = "",
    val qcScore: Long = 95L,
    val episodeNumber: Long = 1L,
    val previousProjectId: String = "",
    val continuitySummary: String = "",
    val narrationScript: String = "",
    val audioDurationMs: Long = 0L,
    val characters: List<CharacterSpec> = emptyList(),
    val scenes: List<SceneShot> = emptyList(),
    val directorNotes: List<DirectorReport> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class PipelineType(val id: String, val label: String) {
    PUPPET_2D("2D_PUPPET", "2D Puppet Rigging"),
    STYLIZED_3D("3D_STYLIZED", "3D Stylized Pipeline"),
    HYBRID_ANIME("HYBRID_ANIME", "Hybrid 2D/3D Anime");

    companion object {
        fun fromId(raw: String): PipelineType =
            entries.firstOrNull { it.id == raw } ?: HYBRID_ANIME
    }
}

enum class StudioAspectRatio(val id: String, val label: String, val ratio: Float) {
    LANDSCAPE_16_9("16:9", "16:9 Sinematik", 16f / 9f),
    PORTRAIT_9_16("9:16", "9:16 Reels / Shorts", 9f / 16f),
    SQUARE_1_1("1:1", "1:1 Sosial", 1f);

    companion object {
        fun fromId(raw: String): StudioAspectRatio =
            entries.firstOrNull { it.id == raw } ?: LANDSCAPE_16_9
    }
}
