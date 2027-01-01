package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ConversionRecord
import com.example.data.local.ConversionRepository
import com.example.hdr.ConversionProgress
import com.example.hdr.DeviceHdrCapabilities
import com.example.hdr.DeviceHdrProbe
import com.example.hdr.HdrTargetFormat
import com.example.hdr.HdrVerificationReport
import com.example.hdr.HdrVideoEngine
import com.example.hdr.MasteringPreset
import com.example.hdr.PipelinePhase
import com.example.hdr.UltraHdrPhotoEngine
import com.example.hdr.VideoMetadata
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StudioUiState(
    val capabilities: DeviceHdrCapabilities,
    // Video tab state
    val selectedVideo: VideoMetadata? = null,
    val videoProbing: Boolean = false,
    val videoTargetFormat: HdrTargetFormat = HdrTargetFormat.HDR10,
    val videoMasteringPreset: MasteringPreset = MasteringPreset.NIT_1000,
    val highlightStrength: Float = 1.0f,
    val saturationBoost: Float = 1.08f,
    val keepAudioPassthrough: Boolean = true,
    val autoSaveToGallery: Boolean = true,
    val videoProgress: ConversionProgress = ConversionProgress(),
    val videoReport: HdrVerificationReport? = null,
    val videoError: String? = null,
    val isVideoRunning: Boolean = false,
    // Photo tab state
    val selectedPhotoUri: Uri? = null,
    val photoBundle: UltraHdrPhotoEngine.PhotoPreviewBundle? = null,
    val photoLoading: Boolean = false,
    val photoGainBoostStops: Float = 2.0f,
    val photoExport4k: Boolean = true,
    val photoMasteringPreset: MasteringPreset = MasteringPreset.NIT_1000,
    val motionTargetFormat: HdrTargetFormat = HdrTargetFormat.HDR10,
    val showGainMapOverlay: Boolean = false,
    val compareSplitFraction: Float = 0.5f,
    val photoProgress: ConversionProgress = ConversionProgress(),
    val photoReport: HdrVerificationReport? = null,
    val photoError: String? = null,
    val isPhotoRunning: Boolean = false,
)

class MainViewModel(
    application: Application,
    private val repository: ConversionRepository,
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        StudioUiState(capabilities = DeviceHdrProbe.probe())
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val history: StateFlow<List<ConversionRecord>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var activeVideoJob: Job? = null
    private var activePhotoJob: Job? = null
    private var previewRefreshJob: Job? = null

    init {
        refreshPhotoPreview(uri = null, boostStops = 2.0f)
    }

    // --- Video Controls ---

    fun onVideoSelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(videoProbing = true, videoError = null, videoReport = null) }
            HdrVideoEngine.probeVideo(getApplication(), uri)
                .onSuccess { meta ->
                    _uiState.update { it.copy(selectedVideo = meta, videoProbing = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(videoProbing = false, videoError = "Could not inspect video: ${err.message}")
                    }
                }
        }
    }

    fun selectVideoFormat(format: HdrTargetFormat) {
        _uiState.update { it.copy(videoTargetFormat = format, videoError = null) }
    }

    fun selectVideoMastering(preset: MasteringPreset) {
        _uiState.update { it.copy(videoMasteringPreset = preset) }
    }

    fun setHighlightStrength(value: Float) {
        _uiState.update { it.copy(highlightStrength = value) }
    }

    fun setSaturationBoost(value: Float) {
        _uiState.update { it.copy(saturationBoost = value) }
    }

    fun setKeepAudioPassthrough(enabled: Boolean) {
        _uiState.update { it.copy(keepAudioPassthrough = enabled) }
    }

    fun setAutoSaveToGallery(enabled: Boolean) {
        _uiState.update { it.copy(autoSaveToGallery = enabled) }
    }

    fun startVideoConversion() {
        val state = _uiState.value
        val metadata = state.selectedVideo ?: return
        if (state.isVideoRunning) return

        activeVideoJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isVideoRunning = true,
                    videoError = null,
                    videoReport = null,
                    videoProgress = ConversionProgress(PipelinePhase.PROBING, 0.02f, "Starting engine…"),
                )
            }
            val result = HdrVideoEngine.convertVideo(
                context = getApplication(),
                metadata = metadata,
                targetFormat = state.videoTargetFormat,
                masteringPreset = state.videoMasteringPreset,
                highlightStrength = state.highlightStrength,
                saturationBoost = state.saturationBoost,
                keepAudio = state.keepAudioPassthrough,
                autoSaveToGallery = state.autoSaveToGallery,
                capabilities = state.capabilities,
                onProgress = { prog ->
                    _uiState.update { it.copy(videoProgress = prog) }
                },
            )
            result.onSuccess { report ->
                _uiState.update { it.copy(isVideoRunning = false, videoReport = report) }
                saveHistoryRecord("VIDEO", state.videoTargetFormat.id, report)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isVideoRunning = false,
                        videoError = err.message ?: "Video conversion failed",
                        videoProgress = ConversionProgress(PipelinePhase.ERROR, 0f, err.message ?: "Error"),
                    )
                }
            }
        }
    }

    fun cancelVideoConversion() {
        activeVideoJob?.cancel()
        activeVideoJob = null
        _uiState.update {
            it.copy(
                isVideoRunning = false,
                videoProgress = ConversionProgress(PipelinePhase.CANCELLED, 0f, "Cancelled — original untouched"),
            )
        }
    }

    // --- Photo & 60fps Motion Controls ---

    fun onPhotoSelected(uri: Uri) {
        _uiState.update { it.copy(selectedPhotoUri = uri, photoReport = null, photoError = null) }
        refreshPhotoPreview(uri, _uiState.value.photoGainBoostStops)
    }

    fun resetToSamplePhoto() {
        _uiState.update { it.copy(selectedPhotoUri = null, photoReport = null, photoError = null) }
        refreshPhotoPreview(null, _uiState.value.photoGainBoostStops)
    }

    fun setPhotoGainBoost(stops: Float) {
        _uiState.update { it.copy(photoGainBoostStops = stops) }
        refreshPhotoPreview(_uiState.value.selectedPhotoUri, stops)
    }

    fun setPhotoExport4k(enabled: Boolean) {
        _uiState.update { it.copy(photoExport4k = enabled) }
    }

    fun setPhotoMasteringPreset(preset: MasteringPreset) {
        _uiState.update { it.copy(photoMasteringPreset = preset) }
    }

    fun setMotionTargetFormat(format: HdrTargetFormat) {
        _uiState.update { it.copy(motionTargetFormat = format) }
    }

    fun toggleGainMapOverlay() {
        _uiState.update { it.copy(showGainMapOverlay = !it.showGainMapOverlay) }
    }

    fun setCompareSplit(fraction: Float) {
        _uiState.update { it.copy(compareSplitFraction = fraction.coerceIn(0.05f, 0.95f)) }
    }

    private fun refreshPhotoPreview(uri: Uri?, boostStops: Float) {
        previewRefreshJob?.cancel()
        previewRefreshJob = viewModelScope.launch {
            _uiState.update { it.copy(photoLoading = it.photoBundle == null) }
            UltraHdrPhotoEngine.loadPhotoBundle(getApplication(), uri, boostStops)
                .onSuccess { bundle ->
                    _uiState.update { it.copy(photoBundle = bundle, photoLoading = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(photoLoading = false, photoError = err.message) }
                }
        }
    }

    fun exportUltraHdrPhoto() {
        val state = _uiState.value
        if (state.isPhotoRunning) return
        val name = state.photoBundle?.displayName ?: "photo_hdr.jpg"

        activePhotoJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPhotoRunning = true,
                    photoReport = null,
                    photoError = null,
                    photoProgress = ConversionProgress(PipelinePhase.PROBING, 0.05f, "Preparing Ultra HDR export…"),
                )
            }
            UltraHdrPhotoEngine.exportUltraHdrPhoto4k(
                context = getApplication(),
                uri = state.selectedPhotoUri,
                displayName = name,
                masteringPreset = state.photoMasteringPreset,
                gainBoostStops = state.photoGainBoostStops,
                export4k = state.photoExport4k,
                autoSaveToGallery = state.autoSaveToGallery,
                onProgress = { p -> _uiState.update { it.copy(photoProgress = p) } },
            ).onSuccess { report ->
                _uiState.update { it.copy(isPhotoRunning = false, photoReport = report) }
                saveHistoryRecord("PHOTO_UHDR", "ULTRA_HDR", report)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isPhotoRunning = false,
                        photoError = err.message ?: "Ultra HDR export failed",
                    )
                }
            }
        }
    }

    fun exportMotionClip60fps() {
        val state = _uiState.value
        if (state.isPhotoRunning) return
        val name = state.photoBundle?.displayName ?: "motion_photo.jpg"

        activePhotoJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPhotoRunning = true,
                    photoReport = null,
                    photoError = null,
                    photoProgress = ConversionProgress(PipelinePhase.PROBING, 0.04f, "Preparing 3s 60 fps HDR clip…"),
                )
            }
            UltraHdrPhotoEngine.exportMotionClip4k60(
                context = getApplication(),
                uri = state.selectedPhotoUri,
                displayName = name,
                targetFormat = state.motionTargetFormat,
                masteringPreset = state.photoMasteringPreset,
                gainBoostStops = state.photoGainBoostStops,
                capabilities = state.capabilities,
                autoSaveToGallery = state.autoSaveToGallery,
                onProgress = { p -> _uiState.update { it.copy(photoProgress = p) } },
            ).onSuccess { report ->
                _uiState.update { it.copy(isPhotoRunning = false, photoReport = report) }
                saveHistoryRecord("MOTION_CLIP", "MOTION_60_${state.motionTargetFormat.id}", report)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isPhotoRunning = false,
                        photoError = err.message ?: "60 fps motion clip export failed",
                    )
                }
            }
        }
    }

    fun cancelPhotoJob() {
        activePhotoJob?.cancel()
        activePhotoJob = null
        _uiState.update {
            it.copy(
                isPhotoRunning = false,
                photoProgress = ConversionProgress(PipelinePhase.CANCELLED, 0f, "Cancelled"),
            )
        }
    }

    // --- History Controls ---

    private fun saveHistoryRecord(mediaType: String, formatId: String, report: HdrVerificationReport) {
        viewModelScope.launch {
            repository.recordConversion(
                ConversionRecord(
                    mediaType = mediaType,
                    displayName = report.outputFileName,
                    outputUri = report.galleryUri ?: report.outputPath.orEmpty(),
                    targetFormat = formatId,
                    resolution = "${report.width}×${report.height}",
                    fps = if (report.fps > 0f) "${report.fps.toInt()} fps" else "Still",
                    bitrateMbps = report.bitrateMbps,
                    maxCllNits = report.maxCllNits ?: 0,
                    maxFallNits = report.maxFallNits ?: 0,
                    colorTransfer = report.colorTransferLabel,
                    colorStandard = report.colorStandardLabel,
                    bitDepthLabel = report.eglBitDepthLabel,
                    verifiedPassed = report.passed && (report.isTrueHdrEncoded || report.hasGainMapVerified),
                    verificationSummary = report.notes.firstOrNull() ?: report.profileLabel,
                    fileSizeBytes = report.fileSizeBytes,
                    durationMs = report.durationMs,
                    savedToGallery = report.savedToGallery,
                )
            )
        }
    }

    fun deleteHistoryRecord(id: Long) {
        viewModelScope.launch { repository.deleteRecord(id) }
    }

    fun clearAllHistory() {
        viewModelScope.launch { repository.clearHistory() }
    }

    fun refreshCapabilities() {
        _uiState.update { it.copy(capabilities = DeviceHdrProbe.probe()) }
    }

    class Factory(
        private val application: Application,
        private val repository: ConversionRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(application, repository) as T
        }
    }
}
