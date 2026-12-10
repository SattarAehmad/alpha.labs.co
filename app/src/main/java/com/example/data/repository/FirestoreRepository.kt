package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.GenerationStatus
import com.example.data.model.UserProfile
import com.example.data.model.VideoCreation
import com.example.data.model.VideoProvider
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    suspend fun ensureUserProfile(): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Not signed in"))
        val docPath = "users/$uid"
        return try {
            val user = auth.currentUser!!
            val docRef = db.collection("users").document(uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val safeDisplayName = (user.displayName ?: user.email?.substringBefore("@") ?: "Creator")
                    .trim()
                    .ifBlank { "Creator" }
                    .take(80)
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", safeDisplayName)
                    user.email?.takeIf { it.isNotBlank() }?.let { put("email", it.take(120)) }
                    user.photoUrl?.toString()?.takeIf { it.isNotBlank() }?.let { put("photoUrl", it.take(500)) }
                    put("credits", 50)
                    put("totalGenerated", 0)
                    put("preferredProvider", VideoProvider.GEMINI_OMNI.name)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeVideos(userId: String): Flow<List<VideoCreation>> = flow {
        val path = "users/$userId/videos"
        emitAll(
            db.collection("users").document(userId).collection("videos")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoCreation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createVideoJobWithCreditSpend(creation: VideoCreation): Result<String> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required"))
        val videoDocRef = db.collection("users").document(uid).collection("videos").document()
        val userDocRef = db.collection("users").document(uid)
        return try {
            val safeUserId = requireUserId()
            check(safeUserId == uid)
            val videoId = videoDocRef.id
            val cost = creation.creditCost.toInt().coerceIn(1, 100_000)

            db.runTransaction { tx ->
                val userSnap = tx.get(userDocRef)
                val currentCredits = (userSnap.getLong("credits") ?: 0L).toInt()
                val currentTotal = (userSnap.getLong("totalGenerated") ?: 0L).toInt()
                if (currentCredits < cost) {
                    throw IllegalStateException("Insufficient credits ($currentCredits available, $cost required).")
                }
                tx.update(
                    userDocRef,
                    mapOf(
                        "credits" to (currentCredits - cost),
                        "totalGenerated" to (currentTotal + 1),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                val videoPayload = mapOf<String, Any?>(
                    "userId" to uid,
                    "jobId" to creation.jobId.take(128),
                    "prompt" to creation.prompt.trim().take(2000),
                    "enhancedPrompt" to creation.enhancedPrompt?.trim()?.takeIf { it.isNotBlank() }?.take(3000),
                    "mode" to creation.mode,
                    "stylePreset" to creation.stylePreset.take(40),
                    "aspectRatio" to creation.aspectRatio,
                    "durationSeconds" to creation.durationSeconds.toInt(),
                    "nativeAudio" to creation.nativeAudio,
                    "provider" to creation.provider,
                    "creditCost" to cost,
                    "status" to GenerationStatus.QUEUED.name,
                    "progressPercent" to creation.progressPercent.toInt().coerceIn(0, 100),
                    "referenceImageLabel" to creation.referenceImageLabel?.takeIf { it.isNotBlank() }?.take(200),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                tx.set(videoDocRef, videoPayload)
            }.await()

            Result.success(videoId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, videoDocRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateVideoStatus(
        videoId: String,
        status: GenerationStatus,
        progressPercent: Int,
        videoUrl: String? = null,
        thumbnailUrl: String? = null,
        errorMessage: String? = null
    ): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required"))
        val docRef = db.collection("users").document(uid).collection("videos").document(videoId)
        return try {
            require(videoId.isNotBlank()) { "Video ID cannot be blank" }
            val updates = mapOf<String, Any?>(
                "status" to status.name,
                "progressPercent" to progressPercent.coerceIn(0, 100),
                "videoUrl" to videoUrl?.takeIf { it.isNotBlank() }?.take(1000),
                "thumbnailUrl" to thumbnailUrl?.takeIf { it.isNotBlank() }?.take(1000),
                "errorMessage" to errorMessage?.takeIf { it.isNotBlank() }?.take(500),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun refundCreditsForFailure(creditAmount: Int): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required"))
        val userDocRef = db.collection("users").document(uid)
        return try {
            val boundedAmount = creditAmount.coerceIn(1, 250)
            db.runTransaction { tx ->
                val snap = tx.get(userDocRef)
                val currentCredits = (snap.getLong("credits") ?: 0L).toInt()
                tx.update(
                    userDocRef,
                    mapOf(
                        "credits" to (currentCredits + boundedAmount),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userDocRef.path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferredProvider(provider: VideoProvider): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required"))
        val docRef = db.collection("users").document(uid)
        return try {
            docRef.update(
                mapOf(
                    "preferredProvider" to provider.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun claimCreditBoost(): Result<Unit> = refundCreditsForFailure(25)

    suspend fun deleteVideo(videoId: String): Result<Unit> {
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in required"))
        val docRef = db.collection("users").document(uid).collection("videos").document(videoId)
        return try {
            require(videoId.isNotBlank())
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }
}
