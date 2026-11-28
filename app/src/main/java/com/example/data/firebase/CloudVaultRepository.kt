package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.local.DetectedCameraEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CloudVaultRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUid: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Sign in with Google to access Cloud Vault.")
        if (expectedUid != null && uid != expectedUid) {
            throw IllegalStateException("Signed-in account changed; refusing cross-user write.")
        }
        return uid
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        return cleaned.ifBlank { "cam_${System.currentTimeMillis()}" }
    }

    fun observeCameras(userId: String): Flow<List<CloudCameraRecord>> = flow {
        requireUserId(userId)
        val path = "users/$userId/cameras"
        emitAll(
            db.collection("users").document(userId).collection("cameras")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudCameraRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSecurityNotes(userId: String): Flow<List<CloudSecurityNote>> = flow {
        requireUserId(userId)
        val path = "users/$userId/security_notes"
        emitAll(
            db.collection("users").document(userId).collection("security_notes")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudSecurityNote::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeGameScores(userId: String): Flow<List<CloudGameScore>> = flow {
        requireUserId(userId)
        val path = "users/$userId/game_scores"
        emitAll(
            db.collection("users").document(userId).collection("game_scores")
                .orderBy("score", Query.Direction.DESCENDING)
                .limit(20)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudGameScore::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun syncCamera(userId: String, camera: DetectedCameraEntity): Result<Unit> {
        val docId = sanitizeDocId(camera.cameraKey)
        val docPath = "users/$userId/cameras/$docId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid).collection("cameras").document(docId)
            val existingSnap = docRef.get().await()

            val cleanName = camera.displayName.trim().ifBlank { "Detected Camera" }.take(100)
            val cleanAddress = camera.address.trim().ifBlank { "unknown" }.take(128)
            val cleanVendor = camera.vendor.trim().ifBlank { "Unknown" }.take(80)
            val cleanSource = camera.discoverySource.takeIf {
                it in setOf("BLE", "WIFI_AP", "LAN_HOST", "MANUAL")
            } ?: "LAN_HOST"
            val cleanStatus = camera.status.takeIf {
                it in setOf(
                    "ACTIVE_IN_RANGE",
                    "ACTIVE_OUT_OF_RANGE",
                    "OFFLINE_STALE",
                    "VERIFIED_SAFE",
                    "BLOCKED_FLAGGED"
                )
            } ?: "ACTIVE_IN_RANGE"
            val clampedDistance = camera.distanceMeters.toDouble().coerceIn(0.0, 500.0)
            val clampedRssi = camera.rssiDbm.coerceIn(-120, 0).toLong()
            val cleanPorts = camera.openPortsCsv.take(120)

            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "vendor" to cleanVendor,
                        "status" to cleanStatus,
                        "distanceMeters" to clampedDistance,
                        "rssiDbm" to clampedRssi,
                        "openPorts" to cleanPorts,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "cameraKey" to sanitizeDocId(camera.cameraKey),
                    "displayName" to cleanName,
                    "address" to cleanAddress,
                    "vendor" to cleanVendor,
                    "discoverySource" to cleanSource,
                    "status" to cleanStatus,
                    "distanceMeters" to clampedDistance,
                    "rssiDbm" to clampedRssi,
                    "openPorts" to cleanPorts,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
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

    suspend fun updateCloudCameraStatus(
        userId: String,
        cameraId: String,
        newStatus: String,
        notes: String? = null
    ): Result<Unit> {
        val docPath = "users/$userId/cameras/$cameraId"
        return try {
            val uid = requireUserId(userId)
            require(cameraId.isNotBlank()) { "Camera ID must not be blank." }
            require(
                newStatus in setOf(
                    "ACTIVE_IN_RANGE",
                    "ACTIVE_OUT_OF_RANGE",
                    "OFFLINE_STALE",
                    "VERIFIED_SAFE",
                    "BLOCKED_FLAGGED"
                )
            ) { "Invalid camera status." }
            val updateMap = mutableMapOf<String, Any>(
                "status" to newStatus,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!notes.isNullOrBlank()) {
                updateMap["notes"] = notes.trim().take(300)
            }
            db.collection("users").document(uid)
                .collection("cameras").document(cameraId)
                .update(updateMap)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCamera(userId: String, cameraId: String): Result<Unit> {
        val docPath = "users/$userId/cameras/$cameraId"
        return try {
            val uid = requireUserId(userId)
            require(cameraId.isNotBlank()) { "Camera ID must not be blank." }
            db.collection("users").document(uid)
                .collection("cameras").document(cameraId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveSecurityNote(
        userId: String,
        title: String,
        category: String,
        content: String,
        modelUsed: String
    ): Result<Unit> {
        val path = "users/$userId/security_notes"
        return try {
            val uid = requireUserId(userId)
            val cleanTitle = title.trim().ifBlank { "Security Brief" }.take(120)
            val cleanContent = content.trim().ifBlank { "No details recorded." }.take(4000)
            val cleanCategory = category.takeIf {
                it in setOf("AI_BRIEF", "AUDIO_TRANSCRIPT", "IMAGE_ANALYSIS", "INCIDENT_LOG")
            } ?: "AI_BRIEF"
            val cleanModel = modelUsed.trim().ifBlank { "gemini-3.8-flash" }.take(80)

            val docRef = db.collection("users").document(uid)
                .collection("security_notes").document()
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "category" to cleanCategory,
                    "content" to cleanContent,
                    "modelUsed" to cleanModel,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSecurityNote(userId: String, noteId: String): Result<Unit> {
        val docPath = "users/$userId/security_notes/$noteId"
        return try {
            val uid = requireUserId(userId)
            require(noteId.isNotBlank()) { "Note ID must not be blank." }
            db.collection("users").document(uid)
                .collection("security_notes").document(noteId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveGameScore(
        userId: String,
        score: Int,
        waveReached: Int,
        threatsNeutralized: Int,
        mode: String = "STANDARD"
    ): Result<Unit> {
        val path = "users/$userId/game_scores"
        return try {
            val uid = requireUserId(userId)
            val safeScore = score.coerceIn(0, 10_000_000).toLong()
            val safeWave = waveReached.coerceIn(1, 999).toLong()
            val safeThreats = threatsNeutralized.coerceIn(0, 100_000).toLong()
            val safeMode = if (mode == "BLITZ") "BLITZ" else "STANDARD"

            val docRef = db.collection("users").document(uid)
                .collection("game_scores").document()
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "score" to safeScore,
                    "waveReached" to safeWave,
                    "threatsNeutralized" to safeThreats,
                    "mode" to safeMode,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }
}
