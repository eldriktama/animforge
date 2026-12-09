package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiProductionService
import com.example.data.ProjectRepository
import com.example.engine.AudioAnalyzer
import com.example.engine.Mp4VideoRenderer
import com.example.engine.UploadedNarrationAudio
import com.example.model.AnimationProject
import com.example.model.SceneShot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "StudioViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface ProjectsUiState {
    data object Loading : ProjectsUiState
    data class Success(val projects: List<AnimationProject>) : ProjectsUiState
    data class Error(val message: String) : ProjectsUiState
}

sealed interface ProductionUiState {
    data object Idle : ProductionUiState
    data class Producing(val charsStreamed: Int, val stageLabel: String) : ProductionUiState
    data class Error(val message: String) : ProductionUiState
}

sealed interface Mp4RenderUiState {
    data object Idle : Mp4RenderUiState
    data class Rendering(val progress: Float, val status: String) : Mp4RenderUiState
    data class Ready(val file: File) : Mp4RenderUiState
    data class Error(val message: String) : Mp4RenderUiState
}

class StudioViewModel(
    private val repository: ProjectRepository,
    private val aiService: AiProductionService,
    private val currentUserId: String
) : ViewModel() {

    val projectsState: StateFlow<ProjectsUiState> = repository.observeProjects(currentUserId)
        .map<List<AnimationProject>, ProjectsUiState> { projects ->
            if (_selectedProject.value == null && projects.isNotEmpty()) {
                _selectedProject.value = projects.first()
            } else {
                val currentId = _selectedProject.value?.id
                if (!currentId.isNullOrBlank()) {
                    projects.firstOrNull { it.id == currentId }?.let { updated ->
                        _selectedProject.value = updated
                    }
                }
            }
            ProjectsUiState.Success(projects)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing projects", rootError)
            emit(ProjectsUiState.Error(rootError.localizedMessage ?: "Gagal memuat proyek dari cloud."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = ProjectsUiState.Loading
        )

    private val _selectedProject = MutableStateFlow<AnimationProject?>(null)
    val selectedProject: StateFlow<AnimationProject?> = _selectedProject.asStateFlow()

    private val _productionState = MutableStateFlow<ProductionUiState>(ProductionUiState.Idle)
    val productionState: StateFlow<ProductionUiState> = _productionState.asStateFlow()

    private val _uploadedAudio = MutableStateFlow<UploadedNarrationAudio?>(null)
    val uploadedAudio: StateFlow<UploadedNarrationAudio?> = _uploadedAudio.asStateFlow()

    private val _audioImportLoading = MutableStateFlow(false)
    val audioImportLoading: StateFlow<Boolean> = _audioImportLoading.asStateFlow()

    private val _mp4RenderState = MutableStateFlow<Mp4RenderUiState>(Mp4RenderUiState.Idle)
    val mp4RenderState: StateFlow<Mp4RenderUiState> = _mp4RenderState.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    fun selectProject(project: AnimationProject) {
        if (_selectedProject.value?.id != project.id) {
            _uploadedAudio.value = null
            _mp4RenderState.value = Mp4RenderUiState.Idle
        }
        _selectedProject.value = project
    }

    fun clearProductionError() {
        if (_productionState.value is ProductionUiState.Error) {
            _productionState.value = ProductionUiState.Idle
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun notifyMessage(message: String) {
        _actionMessage.value = message
    }

    fun generateNarrationFromMasterPrompt(
        masterPrompt: String,
        previousEpisode: AnimationProject?,
        onSuccess: () -> Unit = {}
    ) {
        val cleanPrompt = masterPrompt.trim()
        if (cleanPrompt.isBlank()) {
            _productionState.value = ProductionUiState.Error("Tuliskan 1 Master Prompt cerita terlebih dahulu.")
            return
        }

        viewModelScope.launch {
            _productionState.value = ProductionUiState.Producing(
                charsStreamed = 0,
                stageLabel = "Menghubungi 18 Direktur AI & menyusun narasi POV..."
            )
            _uploadedAudio.value = null
            _mp4RenderState.value = Mp4RenderUiState.Idle

            try {
                val generated = aiService.generateFromMasterPrompt(
                    userId = currentUserId,
                    masterPrompt = cleanPrompt,
                    previousEpisode = previousEpisode
                ) { charCount ->
                    val label = when {
                        charCount < 500 -> "Menyusun Naskah Narasi POV & Hook..."
                        charCount < 1200 -> "Merancang Karakter Konsisten & Sinematografi..."
                        else -> "Menyelaraskan Adegan, VFX & Audio Cues..."
                    }
                    _productionState.value = ProductionUiState.Producing(charCount, label)
                }

                val saveResult = repository.saveNewProject(generated)
                saveResult.fold(
                    onSuccess = { savedId ->
                        _selectedProject.value = generated.copy(id = savedId)
                        _productionState.value = ProductionUiState.Idle
                        _actionMessage.value = "Narasi siap! Salin teks lalu unggah file audio Anda."
                        onSuccess()
                    },
                    onFailure = { err ->
                        _selectedProject.value = generated
                        _productionState.value = ProductionUiState.Error(
                            "Narasi dibuat, tetapi gagal disimpan ke cloud: ${err.localizedMessage ?: "Kesalahan Firestore"}"
                        )
                    }
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Master prompt generation timed out", e)
                _productionState.value = ProductionUiState.Error(
                    "Pembuatan narasi melebihi batas waktu. Coba lagi."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Master prompt generation failed", e)
                _productionState.value = ProductionUiState.Error(
                    e.localizedMessage ?: "Gagal memproses Master Prompt."
                )
            }
        }
    }

    fun importNarratorAudio(context: Context, uri: Uri) {
        val project = _selectedProject.value ?: return
        viewModelScope.launch {
            _audioImportLoading.value = true
            _mp4RenderState.value = Mp4RenderUiState.Idle
            try {
                val result = AudioAnalyzer.importAndAnalyze(
                    context = context,
                    uri = uri,
                    projectKey = project.id.ifBlank { project.title }
                )
                result.fold(
                    onSuccess = { audio ->
                        _uploadedAudio.value = audio
                        val syncedScenes = AudioAnalyzer.rebalanceScenesToAudioDuration(
                            scenes = project.scenes,
                            totalDurationMs = audio.durationMs
                        )
                        val updated = project.copy(
                            audioDurationMs = audio.durationMs,
                            scenes = syncedScenes
                        )
                        _selectedProject.value = updated
                        if (project.id.isNotBlank()) {
                            repository.updateProject(updated)
                        }
                        val secStr = String.format("%.1f", audio.durationMs / 1000.0)
                        _actionMessage.value = "Audio \"${audio.displayName}\" (${secStr}d) tersinkron ke ${syncedScenes.size} adegan!"
                    },
                    onFailure = { err ->
                        _actionMessage.value = err.localizedMessage ?: "Gagal membaca file audio."
                    }
                )
            } finally {
                _audioImportLoading.value = false
            }
        }
    }

    fun produceMp4Video(context: Context) {
        val project = _selectedProject.value ?: return
        val audio = _uploadedAudio.value
        viewModelScope.launch {
            _mp4RenderState.value = Mp4RenderUiState.Rendering(0.02f, "Memulai render MP4...")
            try {
                val result = Mp4VideoRenderer.renderToMp4(
                    context = context,
                    project = project,
                    audioFile = audio?.localFile,
                    amplitudeEnvelope = audio?.amplitudeEnvelope.orEmpty()
                ) { progress, status ->
                    _mp4RenderState.value = Mp4RenderUiState.Rendering(progress, status)
                }
                result.fold(
                    onSuccess = { mp4File ->
                        _mp4RenderState.value = Mp4RenderUiState.Ready(mp4File)
                        _actionMessage.value = "Video MP4 siap disimpan ke Galeri atau dibagikan!"
                    },
                    onFailure = { err ->
                        _mp4RenderState.value = Mp4RenderUiState.Error(
                            err.localizedMessage ?: "Render MP4 gagal pada perangkat ini."
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _mp4RenderState.value = Mp4RenderUiState.Error(
                    e.localizedMessage ?: "Terjadi kesalahan saat merender MP4."
                )
            }
        }
    }

    fun updateSceneShot(sceneIndex: Int, updatedShot: SceneShot) {
        val project = _selectedProject.value ?: return
        if (sceneIndex !in project.scenes.indices) return
        val newScenes = project.scenes.toMutableList().apply { this[sceneIndex] = updatedShot }
        val updatedProject = project.copy(scenes = newScenes)
        _selectedProject.value = updatedProject
        _mp4RenderState.value = Mp4RenderUiState.Idle

        if (project.id.isNotBlank()) {
            viewModelScope.launch {
                repository.updateProject(updatedProject).fold(
                    onSuccess = { _actionMessage.value = "Shot ${updatedShot.sceneNumber} diperbarui." },
                    onFailure = { err -> _actionMessage.value = "Gagal simpan shot: ${err.localizedMessage}" }
                )
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId).fold(
                onSuccess = {
                    if (_selectedProject.value?.id == projectId) {
                        _selectedProject.value = null
                        _uploadedAudio.value = null
                        _mp4RenderState.value = Mp4RenderUiState.Idle
                    }
                    _actionMessage.value = "Episode dihapus dari cloud."
                },
                onFailure = { err ->
                    _actionMessage.value = "Gagal menghapus episode: ${err.localizedMessage}"
                }
            )
        }
    }
}
