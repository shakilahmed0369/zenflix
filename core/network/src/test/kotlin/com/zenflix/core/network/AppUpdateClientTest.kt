package com.zenflix.core.network

import com.zenflix.core.model.AppFlavor
import com.zenflix.core.model.GitHubAssetDto
import com.zenflix.core.model.SemverComparator
import com.zenflix.core.model.UpdateAssetSelector
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class AppUpdateClientTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `semver comparison handles patches minor bumps and prefixes`() {
        assertTrue(SemverComparator.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(SemverComparator.isNewerVersion("v1.10.0", "1.2.9"))
        assertTrue(SemverComparator.isNewerVersion("2.0", "1.9.9"))
        assertFalse(SemverComparator.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(SemverComparator.isNewerVersion("v0.9.9", "1.0.0"))
        assertEquals("1.2.3", SemverComparator.normalizeVersion("v1.2.3-release"))
    }

    @Test
    fun `asset selector prefers matching abi then universal`() {
        val assets = listOf(
            GitHubAssetDto("app-mobile-universal-release.apk", 6_900_000, "https://example.com/u.apk"),
            GitHubAssetDto("app-mobile-arm64-v8a-release.apk", 4_700_000, "https://example.com/arm64.apk"),
            GitHubAssetDto("app-tv-universal-release.apk", 6_700_000, "https://example.com/tv-u.apk")
        )

        val mobileArm64 = UpdateAssetSelector.selectBestAsset(
            assets, AppFlavor.MOBILE, listOf("arm64-v8a", "armeabi-v7a")
        )
        assertEquals("app-mobile-arm64-v8a-release.apk", mobileArm64?.name)

        val tvFallback = UpdateAssetSelector.selectBestAsset(
            assets, AppFlavor.TV, listOf("arm64-v8a")
        )
        assertEquals("app-tv-universal-release.apk", tvFallback?.name)
    }

    @Test
    fun `fetches newer github release and verifies downloaded sha256`() = runTest {
        val apkBytes = "fake-signed-zenflix-apk-payload-v1.1.0".toByteArray()
        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(apkBytes)
            .joinToString("") { "%02x".format(it) }

        val dlUrl = server.url("/download/app-mobile-arm64-v8a-release.apk").toString()
        val releaseJson = """
            {
              "tag_name": "v1.1.0",
              "name": "Zenflix v1.1.0",
              "body": "Added smoother update pipeline.",
              "html_url": "https://github.com/shakilahmed0369/zenflix/releases/tag/v1.1.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "app-mobile-arm64-v8a-release.apk",
                  "size": ${apkBytes.size},
                  "browser_download_url": "$dlUrl",
                  "digest": "sha256:$expectedSha"
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson))
        server.enqueue(MockResponse().setResponseCode(200).setBody(Buffer().write(apkBytes)))

        val client = AppUpdateClient(
            okHttp = OkHttpClient(),
            json = json,
            releaseApiUrl = server.url("/releases/latest").toString(),
            fallbackManifestUrl = server.url("/update.json").toString(),
            requireHttpsDownloads = false
        )

        val info = client.fetchLatestUpdate("1.0.0", AppFlavor.MOBILE, listOf("arm64-v8a"))
        assertNotNull(info)
        assertEquals("v1.1.0", info?.versionTag)
        assertEquals(expectedSha, info?.expectedSha256)

        val target = File(tempFolder.newFolder("updates"), info!!.apkName)
        var lastPct = 0L
        val out = client.downloadApkWithVerification(info, target) { done, total ->
            lastPct = (done * 100L) / total
        }
        assertTrue(out.exists())
        assertEquals(100L, lastPct)
        assertEquals(apkBytes.size.toLong(), out.length())
    }

    @Test
    fun `falls back to static manifest when github api returns 403`() = runTest {
        val manifestJson = """
            {
              "versionTag": "v1.0.2",
              "versionName": "1.0.2",
              "releaseNotes": "Hotfix build.",
              "releasePageUrl": "https://github.com/shakilahmed0369/zenflix/releases/tag/v1.0.2",
              "assets": [
                {
                  "name": "app-tv-universal-release.apk",
                  "url": "https://github.com/shakilahmed0369/zenflix/releases/download/v1.0.2/app-tv-universal-release.apk",
                  "size": 6700000
                }
              ]
            }
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(403).setBody("rate limit exceeded"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(manifestJson))

        val client = AppUpdateClient(
            okHttp = OkHttpClient(),
            json = json,
            releaseApiUrl = server.url("/releases/latest").toString(),
            fallbackManifestUrl = server.url("/update.json").toString(),
            requireHttpsDownloads = true
        )

        val info = client.fetchLatestUpdate("1.0.0", AppFlavor.TV, listOf("armeabi-v7a"))
        assertNotNull(info)
        assertEquals("v1.0.2", info?.versionTag)
        assertEquals("app-tv-universal-release.apk", info?.apkName)
    }

    @Test
    fun `rejects corrupted apk download when sha256 mismatches`() = runTest {
        val client = AppUpdateClient(
            okHttp = OkHttpClient(),
            json = json,
            releaseApiUrl = server.url("/releases/latest").toString(),
            fallbackManifestUrl = server.url("/update.json").toString(),
            requireHttpsDownloads = false
        )

        val info = com.zenflix.core.model.AppUpdateInfo(
            versionTag = "v1.1.0",
            versionName = "1.1.0",
            releaseNotes = "",
            apkName = "app-mobile-universal-release.apk",
            downloadUrl = server.url("/bad.apk").toString(),
            sizeBytes = 10L,
            expectedSha256 = "0".repeat(64),
            releasePageUrl = ""
        )

        server.enqueue(MockResponse().setResponseCode(200).setBody("corrupted-bytes"))
        val target = File(tempFolder.newFolder("bad_updates"), info.apkName)

        var failed = false
        try {
            client.downloadApkWithVerification(info, target) { _, _ -> }
        } catch (_: SecurityException) {
            failed = true
        }
        assertTrue(failed)
        assertFalse(target.exists())
        assertNull(target.parentFile?.listFiles()?.firstOrNull { it.name.endsWith(".part") })
    }
}
