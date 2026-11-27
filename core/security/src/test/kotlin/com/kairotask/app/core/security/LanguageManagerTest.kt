package com.kairotask.app.core.security

import com.google.common.truth.Truth.assertThat
import com.kairotask.app.core.model.SupportedLanguage
import org.junit.Test
import java.util.Locale

class LanguageManagerTest {

    @Test
    fun autoDetectsSupportedDeviceLocalesIncludingRegionsAndIndonesianTag() {
        val cases = listOf(
            Locale.forLanguageTag("en-GB") to SupportedLanguage.ENGLISH,
            Locale.forLanguageTag("zh-CN") to SupportedLanguage.CHINESE_SIMPLIFIED,
            Locale.forLanguageTag("zh-Hans-SG") to SupportedLanguage.CHINESE_SIMPLIFIED,
            Locale.forLanguageTag("hi-IN") to SupportedLanguage.HINDI,
            Locale.forLanguageTag("es-MX") to SupportedLanguage.SPANISH,
            Locale.forLanguageTag("fr-CA") to SupportedLanguage.FRENCH,
            Locale.forLanguageTag("ar-EG") to SupportedLanguage.ARABIC,
            Locale.forLanguageTag("bn-BD") to SupportedLanguage.BENGALI,
            Locale.forLanguageTag("pt-BR") to SupportedLanguage.PORTUGUESE,
            Locale.forLanguageTag("ru-RU") to SupportedLanguage.RUSSIAN,
            Locale.forLanguageTag("id-ID") to SupportedLanguage.INDONESIAN,
            Locale.forLanguageTag("in-ID") to SupportedLanguage.INDONESIAN,
            Locale.forLanguageTag("ro-RO") to SupportedLanguage.ROMANIAN
        )

        for ((deviceLocale, expected) in cases) {
            val applied = mutableListOf<String>()
            val manager = LanguageManager(
                store = InMemoryLanguageStore(),
                deviceLocaleProvider = { deviceLocale },
                localeApplier = { applied += it }
            )

            assertThat(manager.isDeviceLanguageDirectlySupported).isTrue()
            assertThat(manager.detectedDeviceLanguage).isEqualTo(expected)
            assertThat(manager.currentLanguage.value).isEqualTo(expected)
            assertThat(manager.currentLanguageTag.value).isEqualTo(expected.tag)
            assertThat(manager.getSpeechRecognitionLocaleTag()).isEqualTo(expected.speechLocaleTag)
            assertThat(manager.hasCompletedLanguageSelection).isFalse()
        }
    }

    @Test
    fun fallsBackToEnglishForUnsupportedSystemLocales() {
        val unsupportedLocales = listOf(
            Locale.JAPANESE,
            Locale.KOREAN,
            Locale.GERMAN,
            Locale.forLanguageTag("sv-SE"),
            Locale.forLanguageTag("pl-PL")
        )

        for (deviceLocale in unsupportedLocales) {
            val manager = LanguageManager(
                store = InMemoryLanguageStore(),
                deviceLocaleProvider = { deviceLocale },
                localeApplier = {}
            )

            assertThat(manager.isDeviceLanguageDirectlySupported).isFalse()
            assertThat(manager.detectedDeviceLanguage).isEqualTo(SupportedLanguage.ENGLISH)
            assertThat(manager.currentLanguage.value).isEqualTo(SupportedLanguage.ENGLISH)
            assertThat(manager.currentLanguageTag.value).isEqualTo("en")
            assertThat(manager.getSpeechRecognitionLocaleTag()).isEqualTo("en-US")
        }
    }

    @Test
    fun persistsUserSelectedLanguageOverrideAcrossColdRestartsAndFiresSyncListener() {
        val sharedStore = InMemoryLanguageStore()
        val appliedTags = mutableListOf<String>()
        val syncedTags = mutableListOf<String>()

        // First launch on an English device: user previews Arabic, then confirms Romanian
        val firstSession = LanguageManager(
            store = sharedStore,
            deviceLocaleProvider = { Locale.US },
            localeApplier = { appliedTags += it }
        )
        firstSession.setOnLanguageChangedListener { syncedTags += it }

        assertThat(firstSession.currentLanguageTag.value).isEqualTo("en")
        assertThat(firstSession.hasCompletedLanguageSelection).isFalse()

        val previewed = firstSession.selectLanguage("ar")
        assertThat(previewed).isEqualTo(SupportedLanguage.ARABIC)
        assertThat(previewed.isRtl).isTrue()
        assertThat(firstSession.currentLanguageTag.value).isEqualTo("ar")
        assertThat(firstSession.hasCompletedLanguageSelection).isFalse()

        val confirmed = firstSession.completeLanguageSelection("ro")
        assertThat(confirmed).isEqualTo(SupportedLanguage.ROMANIAN)
        assertThat(firstSession.currentLanguageTag.value).isEqualTo("ro")
        assertThat(firstSession.hasCompletedLanguageSelection).isTrue()
        assertThat(firstSession.hasCompletedLanguageSelectionFlow.value).isTrue()
        assertThat(appliedTags).containsExactly("ar", "ro").inOrder()
        assertThat(syncedTags).containsExactly("ar", "ro").inOrder()

        // Simulated cold restart even if device system locale changed to French
        val restartedApplied = mutableListOf<String>()
        val restartedSession = LanguageManager(
            store = sharedStore,
            deviceLocaleProvider = { Locale.FRANCE },
            localeApplier = { restartedApplied += it }
        )
        assertThat(restartedSession.currentLanguageTag.value).isEqualTo("ro")
        assertThat(restartedSession.currentLanguage.value).isEqualTo(SupportedLanguage.ROMANIAN)
        assertThat(restartedSession.hasCompletedLanguageSelection).isTrue()

        restartedSession.applyPersistedLocaleOnStartup()
        assertThat(restartedApplied).containsExactly("ro")

        // Unknown language tag passed to selectLanguage safely falls back to English
        val fallback = restartedSession.selectLanguage("xx-UNKNOWN")
        assertThat(fallback).isEqualTo(SupportedLanguage.ENGLISH)
        assertThat(restartedSession.currentLanguageTag.value).isEqualTo("en")
    }

    @Test
    fun supportsAll11RequiredLanguagesWithArabicRtlFlag() {
        val tags = SupportedLanguage.entries.map { it.tag }
        assertThat(tags).containsExactly(
            "en", "zh-CN", "hi", "es", "fr", "ar", "bn", "pt", "ru", "in", "ro"
        )
        assertThat(SupportedLanguage.ARABIC.isRtl).isTrue()
        assertThat(SupportedLanguage.entries.filter { it.isRtl }).containsExactly(SupportedLanguage.ARABIC)
    }
}
