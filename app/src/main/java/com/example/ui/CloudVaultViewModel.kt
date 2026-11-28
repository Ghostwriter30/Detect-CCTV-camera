package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.firebase.CloudCameraRecord
import com.example.data.firebase.CloudGameScore
import com.example.data.firebase.CloudSecurityNote
import com.example.data.firebase.CloudVaultRepository
import com.example.data.local.DetectedCameraEntity
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface VaultStreamState<out T> {
    data object Loading : VaultStreamState<Nothing>
    data class Success<T>(val data: T) : VaultStreamState<T>
    data class Error(val message: String) : VaultStreamState<Nothing>
}

class CloudVaultViewModel(
    private val repository: CloudVaultRepository,
    private val currentUserId: String
) : ViewModel() {

    val camerasState: StateFlow<VaultStreamState<List<CloudCameraRecord>>> =
        repository.observeCameras(currentUserId)
            .map<List<CloudCameraRecord>, VaultStreamState<List<CloudCameraRecord>>> {
                VaultStreamState.Success(it)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing cloud cameras", root)
                emit(VaultStreamState.Error(root.message ?: "Failed to sync cloud cameras."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = VaultStreamState.Loading
            )

    val notesState: StateFlow<VaultStreamState<List<CloudSecurityNote>>> =
        repository.observeSecurityNotes(currentUserId)
            .map<List<CloudSecurityNote>, VaultStreamState<List<CloudSecurityNote>>> {
                VaultStreamState.Success(it)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing security notes", root)
                emit(VaultStreamState.Error(root.message ?: "Failed to load security notes."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = VaultStreamState.Loading
            )

    val gameScoresState: StateFlow<VaultStreamState<List<CloudGameScore>>> =
        repository.observeGameScores(currentUserId)
            .map<List<CloudGameScore>, VaultStreamState<List<CloudGameScore>>> {
                VaultStreamState.Success(it)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Error observing game scores", root)
                emit(VaultStreamState.Error(root.message ?: "Failed to load leaderboard."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = VaultStreamState.Loading
            )

    private val _vaultNotice = MutableStateFlow<String?>(null)
    val vaultNotice: StateFlow<String?> = _vaultNotice.asStateFlow()

    fun syncCamerasToCloud(localCameras: List<DetectedCameraEntity>) {
        if (localCameras.isEmpty()) {
            _vaultNotice.value = "No detected cameras in Room registry to sync yet."
            return
        }
        viewModelScope.launch {
            var synced = 0
            var failed = 0
            localCameras.take(25).forEach { cam ->
                val result = repository.syncCamera(currentUserId, cam)
                if (result.isSuccess) synced++ else failed++
            }
            _vaultNotice.value = if (failed == 0) {
                "Synced $synced camera records to Firestore Cloud Vault."
            } else {
                "Synced $synced cameras ($failed failed)."
            }
        }
    }

    fun updateCloudCameraStatus(cameraId: String, newStatus: String) {
        viewModelScope.launch {
            val result = repository.updateCloudCameraStatus(currentUserId, cameraId, newStatus)
            if (result.isFailure) {
                _vaultNotice.value = result.exceptionOrNull()?.localizedMessage ?: "Failed to update camera."
            }
        }
    }

    fun deleteCloudCamera(cameraId: String) {
        viewModelScope.launch {
            val result = repository.deleteCamera(currentUserId, cameraId)
            if (result.isFailure) {
                _vaultNotice.value = result.exceptionOrNull()?.localizedMessage ?: "Failed to delete camera."
            }
        }
    }

    fun saveSecurityNote(title: String, category: String, content: String, modelUsed: String) {
        viewModelScope.launch {
            val result = repository.saveSecurityNote(currentUserId, title, category, content, modelUsed)
            _vaultNotice.value = if (result.isSuccess) {
                "Saved \"$title\" to Cloud Vault."
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Failed to save note."
            }
        }
    }

    fun deleteSecurityNote(noteId: String) {
        viewModelScope.launch {
            val result = repository.deleteSecurityNote(currentUserId, noteId)
            if (result.isFailure) {
                _vaultNotice.value = result.exceptionOrNull()?.localizedMessage ?: "Failed to delete note."
            }
        }
    }

    fun saveGameScore(score: Int, waveReached: Int, threatsNeutralized: Int, mode: String = "STANDARD") {
        viewModelScope.launch {
            val result = repository.saveGameScore(currentUserId, score, waveReached, threatsNeutralized, mode)
            _vaultNotice.value = if (result.isSuccess) {
                "Score $score saved to Cloud Vault."
            } else {
                result.exceptionOrNull()?.localizedMessage ?: "Failed to save score."
            }
        }
    }

    fun clearNotice() {
        _vaultNotice.value = null
    }

    companion object {
        private const val TAG = "CloudVaultVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L

        fun provideFactory(currentUserId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                CloudVaultViewModel(CloudVaultRepository(db), currentUserId)
            }
        }
    }
}
