package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.data.model.AspectRatioOption
import com.example.data.model.DurationConfig
import com.example.data.model.GenerationMode
import com.example.data.model.GenerationStatus
import com.example.data.model.StylePresets
import com.example.data.model.UserProfile
import com.example.data.model.VideoCreation
import com.example.data.model.VideoProvider
import com.example.data.prefs.ProxySettings
import com.example.media.MediaExportHelper
import com.example.ui.StudioDraftState
import com.example.ui.UiState
import com.example.ui.theme.AccentGradientBrush
import com.example.ui.theme.AccentHorizontalBrush
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonCyanBright
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianOutlineBright
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun CreateStudioScreen(
    draft: StudioDraftState,
    profileState: UiState<UserProfile?>,
    videosState: UiState<List<VideoCreation>>,
    proxySettings: ProxySettings,
    onSelectMode: (GenerationMode) -> Unit,
    onPromptChange: (String) -> Unit,
    onMagicEnhance: () -> Unit,
    onSelectStyle: (String) -> Unit,
    onSelectAspectRatio: (AspectRatioOption) -> Unit,
    onSelectDuration: (Int) -> Unit,
    onToggleNativeAudio: (Boolean) -> Unit,
    onReferenceImagePicked: (Uri?, String?) -> Unit,
    onSubmitGenerate: () -> Unit,
    onOpenVideo: (VideoCreation) -> Unit,
    onOpenProxySettings: () -> Unit,
    onClearBanner: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var cameraNotice by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                cameraNotice = null
                onReferenceImagePicked(uri, "Gallery Frame")
            }
        }
    )

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { success ->
            val captured = pendingCameraUri
            if (success && captured != null) {
                cameraNotice = null
                onReferenceImagePicked(captured, "Camera Capture")
            }
        }
    )

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                val uri = MediaExportHelper.createCameraCaptureUri(context)
                pendingCameraUri = uri
                takePictureLauncher.launch(uri)
            } else {
                cameraNotice = "Camera permission denied. You can still pick an image from your gallery."
            }
        }
    )

    val profile = (profileState as? UiState.Success)?.data
    val credits = (profile?.credits ?: proxySettings.guestCredits.toLong()).toInt()
    val isMaxDuration = draft.durationSeconds >= DurationConfig.MAX_DURATION_SECONDS
    val creditCost = draft.costForBalance(credits)
    val activeProvider = VideoProvider.fromRaw(profile?.preferredProvider ?: proxySettings.guestPreferredProvider)
    val allVideos = (videosState as? UiState.Success)?.data.orEmpty()
    val activeJobs = remember(allVideos) {
        allVideos.filter {
            it.parsedStatus == GenerationStatus.QUEUED || it.parsedStatus == GenerationStatus.RENDERING
        }
    }
    val latestCompleted = remember(allVideos, draft.activeVideoId) {
        draft.activeVideoId?.let { id ->
            allVideos.firstOrNull { it.id == id && it.parsedStatus == GenerationStatus.COMPLETED }
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top Studio Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "ClipForge Studio",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Engine: ${activeProvider.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = NeonCyanBright
                    )
                }

                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, ObsidianOutlineBright),
                    modifier = Modifier
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenProxySettings()
                        }
                        .testTag("credit_balance_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = "Credits",
                            tint = NeonCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "$credits cr",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Proxy Warning Callout if not configured yet
            if (proxySettings.proxyBaseUrl.isBlank()) {
                Surface(
                    color = AmberWarning.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenProxySettings()
                        }
                        .testTag("configure_proxy_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = AmberWarning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Connect Video Backend Proxy",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = "Magic Enhance works now. Tap to connect your Node.js proxy for Gemini Omni, Runway, or fal.ai renders.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }

            // Active Render Queue Cards (Queued -> Rendering -> Completed)
            AnimatedVisibility(visible = activeJobs.isNotEmpty() || latestCompleted != null) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    activeJobs.forEach { job ->
                        ActiveRenderJobCard(job = job)
                    }
                    if (latestCompleted != null) {
                        CompletedBannerCard(
                            creation = latestCompleted,
                            onWatchClick = { onOpenVideo(latestCompleted) }
                        )
                    }
                }
            }

            // Mode Switcher (Text-to-Video / Image-to-Video)
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(5.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GenerationMode.entries.forEach { mode ->
                        val selected = draft.mode == mode
                        Surface(
                            color = if (selected) ObsidianSurfaceElevated else Color.Transparent,
                            shape = RoundedCornerShape(14.dp),
                            border = if (selected) BorderStroke(1.dp, NeonViolet.copy(alpha = 0.65f)) else null,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectMode(mode)
                                }
                                .testTag("mode_${mode.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (mode == GenerationMode.TEXT_TO_VIDEO) {
                                        Icons.Rounded.MovieCreation
                                    } else {
                                        Icons.Rounded.Image
                                    },
                                    contentDescription = null,
                                    tint = if (selected) NeonCyan else TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (selected) TextPrimary else TextSecondary
                                )
                            }
                        }
                    }
                }
            }

            // Reference Image Uploader (Image-to-Video Mode)
            AnimatedVisibility(visible = draft.mode == GenerationMode.IMAGE_TO_VIDEO) {
                Surface(
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Reference Frame",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )

                        if (draft.referenceImageUri != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .border(1.dp, ObsidianOutlineBright, RoundedCornerShape(16.dp))
                            ) {
                                AsyncImage(
                                    model = draft.referenceImageUri,
                                    contentDescription = "Selected reference image",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onReferenceImagePicked(null, null)
                                    },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .size(48.dp)
                                        .background(ObsidianBg.copy(alpha = 0.78f), CircleShape)
                                        .testTag("remove_reference_image")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove image",
                                        tint = TextPrimary
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                        .testTag("pick_gallery_image_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, ObsidianOutlineBright),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhotoLibrary,
                                        contentDescription = null,
                                        tint = NeonCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Gallery")
                                }

                                OutlinedButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val granted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.CAMERA
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            val uri = MediaExportHelper.createCameraCaptureUri(context)
                                            pendingCameraUri = uri
                                            takePictureLauncher.launch(uri)
                                        } else {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                        .testTag("take_photo_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, ObsidianOutlineBright),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CameraAlt,
                                        contentDescription = null,
                                        tint = NeonVioletBright,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Camera")
                                }
                            }
                        }

                        if (cameraNotice != null) {
                            Text(
                                text = cameraNotice.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberWarning
                            )
                        }
                    }
                }
            }

            // Prompt Card + Magic Enhance
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Scene Prompt",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )

                        Surface(
                            shape = CircleShape,
                            color = Color.Transparent,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AccentGradientBrush)
                                .clickable(enabled = !draft.isEnhancing && !draft.isSubmitting) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onMagicEnhance()
                                }
                                .testTag("magic_enhance_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (draft.isEnhancing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = TextPrimary,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = "Magic Enhance",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = if (draft.isEnhancing) "Enhancing..." else "Magic Enhance",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = draft.prompt,
                        onValueChange = onPromptChange,
                        placeholder = {
                            Text(
                                text = if (draft.mode == GenerationMode.TEXT_TO_VIDEO) {
                                    "e.g. A cybernetic owl gliding through neon Tokyo rain..."
                                } else {
                                    "Describe how your reference image should come alive..."
                                },
                                color = TextMuted
                            )
                        },
                        minLines = 4,
                        maxLines = 7,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("prompt_input"),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NeonCyan,
                            unfocusedBorderColor = ObsidianOutline,
                            focusedContainerColor = ObsidianBg,
                            unfocusedContainerColor = ObsidianBg,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = NeonCyan
                        )
                    )

                    // Style Preset Chips
                    Text(
                        text = "Visual Style",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StylePresets.all.forEach { preset ->
                            val selected = draft.stylePreset == preset
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectStyle(preset)
                                },
                                label = {
                                    Text(
                                        text = preset,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                },
                                modifier = Modifier.testTag("style_chip_${preset.lowercase().replace(" ", "_")}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ObsidianSurfaceElevated,
                                    selectedContainerColor = NeonViolet.copy(alpha = 0.25f),
                                    labelColor = TextSecondary,
                                    selectedLabelColor = NeonCyanBright
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = ObsidianOutline,
                                    selectedBorderColor = NeonCyan
                                )
                            )
                        }
                    }
                }
            }

            // Video Settings Card (Aspect Ratio, Duration, Native Audio)
            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "Output Format",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AspectRatioOption.entries.forEach { ratio ->
                            val selected = draft.aspectRatio == ratio
                            Surface(
                                color = if (selected) NeonViolet.copy(alpha = 0.16f) else ObsidianBg,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) NeonCyan else ObsidianOutline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectAspectRatio(ratio)
                                    }
                                    .testTag("aspect_ratio_${ratio.ratio}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val boxW = when (ratio) {
                                        AspectRatioOption.PORTRAIT_9_16 -> 14.dp
                                        AspectRatioOption.LANDSCAPE_16_9 -> 26.dp
                                        AspectRatioOption.SQUARE_1_1 -> 20.dp
                                    }
                                    val boxH = when (ratio) {
                                        AspectRatioOption.PORTRAIT_9_16 -> 24.dp
                                        AspectRatioOption.LANDSCAPE_16_9 -> 15.dp
                                        AspectRatioOption.SQUARE_1_1 -> 20.dp
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(width = boxW, height = boxH)
                                            .border(
                                                2.dp,
                                                if (selected) NeonCyanBright else TextSecondary,
                                                RoundedCornerShape(4.dp)
                                            )
                                    )
                                    Text(
                                        text = ratio.ratio,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) TextPrimary else TextSecondary
                                    )
                                    Text(
                                        text = ratio.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Duration 5s .. 5m (300s uses all credits)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = NeonVioletBright,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Clip Duration",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }

                            Surface(
                                color = if (isMaxDuration) NeonViolet.copy(alpha = 0.24f) else NeonCyan.copy(alpha = 0.16f),
                                shape = CircleShape,
                                border = BorderStroke(
                                    1.dp,
                                    if (isMaxDuration) NeonVioletBright else NeonCyan
                                )
                            ) {
                                Text(
                                    text = if (isMaxDuration) {
                                        "5m • Uses All Credits"
                                    } else {
                                        DurationConfig.formatDuration(draft.durationSeconds)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isMaxDuration) TextPrimary else NeonCyanBright,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Slider(
                            value = draft.durationSeconds.toFloat(),
                            onValueChange = { raw ->
                                val snapped = ((raw / 5f).roundToInt() * 5)
                                    .coerceIn(
                                        DurationConfig.MIN_DURATION_SECONDS,
                                        DurationConfig.MAX_DURATION_SECONDS
                                    )
                                if (snapped != draft.durationSeconds) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectDuration(snapped)
                                }
                            },
                            valueRange = DurationConfig.MIN_DURATION_SECONDS.toFloat()..DurationConfig.MAX_DURATION_SECONDS.toFloat(),
                            steps = ((DurationConfig.MAX_DURATION_SECONDS - DurationConfig.MIN_DURATION_SECONDS) / 5) - 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("duration_slider"),
                            colors = SliderDefaults.colors(
                                thumbColor = if (isMaxDuration) NeonVioletBright else NeonCyanBright,
                                activeTrackColor = if (isMaxDuration) NeonVioletBright else NeonCyan,
                                inactiveTrackColor = ObsidianBg,
                                activeTickColor = Color.Transparent,
                                inactiveTickColor = Color.Transparent
                            )
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DurationConfig.QUICK_PRESETS_SECONDS.forEach { sec ->
                                val selected = draft.durationSeconds == sec
                                val isFiveMin = sec == DurationConfig.MAX_DURATION_SECONDS
                                val chipLabel = if (isFiveMin) {
                                    "5m (All)"
                                } else {
                                    DurationConfig.formatDuration(sec)
                                }
                                Surface(
                                    color = when {
                                        selected && isFiveMin -> NeonViolet.copy(alpha = 0.28f)
                                        selected -> NeonCyan.copy(alpha = 0.2f)
                                        else -> ObsidianBg
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            selected && isFiveMin -> NeonVioletBright
                                            selected -> NeonCyan
                                            else -> ObsidianOutline
                                        }
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectDuration(sec)
                                        }
                                        .testTag("duration_${sec}s")
                                ) {
                                    Text(
                                        text = chipLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = when {
                                            selected && isFiveMin -> TextPrimary
                                            selected -> NeonCyanBright
                                            else -> TextSecondary
                                        },
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }

                        if (isMaxDuration) {
                            Text(
                                text = if (credits > 0) {
                                    "Maximum 5-minute render uses all $credits credits in your balance."
                                } else {
                                    "Maximum 5-minute render requires credits. Claim a bonus in Profile."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (credits > 0) NeonCyanBright else AmberWarning
                            )
                        }
                    }

                    // Native Audio Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (draft.nativeAudio) Icons.Rounded.GraphicEq else Icons.Rounded.VolumeOff,
                                contentDescription = null,
                                tint = if (draft.nativeAudio) NeonCyan else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "Generate Native Audio",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Ambient SFX & foley (+3 cr)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextMuted
                                )
                            }
                        }

                        Switch(
                            checked = draft.nativeAudio,
                            onCheckedChange = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleNativeAudio(it)
                            },
                            modifier = Modifier.testTag("native_audio_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = NeonCyan,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = ObsidianBg
                            )
                        )
                    }
                }
            }

            // Status / Error Banner
            if (draft.errorMessage != null || draft.statusBanner != null) {
                val isError = draft.errorMessage != null
                Surface(
                    color = if (isError) CrimsonError.copy(alpha = 0.14f) else NeonCyan.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isError) CrimsonError.copy(alpha = 0.5f) else NeonCyan.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = draft.errorMessage ?: draft.statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) Color(0xFFFCA5A5) else NeonCyanBright,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onClearBanner,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Primary Generate CTA Button with Credit Cost
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onSubmitGenerate()
                },
                enabled = !draft.isSubmitting && !draft.isEnhancing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .testTag("generate_video_cta")
                    .background(
                        brush = AccentHorizontalBrush,
                        shape = RoundedCornerShape(18.dp)
                    ),
                contentPadding = PaddingValues(horizontal = 20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    contentColor = TextPrimary,
                    disabledContainerColor = Color.Transparent
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                if (draft.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = TextPrimary,
                        strokeWidth = 2.5.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Dispatching to Render Queue...",
                        style = MaterialTheme.typography.titleMedium
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MovieCreation,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isMaxDuration) {
                            if (credits > 0) {
                                "Generate 5m Video  •  All $creditCost Credits"
                            } else {
                                "Generate 5m Video  •  0 Credits Left"
                            }
                        } else {
                            "Generate Video  •  $creditCost Credits"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ActiveRenderJobCard(job: VideoCreation) {
    val targetProgress = (job.progressPercent.toFloat() / 100f).coerceIn(0.08f, 0.98f)
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = spring(),
        label = "render_progress"
    )
    val stageLabel = when (job.parsedStatus) {
        GenerationStatus.QUEUED -> "Queued"
        GenerationStatus.RENDERING -> "Rendering"
        GenerationStatus.COMPLETED -> "Completed"
        GenerationStatus.FAILED -> "Failed"
    }

    Surface(
        color = ObsidianSurfaceElevated,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, NeonViolet.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_render_job_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = NeonCyan,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "$stageLabel • ${job.parsedProvider.displayName}",
                        style = MaterialTheme.typography.titleSmall,
                        color = NeonCyanBright
                    )
                }
                Text(
                    text = "${job.progressPercent}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
            }

            Text(
                text = job.effectivePrompt,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = NeonCyan,
                trackColor = ObsidianBg
            )
        }
    }
}

@Composable
private fun CompletedBannerCard(
    creation: VideoCreation,
    onWatchClick: () -> Unit
) {
    Surface(
        color = EmeraldSuccess.copy(alpha = 0.14f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onWatchClick)
            .testTag("completed_job_banner")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = EmeraldSuccess,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Render Completed!",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = creation.effectivePrompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = EmeraldSuccess,
                shape = CircleShape
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = ObsidianBg,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Watch",
                        style = MaterialTheme.typography.labelLarge,
                        color = ObsidianBg
                    )
                }
            }
        }
    }
}
