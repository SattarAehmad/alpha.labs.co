package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class GenerationMode(val label: String) {
    TEXT_TO_VIDEO("Text to Video"),
    IMAGE_TO_VIDEO("Image to Video");

    companion object {
        fun fromRaw(raw: String?): GenerationMode =
            entries.firstOrNull { it.name == raw } ?: TEXT_TO_VIDEO
    }
}

enum class VideoProvider(
    val displayName: String,
    val modelLabel: String,
    val badge: String
) {
    GEMINI_OMNI(
        displayName = "Gemini Omni",
        modelLabel = "gemini-omni-1.2-flash",
        badge = "Google"
    ),
    RUNWAY(
        displayName = "Runway Gen-4",
        modelLabel = "gen4_turbo / veo3",
        badge = "Runway"
    ),
    FAL_AI(
        displayName = "fal.ai Kling",
        modelLabel = "kling-video/v1.6",
        badge = "fal.ai"
    );

    companion object {
        fun fromRaw(raw: String?): VideoProvider =
            entries.firstOrNull { it.name == raw } ?: GEMINI_OMNI
    }
}

enum class AspectRatioOption(
    val ratio: String,
    val label: String,
    val previewRatio: Float
) {
    PORTRAIT_9_16("9:16", "Reels / Shorts", 9f / 16f),
    LANDSCAPE_16_9("16:9", "Landscape", 16f / 9f),
    SQUARE_1_1("1:1", "Square", 1f);

    companion object {
        fun fromRatio(raw: String?): AspectRatioOption =
            entries.firstOrNull { it.ratio == raw } ?: PORTRAIT_9_16
    }
}

enum class GenerationStatus(val label: String) {
    QUEUED("Queued"),
    RENDERING("Rendering"),
    COMPLETED("Completed"),
    FAILED("Failed");

    companion object {
        fun fromRaw(raw: String?): GenerationStatus =
            entries.firstOrNull { it.name == raw } ?: QUEUED
    }
}

object StylePresets {
    val all = listOf(
        "Cinematic",
        "Anime",
        "3D Render",
        "Cyberpunk",
        "Photorealistic",
        "Noir Film",
        "Dreamcore"
    )
}

object DurationConfig {
    const val MIN_DURATION_SECONDS = 5
    const val MAX_DURATION_SECONDS = 300 // 5 minutes
    val QUICK_PRESETS_SECONDS = listOf(5, 15, 30, 60, 180, 300)

    fun formatDuration(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val mins = safe / 60
        val rem = safe % 60
        return when {
            mins == 0 -> "${safe}s"
            rem == 0 -> "${mins}m"
            else -> "${mins}m ${rem}s"
        }
    }

    fun formatDuration(seconds: Long): String = formatDuration(seconds.toInt())
}

object CreditPricing {
    fun calculateCost(
        durationSeconds: Int,
        nativeAudio: Boolean,
        mode: GenerationMode,
        availableCredits: Int = 50
    ): Int {
        val clamped = durationSeconds.coerceIn(
            DurationConfig.MIN_DURATION_SECONDS,
            DurationConfig.MAX_DURATION_SECONDS
        )
        if (clamped >= DurationConfig.MAX_DURATION_SECONDS) {
            return availableCredits.coerceAtLeast(1)
        }
        val base = when {
            clamped <= 5 -> 8
            clamped <= 10 -> 15
            clamped <= 30 -> 15 + ((clamped - 10) * 10) / 20
            clamped <= 60 -> 25 + ((clamped - 30) * 7) / 30
            else -> 32 + ((clamped - 60) * 13) / 239
        }
        val audioExtra = if (nativeAudio) 3 else 0
        val imageExtra = if (mode == GenerationMode.IMAGE_TO_VIDEO) 2 else 0
        return base + audioExtra + imageExtra
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val photoUrl: String? = null,
    val credits: Long = 50L,
    val totalGenerated: Long = 0L,
    val preferredProvider: String = VideoProvider.GEMINI_OMNI.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VideoCreation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val jobId: String = "",
    val prompt: String = "",
    val enhancedPrompt: String? = null,
    val mode: String = GenerationMode.TEXT_TO_VIDEO.name,
    val stylePreset: String = "Cinematic",
    val aspectRatio: String = AspectRatioOption.PORTRAIT_9_16.ratio,
    val durationSeconds: Long = 5L,
    val nativeAudio: Boolean = true,
    val provider: String = VideoProvider.GEMINI_OMNI.name,
    val creditCost: Long = 11L,
    val status: String = GenerationStatus.QUEUED.name,
    val progressPercent: Long = 0L,
    val videoUrl: String? = null,
    val thumbnailUrl: String? = null,
    val referenceImageLabel: String? = null,
    val errorMessage: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedMode: GenerationMode get() = GenerationMode.fromRaw(mode)
    val parsedProvider: VideoProvider get() = VideoProvider.fromRaw(provider)
    val parsedAspectRatio: AspectRatioOption get() = AspectRatioOption.fromRatio(aspectRatio)
    val parsedStatus: GenerationStatus get() = GenerationStatus.fromRaw(status)
    val effectivePrompt: String get() = enhancedPrompt?.takeIf { it.isNotBlank() } ?: prompt
}
