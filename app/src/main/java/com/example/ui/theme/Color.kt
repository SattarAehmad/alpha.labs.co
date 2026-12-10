package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val ObsidianBg = Color(0xFF0F1115)
val ObsidianSurface = Color(0xFF161922)
val ObsidianSurfaceElevated = Color(0xFF1E2230)
val ObsidianSurfaceHighest = Color(0xFF272C3D)
val ObsidianOutline = Color(0xFF2E3548)
val ObsidianOutlineBright = Color(0xFF424C66)

val NeonViolet = Color(0xFF8B5CF6)
val NeonVioletBright = Color(0xFFA78BFA)
val NeonCyan = Color(0xFF06B6D4)
val NeonCyanBright = Color(0xFF22D3EE)
val EmeraldSuccess = Color(0xFF10B981)
val AmberWarning = Color(0xFFF59E0B)
val CrimsonError = Color(0xFFEF4444)

val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

val AccentGradientBrush = Brush.linearGradient(
    colors = listOf(NeonViolet, NeonCyan)
)

val AccentHorizontalBrush = Brush.horizontalGradient(
    colors = listOf(NeonViolet, NeonCyanBright)
)
