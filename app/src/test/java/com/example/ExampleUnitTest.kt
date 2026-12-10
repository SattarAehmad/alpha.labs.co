package com.example

import com.example.data.model.CreditPricing
import com.example.data.model.DurationConfig
import com.example.data.model.GenerationMode
import com.example.data.model.GenerationStatus
import com.example.data.model.VideoProvider
import org.junit.Assert.assertEquals
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun creditPricing_calculatesExpectedCosts() {
        assertEquals(8, CreditPricing.calculateCost(5, nativeAudio = false, GenerationMode.TEXT_TO_VIDEO))
        assertEquals(11, CreditPricing.calculateCost(5, nativeAudio = true, GenerationMode.TEXT_TO_VIDEO))
        assertEquals(20, CreditPricing.calculateCost(10, nativeAudio = true, GenerationMode.IMAGE_TO_VIDEO))
        // 5 minutes (300s) uses all available credits
        assertEquals(50, CreditPricing.calculateCost(300, nativeAudio = false, GenerationMode.TEXT_TO_VIDEO, availableCredits = 50))
        assertEquals(75, CreditPricing.calculateCost(300, nativeAudio = true, GenerationMode.IMAGE_TO_VIDEO, availableCredits = 75))
        assertEquals(1, CreditPricing.calculateCost(300, nativeAudio = false, GenerationMode.TEXT_TO_VIDEO, availableCredits = 0))
    }

    @Test
    fun durationFormatting_formatsSecondsAndMinutes() {
        assertEquals("5s", DurationConfig.formatDuration(5))
        assertEquals("45s", DurationConfig.formatDuration(45))
        assertEquals("1m", DurationConfig.formatDuration(60))
        assertEquals("2m 30s", DurationConfig.formatDuration(150))
        assertEquals("5m", DurationConfig.formatDuration(300L))
    }

    @Test
    fun enumFallbacks_handleUnknownValuesSafely() {
        assertEquals(GenerationStatus.QUEUED, GenerationStatus.fromRaw("UNKNOWN_STATE"))
        assertEquals(VideoProvider.GEMINI_OMNI, VideoProvider.fromRaw(null))
    }
}
