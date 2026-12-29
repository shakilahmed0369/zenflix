package com.zenflix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class AppFlavor(val assetPrefix: String, val label: String) {
    MOBILE("app-mobile-", "Zenflix Mobile"),
    TV("app-tv-", "Zenflix TV")
}

@Serializable
data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val digest: String? = null
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String = "",
    val assets: List<GitHubAssetDto> = emptyList()
)

@Serializable
data class StaticUpdateAsset(
    val name: String = "",
    val url: String = "",
    val size: Long = 0L,
    val sha256: String? = null
)

@Serializable
data class StaticUpdateManifest(
    val versionTag: String = "",
    val versionName: String = "",
    val releaseNotes: String = "",
    val releasePageUrl: String = "",
    val assets: List<StaticUpdateAsset> = emptyList()
)

data class AppUpdateInfo(
    val versionTag: String,
    val versionName: String,
    val releaseNotes: String,
    val apkName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val expectedSha256: String?,
    val releasePageUrl: String
)

object SemverComparator {
    fun normalizeVersion(raw: String): String {
        val stripped = raw.trim().removePrefix("v").removePrefix("V")
        return stripped.substringBefore('-').substringBefore('+').trim()
    }

    fun isNewerVersion(remoteTag: String, currentVersionName: String): Boolean {
        val remoteParts = parseParts(remoteTag)
        val currentParts = parseParts(currentVersionName)
        if (remoteParts.isEmpty() || currentParts.isEmpty()) return false
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    private fun parseParts(raw: String): List<Int> {
        val clean = normalizeVersion(raw)
        if (clean.isBlank()) return emptyList()
        return clean.split('.').mapNotNull { seg ->
            seg.takeWhile { it.isDigit() }.toIntOrNull()
        }
    }
}

object UpdateAssetSelector {
    fun selectBestAsset(
        assets: List<GitHubAssetDto>,
        flavor: AppFlavor,
        supportedAbis: List<String>
    ): GitHubAssetDto? {
        val apkAssets = assets.filter {
            it.name.startsWith(flavor.assetPrefix) &&
                it.name.endsWith("-release.apk", ignoreCase = true) &&
                it.browserDownloadUrl.startsWith("https://")
        }
        if (apkAssets.isEmpty()) return null

        for (abi in supportedAbis) {
            val match = apkAssets.firstOrNull {
                it.name.equals("${flavor.assetPrefix}${abi}-release.apk", ignoreCase = true)
            }
            if (match != null) return match
        }
        return apkAssets.firstOrNull {
            it.name.equals("${flavor.assetPrefix}universal-release.apk", ignoreCase = true)
        } ?: apkAssets.firstOrNull()
    }
}
