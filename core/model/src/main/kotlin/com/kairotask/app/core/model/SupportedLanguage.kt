package com.kairotask.app.core.model

import java.util.Locale

/**
 * Complete catalog of the 11 offline languages supported across Kairotask
 * (Top 10 global languages + Romanian), including native endonyms, English subtitles,
 * live localized task preview badges, speech-recognition BCP-47 tags, and RTL flags.
 */
enum class SupportedLanguage(
    val tag: String,
    val nativeName: String,
    val englishName: String,
    val speechLocaleTag: String,
    val previewTaskExample: String,
    val isRtl: Boolean = false
) {
    ENGLISH(
        tag = "en",
        nativeName = "English",
        englishName = "English",
        speechLocaleTag = "en-US",
        previewTaskExample = "🥛 Buy milk • @Market"
    ),
    CHINESE_SIMPLIFIED(
        tag = "zh-CN",
        nativeName = "中文 (简体)",
        englishName = "Chinese (Simplified)",
        speechLocaleTag = "zh-CN",
        previewTaskExample = "🥛 买牛奶 • @超市"
    ),
    HINDI(
        tag = "hi",
        nativeName = "हिन्दी",
        englishName = "Hindi",
        speechLocaleTag = "hi-IN",
        previewTaskExample = "🥛 दूध खरीदें • @बाज़ार"
    ),
    SPANISH(
        tag = "es",
        nativeName = "Español",
        englishName = "Spanish",
        speechLocaleTag = "es-ES",
        previewTaskExample = "🥛 Comprar leche • @Mercado"
    ),
    FRENCH(
        tag = "fr",
        nativeName = "Français",
        englishName = "French",
        speechLocaleTag = "fr-FR",
        previewTaskExample = "🥛 Acheter du lait • @Marché"
    ),
    ARABIC(
        tag = "ar",
        nativeName = "العربية",
        englishName = "Arabic",
        speechLocaleTag = "ar-SA",
        previewTaskExample = "🥛 شراء الحليب • @السوق",
        isRtl = true
    ),
    BENGALI(
        tag = "bn",
        nativeName = "বাংলা",
        englishName = "Bengali",
        speechLocaleTag = "bn-BD",
        previewTaskExample = "🥛 দুধ কিনুন • @বাজার"
    ),
    PORTUGUESE(
        tag = "pt",
        nativeName = "Português",
        englishName = "Portuguese",
        speechLocaleTag = "pt-BR",
        previewTaskExample = "🥛 Comprar leite • @Mercado"
    ),
    RUSSIAN(
        tag = "ru",
        nativeName = "Русский",
        englishName = "Russian",
        speechLocaleTag = "ru-RU",
        previewTaskExample = "🥛 Купить молоко • @Магазин"
    ),
    INDONESIAN(
        tag = "in",
        nativeName = "Bahasa Indonesia",
        englishName = "Indonesian",
        speechLocaleTag = "id-ID",
        previewTaskExample = "🥛 Beli susu • @Pasar"
    ),
    ROMANIAN(
        tag = "ro",
        nativeName = "Română",
        englishName = "Romanian",
        speechLocaleTag = "ro-RO",
        previewTaskExample = "🥛 Cumpără lapte • @Piață"
    );

    companion object {
        val DEFAULT: SupportedLanguage = ENGLISH

        /**
         * Normalizes any BCP-47 / Android legacy language tag (e.g., `"id"`, `"id-ID"`, `"in"`,
         * `"zh"`, `"zh-Hans-CN"`, `"ro-RO"`, `"ar-EG"`) to a supported [SupportedLanguage],
         * or returns `null` if the tag is unsupported.
         */
        fun fromTagOrNull(rawTag: String?): SupportedLanguage? {
            if (rawTag.isNullOrBlank()) return null
            val normalized = rawTag.trim().replace('_', '-').lowercase(Locale.ROOT)
            val primary = normalized.substringBefore('-')
            return when (primary) {
                "en" -> ENGLISH
                "zh" -> CHINESE_SIMPLIFIED
                "hi" -> HINDI
                "es" -> SPANISH
                "fr" -> FRENCH
                "ar" -> ARABIC
                "bn" -> BENGALI
                "pt" -> PORTUGUESE
                "ru" -> RUSSIAN
                "in", "id" -> INDONESIAN
                "ro" -> ROMANIAN
                else -> null
            }
        }

        /**
         * Resolves a system [Locale] to one of the 11 supported languages,
         * cleanly falling back to [ENGLISH] (`"en"`) if unsupported.
         */
        fun resolveDeviceLocale(locale: Locale): SupportedLanguage {
            val tagMatch = fromTagOrNull(locale.toLanguageTag())
            if (tagMatch != null) return tagMatch
            return fromTagOrNull(locale.language) ?: DEFAULT
        }

        fun isDeviceLocaleDirectlySupported(locale: Locale): Boolean {
            return fromTagOrNull(locale.toLanguageTag()) != null ||
                fromTagOrNull(locale.language) != null
        }
    }
}
