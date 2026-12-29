package com.zenflix.core.network

import com.zenflix.core.model.AppFlavor
import com.zenflix.core.model.AppUpdateInfo
import com.zenflix.core.model.GitHubAssetDto
import com.zenflix.core.model.GitHubReleaseDto
import com.zenflix.core.model.SemverComparator
import com.zenflix.core.model.StaticUpdateManifest
import com.zenflix.core.model.UpdateAssetSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdateClient internal constructor(
    private val okHttp: OkHttpClient,
    private val json: Json,
    private val releaseApiUrl: String,
    private val fallbackManifestUrl: String,
    private val requireHttpsDownloads: Boolean
) {
    @Inject
    constructor(okHttp: OkHttpClient, json: Json) : this(
        okHttp = okHttp,
        json = json,
        releaseApiUrl = DEFAULT_RELEASE_API_URL,
        fallbackManifestUrl = DEFAULT_FALLBACK_MANIFEST_URL,
        requireHttpsDownloads = true
    )

    companion object {
        const val DEFAULT_RELEASE_API_URL =
            "https://api.github.com/repos/shakilahmed0369/zenflix/releases/latest"
        const val DEFAULT_FALLBACK_MANIFEST_URL =
            "https://shakilahmed0369.github.io/zenflix/update.json"
        private const val BUFFER_BYTES = 16 * 1024
    }

    suspend fun fetchLatestUpdate(
        currentVersionName: String,
        flavor: AppFlavor,
        supportedAbis: List<String>
    ): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val primary = runCatching {
            fetchFromGitHubRelease(currentVersionName, flavor, supportedAbis)
        }
        if (primary.isSuccess) return@withContext primary.getOrNull()

        val fallback = runCatching {
            fetchFromStaticManifest(currentVersionName, flavor, supportedAbis)
        }
        if (fallback.isSuccess) return@withContext fallback.getOrNull()

        throw primary.exceptionOrNull()
            ?: fallback.exceptionOrNull()
            ?: IllegalStateException("Unable to check for updates")
    }

    private fun fetchFromGitHubRelease(
        currentVersionName: String,
        flavor: AppFlavor,
        supportedAbis: List<String>
    ): AppUpdateInfo? {
        val body = executeGet(
            url = releaseApiUrl,
            headers = mapOf("Accept" to "application/vnd.github+json")
        )
        val release = json.decodeFromString<GitHubReleaseDto>(body)
        if (release.draft || release.prerelease || release.tagName.isBlank()) {
            return null
        }
        if (!SemverComparator.isNewerVersion(release.tagName, currentVersionName)) {
            return null
        }
        val selected = selectAssetInternal(release.assets, flavor, supportedAbis) ?: return null
        return AppUpdateInfo(
            versionTag = release.tagName,
            versionName = SemverComparator.normalizeVersion(release.tagName),
            releaseNotes = release.body.trim(),
            apkName = selected.name,
            downloadUrl = selected.browserDownloadUrl,
            sizeBytes = selected.size,
            expectedSha256 = normalizeSha256(selected.digest),
            releasePageUrl = release.htmlUrl
        )
    }

    private fun fetchFromStaticManifest(
        currentVersionName: String,
        flavor: AppFlavor,
        supportedAbis: List<String>
    ): AppUpdateInfo? {
        val body = executeGet(url = fallbackManifestUrl)
        val manifest = json.decodeFromString<StaticUpdateManifest>(body)
        val tagOrVer = manifest.versionTag.ifBlank { manifest.versionName }
        if (tagOrVer.isBlank() || !SemverComparator.isNewerVersion(tagOrVer, currentVersionName)) {
            return null
        }
        val mappedAssets = manifest.assets.map {
            GitHubAssetDto(
                name = it.name,
                size = it.size,
                browserDownloadUrl = it.url,
                digest = it.sha256
            )
        }
        val selected = selectAssetInternal(mappedAssets, flavor, supportedAbis) ?: return null
        return AppUpdateInfo(
            versionTag = tagOrVer,
            versionName = SemverComparator.normalizeVersion(tagOrVer),
            releaseNotes = manifest.releaseNotes.trim(),
            apkName = selected.name,
            downloadUrl = selected.browserDownloadUrl,
            sizeBytes = selected.size,
            expectedSha256 = normalizeSha256(selected.digest),
            releasePageUrl = manifest.releasePageUrl
        )
    }

    private fun selectAssetInternal(
        assets: List<GitHubAssetDto>,
        flavor: AppFlavor,
        supportedAbis: List<String>
    ): GitHubAssetDto? {
        val filtered = if (requireHttpsDownloads) {
            assets
        } else {
            assets.map { dto ->
                // Allow localhost mock servers in tests while preserving prefix/suffix checks
                if (dto.browserDownloadUrl.startsWith("http://localhost") ||
                    dto.browserDownloadUrl.startsWith("http://127.0.0.1")
                ) {
                    dto
                } else {
                    dto
                }
            }
        }
        if (requireHttpsDownloads) {
            return UpdateAssetSelector.selectBestAsset(filtered, flavor, supportedAbis)
        }
        val apkAssets = filtered.filter {
            it.name.startsWith(flavor.assetPrefix) &&
                it.name.endsWith("-release.apk", ignoreCase = true)
        }
        for (abi in supportedAbis) {
            apkAssets.firstOrNull {
                it.name.equals("${flavor.assetPrefix}${abi}-release.apk", ignoreCase = true)
            }?.let { return it }
        }
        return apkAssets.firstOrNull {
            it.name.equals("${flavor.assetPrefix}universal-release.apk", ignoreCase = true)
        } ?: apkAssets.firstOrNull()
    }

    suspend fun downloadApkWithVerification(
        info: AppUpdateInfo,
        targetFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        if (requireHttpsDownloads && !info.downloadUrl.startsWith("https://")) {
            throw SecurityException("Refusing non-HTTPS update URL")
        }

        targetFile.parentFile?.mkdirs()
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        if (tempFile.exists()) tempFile.delete()
        if (targetFile.exists()) targetFile.delete()

        val request = Request.Builder()
            .url(info.downloadUrl)
            .header("Accept", "application/octet-stream")
            .build()

        val digest = MessageDigest.getInstance("SHA-256")
        try {
            okHttp.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Download failed (HTTP ${resp.code})")
                }
                val body = resp.body ?: throw IllegalStateException("Empty update response")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: info.sizeBytes

                var downloaded = 0L
                val buffer = ByteArray(BUFFER_BYTES)
                body.byteStream().use { input ->
                    tempFile.outputStream().use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, totalBytes)
                        }
                        output.flush()
                    }
                }
            }

            val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
            val expected = normalizeSha256(info.expectedSha256)
            if (expected != null && !actualSha.equals(expected, ignoreCase = true)) {
                tempFile.delete()
                throw SecurityException("Downloaded APK failed integrity check (SHA-256 mismatch)")
            }

            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            targetFile
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    private fun executeGet(url: String, headers: Map<String, String> = emptyMap()): String {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        okHttp.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} for $url")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private fun normalizeSha256(raw: String?): String? {
        val cleaned = raw?.trim()?.removePrefix("sha256:")?.trim()?.lowercase().orEmpty()
        return cleaned.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }
    }
}
