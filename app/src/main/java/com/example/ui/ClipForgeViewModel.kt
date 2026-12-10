package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.MagicPromptRepository
import com.example.data.model.AspectRatioOption
import com.example.data.model.CreditPricing
import com.example.data.model.DurationConfig
import com.example.data.model.GenerationMode
import com.example.data.model.GenerationStatus
import com.example.data.model.UserProfile
import com.example.data.model.VideoCreation
import com.example.data.model.VideoProvider
import com.example.data.network.GenerateVideoRequest
import com.example.data.network.ProxyHealthResponse
import com.example.data.network.VideoGenerationService
import com.example.data.prefs.ProxySettings
import com.example.data.prefs.ProxySettingsStore
import com.example.data.repository.FirestoreRepository
import com.example.media.MediaExportHelper
import com.example.notifications.RenderNotificationHelper
import com.example.worker.VideoPollWorker
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class StudioDraftState(
    val mode: GenerationMode = GenerationMode.TEXT_TO_VIDEO,
    val prompt: String = "",
    val originalIdeaBeforeEnhance: String? = null,
    val stylePreset: String = "Cinematic",
    val aspectRatio: AspectRatioOption = AspectRatioOption.PORTRAIT_9_16,
    val durationSeconds: Int = 5,
    val nativeAudio: Boolean = true,
    val referenceImageUri: Uri? = null,
    val referenceImageLabel: String? = null,
    val isEnhancing: Boolean = false,
    val isSubmitting: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val activeVideoId: String? = null
) {
    fun costForBalance(availableCredits: Int): Int =
        CreditPricing.calculateCost(durationSeconds, nativeAudio, mode, availableCredits)
}

data class ExportUiState(
    val isExporting: Boolean = false,
    val message: String? = null,
    val error: String? = null
)

class ClipForgeViewModel(
    private val firestoreRepo: FirestoreRepository,
    private val magicPromptRepo: MagicPromptRepository,
    private val videoService: VideoGenerationService,
    private val proxySettingsStore: ProxySettingsStore,
    private val appContext: Context,
    private val currentUserId: String?
) : ViewModel() {

    private var enhanceJob: Job? = null
    private val localVideos = MutableStateFlow<List<VideoCreation>>(emptyList())

    val proxySettings: StateFlow<ProxySettings> =
        proxySettingsStore.settingsFlow.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = ProxySettings()
        )

    val userProfileState: StateFlow<UiState<UserProfile?>> =
        if (currentUserId != null) {
            firestoreRepo.observeUserProfile(currentUserId)
                .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing profile", rootError)
                    emit(UiState.Error(rootError.message ?: "Unable to load profile"))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        } else {
            proxySettingsStore.settingsFlow
                .map { settings ->
                    UiState.Success<UserProfile?>(
                        UserProfile(
                            id = "",
                            userId = "",
                            displayName = "Studio Creator",
                            credits = settings.guestCredits.toLong(),
                            totalGenerated = settings.guestTotalGenerated.toLong(),
                            preferredProvider = settings.guestPreferredProvider
                        )
                    )
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        }

    val videosState: StateFlow<UiState<List<VideoCreation>>> =
        if (currentUserId != null) {
            firestoreRepo.observeVideos(currentUserId)
                .map<List<VideoCreation>, UiState<List<VideoCreation>>> { list ->
                    val sorted = list.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                    UiState.Success(sorted)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing videos", rootError)
                    emit(UiState.Error(rootError.message ?: "Unable to load creations"))
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Loading
                )
        } else {
            localVideos
                .map<List<VideoCreation>, UiState<List<VideoCreation>>> { list ->
                    UiState.Success(list.sortedByDescending { it.createdAt ?: Timestamp(0, 0) })
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                    initialValue = UiState.Success(emptyList())
                )
        }

    private val _studioState = MutableStateFlow(StudioDraftState())
    val studioState: StateFlow<StudioDraftState> = _studioState.asStateFlow()

    private val _exportState = MutableStateFlow(ExportUiState())
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private val _proxyHealth = MutableStateFlow<UiState<ProxyHealthResponse>?>(null)
    val proxyHealth: StateFlow<UiState<ProxyHealthResponse>?> = _proxyHealth.asStateFlow()

    init {
        if (currentUserId != null) {
            viewModelScope.launch {
                firestoreRepo.ensureUserProfile()
            }
        }
    }

    fun selectMode(mode: GenerationMode) {
        _studioState.update { it.copy(mode = mode, errorMessage = null) }
    }

    fun updatePrompt(text: String) {
        _studioState.update { it.copy(prompt = text.take(2000), errorMessage = null) }
    }

    fun selectStylePreset(preset: String) {
        _studioState.update { it.copy(stylePreset = preset) }
    }

    fun selectAspectRatio(ratio: AspectRatioOption) {
        _studioState.update { it.copy(aspectRatio = ratio) }
    }

    fun selectDuration(seconds: Int) {
        _studioState.update {
            it.copy(
                durationSeconds = seconds.coerceIn(
                    DurationConfig.MIN_DURATION_SECONDS,
                    DurationConfig.MAX_DURATION_SECONDS
                )
            )
        }
    }

    fun toggleNativeAudio(enabled: Boolean) {
        _studioState.update { it.copy(nativeAudio = enabled) }
    }

    fun setReferenceImage(uri: Uri?, label: String?) {
        _studioState.update {
            it.copy(
                referenceImageUri = uri,
                referenceImageLabel = label,
                mode = if (uri != null) GenerationMode.IMAGE_TO_VIDEO else it.mode,
                errorMessage = null
            )
        }
    }

    fun clearBannerAndError() {
        _studioState.update { it.copy(statusBanner = null, errorMessage = null) }
    }

    fun clearExportMessage() {
        _exportState.update { ExportUiState() }
    }

    fun magicEnhancePrompt() {
        val draft = _studioState.value
        val idea = draft.prompt.trim()
        if (idea.isBlank()) {
            _studioState.update {
                it.copy(errorMessage = "Enter a short idea first so Magic Enhance can expand it.")
            }
            return
        }

        enhanceJob?.cancel()
        enhanceJob = viewModelScope.launch {
            _studioState.update {
                it.copy(
                    isEnhancing = true,
                    originalIdeaBeforeEnhance = idea,
                    errorMessage = null,
                    statusBanner = "Magic Enhance is crafting cinematic direction..."
                )
            }
            try {
                val bitmap = if (draft.mode == GenerationMode.IMAGE_TO_VIDEO && draft.referenceImageUri != null) {
                    MediaExportHelper.decodeBitmapForAi(appContext, draft.referenceImageUri)
                } else {
                    null
                }

                magicPromptRepo.enhancePromptStream(
                    idea = idea,
                    stylePreset = draft.stylePreset,
                    mode = draft.mode,
                    aspectRatio = draft.aspectRatio,
                    durationSeconds = draft.durationSeconds,
                    nativeAudio = draft.nativeAudio,
                    referenceBitmap = bitmap
                ).collect { streamedText ->
                    _studioState.update {
                        it.copy(
                            prompt = streamedText.trim().take(2000),
                            statusBanner = "Streaming cinematic prompt..."
                        )
                    }
                }

                _studioState.update {
                    it.copy(
                        isEnhancing = false,
                        statusBanner = "Prompt enhanced with Gemini AI"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Magic Enhance failed", e)
                _studioState.update {
                    it.copy(
                        isEnhancing = false,
                        statusBanner = null,
                        errorMessage = e.localizedMessage ?: "Magic Enhance failed. Please try again."
                    )
                }
            }
        }
    }

    fun submitGeneration() {
        val draft = _studioState.value
        val cleanPrompt = draft.prompt.trim()
        if (cleanPrompt.isBlank()) {
            _studioState.update { it.copy(errorMessage = "Please enter a video prompt.") }
            return
        }
        if (draft.mode == GenerationMode.IMAGE_TO_VIDEO && draft.referenceImageUri == null) {
            _studioState.update {
                it.copy(errorMessage = "Select or capture a reference image for Image-to-Video mode.")
            }
            return
        }

        val currentProfile = (userProfileState.value as? UiState.Success)?.data
        val availableCredits = (currentProfile?.credits ?: proxySettings.value.guestCredits.toLong()).toInt()
        val cost = draft.costForBalance(availableCredits)
        if (availableCredits < cost) {
            _studioState.update {
                it.copy(errorMessage = "Not enough credits ($availableCredits left, $cost required). Claim a bonus in Profile.")
            }
            return
        }

        val settings = proxySettings.value
        if (settings.proxyBaseUrl.isBlank()) {
            _studioState.update {
                it.copy(
                    errorMessage = "Backend Proxy URL is not set. Open Profile -> Video Engine Proxy to configure your Node.js proxy."
                )
            }
            return
        }

        val provider = VideoProvider.fromRaw(currentProfile?.preferredProvider ?: settings.guestPreferredProvider)

        viewModelScope.launch {
            _studioState.update {
                it.copy(isSubmitting = true, errorMessage = null, statusBanner = "Submitting render job...")
            }
            try {
                val imagePayload = if (draft.mode == GenerationMode.IMAGE_TO_VIDEO && draft.referenceImageUri != null) {
                    MediaExportHelper.encodeImageBase64(appContext, draft.referenceImageUri)
                } else {
                    null
                }

                val request = GenerateVideoRequest(
                    provider = provider.name,
                    prompt = cleanPrompt,
                    aspectRatio = draft.aspectRatio.ratio,
                    durationSeconds = draft.durationSeconds,
                    nativeAudio = draft.nativeAudio,
                    stylePreset = draft.stylePreset,
                    referenceImageBase64 = imagePayload?.first,
                    referenceImageMimeType = imagePayload?.second
                )

                val submitResult = videoService.submitGeneration(settings.proxyBaseUrl, request)
                val remoteJob = submitResult.getOrElse { err ->
                    _studioState.update {
                        it.copy(
                            isSubmitting = false,
                            statusBanner = null,
                            errorMessage = err.localizedMessage ?: "Failed to reach video proxy."
                        )
                    }
                    return@launch
                }

                val baseCreation = VideoCreation(
                    id = UUID.randomUUID().toString(),
                    userId = currentUserId.orEmpty(),
                    jobId = remoteJob.jobId,
                    prompt = draft.originalIdeaBeforeEnhance ?: cleanPrompt,
                    enhancedPrompt = if (draft.originalIdeaBeforeEnhance != null) cleanPrompt else null,
                    mode = draft.mode.name,
                    stylePreset = draft.stylePreset,
                    aspectRatio = draft.aspectRatio.ratio,
                    durationSeconds = draft.durationSeconds.toLong(),
                    nativeAudio = draft.nativeAudio,
                    provider = provider.name,
                    creditCost = cost.toLong(),
                    status = GenerationStatus.QUEUED.name,
                    progressPercent = remoteJob.progressPercent.toLong(),
                    referenceImageLabel = draft.referenceImageLabel,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )

                if (currentUserId != null) {
                    val savedResult = firestoreRepo.createVideoJobWithCreditSpend(baseCreation)
                    val videoId = savedResult.getOrElse { err ->
                        _studioState.update {
                            it.copy(
                                isSubmitting = false,
                                statusBanner = null,
                                errorMessage = err.localizedMessage ?: "Failed to reserve credits."
                            )
                        }
                        return@launch
                    }

                    VideoPollWorker.enqueue(
                        context = appContext,
                        videoId = videoId,
                        jobId = remoteJob.jobId,
                        proxyUrl = settings.proxyBaseUrl,
                        prompt = cleanPrompt,
                        creditCost = cost
                    )

                    _studioState.update {
                        it.copy(
                            isSubmitting = false,
                            activeVideoId = videoId,
                            statusBanner = "Queued on ${provider.displayName}. You'll get a notification when ready!"
                        )
                    }
                } else {
                    proxySettingsStore.spendGuestCredits(cost)
                    localVideos.update { listOf(baseCreation) + it }
                    pollLocalCreation(
                        videoId = baseCreation.id,
                        jobId = remoteJob.jobId,
                        proxyUrl = settings.proxyBaseUrl,
                        prompt = cleanPrompt,
                        creditCost = cost
                    )

                    _studioState.update {
                        it.copy(
                            isSubmitting = false,
                            activeVideoId = baseCreation.id,
                            statusBanner = "Queued on ${provider.displayName}."
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Submit generation failed", e)
                _studioState.update {
                    it.copy(
                        isSubmitting = false,
                        statusBanner = null,
                        errorMessage = e.localizedMessage ?: "Submission failed."
                    )
                }
            }
        }
    }

    private fun pollLocalCreation(
        videoId: String,
        jobId: String,
        proxyUrl: String,
        prompt: String,
        creditCost: Int
    ) {
        viewModelScope.launch {
            val notificationsEnabled = proxySettings.value.notificationsEnabled
            for (attempt in 1..25) {
                delay(4_000L)
                val response = videoService.pollJob(proxyUrl, jobId).getOrNull() ?: continue
                val status = GenerationStatus.fromRaw(response.status)
                when (status) {
                    GenerationStatus.QUEUED, GenerationStatus.RENDERING -> {
                        localVideos.update { list ->
                            list.map {
                                if (it.id == videoId) {
                                    it.copy(
                                        status = status.name,
                                        progressPercent = response.progressPercent.coerceIn(10, 92).toLong()
                                    )
                                } else it
                            }
                        }
                    }
                    GenerationStatus.COMPLETED -> {
                        localVideos.update { list ->
                            list.map {
                                if (it.id == videoId) {
                                    it.copy(
                                        status = GenerationStatus.COMPLETED.name,
                                        progressPercent = 100L,
                                        videoUrl = response.videoUrl,
                                        thumbnailUrl = response.thumbnailUrl
                                    )
                                } else it
                            }
                        }
                        if (notificationsEnabled) {
                            RenderNotificationHelper.notifyRenderCompleted(appContext, videoId, prompt)
                        }
                        return@launch
                    }
                    GenerationStatus.FAILED -> {
                        val err = response.errorMessage ?: "Video render failed on provider."
                        localVideos.update { list ->
                            list.map {
                                if (it.id == videoId) {
                                    it.copy(
                                        status = GenerationStatus.FAILED.name,
                                        progressPercent = 0L,
                                        errorMessage = err
                                    )
                                } else it
                            }
                        }
                        if (creditCost > 0) proxySettingsStore.addGuestCredits(creditCost)
                        return@launch
                    }
                }
            }
        }
    }

    fun remixCreation(creation: VideoCreation) {
        _studioState.update {
            it.copy(
                mode = creation.parsedMode,
                prompt = creation.effectivePrompt,
                originalIdeaBeforeEnhance = null,
                stylePreset = creation.stylePreset,
                aspectRatio = creation.parsedAspectRatio,
                durationSeconds = creation.durationSeconds.toInt().coerceIn(
                    DurationConfig.MIN_DURATION_SECONDS,
                    DurationConfig.MAX_DURATION_SECONDS
                ),
                nativeAudio = creation.nativeAudio,
                statusBanner = "Loaded settings from previous clip for remixing",
                errorMessage = null
            )
        }
    }

    fun selectProvider(provider: VideoProvider) {
        viewModelScope.launch {
            if (currentUserId != null) {
                firestoreRepo.updatePreferredProvider(provider)
            } else {
                proxySettingsStore.updateGuestProvider(provider)
            }
        }
    }

    fun claimBonusCredits() {
        viewModelScope.launch {
            if (currentUserId != null) {
                firestoreRepo.claimCreditBoost()
            } else {
                proxySettingsStore.addGuestCredits(25)
            }
        }
    }

    fun deleteCreation(videoId: String) {
        viewModelScope.launch {
            if (currentUserId != null) {
                firestoreRepo.deleteVideo(videoId)
            } else {
                localVideos.update { list -> list.filterNot { it.id == videoId } }
            }
        }
    }

    fun updateProxyUrl(url: String) {
        viewModelScope.launch {
            proxySettingsStore.updateProxyBaseUrl(url)
            if (url.isNotBlank()) {
                checkProxyHealth(url)
            } else {
                _proxyHealth.value = null
            }
        }
    }

    fun updateNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            proxySettingsStore.updateNotificationsEnabled(enabled)
        }
    }

    fun checkProxyHealth(url: String = proxySettings.value.proxyBaseUrl) {
        viewModelScope.launch {
            _proxyHealth.value = UiState.Loading
            val result = videoService.checkHealth(url)
            _proxyHealth.value = result.fold(
                onSuccess = { UiState.Success(it) },
                onFailure = { UiState.Error(it.localizedMessage ?: "Proxy unreachable") }
            )
        }
    }

    fun saveVideoToGallery(creation: VideoCreation) {
        val url = creation.videoUrl
        if (url.isNullOrBlank()) {
            _exportState.value = ExportUiState(error = "Video URL is not ready yet.")
            return
        }
        viewModelScope.launch {
            _exportState.value = ExportUiState(isExporting = true)
            val result = MediaExportHelper.saveVideoToGallery(appContext, url, creation.prompt)
            _exportState.value = result.fold(
                onSuccess = { msg -> ExportUiState(message = msg) },
                onFailure = { err -> ExportUiState(error = err.localizedMessage ?: "Download failed") }
            )
        }
    }

    fun shareVideo(creation: VideoCreation, targetPackage: String? = null) {
        val url = creation.videoUrl
        if (url.isNullOrBlank()) {
            _exportState.value = ExportUiState(error = "Video URL is not ready yet.")
            return
        }
        viewModelScope.launch {
            _exportState.value = ExportUiState(isExporting = true)
            val result = MediaExportHelper.shareVideoToApp(
                appContext,
                url,
                creation.effectivePrompt,
                targetPackage
            )
            _exportState.value = result.fold(
                onSuccess = { ExportUiState(message = "Opening share sheet...") },
                onFailure = { err -> ExportUiState(error = err.localizedMessage ?: "Share failed") }
            )
        }
    }

    private companion object {
        const val TAG = "ClipForgeVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
