package com.example.data.network

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.tasks.await
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import java.util.concurrent.TimeUnit
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@JsonClass(generateAdapter = true)
data class GenerateVideoRequest(
    val provider: String,
    val prompt: String,
    val aspectRatio: String,
    val durationSeconds: Int,
    val nativeAudio: Boolean,
    val stylePreset: String,
    val referenceImageBase64: String? = null,
    val referenceImageMimeType: String? = null
)

@JsonClass(generateAdapter = true)
data class GenerateVideoResponse(
    val jobId: String,
    val provider: String,
    val status: String,
    val progressPercent: Int = 10
)

@JsonClass(generateAdapter = true)
data class PollJobResponse(
    val jobId: String,
    val provider: String,
    val status: String,
    val progressPercent: Int = 0,
    val videoUrl: String? = null,
    val thumbnailUrl: String? = null,
    val errorMessage: String? = null
)

@JsonClass(generateAdapter = true)
data class ProxyHealthResponse(
    val ok: Boolean = false,
    val providersConfigured: Map<String, Boolean> = emptyMap()
)

interface VideoGenerationApi {
    @GET("health")
    suspend fun checkHealth(): ProxyHealthResponse

    @POST("api/v1/videos/generate")
    suspend fun submitVideoGeneration(
        @Header("Authorization") bearerToken: String?,
        @Body request: GenerateVideoRequest
    ): GenerateVideoResponse

    @GET("api/v1/videos/jobs/{jobId}")
    suspend fun pollVideoJob(
        @Header("Authorization") bearerToken: String?,
        @Path("jobId") jobId: String
    ): PollJobResponse
}

interface VideoGenerationService {
    suspend fun checkHealth(baseUrl: String): Result<ProxyHealthResponse>
    suspend fun submitGeneration(baseUrl: String, request: GenerateVideoRequest): Result<GenerateVideoResponse>
    suspend fun pollJob(baseUrl: String, jobId: String): Result<PollJobResponse>
}

class RemoteVideoGenerationService : VideoGenerationService {

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
        )
        .build()

    private fun createApi(baseUrl: String): VideoGenerationApi {
        val cleaned = baseUrl.trim().trimEnd('/')
        require(cleaned.startsWith("https://") || cleaned.startsWith("http://")) {
            "Backend proxy URL must start with https:// or http://"
        }
        return Retrofit.Builder()
            .baseUrl("$cleaned/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(VideoGenerationApi::class.java)
    }

    private suspend fun optionalBearerToken(): String? {
        val user = Firebase.auth.currentUser ?: return null
        val token = runCatching { user.getIdToken(false).await().token }.getOrNull()
        return token?.let { "Bearer $it" }
    }

    override suspend fun checkHealth(baseUrl: String): Result<ProxyHealthResponse> = try {
        if (baseUrl.isBlank()) {
            Result.failure(IllegalStateException("Backend proxy URL is not configured."))
        } else {
            Result.success(createApi(baseUrl).checkHealth())
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    override suspend fun submitGeneration(
        baseUrl: String,
        request: GenerateVideoRequest
    ): Result<GenerateVideoResponse> = try {
        if (baseUrl.isBlank()) {
            Result.failure(
                IllegalStateException(
                    "Backend proxy URL is not configured. Deploy /backend and enter your proxy URL in Profile -> Video Engine Proxy."
                )
            )
        } else {
            val bearer = optionalBearerToken()
            Result.success(createApi(baseUrl).submitVideoGeneration(bearer, request))
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    override suspend fun pollJob(
        baseUrl: String,
        jobId: String
    ): Result<PollJobResponse> = try {
        if (baseUrl.isBlank()) {
            Result.failure(IllegalStateException("Backend proxy URL is not configured."))
        } else {
            val bearer = optionalBearerToken()
            Result.success(createApi(baseUrl).pollVideoJob(bearer, jobId))
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}
