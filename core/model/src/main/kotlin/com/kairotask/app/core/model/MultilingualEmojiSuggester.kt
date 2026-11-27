package com.kairotask.app.core.model

import java.text.Normalizer

data class EmojiSuggestionResult(
    val primaryEmoji: String,
    val candidates: List<String>
)

/**
 * Ultra-fast (< 1 ms), 100% offline multilingual keyword-to-emoji engine supporting
 * the Top 10 most spoken languages worldwide:
 * 1. English
 * 2. Mandarin Chinese (简体/繁體)
 * 3. Hindi (हिन्दी)
 * 4. Spanish (Español)
 * 5. French (Français)
 * 6. Standard Arabic (العربية)
 * 7. Bengali (বাংলা)
 * 8. Portuguese (Português)
 * 9. Russian (Русский)
 * 10. Indonesian (Bahasa Indonesia)
 *
 * Strictly Unicode-safe: NEVER uses ASCII `\b` regex word boundaries.
 * - Latin scripts: lowercase + NFD diacritic stripping + Unicode letter boundary check
 * - CJK (Simplified & Traditional Chinese): direct substring matching (no spaces required)
 * - Arabic: diacritic/tashkeel stripping + Alef/Teh-Marbuta normalization + definite prefix `ال` handling
 * - Devanagari (Hindi), Bengali, Cyrillic (Russian): Unicode letter + combining mark boundary checks
 */
object MultilingualEmojiSuggester {

    private data class EmojiCategoryRule(
        val emoji: String,
        val relatedEmojis: List<String>,
        val priority: Int,
        val cjkKeywords: List<String>,
        val nonCjkKeywords: List<String>
    )

    private val defaultFallbacks = listOf("📌", "✅", "⚡", "🗓️", "📝")

    val fullPickerCategories: List<Pair<String, List<String>>> = listOf(
        "Essentials" to listOf("📌", "✅", "⚡", "🔔", "⭐", "🎯", "🔥", "📝", "🗓️", "🔒"),
        "Errands & Food" to listOf("🛒", "🥛", "🥦", "🍞", "☕", "🍽️", "📦", "🎁", "🛍️", "💳"),
        "Transport & Places" to listOf("🚗", "⛽", "🅿️", "✈️", "🚆", "🏠", "🏢", "🏦", "🏫", "🔧"),
        "Health & Fitness" to listOf("🏋️", "🏃", "🩺", "💊", "🦷", "💧", "🧘", "🛌", "🥗", "🚲"),
        "People & Comms" to listOf("📞", "💬", "📧", "👨‍👩‍👧", "🧒", "🐾", "🤝", "🎂", "🎉", "❤️"),
        "Work & Finance" to listOf("🧾", "💰", "💼", "💻", "📊", "📄", "🔑", "🧹", "🧺", "🪴")
    )

    private val rules: List<EmojiCategoryRule> = buildRules()

    /**
     * Language-specific priority keyword boost table across all 11 supported languages
     * (including Romanian + disambiguation of short cross-language words like `pan`, `sal`, `car`, `gift`).
     */
    private val activeLanguageBoostTable: Map<String, List<Pair<String, List<String>>>> = mapOf(
        "en" to listOf(
            "🍳" to listOf("pan", "fry", "cook", "skillet"),
            "🎁" to listOf("gift", "present", "birthday"),
            "🚗" to listOf("car", "drive", "trunk", "oil"),
            "🥛" to listOf("milk", "dairy", "oat milk"),
            "🛒" to listOf("groceries", "market", "supermarket"),
            "📞" to listOf("call", "phone", "ring", "mom", "dad"),
            "🏋️" to listOf("gym", "workout", "run"),
            "💊" to listOf("pills", "meds", "pharmacy")
        ),
        "zh-CN" to listOf(
            "🥛" to listOf("牛奶", "鲜奶"),
            "🛒" to listOf("买菜", "超市", "购物"),
            "📞" to listOf("打电话", "通话"),
            "🏋️" to listOf("健身", "跑步"),
            "🚗" to listOf("汽车", "加油", "洗车"),
            "🩺" to listOf("医生", "医院", "体检"),
            "💊" to listOf("吃药", "买药"),
            "🧾" to listOf("发票", "账单", "银行")
        ),
        "hi" to listOf(
            "🥛" to listOf("दूध"),
            "🛒" to listOf("किराना", "बाजार", "सब्जी"),
            "📞" to listOf("कॉल", "फोन"),
            "🏋️" to listOf("जिम", "व्यायाम"),
            "🚗" to listOf("कार", "पेट्रोल"),
            "🩺" to listOf("डॉक्टर", "अस्पताल"),
            "💊" to listOf("दवाई", "दवा"),
            "🧾" to listOf("बिल", "बैंक")
        ),
        "es" to listOf(
            "🍞" to listOf("pan", "panaderia", "bollo"),
            "🛒" to listOf("compras", "supermercado", "mercado", "sal"),
            "🥛" to listOf("leche"),
            "📞" to listOf("llamar", "telefono"),
            "🏋️" to listOf("gimnasio", "entrenar"),
            "🚗" to listOf("coche", "auto", "gasolina"),
            "🩺" to listOf("medico", "doctor"),
            "💊" to listOf("pastillas", "farmacia"),
            "🧾" to listOf("factura", "banco")
        ),
        "fr" to listOf(
            "🥖" to listOf("pain", "boulangerie"),
            "🥛" to listOf("lait"),
            "🛒" to listOf("courses", "supermarche", "marche"),
            "📞" to listOf("appeler", "telephone"),
            "🏋️" to listOf("sport", "salle"),
            "🚗" to listOf("voiture", "essence"),
            "🩺" to listOf("medecin", "docteur"),
            "💊" to listOf("medicaments", "pharmacie"),
            "🧾" to listOf("facture", "banque")
        ),
        "ar" to listOf(
            "🥛" to listOf("حليب", "لبن"),
            "🛒" to listOf("تسوق", "سوق", "بقاله"),
            "📞" to listOf("اتصال", "مكالمه"),
            "🏋️" to listOf("رياضه", "نادي"),
            "🚗" to listOf("سياره", "وقود", "بنزين"),
            "🩺" to listOf("طبيب", "دكتور"),
            "💊" to listOf("دواء", "صيدليه"),
            "🧾" to listOf("فاتوره", "بنك")
        ),
        "bn" to listOf(
            "🥛" to listOf("দুধ"),
            "🛒" to listOf("বাজার", "কেনাকাটা"),
            "📞" to listOf("কল", "ফোন"),
            "🏋️" to listOf("জিম", "ব্যায়াম"),
            "🚗" to listOf("গাড়ি", "তেল"),
            "🩺" to listOf("ডাক্তার"),
            "💊" to listOf("ওষুধ"),
            "🧾" to listOf("বিল", "ব্যাংক")
        ),
        "pt" to listOf(
            "🍞" to listOf("pao", "padaria"),
            "🥛" to listOf("leite"),
            "🛒" to listOf("compras", "mercado", "supermercado"),
            "📞" to listOf("ligar", "telefone"),
            "🏋️" to listOf("academia", "treino"),
            "🚗" to listOf("carro", "gasolina"),
            "🩺" to listOf("medico"),
            "💊" to listOf("remedio", "farmacia"),
            "🧾" to listOf("fatura", "banco")
        ),
        "ru" to listOf(
            "🥛" to listOf("молоко"),
            "🛒" to listOf("продукты", "магазин"),
            "📞" to listOf("позвонить", "звонок"),
            "🏋️" to listOf("зал", "тренировка"),
            "🚗" to listOf("машина", "бензин"),
            "🩺" to listOf("врач", "доктор"),
            "💊" to listOf("таблетки", "аптека"),
            "🧾" to listOf("счет", "банк")
        ),
        "in" to listOf(
            "🥛" to listOf("susu"),
            "🛒" to listOf("belanja", "pasar", "minimarket"),
            "📞" to listOf("telepon", "hubungi"),
            "🏋️" to listOf("olahraga", "gym"),
            "🚗" to listOf("mobil", "bensin", "motor"),
            "🩺" to listOf("dokter"),
            "💊" to listOf("obat", "apotek"),
            "🧾" to listOf("tagihan", "bank")
        ),
        "ro" to listOf(
            "🥛" to listOf("lapte", "lactate", "iaurt"),
            "🍞" to listOf("paine", "brutarie"),
            "🛒" to listOf("cumparaturi", "piata", "magazin", "supermarket"),
            "📞" to listOf("suna", "apel", "telefon", "mama", "tata"),
            "🏋️" to listOf("sala", "antrenament", "alergare", "sport"),
            "🚗" to listOf("masina", "benzina", "motorina", "parcare", "service"),
            "🩺" to listOf("doctor", "medic", "dentist", "analize", "control"),
            "💊" to listOf("pastile", "medicamente", "farmacie", "vitamine"),
            "🧾" to listOf("factura", "facturi", "plata", "banca", "taxa", "chirie"),
            "🏫" to listOf("scoala", "copii", "gradinita", "teme"),
            "🎁" to listOf("cadou", "ziua", "aniversare", "flori"),
            "🧹" to listOf("curatenie", "spalat", "rufe", "gunoi"),
            "✈️" to listOf("zbor", "avion", "vacanta", "bilet", "pasaport"),
            "📚" to listOf("carte", "carti", "biblioteca", "citit")
        )
    )

    fun suggest(
        input: String,
        preferredLanguageTag: String? = null
    ): EmojiSuggestionResult {
        if (input.isBlank()) {
            return EmojiSuggestionResult(
                primaryEmoji = defaultFallbacks.first(),
                candidates = defaultFallbacks
            )
        }

        val normalizedText = normalizeForMatching(input)
        val directScores = LinkedHashMap<String, Int>()
        val relatedScores = LinkedHashMap<String, Int>()

        for (rule in rules) {
            var hitCount = 0
            var bestKeywordWeight = 0

            // 1. CJK substring matching (spaces are optional/absent in Chinese)
            for (kw in rule.cjkKeywords) {
                if (normalizedText.contains(kw)) {
                    hitCount++
                    bestKeywordWeight = maxOf(bestKeywordWeight, 100 + rule.priority + kw.length * 4)
                }
            }

            // 2. Non-CJK Unicode-boundary matching (English, Hindi, Spanish, French, Arabic, Bengali, Portuguese, Russian, Indonesian, Romanian)
            for (kw in rule.nonCjkKeywords) {
                if (containsUnicodeWordOrPrefix(normalizedText, kw)) {
                    hitCount++
                    bestKeywordWeight = maxOf(bestKeywordWeight, 100 + rule.priority + kw.length * 2)
                }
            }

            if (hitCount > 0) {
                val totalDirect = bestKeywordWeight + ((hitCount - 1) * 18)
                directScores[rule.emoji] = maxOf(directScores[rule.emoji] ?: 0, totalDirect)
                rule.relatedEmojis.forEachIndexed { idx, alt ->
                    val altScore = (totalDirect - 50 - idx * 10).coerceAtLeast(10)
                    relatedScores[alt] = maxOf(relatedScores[alt] ?: 0, altScore)
                }
            }
        }

        // Always support Romanian base matching even when preferredLanguageTag is null
        applyLanguageKeywordBoost(
            normalizedText = normalizedText,
            languageTag = "ro",
            bonusWeight = 0,
            directScores = directScores
        )

        // 3. Boost keywords matching the user's active app language so ambiguous short words
        //    (e.g., "pan" in Spanish -> 🍞 vs English -> 🍳) resolve first in the chosen locale.
        val resolvedLang = SupportedLanguage.fromTagOrNull(preferredLanguageTag)?.tag
        if (resolvedLang != null) {
            applyLanguageKeywordBoost(
                normalizedText = normalizedText,
                languageTag = resolvedLang,
                bonusWeight = 45,
                directScores = directScores
            )
        }

        val rankedDirect = directScores.entries
            .sortedByDescending { it.value }
            .map { it.key }

        val rankedRelated = relatedScores.entries
            .filter { it.key !in directScores }
            .sortedByDescending { it.value }
            .map { it.key }

        val ranked = (rankedDirect + rankedRelated).toMutableList()

        for (fb in defaultFallbacks) {
            if (ranked.size >= 5) break
            if (fb !in ranked) ranked += fb
        }

        val top5 = ranked.take(5)
        return EmojiSuggestionResult(
            primaryEmoji = top5.first(),
            candidates = top5
        )
    }

    private fun applyLanguageKeywordBoost(
        normalizedText: String,
        languageTag: String,
        bonusWeight: Int,
        directScores: LinkedHashMap<String, Int>
    ) {
        val pairs = activeLanguageBoostTable[languageTag].orEmpty()
        val isCjk = languageTag == "zh-CN"
        for ((emoji, keywords) in pairs) {
            for (rawKw in keywords) {
                val kw = normalizeForMatching(rawKw)
                val matched = if (isCjk) {
                    normalizedText.contains(kw)
                } else {
                    containsUnicodeWordOrPrefix(normalizedText, kw)
                }
                if (matched) {
                    val baseScore = directScores[emoji] ?: (120 + kw.length * 2)
                    directScores[emoji] = maxOf(directScores[emoji] ?: 0, baseScore + bonusWeight)
                }
            }
        }
    }

    /**
     * Normalizes text across all 10 scripts:
     * - Lowercase
     * - Strips Latin diacritics (NFD combining marks on Latin characters only — preserves Devanagari & Bengali vowel signs!)
     * - Strips Arabic tashkeel diacritics & normalizes Alef variants (`أ إ آ` -> `ا`), Teh Marbuta (`ة` -> `ه`), Alef Maksura (`ى` -> `ي`)
     * - Normalizes Russian `ё` -> `е`
     */
    internal fun normalizeForMatching(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            when {
                // Arabic diacritics (tashkeel / harakat) & tatweel -> skip
                ch in '\u064B'..'\u065F' || ch == '\u0670' || ch == '\u0640' -> Unit
                // Arabic Alef normalization
                ch == 'أ' || ch == 'إ' || ch == 'آ' || ch == 'ٱ' -> sb.append('ا')
                ch == 'ة' -> sb.append('ه')
                ch == 'ى' -> sb.append('ي')
                // Cyrillic ё -> е
                ch == 'ё' || ch == 'Ё' -> sb.append('е')
                // Latin characters: strip diacritics via NFD without touching Indic combining vowel marks
                ch.code in 0x00C0..0x024F -> {
                    val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
                    for (d in decomposed) {
                        if (Character.getType(d) != Character.NON_SPACING_MARK.toInt()) {
                            sb.append(d.lowercaseChar())
                        }
                    }
                }
                else -> sb.append(ch.lowercaseChar())
            }
            i++
        }
        return sb.toString()
    }

    /**
     * Unicode-safe word boundary check using Character.isLetter + combining mark checks.
     * Supports:
     * - Exact Unicode word boundaries (no ASCII `\b`)
     * - Arabic definite article (`ال`) and single-letter clitics (`ب`, `و`, `ل`, `ف`)
     * - Inflected Latin/Russian/Indic stems for keywords >= 4 chars (e.g., `молоко`/`молока`, `таблетки`/`таблеток`, `groceries`/`grocery`, `medicaments`)
     */
    private fun containsUnicodeWordOrPrefix(text: String, keyword: String): Boolean {
        val len = text.length
        val kwLen = keyword.length
        if (kwLen == 0 || kwLen > len) return false

        var searchStart = 0
        while (searchStart <= len - kwLen) {
            val idx = text.indexOf(keyword, searchStart)
            if (idx < 0) return false

            val startOk = isValidStartBoundary(text, idx, keyword)
            val endIdx = idx + kwLen
            val endOk = isValidEndBoundary(text, endIdx, kwLen)

            if (startOk && endOk) return true
            searchStart = idx + 1
        }
        return false
    }

    private fun isValidStartBoundary(text: String, idx: Int, keyword: String): Boolean {
        if (idx == 0) return true
        val prev = text[idx - 1]
        if (!isWordChar(prev)) return true

        // Arabic clitic prefixes: "ال" (the), "بال", "وال", "ب", "و", "ل"
        if (isArabicChar(keyword[0])) {
            if (idx >= 2 && text[idx - 2] == 'ا' && text[idx - 1] == 'ل') {
                if (idx == 2 || !isWordChar(text[idx - 3])) return true
                if (idx >= 3 && text[idx - 3] in charArrayOf('ب', 'و', 'ف', 'ك') &&
                    (idx == 3 || !isWordChar(text[idx - 4]))
                ) return true
            }
            if (prev in charArrayOf('ب', 'و', 'ل', 'ف') && (idx == 1 || !isWordChar(text[idx - 2]))) {
                return true
            }
        }
        return false
    }

    private fun isValidEndBoundary(text: String, endIdx: Int, kwLen: Int): Boolean {
        if (endIdx >= text.length) return true
        val next = text[endIdx]
        if (!isWordChar(next)) return true

        // Allow plural/case suffixes (up to 3 trailing word chars) for stems >= 4 chars (e.g., milk/s, врач/у, таблетк/и)
        if (kwLen >= 4) {
            var tail = 0
            while (endIdx + tail < text.length && isWordChar(text[endIdx + tail]) && tail <= 3) {
                tail++
            }
            if (tail <= 3 && (endIdx + tail >= text.length || !isWordChar(text[endIdx + tail]))) {
                return true
            }
        }
        return false
    }

    private fun isWordChar(ch: Char): Boolean {
        if (Character.isLetter(ch)) return true
        val type = Character.getType(ch).toByte()
        return type == Character.NON_SPACING_MARK ||
            type == Character.COMBINING_SPACING_MARK ||
            type == Character.ENCLOSING_MARK
    }

    private fun isArabicChar(ch: Char): Boolean = ch in '\u0600'..'\u06FF'

    private fun buildRules(): List<EmojiCategoryRule> {
        fun rule(
            emoji: String,
            related: List<String>,
            priority: Int = 10,
            cjk: List<String> = emptyList(),
            words: List<String> = emptyList()
        ) = EmojiCategoryRule(
            emoji = emoji,
            relatedEmojis = related,
            priority = priority,
            cjkKeywords = cjk,
            nonCjkKeywords = words.map { normalizeForMatching(it) }.distinct()
        )

        return listOf(
            // 1. Milk & Dairy
            rule(
                emoji = "🥛",
                related = listOf("🛒", "🧀", "☕", "🍽️"),
                priority = 22,
                cjk = listOf("牛奶", "鲜奶", "鮮奶", "酸奶", "豆浆", "豆漿"),
                words = listOf(
                    "milk", "oat milk", "dairy", "yogurt", // EN
                    "दूध", "दही", // HI
                    "leche", "lacteos", "yogur", // ES
                    "lait", "yaourt", // FR
                    "حليب", "لبن", // AR
                    "দুধ", "দই", // BN
                    "leite", "iogurte", // PT
                    "молоко", "молок", "кефир", // RU
                    "susu" // ID
                )
            ),
            // 2. Groceries & Supermarket
            rule(
                emoji = "🛒",
                related = listOf("🥦", "🛍️", "🥛", "🍞"),
                priority = 20,
                cjk = listOf("买菜", "買菜", "超市", "购物", "購物", "杂货", "雜貨", "菜市场", "菜市場", "蔬菜", "水果"),
                words = listOf(
                    "groceries", "grocery", "supermarket", "market", "shopping", "shop", "buy", "bread", "eggs", "avocado", // EN
                    "किराना", "सब्जी", "बाजार", "शॉपिंग", "राशन", // HI
                    "compras", "supermercado", "mercado", "verduras", "comprar", // ES
                    "courses", "supermarche", "marche", "epicerie", "acheter", // FR
                    "تسوق", "سوبرماركت", "بقاله", "خضار", "شراء", "سوق", // AR
                    "বাজার", "কেনাকাটা", "মুদি", "সুপারমার্কেট", // BN
                    "mercado", "supermercado", "feira", "compras", // PT
                    "продукты", "продукт", "магазин", "супермаркет", "покупки", "купить", // RU
                    "belanja", "pasar", "swalayan", "supermarket", "sayur" // ID
                )
            ),
            // 3. Phone Call
            rule(
                emoji = "📞",
                related = listOf("💬", "📱", "🤝", "👨‍👩‍👧"),
                priority = 22,
                cjk = listOf("打电话", "打電話", "电话", "電話", "致电", "通话", "通話", "回电"),
                words = listOf(
                    "call", "phone", "ring", "dial", "callback", "ask dad", "ask mom", // EN
                    "कॉल", "फोन", "फ़ोन", "बात करना", // HI
                    "llamar", "llamada", "telefono", "marcar", // ES
                    "appeler", "appel", "telephone", "telephoner", // FR
                    "اتصال", "اتصل", "مكالمه", "هاتف", "تلفون", // AR
                    "কল", "ফোন", "কথা বলা", // BN
                    "ligar", "ligacao", "telefonar", "telefone", // PT
                    "позвонить", "звонок", "звонить", "телефон", "перезвонить", // RU
                    "telepon", "telpon", "hubungi", "menelepon", "panggilan" // ID
                )
            ),
            // 4. Gym, Workout & Sports
            rule(
                emoji = "🏋️",
                related = listOf("🏃", "💪", "🧘", "🚴"),
                priority = 20,
                cjk = listOf("健身", "锻炼", "鍛鍊", "运动", "運動", "跑步", "瑜伽", "游泳", "健身房"),
                words = listOf(
                    "gym", "workout", "exercise", "fitness", "train", "run", "running", "yoga", "swim", // EN
                    "जिम", "व्यायाम", "कसरत", "दौड़", "योग", // HI
                    "gimnasio", "entrenar", "ejercicio", "deporte", "correr", // ES
                    "sport", "musculation", "salle de sport", "courir", "entrainement", // FR
                    "رياضه", "جيم", "تمرين", "نادي", "جري", // AR
                    "জিম", "ব্যায়াম", "খেলাধুলা", "দৌড়", // BN
                    "academia", "treino", "treinar", "exercicio", "esporte", "correr", // PT
                    "зал", "спортзал", "тренировка", "тренир", "фитнес", "спорт", "бег", // RU
                    "olahraga", "gym", "latihan", "lari", "fitness" // ID
                )
            ),
            // 5. Fuel / Gas Station
            rule(
                emoji = "⛽",
                related = listOf("🚗", "🛣️", "🔧", "💳"),
                priority = 24,
                cjk = listOf("加油", "汽油", "加油站", "柴油", "充电", "充電"),
                words = listOf(
                    "fuel", "gas", "petrol", "diesel", "refuel", "gasoline", "ev charge", // EN
                    "पेट्रोल", "डीजल", "ईंधन", "फ्यूल", // HI
                    "gasolina", "combustible", "gasolinera", "nafta", // ES
                    "essence", "carburant", "station service", // FR
                    "وقود", "بنزين", "محطه وقود", "ديزل", // AR
                    "তেল", "পেট্রোল", "জ্বালানি", "ডিজেল", // BN
                    "gasolina", "combustivel", "posto", "abastecer", // PT
                    "бензин", "заправка", "заправить", "топливо", // RU
                    "bensin", "bbm", "pertamina", "isi bensin", "solar" // ID
                )
            ),
            // 6. Car, Driving, Mechanic & Parking
            rule(
                emoji = "🚗",
                related = listOf("🅿️", "⛽", "🔧", "🛣️"),
                priority = 18,
                cjk = listOf("汽车", "汽車", "开车", "開車", "洗车", "修车", "停车", "停車", "车库", "保养"),
                words = listOf(
                    "car", "drive", "driving", "trunk", "parking", "park", "mechanic", "tire", "oil change", "vehicle", // EN
                    "कार", "गाड़ी", "गाडी", "ड्राइव", "पार्किंग", "मैकेनिक", // HI
                    "coche", "auto", "carro", "conducir", "estacionar", "mecanico", "taller", // ES
                    "voiture", "conduire", "garer", "garage", "mecanique", // FR
                    "سياره", "قياده", "موقف", "ميكانيكي", "ورشه", // AR
                    "গাড়ি", "গাড়ি", "পার্কিং", "মেকানিক", // BN
                    "carro", "dirigir", "estacionar", "mecanico", "oficina", // PT
                    "машина", "машин", "авто", "автомобиль", "парковка", "механик", "гараж", // RU
                    "mobil", "parkir", "bengkel", "montir", "kendaraan", "nyetir" // ID
                )
            ),
            // 7. Doctor, Hospital & Dentist
            rule(
                emoji = "🩺",
                related = listOf("🏥", "💊", "🦷", "❤️"),
                priority = 22,
                cjk = listOf("医生", "醫生", "医院", "醫院", "看病", "挂号", "掛號", "体检", "體檢", "牙医", "牙醫", "诊所"),
                words = listOf(
                    "doctor", "hospital", "clinic", "dentist", "checkup", "appointment", "therapist", "vet", // EN
                    "डॉक्टर", "अस्पताल", "दंत", "चेकअप", "चिकित्सक", // HI
                    "medico", "doctor", "hospital", "clinica", "dentista", "cita medica", // ES
                    "medecin", "docteur", "hopital", "clinique", "dentiste", // FR
                    "طبيب", "دكتور", "مستشفي", "عياده", "اسنان", // AR
                    "ডাক্তার", "হাসপাতাল", "চিকিৎসক", "ক্লিনিক", "দাঁত", // BN
                    "medico", "doutor", "hospital", "clinica", "dentista", "consulta", // PT
                    "врач", "доктор", "больница", "клиника", "стоматолог", "поликлиника", // RU
                    "dokter", "rumah sakit", "klinik", "dokter gigi", "periksa" // ID
                )
            ),
            // 8. Medicine, Pills & Pharmacy
            rule(
                emoji = "💊",
                related = listOf("🩺", "🏥", "💧", "⏰"),
                priority = 23,
                cjk = listOf("吃药", "吃藥", "买药", "買藥", "药房", "藥房", "药店", "维生素", "維生素", "处方"),
                words = listOf(
                    "pills", "pill", "medicine", "medication", "pharmacy", "prescription", "vitamins", "vitamin", "drugstore", "inhaler", // EN
                    "दवाई", "दवा", "गोली", "मेडिकल", "फार्मेसी", "विटामिन", // HI
                    "pastillas", "pastilla", "medicina", "medicamento", "farmacia", "receta", "vitaminas", // ES
                    "medicaments", "medicament", "pilule", "pharmacie", "ordonnance", "vitamines", // FR
                    "دواء", "ادويه", "حبوب", "صيدليه", "فيتامين", // AR
                    "ওষুধ", "ঔষধ", "ট্যাবলেট", "ফার্মেসি", "ভিটামিন", // BN
                    "remedio", "remedios", "medicamento", "farmacia", "comprimido", "receita", // PT
                    "таблетки", "таблет", "лекарство", "лекарств", "аптека", "витамины", "рецепт", // RU
                    "obat", "apotek", "apotik", "vitamin", "resep", "pil" // ID
                )
            ),
            // 9. Invoice, Bills & Pay
            rule(
                emoji = "🧾",
                related = listOf("💳", "🏦", "💰", "📄"),
                priority = 21,
                cjk = listOf("发票", "發票", "账单", "賬單", "付款", "缴费", "繳費", "交费", "报销", "報銷", "水电费", "房租"),
                words = listOf(
                    "invoice", "bill", "bills", "pay", "payment", "receipt", "tax", "taxes", "rent", "insurance", "utility", // EN
                    "बिल", "भुगतान", "रसीद", "किराया", "टैक्स", "बीमा", // HI
                    "factura", "pagar", "pago", "recibo", "alquiler", "impuestos", "seguro", // ES
                    "facture", "payer", "paiement", "recu", "loyer", "impots", "assurance", // FR
                    "فاتوره", "دفع", "ايصال", "ايجار", "ضريبه", "تامين", // AR
                    "বিল", "পরিশোধ", "রসিদ", "ভাড়া", "ট্যাক্স", "ইনভয়েস", // BN
                    "fatura", "boleto", "pagar", "pagamento", "conta", "aluguel", "imposto", "seguro", // PT
                    "счет", "счета", "оплатить", "оплата", "квитанция", "налог", "аренда", "страховка", // RU
                    "tagihan", "bayar", "pembayaran", "faktur", "kwitansi", "pajak", "sewa", "asuransi" // ID
                )
            ),
            // 10. Bank & Finance
            rule(
                emoji = "🏦",
                related = listOf("💳", "💰", "🧾", "🔐"),
                priority = 20,
                cjk = listOf("银行", "銀行", "取钱", "取錢", "转账", "轉賬", "存款", "信用卡"),
                words = listOf(
                    "bank", "atm", "deposit", "transfer", "wire", "cash", "credit card", "loan", "mortgage", // EN
                    "बैंक", "एटीएम", "पैसा", "पैसे", "लोन", // HI
                    "banco", "cajero", "transferencia", "dinero", "efectivo", // ES
                    "banque", "virement", "argent", "distributeur", // FR
                    "بنك", "مصرف", "صراف", "تحويل", "فلوس", "نقود", // AR
                    "ব্যাংক", "ব্যাঙ্ক", "এটিএম", "টাকা", // BN
                    "banco", "caixa", "pix", "transferencia", "dinheiro", // PT
                    "банк", "банкомат", "перевод", "деньги", "карта", // RU
                    "bank", "atm", "transfer", "uang", "tunai" // ID
                )
            ),
            // 11. Flight, Travel & Passport
            rule(
                emoji = "✈️",
                related = listOf("🧳", "🛂", "🏨", "🎫"),
                priority = 21,
                cjk = listOf("飞机", "飛機", "航班", "机场", "機場", "机票", "機票", "旅行", "旅游", "旅遊", "护照", "護照", "酒店"),
                words = listOf(
                    "flight", "airport", "travel", "trip", "passport", "visa", "boarding", "hotel", "pack", "luggage", "ticket", // EN
                    "फ्लाइट", "हवाई", "एयरपोर्ट", "यात्रा", "पासपोर्ट", "टिकट", // HI
                    "vuelo", "aeropuerto", "viaje", "pasaporte", "maleta", "hotel", // ES
                    "vol", "avion", "aeroport", "voyage", "passeport", "valise", "billet", // FR
                    "طيران", "رحله", "مطار", "سفر", "جواز", "تذكره", "فندق", // AR
                    "ফ্লাইট", "বিমান", "ভ্রমণ", "পাসপোর্ট", "টিকিট", // BN
                    "voo", "aeroporto", "viagem", "passaporte", "mala", "passagem", // PT
                    "рейс", "самолет", "аэропорт", "полет", "путешествие", "паспорт", "билет", // RU
                    "pesawat", "penerbangan", "bandara", "tiket", "paspor", "liburan", "hotel" // ID
                )
            ),
            // 12. Gift, Birthday & Celebration
            rule(
                emoji = "🎁",
                related = listOf("🎂", "🎉", "💐", "❤️"),
                priority = 20,
                cjk = listOf("礼物", "禮物", "生日", "蛋糕", "派对", "派對", "鲜花", "鮮花", "庆祝"),
                words = listOf(
                    "gift", "present", "birthday", "cake", "party", "flowers", "anniversary", "wedding", // EN
                    "गिफ्ट", "उपहार", "जन्मदिन", "केक", "पार्टी", // HI
                    "regalo", "cumpleanos", "fiesta", "pastel", "flores", // ES
                    "cadeau", "anniversaire", "fete", "gateau", "fleurs", // FR
                    "هديه", "عيد ميلاد", "حفله", "كيك", "زهور", // AR
                    "উপহার", "গিফট", "জন্মদিন", "কেক", // BN
                    "presente", "aniversario", "bolo", "festa", "flores", // PT
                    "подарок", "подар", "день рождения", "торт", "праздник", "цветы", // RU
                    "hadiah", "kado", "ulang tahun", "kue", "pesta", "bunga" // ID
                )
            ),
            // 13. Cleaning, Laundry & Chores
            rule(
                emoji = "🧹",
                related = listOf("🧺", "🧼", "🏠", "🗑️"),
                priority = 19,
                cjk = listOf("打扫", "打掃", "清洁", "清潔", "洗衣服", "洗衣", "垃圾", "拖地", "整理", "收拾"),
                words = listOf(
                    "clean", "cleaning", "laundry", "wash", "dishes", "vacuum", "trash", "garbage", "tidy", "organize", "mop", // EN
                    "सफाई", "साफ", "कपड़े धोना", "कचरा", "धुलाई", // HI
                    "limpiar", "limpieza", "lavar", "ropa", "basura", "ordenar", // ES
                    "nettoyer", "menage", "lessive", "laver", "poubelle", "ranger", // FR
                    "تنظيف", "غسيل", "قمامه", "ترتيب", "نظف", // AR
                    "পরিষ্কার", "ধোয়া", "কাপড়", "ময়লা", // BN
                    "limpar", "limpeza", "lavar", "roupa", "lixo", "organizar", // PT
                    "уборка", "убрать", "помыть", "стирка", "постирать", "мусор", "чистка", // RU
                    "bersih", "bersihkan", "cuci", "sampah", "rapikan", "pel" // ID
                )
            ),
            // 14. Kids, School & Study
            rule(
                emoji = "🏫",
                related = listOf("🧒", "📚", "🎒", "🚌"),
                priority = 20,
                cjk = listOf("学校", "學校", "孩子", "小孩", "幼儿园", "幼兒園", "作业", "作業", "接孩子", "上课", "考试", "考試"),
                words = listOf(
                    "kids", "kid", "child", "children", "school", "daycare", "homework", "teacher", "study", "exam", "tuition", // EN
                    "स्कूल", "बच्चे", "बच्चों", "पढ़ाई", "होमवर्क", "परीक्षा", "विद्यालय", // HI
                    "ninos", "escuela", "colegio", "guarderia", "tarea", "estudiar", "examen", // ES
                    "enfants", "enfant", "ecole", "creche", "devoirs", "etudier", "examen", // FR
                    "مدرسه", "اطفال", "طفل", "دراسه", "واجب", "امتحان", "حضانه", // AR
                    "স্কুল", "বিদ্যালয়", "বাচ্চা", "পড়াশোনা", "পরীক্ষা", // BN
                    "escola", "criancas", "filhos", "creche", "estudar", "prova", "aula", // PT
                    "школа", "школ", "дети", "ребенок", "садик", "уроки", "учеба", "экзамен", // RU
                    "sekolah", "anak", "belajar", "ujian", "pr", "kampus" // ID
                )
            ),
            // 15. Work, Coding, Meeting & Office
            rule(
                emoji = "💼",
                related = listOf("💻", "📊", "📧", "🗓️"),
                priority = 18,
                cjk = listOf("工作", "开会", "開會", "会议", "會議", "办公室", "辦公室", "报告", "報告", "项目", "項目", "代码", "邮件"),
                words = listOf(
                    "work", "office", "meeting", "rfc", "report", "slides", "presentation", "email", "deploy", "code", "architecture", "submit", "client", // EN
                    "ऑफिस", "काम", "मीटिंग", "रिपोर्ट", "ईमेल", // HI
                    "trabajo", "oficina", "reunion", "informe", "correo", "proyecto", // ES
                    "travail", "bureau", "reunion", "rapport", "projet", "mail", // FR
                    "عمل", "مكتب", "اجتماع", "تقرير", "مشروع", "بريد", // AR
                    "অফিস", "কাজ", "মিটিং", "রিপোর্ট", "ইমেইল", // BN
                    "trabalho", "escritorio", "reuniao", "relatorio", "projeto", "email", // PT
                    "работа", "офис", "встреча", "отчет", "проект", "совещание", "почта", // RU
                    "kerja", "kantor", "rapat", "meeting", "laporan", "proyek", "email" // ID
                )
            ),
            // 16. Delivery, Parcel & Courier
            rule(
                emoji = "📦",
                related = listOf("🚚", "🏠", "🧾", "🔔"),
                priority = 21,
                cjk = listOf("快递", "快遞", "包裹", "取件", "寄件", "邮局", "郵局", "物流"),
                words = listOf(
                    "package", "parcel", "delivery", "courier", "post office", "ship", "return", "amazon", "pickup", // EN
                    "पार्सल", "डिलीवरी", "कुरियर", "डाक", // HI
                    "paquete", "entrega", "envio", "correo", "mensajero", // ES
                    "colis", "livraison", "poste", "envoyer", // FR
                    "طرد", "توصيل", "شحنه", "بريد", // AR
                    "পার্সেল", "ডেলিভারি", "কুরিয়ার", // BN
                    "encomenda", "pacote", "entrega", "correios", // PT
                    "посылка", "доставка", "курьер", "почта", "заказ", // RU
                    "paket", "pengiriman", "kurir", "pos", "kirim" // ID
                )
            ),
            // 17. Home, Plants, Repair & Water Filter
            rule(
                emoji = "🏠",
                related = listOf("🔧", "🪴", "💧", "🔑"),
                priority = 17,
                cjk = listOf("回家", "家里", "家裡", "浇花", "澆花", "植物", "滤芯", "濾芯", "维修", "維修", "窗帘", "门锁"),
                words = listOf(
                    "home", "house", "blinds", "porch", "water filter", "filter", "plants", "garden", "repair", "fix", "tools", "workbench", "keys", // EN
                    "घर", "पौधे", "पानी", "मरम्मत", "चाबी", // HI
                    "casa", "hogar", "plantas", "jardin", "reparar", "filtro", "llaves", // ES
                    "maison", "plantes", "jardin", "reparer", "filtre", "cles", // FR
                    "منزل", "بيت", "نباتات", "اصلاح", "فلتر", "مفاتيح", // AR
                    "বাড়ি", "বাসা", "গাছ", "মেরামত", "চাবি", // BN
                    "casa", "plantas", "jardim", "consertar", "filtro", "chaves", // PT
                    "дом", "домой", "цветы", "поливать", "ремонт", "фильтр", "ключи", "инструменты", // RU
                    "rumah", "tanaman", "perbaiki", "kunci", "filter", "air" // ID
                )
            ),
            // 18. Coffee, Food & Cooking
            rule(
                emoji = "🍽️",
                related = listOf("☕", "🍳", "🥗", "🛒"),
                priority = 18,
                cjk = listOf("吃饭", "吃飯", "做饭", "做飯", "晚餐", "午餐", "早餐", "咖啡", "餐厅", "餐廳"),
                words = listOf(
                    "dinner", "lunch", "breakfast", "cook", "cooking", "restaurant", "coffee", "espresso", "bake", "meal", // EN
                    "खाना", "नाश्ता", "कॉफी", "चाय", "डिनर", // HI
                    "cena", "almuerzo", "desayuno", "cocinar", "restaurante", "cafe", // ES
                    "diner", "dejeuner", "cuisiner", "restaurant", "cafe", // FR
                    "عشاء", "غداء", "فطور", "طبخ", "مطعم", "قهوه", // AR
                    "খাবার", "রান্না", "কফি", "চা", "রেস্টুরেন্ট", // BN
                    "jantar", "almoco", "cozinhar", "restaurante", "cafe", // PT
                    "ужин", "обед", "завтрак", "готовить", "ресторан", "кофе", "еда", // RU
                    "makan", "masak", "kopi", "restoran", "sarapan", "makan malam" // ID
                )
            ),
            // 19. Pet & Vet
            rule(
                emoji = "🐾",
                related = listOf("🐶", "🐱", "🩺", "🛒"),
                priority = 20,
                cjk = listOf("宠物", "寵物", "遛狗", "猫粮", "狗粮", "兽医"),
                words = listOf(
                    "dog", "cat", "pet", "walk dog", "vet", "kibble", // EN
                    "कुत्ता", "बिल्ली", "पालतू", // HI
                    "perro", "gato", "mascota", "veterinario", // ES
                    "chien", "chat", "veterinaire", // FR
                    "كلب", "قطه", "حيوان", // AR
                    "কুকুর", "বিড়াল", "পোষা", // BN
                    "cachorro", "gato", "pet", "veterinario", // PT
                    "собака", "кот", "кошка", "питомец", "ветеринар", // RU
                    "anjing", "kucing", "hewan" // ID
                )
            ),
            // 20. Books & Reading
            rule(
                emoji = "📚",
                related = listOf("📖", "🏫", "📝", "☕"),
                priority = 19,
                cjk = listOf("读书", "讀書", "图书馆", "圖書館", "看书", "买书"),
                words = listOf(
                    "book", "library", "read", "reading", "article", // EN
                    "किताब", "पुस्तकालय", "पढ़ना", // HI
                    "libro", "biblioteca", "leer", // ES
                    "livre", "bibliotheque", "lire", // FR
                    "كتاب", "مكتبه", "قراءه", // AR
                    "বই", "লাইব্রেরি", "পড়া", // BN
                    "livro", "biblioteca", "ler", // PT
                    "книга", "книг", "библиотека", "читать", // RU
                    "buku", "perpustakaan", "baca" // ID
                )
            ),
            // 21. Sunrise / Sunset / Evening
            rule(
                emoji = "🌅",
                related = listOf("🌙", "🏠", "⏰", "✨"),
                priority = 17,
                cjk = listOf("日落", "日出", "傍晚", "晚上"),
                words = listOf(
                    "sunset", "sunrise", "evening", "porch light", "night", // EN
                    "सूर्यास्त", "सूर्योदय", "शाम", // HI
                    "atardecer", "amanecer", // ES
                    "coucher du soleil", "lever du soleil", // FR
                    "غروب", "شروق", // AR
                    "সূর্যাস্ত", "সূর্যোদয়", // BN
                    "por do sol", "nascer do sol", // PT
                    "закат", "рассвет", // RU
                    "matahari terbenam", "senja", "pagi" // ID
                )
            )
        )
    }
}
