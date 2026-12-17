package com.example.ai.download

import android.content.Context
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow

class AiDownloadCenterViewModel(
    appContext: Context,
    private val downloadManager: AiModelDownloadManager = AiModelDownloadManager.getInstance(appContext)
) : ViewModel() {

    val uiState: StateFlow<AiDownloadUiState> = downloadManager.uiState

    fun refreshStatus() {
        downloadManager.refreshStorageAndStatus()
    }

    fun startOrResumeInstall() {
        downloadManager.startOrResumeInstall()
    }

    fun pauseDownload() {
        downloadManager.pauseDownload()
    }

    fun resumeDownload() {
        downloadManager.resumeDownload()
    }

    fun retryFailed() {
        downloadManager.retryFailed()
    }

    fun cancelDownload() {
        downloadManager.cancelDownload()
    }

    fun deleteDownloadedAiFiles() {
        downloadManager.deleteDownloadedAiFiles()
    }
}
