package com.zenflix.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zenflix.core.model.AppUpdateInfo
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.vm.AppUpdateUiState
import com.zenflix.core.ui.vm.UpdateDialogState

@Composable
fun ObserveResumeForUpdateInstaller(onResumed: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
fun MobileAppUpdateDialog(
    state: AppUpdateUiState,
    onDownload: (AppUpdateInfo) -> Unit,
    onSkip: (AppUpdateInfo) -> Unit,
    onOpenInstallPermission: () -> Unit,
    onInstallReady: () -> Unit,
    onDismiss: () -> Unit
) {
    val dialog = state.dialog
    if (dialog is UpdateDialogState.Hidden) return

    when (dialog) {
        UpdateDialogState.Checking -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ZenflixColors.SurfaceElevated,
                title = { Text("Checking for Updates", color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Checking GitHub releases for a newer Zenflix version...", color = ZenflixColors.OnSurfaceMuted, fontSize = 14.sp)
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            )
        }

        is UpdateDialogState.Available -> {
            val sizeLabel = "%.1f MB".format((dialog.info.sizeBytes / (1024f * 1024f)).coerceAtLeast(0.1f))
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ZenflixColors.SurfaceElevated,
                title = {
                    Text(
                        "Update Available (${dialog.info.versionTag})",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Installed: v${state.currentVersion}  •  Download: $sizeLabel (${dialog.info.apkName})",
                            color = ZenflixColors.Secondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        val notes = dialog.info.releaseNotes.ifBlank {
                            "Includes the latest improvements and fixes for Zenflix."
                        }
                        Text(notes, color = ZenflixColors.OnSurface, fontSize = 14.sp)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onDownload(dialog.info) },
                        colors = ButtonDefaults.buttonColors(containerColor = ZenflixColors.Primary)
                    ) {
                        Text("Update Now", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = { onSkip(dialog.info) }) {
                            Text("Skip", color = ZenflixColors.OnSurfaceMuted)
                        }
                        TextButton(onClick = onDismiss) {
                            Text("Later", color = Color.White)
                        }
                    }
                }
            )
        }

        is UpdateDialogState.Downloading -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = ZenflixColors.SurfaceElevated,
                title = { Text("Downloading ${dialog.info.versionTag}", color = Color.White, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LinearProgressIndicator(
                            progress = { dialog.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "${dialog.progressPercent}%  (${"%.1f".format(dialog.downloadedMb)} / ${"%.1f".format(dialog.totalMb)} MB)",
                            color = ZenflixColors.Secondary,
                            fontSize = 13.sp
                        )
                        Text(
                            "SHA-256 verification runs automatically before installation.",
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = 12.sp
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = Color.White) }
                }
            )
        }

        is UpdateDialogState.ReadyToInstall -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ZenflixColors.SurfaceElevated,
                title = {
                    Text(
                        if (dialog.needsInstallPermission) "Allow App Updates" else "Ready to Install",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        if (dialog.needsInstallPermission) {
                            "Android needs one-time permission to install updates from Zenflix. Tap Allow in Settings and press Back to continue installing ${dialog.info.versionTag}."
                        } else {
                            "Update package verified. Tap Install if the Android prompt did not appear."
                        },
                        color = ZenflixColors.OnSurface,
                        fontSize = 14.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (dialog.needsInstallPermission) onOpenInstallPermission()
                            else onInstallReady()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ZenflixColors.Primary)
                    ) {
                        Text(if (dialog.needsInstallPermission) "Open Settings" else "Install")
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text("Close", color = Color.White) }
                }
            )
        }

        is UpdateDialogState.Failed -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = ZenflixColors.SurfaceElevated,
                title = { Text("Update Failed", color = Color.White, fontWeight = FontWeight.Bold) },
                text = { Text(dialog.message, color = ZenflixColors.OnSurface, fontSize = 14.sp) },
                confirmButton = {
                    if (dialog.info != null) {
                        Button(onClick = { onDownload(dialog.info) }) { Text("Retry") }
                    } else {
                        TextButton(onClick = onDismiss) { Text("OK", color = Color.White) }
                    }
                },
                dismissButton = {
                    if (dialog.info != null) {
                        TextButton(onClick = onDismiss) { Text("Close", color = Color.White) }
                    }
                }
            )
        }

        UpdateDialogState.Hidden -> Unit
    }
}

@Composable
fun TvAppUpdateDialog(
    state: AppUpdateUiState,
    onDownload: (AppUpdateInfo) -> Unit,
    onSkip: (AppUpdateInfo) -> Unit,
    onOpenInstallPermission: () -> Unit,
    onInstallReady: () -> Unit,
    onDismiss: () -> Unit
) {
    val dialog = state.dialog
    if (dialog is UpdateDialogState.Hidden) return

    val primaryFocus = remember { FocusRequester() }
    LaunchedEffect(dialog::class) {
        runCatching { primaryFocus.requestFocus() }
    }

    Dialog(onDismissRequest = {
        if (dialog !is UpdateDialogState.Downloading) onDismiss()
    }) {
        Surface(
            color = ZenflixColors.SurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, ZenflixColors.Secondary.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(min = 380.dp, max = 560.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                when (dialog) {
                    UpdateDialogState.Checking -> {
                        Text("Checking for Updates", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.focusRequester(primaryFocus)
                        ) {
                            Text("Cancel", color = Color.White)
                        }
                    }

                    is UpdateDialogState.Available -> {
                        val sizeLabel = "%.1f MB".format((dialog.info.sizeBytes / (1024f * 1024f)).coerceAtLeast(0.1f))
                        Text("Zenflix ${dialog.info.versionTag} Available", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Current: v${state.currentVersion}  •  Update size: $sizeLabel",
                            color = ZenflixColors.Secondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            dialog.info.releaseNotes.ifBlank { "Press Update Now with your remote to install inside the app." },
                            color = ZenflixColors.OnSurface,
                            fontSize = 14.sp,
                            maxLines = 8
                        )
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = { onDownload(dialog.info) },
                                colors = ButtonDefaults.buttonColors(containerColor = ZenflixColors.Primary),
                                modifier = Modifier.focusRequester(primaryFocus)
                            ) {
                                Text("Update Now", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = onDismiss) {
                                Text("Later", color = Color.White)
                            }
                            TextButton(onClick = { onSkip(dialog.info) }) {
                                Text("Skip Version", color = ZenflixColors.OnSurfaceMuted)
                            }
                        }
                    }

                    is UpdateDialogState.Downloading -> {
                        Text("Downloading ${dialog.info.versionTag}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { dialog.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${dialog.progressPercent}%  (${"%.1f".format(dialog.downloadedMb)} / ${"%.1f".format(dialog.totalMb)} MB)",
                            color = ZenflixColors.Secondary,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier.focusRequester(primaryFocus)
                        ) {
                            Text("Cancel", color = Color.White)
                        }
                    }

                    is UpdateDialogState.ReadyToInstall -> {
                        Text(
                            if (dialog.needsInstallPermission) "Permission Required on Android TV" else "Ready to Install",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (dialog.needsInstallPermission) {
                                "Allow Zenflix to install updates in Android TV settings, then press Back on your remote to continue."
                            } else {
                                "APK verified. Select Install if the system installer did not appear."
                            },
                            color = ZenflixColors.OnSurface,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = {
                                    if (dialog.needsInstallPermission) onOpenInstallPermission()
                                    else onInstallReady()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = ZenflixColors.Primary),
                                modifier = Modifier.focusRequester(primaryFocus)
                            ) {
                                Text(if (dialog.needsInstallPermission) "Open TV Settings" else "Install")
                            }
                            OutlinedButton(onClick = onDismiss) {
                                Text("Close", color = Color.White)
                            }
                        }
                    }

                    is UpdateDialogState.Failed -> {
                        Text("Update Failed", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Text(dialog.message, color = ZenflixColors.OnSurface, fontSize = 14.sp)
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (dialog.info != null) {
                                Button(
                                    onClick = { onDownload(dialog.info) },
                                    modifier = Modifier.focusRequester(primaryFocus)
                                ) { Text("Retry") }
                            }
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = if (dialog.info == null) Modifier.focusRequester(primaryFocus) else Modifier
                            ) { Text("Close", color = Color.White) }
                        }
                    }

                    UpdateDialogState.Hidden -> Unit
                }
            }
        }
    }
}
