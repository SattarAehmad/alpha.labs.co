package com.example.worker

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.model.GenerationStatus
import com.example.data.network.RemoteVideoGenerationService
import com.example.data.prefs.ProxySettingsStore
import com.example.data.repository.FirestoreRepository
import com.example.notifications.RenderNotificationHelper
import kotlinx.coroutines.delay

private const val TAG = "VideoPollWorker"
private const val KEY_VIDEO_ID = "video_id"
private const val KEY_JOB_ID = "job_id"
private const val KEY_PROXY_URL = "proxy_url"
private const val KEY_PROMPT = "prompt"
private const val KEY_CREDIT_COST = "credit_cost"

class VideoPollWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val videoId = inputData.getString(KEY_VIDEO_ID).orEmpty()
        val jobId = inputData.getString(KEY_JOB_ID).orEmpty()
        val proxyUrl = inputData.getString(KEY_PROXY_URL).orEmpty()
        val prompt = inputData.getString(KEY_PROMPT).orEmpty()
        val creditCost = inputData.getInt(KEY_CREDIT_COST, 0)

        if (videoId.isBlank() || jobId.isBlank() || proxyUrl.isBlank()) {
            return Result.failure()
        }

        val firestoreRepo = FirestoreRepository(applicationContext)
        val videoService = RemoteVideoGenerationService()
        val settingsStore = ProxySettingsStore(applicationContext)
        val notificationsEnabled = settingsStore.getSettings().notificationsEnabled

        val maxAttempts = 25
        for (attempt in 1..maxAttempts) {
            val pollResult = videoService.pollJob(proxyUrl, jobId)
            val response = pollResult.getOrNull()
            if (response != null) {
                val status = GenerationStatus.fromRaw(response.status)
                when (status) {
                    GenerationStatus.QUEUED, GenerationStatus.RENDERING -> {
                        val syntheticProgress = response.progressPercent.coerceIn(10, 92)
                        firestoreRepo.updateVideoStatus(
                            videoId = videoId,
                            status = status,
                            progressPercent = syntheticProgress
                        )
                    }

                    GenerationStatus.COMPLETED -> {
                        firestoreRepo.updateVideoStatus(
                            videoId = videoId,
                            status = GenerationStatus.COMPLETED,
                            progressPercent = 100,
                            videoUrl = response.videoUrl,
                            thumbnailUrl = response.thumbnailUrl
                        )
                        if (notificationsEnabled) {
                            RenderNotificationHelper.notifyRenderCompleted(
                                applicationContext,
                                videoId,
                                prompt
                            )
                        }
                        return Result.success()
                    }

                    GenerationStatus.FAILED -> {
                        val errMsg = response.errorMessage ?: "Video render failed on provider."
                        firestoreRepo.updateVideoStatus(
                            videoId = videoId,
                            status = GenerationStatus.FAILED,
                            progressPercent = 0,
                            errorMessage = errMsg
                        )
                        if (creditCost > 0) {
                            firestoreRepo.refundCreditsForFailure(creditCost)
                        }
                        if (notificationsEnabled) {
                            RenderNotificationHelper.notifyRenderFailed(
                                applicationContext,
                                videoId,
                                errMsg
                            )
                        }
                        return Result.failure()
                    }
                }
            } else {
                Log.w(TAG, "Poll attempt $attempt failed: ${pollResult.exceptionOrNull()?.message}")
            }

            delay(4_000L)
        }

        val timeoutMsg = "Render polling timed out after 100s. Check My Creations or retry."
        firestoreRepo.updateVideoStatus(
            videoId = videoId,
            status = GenerationStatus.FAILED,
            progressPercent = 0,
            errorMessage = timeoutMsg
        )
        if (creditCost > 0) {
            firestoreRepo.refundCreditsForFailure(creditCost)
        }
        return Result.failure()
    }

    companion object {
        fun enqueue(
            context: Context,
            videoId: String,
            jobId: String,
            proxyUrl: String,
            prompt: String,
            creditCost: Int
        ) {
            val data = Data.Builder()
                .putString(KEY_VIDEO_ID, videoId)
                .putString(KEY_JOB_ID, jobId)
                .putString(KEY_PROXY_URL, proxyUrl)
                .putString(KEY_PROMPT, prompt)
                .putInt(KEY_CREDIT_COST, creditCost)
                .build()

            val request = OneTimeWorkRequestBuilder<VideoPollWorker>()
                .setInputData(data)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "poll_video_$videoId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
