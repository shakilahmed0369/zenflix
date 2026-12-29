package com.zenflix.core.data

import android.content.Context
import android.os.Build
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.AppFlavor
import com.zenflix.core.model.AppUpdateInfo
import com.zenflix.core.network.AppUpdateClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val updateClient: AppUpdateClient,
    private val prefs: ZenflixPrefs
) {
    companion object {
        private const val AUTO_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    }

    suspend fun checkForUpdate(
        currentVersionName: String,
        flavor: AppFlavor,
        force: Boolean
    ): AppUpdateInfo? {
        val now = System.currentTimeMillis()
        if (!force) {
            val lastCheck = prefs.lastUpdateCheckMs.first()
            if (now - lastCheck < AUTO_CHECK_INTERVAL_MS) {
                return null
            }
        }

        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val info = updateClient.fetchLatestUpdate(
            currentVersionName = currentVersionName,
            flavor = flavor,
            supportedAbis = abis
        )
        prefs.markUpdateChecked(now)

        if (!force && info != null) {
            val skipped = prefs.skippedUpdateTag.first()
            if (skipped != null && skipped.equals(info.versionTag, ignoreCase = true)) {
                return null
            }
        }
        return info
    }

    suspend fun skipVersion(versionTag: String) {
        prefs.setSkippedUpdateTag(versionTag)
    }

    suspend fun downloadUpdateApk(
        info: AppUpdateInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File {
        val updatesDir = File(context.cacheDir, "updates")
        if (updatesDir.exists()) {
            updatesDir.listFiles()?.forEach { oldFile ->
                if (!oldFile.name.equals(info.apkName, ignoreCase = true)) {
                    oldFile.delete()
                }
            }
        }
        val safeName = File(info.apkName).name.ifBlank { "zenflix-update.apk" }
        val targetFile = File(updatesDir, safeName)
        return updateClient.downloadApkWithVerification(
            info = info,
            targetFile = targetFile,
            onProgress = onProgress
        )
    }
}
