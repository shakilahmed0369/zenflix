package com.zenflix.core.ui.vm

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zenflix.core.data.AppUpdateRepository
import com.zenflix.core.model.AppFlavor
import com.zenflix.core.model.AppUpdateInfo
import com.zenflix.core.ui.update.AppUpdateInstaller
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

sealed interface UpdateDialogState {
    data object Hidden : UpdateDialogState
    data object Checking : UpdateDialogState
    data class Available(val info: AppUpdateInfo) : UpdateDialogState
    data class Downloading(
        val info: AppUpdateInfo,
        val progressPercent: Int,
        val downloadedMb: Float,
        val totalMb: Float
    ) : UpdateDialogState
    data class ReadyToInstall(
        val info: AppUpdateInfo,
        val apkFile: File,
        val needsInstallPermission: Boolean
    ) : UpdateDialogState
    data class Failed(val message: String, val info: AppUpdateInfo? = null) : UpdateDialogState
}

data class AppUpdateUiState(
    val currentVersion: String = "1.0.0",
    val isChecking: Boolean = false,
    val statusText: String? = null,
    val latestInfo: AppUpdateInfo? = null,
    val dialog: UpdateDialogState = UpdateDialogState.Hidden
)

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val updateRepo: AppUpdateRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AppUpdateUiState())
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var activeFlavor: AppFlavor = AppFlavor.MOBILE
    private var autoChecked = false
    private var downloadJob: Job? = null

    fun initAutoCheck(currentVersionName: String, flavor: AppFlavor) {
        activeFlavor = flavor
        _uiState.update { it.copy(currentVersion = currentVersionName) }
        if (autoChecked) return
        autoChecked = true

        viewModelScope.launch {
            runCatching {
                updateRepo.checkForUpdate(
                    currentVersionName = currentVersionName,
                    flavor = flavor,
                    force = false
                )
            }.onSuccess { info ->
                if (info != null) {
                    _uiState.update {
                        it.copy(
                            latestInfo = info,
                            statusText = "Update available: ${info.versionTag}"
                        )
                    }
                }
            }
        }
    }

    fun openAvailableUpdateDialog() {
        val currentDialog = _uiState.value.dialog
        if (currentDialog is UpdateDialogState.Downloading || currentDialog is UpdateDialogState.ReadyToInstall) {
            return
        }
        val info = _uiState.value.latestInfo ?: return
        _uiState.update {
            it.copy(dialog = UpdateDialogState.Available(info))
        }
    }

    fun checkForUpdatesManual(currentVersionName: String, flavor: AppFlavor) {
        activeFlavor = flavor
        _uiState.update {
            it.copy(
                currentVersion = currentVersionName,
                isChecking = true,
                statusText = "Checking for updates...",
                dialog = UpdateDialogState.Checking
            )
        }

        viewModelScope.launch {
            runCatching {
                updateRepo.checkForUpdate(
                    currentVersionName = currentVersionName,
                    flavor = flavor,
                    force = true
                )
            }.onSuccess { info ->
                if (info != null) {
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            latestInfo = info,
                            statusText = "Update available: ${info.versionTag}",
                            dialog = UpdateDialogState.Available(info)
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isChecking = false,
                            latestInfo = null,
                            statusText = "You are on the latest version (v$currentVersionName)",
                            dialog = UpdateDialogState.Hidden
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isChecking = false,
                        statusText = err.message ?: "Update check failed",
                        dialog = UpdateDialogState.Failed(err.message ?: "Could not check for updates")
                    )
                }
            }
        }
    }

    fun startDownload(info: AppUpdateInfo) {
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            val totalMb = (info.sizeBytes / (1024f * 1024f)).coerceAtLeast(0.1f)
            _uiState.update {
                it.copy(dialog = UpdateDialogState.Downloading(info, 0, 0f, totalMb))
            }

            runCatching {
                updateRepo.downloadUpdateApk(info) { downloaded, total ->
                    val effectiveTotal = if (total > 0L) total else info.sizeBytes
                    val pct = if (effectiveTotal > 0L) {
                        ((downloaded * 100L) / effectiveTotal).toInt().coerceIn(0, 100)
                    } else 0
                    val dlMb = downloaded / (1024f * 1024f)
                    val totMb = (effectiveTotal / (1024f * 1024f)).coerceAtLeast(0.1f)
                    _uiState.update {
                        it.copy(
                            dialog = UpdateDialogState.Downloading(
                                info = info,
                                progressPercent = pct,
                                downloadedMb = dlMb,
                                totalMb = totMb
                            )
                        )
                    }
                }
            }.onSuccess { apkFile ->
                val canInstall = AppUpdateInstaller.canRequestPackageInstalls(context)
                if (canInstall) {
                    launchInstallOrShowError(info, apkFile)
                } else {
                    _uiState.update {
                        it.copy(
                            dialog = UpdateDialogState.ReadyToInstall(
                                info = info,
                                apkFile = apkFile,
                                needsInstallPermission = true
                            )
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        dialog = UpdateDialogState.Failed(
                            message = err.message ?: "Download failed",
                            info = info
                        )
                    )
                }
            }
        }
    }

    fun openInstallPermissionSettings() {
        AppUpdateInstaller.openUnknownAppSourcesSettings(context)
    }

    fun onHostResumed() {
        val dialog = _uiState.value.dialog
        if (dialog is UpdateDialogState.ReadyToInstall && dialog.needsInstallPermission) {
            if (AppUpdateInstaller.canRequestPackageInstalls(context)) {
                launchInstallOrShowError(dialog.info, dialog.apkFile)
            }
        }
    }

    fun triggerReadyInstall() {
        val dialog = _uiState.value.dialog
        if (dialog is UpdateDialogState.ReadyToInstall) {
            if (AppUpdateInstaller.canRequestPackageInstalls(context)) {
                launchInstallOrShowError(dialog.info, dialog.apkFile)
            } else {
                AppUpdateInstaller.openUnknownAppSourcesSettings(context)
            }
        }
    }

    private fun launchInstallOrShowError(info: AppUpdateInfo, apkFile: File) {
        val res = AppUpdateInstaller.launchApkInstall(context, apkFile)
        if (res.isSuccess) {
            _uiState.update {
                it.copy(
                    dialog = UpdateDialogState.ReadyToInstall(
                        info = info,
                        apkFile = apkFile,
                        needsInstallPermission = false
                    )
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    dialog = UpdateDialogState.Failed(
                        message = res.exceptionOrNull()?.message ?: "Could not open system installer",
                        info = info
                    )
                )
            }
        }
    }

    fun skipVersion(info: AppUpdateInfo) {
        viewModelScope.launch {
            updateRepo.skipVersion(info.versionTag)
            _uiState.update {
                it.copy(
                    latestInfo = null,
                    statusText = null,
                    dialog = UpdateDialogState.Hidden
                )
            }
        }
    }

    fun dismissDialog() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update { it.copy(dialog = UpdateDialogState.Hidden) }
    }
}
