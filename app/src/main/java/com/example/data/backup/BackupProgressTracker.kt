package com.example.data.backup

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class BackupPhase {
    IDLE,
    PREPARING,
    PACKAGING,
    COMPRESSING,
    UPLOADING,
    VERIFYING,
    DOWNLOADING,
    RESTORING,
    COMPLETED,
    ERROR
}

data class BackupProgressState(
    val phase: BackupPhase = BackupPhase.IDLE,
    val percent: Int = 0,
    val bytesTransferred: Long = 0L,
    val totalBytes: Long = 0L,
    val statusMessage: String = "",
    val isIndeterminate: Boolean = false,
    val errorDetail: String? = null,
    val updatedAt: Long = 0L
) {
    val isActive: Boolean
        get() = phase == BackupPhase.PREPARING ||
            phase == BackupPhase.PACKAGING ||
            phase == BackupPhase.COMPRESSING ||
            phase == BackupPhase.UPLOADING ||
            phase == BackupPhase.VERIFYING ||
            phase == BackupPhase.DOWNLOADING ||
            phase == BackupPhase.RESTORING
}

object BackupProgressTracker {
    private val _state = MutableStateFlow(BackupProgressState())
    val state: StateFlow<BackupProgressState> = _state.asStateFlow()

    fun start(phase: BackupPhase, statusMessage: String) {
        update(
            phase = phase,
            percent = 0,
            bytesTransferred = 0L,
            totalBytes = 0L,
            statusMessage = statusMessage,
            isIndeterminate = true
        )
    }

    fun updateUpload(bytesSent: Long, totalBytes: Long, percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        update(
            phase = BackupPhase.UPLOADING,
            percent = clamped,
            bytesTransferred = bytesSent,
            totalBytes = totalBytes,
            statusMessage = "Uploading to Google Drive... $clamped% Completed",
            isIndeterminate = totalBytes <= 0L
        )
    }

    fun updateDownload(bytesRead: Long, totalBytes: Long, percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        update(
            phase = BackupPhase.DOWNLOADING,
            percent = clamped,
            bytesTransferred = bytesRead,
            totalBytes = totalBytes,
            statusMessage = "Downloading from Google Drive... $clamped%",
            isIndeterminate = totalBytes <= 0L
        )
    }

    fun complete(statusMessage: String) {
        val prev = _state.value
        update(
            phase = BackupPhase.COMPLETED,
            percent = 100,
            bytesTransferred = prev.totalBytes.takeIf { it > 0L } ?: prev.bytesTransferred,
            totalBytes = prev.totalBytes,
            statusMessage = statusMessage,
            isIndeterminate = false
        )
    }

    fun fail(errorMessage: String) {
        val prev = _state.value
        update(
            phase = BackupPhase.ERROR,
            percent = prev.percent,
            bytesTransferred = prev.bytesTransferred,
            totalBytes = prev.totalBytes,
            statusMessage = errorMessage,
            isIndeterminate = false,
            errorDetail = errorMessage
        )
    }

    fun update(
        phase: BackupPhase,
        percent: Int = 0,
        bytesTransferred: Long = 0L,
        totalBytes: Long = 0L,
        statusMessage: String = "",
        isIndeterminate: Boolean = false,
        errorDetail: String? = null
    ) {
        _state.value = BackupProgressState(
            phase = phase,
            percent = percent.coerceIn(0, 100),
            bytesTransferred = bytesTransferred.coerceAtLeast(0L),
            totalBytes = totalBytes.coerceAtLeast(0L),
            statusMessage = statusMessage,
            isIndeterminate = isIndeterminate,
            errorDetail = errorDetail,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun reset() {
        _state.value = BackupProgressState()
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            else -> "$safe B"
        }
    }
}
