package com.kairotask.app.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.kairotask.app.core.model.SupportedLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction for persisting Kairotask per-app language preference and first-launch completion state.
 */
interface LanguagePreferencesStore {
    fun getSavedLanguageTag(): String?
    fun saveLanguageTag(tag: String)
    fun hasCompletedLanguageSelection(): Boolean
    fun setCompletedLanguageSelection(completed: Boolean)
}

class SharedPrefsLanguageStore(
    private val prefs: SharedPreferences
) : LanguagePreferencesStore {
    override fun getSavedLanguageTag(): String? = prefs.getString(KEY_LANGUAGE_TAG, null)

    override fun saveLanguageTag(tag: String) {
        prefs.edit().putString(KEY_LANGUAGE_TAG, tag).apply()
    }

    override fun hasCompletedLanguageSelection(): Boolean =
        prefs.getBoolean(KEY_LANGUAGE_SELECTION_DONE, false)

    override fun setCompletedLanguageSelection(completed: Boolean) {
        prefs.edit().putBoolean(KEY_LANGUAGE_SELECTION_DONE, completed).apply()
    }

    companion object {
        const val PREFS_FILE_NAME = "kt_language_prefs"
        private const val KEY_LANGUAGE_TAG = "selected_language_tag_v1"
        private const val KEY_LANGUAGE_SELECTION_DONE = "language_selection_completed_v1"
    }
}

class InMemoryLanguageStore(
    private var savedTag: String? = null,
    private var completed: Boolean = false
) : LanguagePreferencesStore {
    override fun getSavedLanguageTag(): String? = savedTag
    override fun saveLanguageTag(tag: String) { savedTag = tag }
    override fun hasCompletedLanguageSelection(): Boolean = completed
    override fun setCompletedLanguageSelection(completed: Boolean) { this.completed = completed }
}

/**
 * Per-App Language Manager wrapping AndroidX [AppCompatDelegate.setApplicationLocales].
 *
 * - Auto-detects the device's system [Locale] against the 11 supported Kairotask languages
 *   (`en`, `zh-CN`, `hi`, `es`, `fr`, `ar`, `bn`, `pt`, `ru`, `in`, `ro`), falling back to `en`.
 * - Persists user overrides locally and synchronizes changes to Glance widgets & Wear OS watch.
 * - Tracks [hasCompletedLanguageSelection] for zero-friction first-launch language onboarding.
 */
@Singleton
class LanguageManager(
    private val store: LanguagePreferencesStore,
    private val deviceLocaleProvider: () -> Locale,
    private val localeApplier: (String) -> Unit
) {

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        store = SharedPrefsLanguageStore(
            context.getSharedPreferences(SharedPrefsLanguageStore.PREFS_FILE_NAME, Context.MODE_PRIVATE)
        ),
        deviceLocaleProvider = { Locale.getDefault() },
        localeApplier = { tag ->
            try {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
            } catch (_: Throwable) {
                // Safe no-op in non-AppCompat or headless unit-test environments
            }
        }
    )

    val detectedDeviceLanguage: SupportedLanguage
        get() = SupportedLanguage.resolveDeviceLocale(deviceLocaleProvider())

    val isDeviceLanguageDirectlySupported: Boolean
        get() = SupportedLanguage.isDeviceLocaleDirectlySupported(deviceLocaleProvider())

    private val initialLanguage: SupportedLanguage = resolveInitialLanguage()

    private val _currentLanguageTag = MutableStateFlow(initialLanguage.tag)
    val currentLanguageTag: StateFlow<String> = _currentLanguageTag.asStateFlow()

    private val _currentLanguage = MutableStateFlow(initialLanguage)
    val currentLanguage: StateFlow<SupportedLanguage> = _currentLanguage.asStateFlow()

    private val _hasCompletedLanguageSelection = MutableStateFlow(store.hasCompletedLanguageSelection())
    val hasCompletedLanguageSelectionFlow: StateFlow<Boolean> = _hasCompletedLanguageSelection.asStateFlow()

    val hasCompletedLanguageSelection: Boolean
        get() = _hasCompletedLanguageSelection.value

    @Volatile
    private var onLanguageChangedListener: ((String) -> Unit)? = null

    fun setOnLanguageChangedListener(listener: (String) -> Unit) {
        onLanguageChangedListener = listener
    }

    /**
     * Applies any previously saved language override at process startup so per-app locales
     * remain consistent across cold restarts.
     */
    fun applyPersistedLocaleOnStartup() {
        val saved = SupportedLanguage.fromTagOrNull(store.getSavedLanguageTag())
        if (saved != null) {
            _currentLanguageTag.value = saved.tag
            _currentLanguage.value = saved
            localeApplier(saved.tag)
        }
    }

    /**
     * Switches the active app language at runtime, persists the override, invokes
     * `AppCompatDelegate.setApplicationLocales`, and triggers widget + Wear OS refresh hooks.
     */
    fun selectLanguage(tag: String): SupportedLanguage {
        val resolved = SupportedLanguage.fromTagOrNull(tag) ?: SupportedLanguage.DEFAULT
        store.saveLanguageTag(resolved.tag)
        _currentLanguageTag.value = resolved.tag
        _currentLanguage.value = resolved
        localeApplier(resolved.tag)
        onLanguageChangedListener?.invoke(resolved.tag)
        return resolved
    }

    /**
     * Completes first-launch language selection, locking in [tag] and advancing onboarding.
     */
    fun completeLanguageSelection(tag: String = _currentLanguageTag.value): SupportedLanguage {
        val resolved = selectLanguage(tag)
        store.setCompletedLanguageSelection(true)
        _hasCompletedLanguageSelection.value = true
        return resolved
    }

    fun getSpeechRecognitionLocaleTag(): String = _currentLanguage.value.speechLocaleTag

    private fun resolveInitialLanguage(): SupportedLanguage {
        val saved = SupportedLanguage.fromTagOrNull(store.getSavedLanguageTag())
        if (saved != null) return saved
        return SupportedLanguage.resolveDeviceLocale(deviceLocaleProvider())
    }
}
