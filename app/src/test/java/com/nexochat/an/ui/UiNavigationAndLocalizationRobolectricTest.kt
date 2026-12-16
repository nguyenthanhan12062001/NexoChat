package com.nexochat.an.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.nexochat.an.R
import com.nexochat.an.agent.CheckStatus
import com.nexochat.an.agent.VerificationCheck
import com.nexochat.an.data.ThemeMode
import com.nexochat.an.data.update.UpdateManager
import com.nexochat.an.ui.chat.components.VerificationCard
import com.nexochat.an.ui.settings.LanguageSection
import com.nexochat.an.ui.settings.SettingsPage
import com.nexochat.an.ui.settings.canonicalAppLanguageTags
import com.nexochat.an.ui.settings.selectedAppLanguageTag
import com.nexochat.an.ui.settings.settingsDeepLink
import com.nexochat.an.ui.settings.settingsDeepLinkAnchor
import com.nexochat.an.ui.settings.settingsHomePages
import com.nexochat.an.ui.settings.settingsSearchIndex
import com.nexochat.an.ui.settings.settingsTarget
import com.nexochat.an.ui.theme.HarnessTheme
import com.nexochat.an.ui.update.UpdateDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UiNavigationAndLocalizationRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun contextFor(locale: Locale): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val cfg = Configuration(base.resources.configuration).apply { setLocale(locale) }
        return base.createConfigurationContext(cfg)
    }

    private fun sampleRelease(
        tag: String = "v2.5.0",
        body: String = "Added Nexo Chat release notes",
    ) = UpdateManager.LatestRelease(
        tag = tag,
        name = "Release $tag",
        body = body,
        htmlUrl = "https://github.com/nguyenthanhan12062001/NexoChat/releases/tag/$tag",
        apkUrl = "https://github.com/nguyenthanhan12062001/NexoChat/releases/download/$tag/app-arm64.apk",
        apkName = "app-arm64.apk",
        apkBytes = 10_485_760L,
        apkDigest = null,
    )

    @Test
    fun `AppLanguage canonicalizes legacy tags and normalizes regional locales`() {
        assertEquals("fil,en", canonicalAppLanguageTags("tl,en"))
        assertEquals("", selectedAppLanguageTag(null))
        assertEquals("zh-Hant", selectedAppLanguageTag(Locale.forLanguageTag("zh-TW")))
        assertEquals("zh-CN", selectedAppLanguageTag(Locale.forLanguageTag("zh-CN")))
        assertEquals("pt-BR", selectedAppLanguageTag(Locale.forLanguageTag("pt-PT")))
        assertEquals("id", selectedAppLanguageTag(Locale.forLanguageTag("in")))
        assertEquals("fil", selectedAppLanguageTag(Locale.forLanguageTag("tl")))
        assertEquals("vi", selectedAppLanguageTag(Locale.forLanguageTag("vi")))
        assertEquals("en", selectedAppLanguageTag(Locale.forLanguageTag("xx-UNKNOWN")))
    }

    @Test
    fun `SettingsNavigation resolves deep links, anchors, and English plus Vietnamese search`() {
        assertEquals(SettingsPage.UPDATES, settingsDeepLink("updates"))
        assertEquals(SettingsPage.MODELS, settingsDeepLink("planning"))
        assertEquals(R.string.settings_anchor_dual_planning, settingsDeepLinkAnchor("planning"))
        assertEquals(R.string.settings_anchor_stt, settingsDeepLinkAnchor("voice"))
        assertNull(settingsDeepLink("nonexistent-page"))

        val target = settingsTarget(SettingsPage.ABOUT, R.string.settings_page_about_title)
        assertEquals(SettingsPage.ABOUT, settingsDeepLink(target))
        assertEquals(R.string.settings_page_about_title, settingsDeepLinkAnchor(target))

        assertFalse(SettingsPage.LOCAL_MODELS.onHome)
        assertTrue(SettingsPage.LOCAL_MODELS in settingsHomePages)

        val viContext = contextFor(Locale.forLanguageTag("vi"))
        val viIndex = settingsSearchIndex(viContext)
        // Search by Vietnamese title word ("Ngôn ngữ") and by English keyword fallback ("github")
        assertTrue(viIndex.search("Ngôn ngữ").any { it.page == SettingsPage.LANGUAGE })
        assertTrue(viIndex.search("github").any { it.page == SettingsPage.GITHUB })
        assertTrue(viIndex.search("nexo chat").any { it.page == SettingsPage.LEARN })
    }

    @Test
    fun `UpdateDialog displays Available release and dispatches Update and Later callbacks`() {
        var updated = 0
        var dismissed = 0

        composeRule.setContent {
            HarnessTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                UpdateDialog(
                    step = UpdateManager.Step.Available(sampleRelease(tag = "v3.1.0")),
                    onDismiss = { dismissed++ },
                    onUpdate = { updated++ },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("v3.1.0").assertIsDisplayed()
        composeRule.onNodeWithText("Added Nexo Chat release notes").assertIsDisplayed()
        composeRule.onNodeWithText("Update to v3.1.0").performClick()
        composeRule.onNodeWithText("Later").performClick()
        composeRule.waitForIdle()

        assertEquals(1, updated)
        assertEquals(1, dismissed)
    }

    @Test
    fun `UpdateDialog renders Downloading, Installing, Error retry, and hides on Idle`() {
        val currentStep = androidx.compose.runtime.mutableStateOf<UpdateManager.Step>(
            UpdateManager.Step.Downloading(percent = 65, mb = 6.5f, totalMb = 10.0f, release = sampleRelease()),
        )
        var retried = 0

        composeRule.setContent {
            HarnessTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                UpdateDialog(
                    step = currentStep.value,
                    onDismiss = {},
                    onUpdate = { retried++ },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("65%").assertIsDisplayed()

        composeRule.runOnIdle {
            currentStep.value = UpdateManager.Step.Installing(viaShizuku = true, viaRoot = false, release = sampleRelease())
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Installing via Shizuku…").assertIsDisplayed()

        composeRule.runOnIdle {
            currentStep.value = UpdateManager.Step.Error("Network timeout", release = sampleRelease())
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Network timeout").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()
        assertEquals(1, retried)

        composeRule.runOnIdle {
            currentStep.value = UpdateManager.Step.Idle
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Network timeout").assertDoesNotExist()
    }

    @Test
    fun `VerificationCard expands on tap to reveal recorded check commands`() {
        val checks = listOf(
            VerificationCheck("./gradlew :app:testDebugUnitTest", CheckStatus.PASSED),
            VerificationCheck("./gradlew :app:lintDebug", CheckStatus.FAILED),
        )
        composeRule.setContent {
            HarnessTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                VerificationCard(checks = checks)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Verification").assertIsDisplayed()
        composeRule.onNodeWithText("./gradlew :app:testDebugUnitTest").assertDoesNotExist()

        composeRule.onNodeWithText("Verification").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("./gradlew :app:testDebugUnitTest").assertIsDisplayed()
        composeRule.onNodeWithText("./gradlew :app:lintDebug").assertIsDisplayed()
    }

    @Test
    fun `LanguageSection renders English and Vietnamese choices safely`() {
        composeRule.setContent {
            HarnessTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier.then(
                        androidx.compose.foundation.verticalScroll(
                            androidx.compose.foundation.rememberScrollState(),
                        ),
                    ),
                ) {
                    LanguageSection()
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("System default").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()
        composeRule.onNodeWithText("Vietnamese").assertIsDisplayed()
    }

    @Test
    fun `English and Vietnamese string resources stay localized and format placeholders safely`() {
        val en = contextFor(Locale.ENGLISH)
        val vi = contextFor(Locale.forLanguageTag("vi"))

        assertEquals("Nexo Chat", en.getString(R.string.app_name))
        assertEquals("Nexo Chat", vi.getString(R.string.app_name))

        assertEquals("Updates", en.getString(R.string.settings_page_updates_title))
        assertEquals("Cập nhật", vi.getString(R.string.settings_page_updates_title))
        assertNotEquals(
            en.getString(R.string.settings_page_language_title),
            vi.getString(R.string.settings_page_language_title),
        )

        assertTrue(en.getString(R.string.pm_load_more).isNotBlank())
        assertTrue(vi.getString(R.string.pm_load_more).isNotBlank())
        assertEquals("1.5 s", en.getString(R.string.settings_voice_auto_send_timeout_value, "1.5"))
        assertEquals("1.5 giây", vi.getString(R.string.settings_voice_auto_send_timeout_value, "1.5"))
        assertEquals("Update to v1.0.0", en.getString(R.string.ui_update_to, "v1.0.0"))
        assertTrue(vi.getString(R.string.ui_update_to, "v1.0.0").contains("v1.0.0"))
    }
}
