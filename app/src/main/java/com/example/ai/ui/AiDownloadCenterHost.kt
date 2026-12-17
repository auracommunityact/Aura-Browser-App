package com.example.ai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.download.AiDownloadCenterViewModel
import com.example.navigation.AuraDestination
import com.example.ui.BrowserViewModel

@Composable
fun AiDownloadCenterDestinationHost(
    viewModel: BrowserViewModel,
    aiDownloadCenterViewModel: AiDownloadCenterViewModel
) {
    val uiState by aiDownloadCenterViewModel.uiState.collectAsStateWithLifecycle()

    AiDownloadCenterScreen(
        uiState = uiState,
        onRefreshStatus = { aiDownloadCenterViewModel.refreshStatus() },
        onDownloadAndInstall = { aiDownloadCenterViewModel.startOrResumeInstall() },
        onPause = { aiDownloadCenterViewModel.pauseDownload() },
        onResume = { aiDownloadCenterViewModel.resumeDownload() },
        onCancel = { aiDownloadCenterViewModel.cancelDownload() },
        onRetryFailed = { aiDownloadCenterViewModel.retryFailed() },
        onDeleteFiles = { aiDownloadCenterViewModel.deleteDownloadedAiFiles() },
        onOpenAiAssistant = { viewModel.navigateTo(AuraDestination.AiAssistant) },
        onBack = { viewModel.returnToMainView() }
    )
}
