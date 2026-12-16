package com.nexochat.an.data.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nexochat.an.IHarnessService
import com.nexochat.an.R
import com.nexochat.an.data.env.DeviceAccessManager
import com.nexochat.an.data.env.DeviceAccessSettings
import com.nexochat.an.data.env.RootManager
import com.nexochat.an.data.env.ShizukuManager
import com.nexochat.an.data.storage.StorageLayout
import com.nexochat.an.data.storage.StorageLinuxLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateManagerAndRegressionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    // ---- Updater Policy & Version Selection ----

    @Test
    fun updateManager_versionComparisonAndReleaseSelectionPickHighestCompatibleAbi() {
        assertTrue(UpdateManager.isNewer("v1.2.3", "1.2.2"))
        assertTrue(UpdateManager.isNewer("Alpha-v0.4", "0.3-alpha"))
        assertFalse(UpdateManager.isNewer("1.2.0", "1.2.0"))
        assertFalse(UpdateManager.isNewer("unparsable-tag", "1.0.0"))

        val json = """
            [
              {
                "tag_name": "v2.0.0",
                "name": "Draft 2.0",
                "draft": true,
                "assets": [{"name":"nexo-arm64-v8a.apk","browser_download_url":"https://github.com/nguyenthanhan12062001/NexoChat/releases/download/v2.0.0/nexo.apk","size":1024}]
              },
              {
                "tag_name": "v1.4.0",
                "name": "NexoChat 1.4.0",
                "draft": false,
                "body": "Release notes",
                "html_url": "https://github.com/nguyenthanhan12062001/NexoChat/releases/tag/v1.4.0",
                "assets": [
                  {"name":"nexochat-x86_64.apk","browser_download_url":"https://github.com/nguyenthanhan12062001/NexoChat/releases/download/v1.4.0/x86.apk","size":2000},
                  {"name":"nexochat-arm64-v8a.apk","browser_download_url":"https://github.com/nguyenthanhan12062001/NexoChat/releases/download/v1.4.0/arm64.apk","size":2100,"digest":"sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"}
                ]
              },
              {
                "tag_name": "v1.3.9",
                "name": "Older",
                "draft": false,
                "assets": [{"name":"old-arm64-v8a.apk","browser_download_url":"https://github.com/nguyenthanhan12062001/NexoChat/releases/download/v1.3.9/old.apk","size":1900}]
              }
            ]
        """.trimIndent()

        val selected = UpdateManager.selectRelease(Json.parseToJsonElement(json).jsonArray, listOf("arm64-v8a"))
        assertNotNull(selected)
        assertEquals("1.4.0", selected!!.tag)
        assertEquals("nexochat-arm64-v8a.apk", selected.apkName)
        assertEquals(2100L, selected.apkBytes)
        assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", selected.apkSha256)

        // When only x86_64 exists, arm64-v8a device selects null
        val x86OnlyJson = """[{"tag_name":"v1.5.0","draft":false,"assets":[{"name":"app-x86_64.apk","browser_download_url":"https://github.com/nguyenthanhan12062001/NexoChat/releases/download/v1.5.0/app.apk","size":100}]}]"""
        assertNull(UpdateManager.selectRelease(Json.parseToJsonElement(x86OnlyJson).jsonArray, listOf("arm64-v8a")))
    }

    @Test
    fun updateInstallPolicy_trustsOnlyNexoChatHttpsAssetsAndEnforcesCompatibility() {
        assertTrue(UpdateInstallPolicy.trustedAsset("https://github.com/nguyenthanhan12062001/NexoChat/releases/download/v1.0/app-release.apk"))
        // Regression: reject old AndroidHarness repo URLs, HTTP, queries, foreign hosts
        assertFalse(UpdateInstallPolicy.trustedAsset("https://github.com/Sanuu7/AndroidHarness/releases/download/v1.0/app.apk"))
        assertFalse(UpdateInstallPolicy.trustedAsset("http://github.com/nguyenthanhan12062001/NexoChat/releases/download/v1.0/app.apk"))
        assertFalse(UpdateInstallPolicy.trustedAsset("https://github.com/nguyenthanhan12062001/NexoChat/releases/download/v1.0/app.apk?token=1"))
        assertFalse(UpdateInstallPolicy.trustedAsset("https://evil.example/nguyenthanhan12062001/NexoChat/releases/download/v1.0/app.apk"))

        assertTrue(
            UpdateInstallPolicy.compatible(
                installedPackage = "com.nexochat.an",
                candidatePackage = "com.nexochat.an",
                installedVersion = 10L,
                candidateVersion = 11L,
                currentSigners = setOf("abc"),
                candidateSigners = setOf("def"),
                candidateHistory = setOf("abc", "def"),
            )
        )
        assertFalse(
            UpdateInstallPolicy.compatible(
                installedPackage = "com.nexochat.an",
                candidatePackage = "com.other.app",
                installedVersion = 10L,
                candidateVersion = 11L,
                currentSigners = setOf("abc"),
                candidateSigners = setOf("abc"),
                candidateHistory = setOf("abc"),
            )
        )
        assertTrue(UpdateInstallPolicy.succeeded(exit = 0, timedOut = false, output = "pkg: /data/local/tmp/a.apk\nSuccess\n"))
        assertFalse(UpdateInstallPolicy.succeeded(exit = 1, timedOut = false, output = "Failure [INSTALL_FAILED_VERSION_DOWNGRADE]"))
        assertFalse(UpdateInstallPolicy.succeeded(exit = 0, timedOut = true, output = "Success"))
    }

    @Test
    fun foregroundUpdateChecks_retriesTransientFailuresAndAppliesCooldownAfterSuccess() = runTest {
        var now = 1_000L
        val checker = ForegroundUpdateChecks(clock = { now }, retryDelays = listOf(0L, 0L, 0L))
        var calls = 0
        checker.run {
            calls++
            calls >= 2
        }
        assertEquals(2, calls)

        // Inside 60s cooldown -> skipped
        now += 30_000L
        checker.run { calls++; true }
        assertEquals(2, calls)

        // After 60s cooldown -> runs again
        now += 40_000L
        checker.run { calls++; true }
        assertEquals(3, calls)
    }

    @Test
    fun updateManager_installMethodPersistsAndRejectsUntrustedDownload() = runTest {
        val access = DeviceAccessManager(
            RootManager(),
            ShizukuManager(context),
            MutableStateFlow(DeviceAccessSettings()),
        )
        val manager = UpdateManager(context, access)
        manager.setInstallMethod(UpdateInstallMethod.SYSTEM)
        assertEquals(UpdateInstallMethod.SYSTEM, manager.installMethod.value)

        val badRelease = UpdateManager.LatestRelease(
            tag = "9.9.9",
            name = "Evil",
            body = "",
            htmlUrl = "https://example.com",
            apkUrl = "https://github.com/Sanuu7/AndroidHarness/releases/download/v9.9/bad.apk",
            apkName = "bad.apk",
            apkBytes = 1024L,
        )
        manager.startUpdate(badRelease, onOpenSystemInstaller = {}, onOpenUnknownSourcesSettings = {})
        val step = manager.step.value
        assertTrue("Expected error step for untrusted repo URL, got $step", step is UpdateManager.Step.Error)
        manager.dismiss()
        assertEquals(UpdateManager.Step.Idle, manager.step.value)
    }

    // ---- Regression Suite for Migration & Rebranding ----

    @Test
    fun regression_nexoChatIdentityRepoAidlAndLocalizedStrings() {
        assertEquals("https://api.github.com/repos/nguyenthanhan12062001/NexoChat/releases", UpdateManager.RELEASES_API)
        assertEquals("com.nexochat.an.IHarnessService", IHarnessService.Stub.DESCRIPTOR)
        assertEquals("Nexo Chat", context.getString(R.string.app_name))
        assertTrue(context.getString(R.string.pm_load_more).isNotBlank())

        val viConfig = android.content.res.Configuration(context.resources.configuration).apply {
            setLocale(Locale("vi"))
        }
        val viContext = context.createConfigurationContext(viConfig)
        assertEquals("Nexo Chat", viContext.getString(R.string.app_name))
        assertTrue(viContext.getString(R.string.pm_load_more).isNotBlank())

        // After local/ model feature removal, StorageLayout.models defaults cleanly to emptyMap()
        val f = File(context.cacheDir, "tmp-storage")
        val layout = StorageLayout(f, f, f, f, StorageLinuxLayout(f, f, f))
        assertTrue(layout.models.isEmpty())
    }
}
