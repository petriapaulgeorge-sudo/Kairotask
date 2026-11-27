package com.kairotask.app.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MultilingualEmojiSuggesterTest {

    @Test
    fun `english keywords return accurate primary emoji and 5 distinct ranked candidates`() {
        val milk = MultilingualEmojiSuggester.suggest("Buy oat milk on the way home")
        assertThat(milk.primaryEmoji).isEqualTo("🥛")
        assertThat(milk.candidates).hasSize(5)
        assertThat(milk.candidates.distinct()).hasSize(5)

        assertThat(MultilingualEmojiSuggester.suggest("Call Dad about renewal").primaryEmoji).isEqualTo("📞")
        assertThat(MultilingualEmojiSuggester.suggest("Hit the gym for leg day").primaryEmoji).isEqualTo("🏋️")
        assertThat(MultilingualEmojiSuggester.suggest("Refuel car before highway").primaryEmoji).isEqualTo("⛽")
        assertThat(MultilingualEmojiSuggester.suggest("Book flight and check passport").primaryEmoji).isEqualTo("✈️")
        assertThat(MultilingualEmojiSuggester.suggest("Take morning pills and vitamins").primaryEmoji).isEqualTo("💊")
        assertThat(MultilingualEmojiSuggester.suggest("Pay monthly invoice").primaryEmoji).isEqualTo("🧾")
        assertThat(MultilingualEmojiSuggester.suggest("Pick up kids from school").primaryEmoji).isEqualTo("🏫")
    }

    @Test
    fun `mandarin chinese simplified and traditional match without spaces`() {
        // Unspaced Simplified Chinese sentence
        val cn1 = MultilingualEmojiSuggester.suggest("下班去超市买牛奶")
        assertThat(cn1.candidates).containsAtLeast("🥛", "🛒")

        // Unspaced Traditional Chinese sentence
        val cn2 = MultilingualEmojiSuggester.suggest("給醫生打電話拿處方吃藥")
        assertThat(cn2.candidates).containsAtLeast("🩺", "📞", "💊")

        assertThat(MultilingualEmojiSuggester.suggest("汽车加油").primaryEmoji).isEqualTo("⛽")
        assertThat(MultilingualEmojiSuggester.suggest("去银行报销发票").candidates).containsAtLeast("🧾", "🏦")
        assertThat(MultilingualEmojiSuggester.suggest("接孩子放学回学校").primaryEmoji).isEqualTo("🏫")
    }

    @Test
    fun `hindi devanagari script matches accurately with vowel combining marks`() {
        assertThat(MultilingualEmojiSuggester.suggest("ताज़ा दूध लाना है").primaryEmoji).isEqualTo("🥛")
        assertThat(MultilingualEmojiSuggester.suggest("किराना सामान लाना").primaryEmoji).isEqualTo("🛒")
        assertThat(MultilingualEmojiSuggester.suggest("डॉक्टर को कॉल करना").candidates).containsAtLeast("🩺", "📞")
        assertThat(MultilingualEmojiSuggester.suggest("सुबह की दवाई लेना").primaryEmoji).isEqualTo("💊")
        assertThat(MultilingualEmojiSuggester.suggest("कार में पेट्रोल भरवाना").candidates).containsAtLeast("⛽", "🚗")
        assertThat(MultilingualEmojiSuggester.suggest("बैंक और स्कूल जाना").candidates).containsAtLeast("🏦", "🏫")
    }

    @Test
    fun `spanish and french match with diacritic stripping`() {
        // Spanish
        assertThat(MultilingualEmojiSuggester.suggest("Comprar leche en el supermercado").candidates).containsAtLeast("🥛", "🛒")
        assertThat(MultilingualEmojiSuggester.suggest("Llamar al médico por las pastillas").candidates).containsAtLeast("🩺", "📞", "💊")
        assertThat(MultilingualEmojiSuggester.suggest("Poner gasolina al coche").candidates).containsAtLeast("⛽", "🚗")
        assertThat(MultilingualEmojiSuggester.suggest("Pagar factura en el banco").candidates).containsAtLeast("🧾", "🏦")

        // French
        assertThat(MultilingualEmojiSuggester.suggest("Acheter du lait et faire les courses").candidates).containsAtLeast("🥛", "🛒")
        assertThat(MultilingualEmojiSuggester.suggest("Appeler le médecin pour les médicaments").candidates).containsAtLeast("🩺", "📞", "💊")
        assertThat(MultilingualEmojiSuggester.suggest("Mettre de l'essence dans la voiture").candidates).containsAtLeast("⛽", "🚗")
        assertThat(MultilingualEmojiSuggester.suggest("Récupérer les enfants à l'école").primaryEmoji).isEqualTo("🏫")
    }

    @Test
    fun `standard arabic matches with definite article al and clitic prefixes`() {
        // Includes definite article ال and preposition بـ + tashkeel diacritics
        assertThat(MultilingualEmojiSuggester.suggest("شراء الحَلِيب من السوق").candidates).containsAtLeast("🥛", "🛒")
        assertThat(MultilingualEmojiSuggester.suggest("اتصال بالطبيب وشراء الدواء").candidates).containsAtLeast("📞", "🩺", "💊")
        assertThat(MultilingualEmojiSuggester.suggest("تعبئة الوقود للسيارة").candidates).containsAtLeast("⛽", "🚗")
        assertThat(MultilingualEmojiSuggester.suggest("دفع الفاتورة في البنك").candidates).containsAtLeast("🧾", "🏦")
        assertThat(MultilingualEmojiSuggester.suggest("توصيل الأطفال إلى المدرسة").primaryEmoji).isEqualTo("🏫")
    }

    @Test
    fun `bengali script matches accurately without latin word boundaries`() {
        assertThat(MultilingualEmojiSuggester.suggest("বাজার থেকে দুধ কিনতে হবে").candidates).containsAtLeast("🥛", "🛒")
        assertThat(MultilingualEmojiSuggester.suggest("ডাক্তারকে কল করে ওষুধ আনা").candidates).containsAtLeast("🩺", "📞", "💊")
        assertThat(MultilingualEmojiSuggester.suggest("গাড়িতে তেল ভরা").candidates).containsAtLeast("⛽", "🚗")
        assertThat(MultilingualEmojiSuggester.suggest("ব্যাংক এবং স্কুলে যাওয়া").candidates).containsAtLeast("🏦", "🏫")
    }

    @Test
    fun `portuguese russian and indonesian match across scripts and inflections`() {
        // Portuguese
        assertThat(MultilingualEmojiSuggester.suggest("Comprar leite no mercado").candidates).containsAtLeast("🥛", "🛒")
        assertThat(MultilingualEmojiSuggester.suggest("Ligar para o médico e pegar remédio").candidates).containsAtLeast("📞", "🩺", "💊")
        assertThat(MultilingualEmojiSuggester.suggest("Ir na academia treinar").primaryEmoji).isEqualTo("🏋️")

        // Russian (Cyrillic with case inflections)
        assertThat(MultilingualEmojiSuggester.suggest("Купить молоко и продукты в магазине").candidates).containsAtLeast("🥛", "🛒")
        assertThat(MultilingualEmojiSuggester.suggest("Позвонить врачу и купить таблетки").candidates).containsAtLeast("📞", "🩺", "💊")
        assertThat(MultilingualEmojiSuggester.suggest("Заправить машину бензином").candidates).containsAtLeast("⛽", "🚗")
        assertThat(MultilingualEmojiSuggester.suggest("Оплатить счёт в банке").candidates).containsAtLeast("🧾", "🏦")

        // Indonesian
        assertThat(MultilingualEmojiSuggester.suggest("Beli susu dan belanja sayur").candidates).containsAtLeast("🥛", "🛒")
        assertThat(MultilingualEmojiSuggester.suggest("Telepon dokter dan beli obat").candidates).containsAtLeast("📞", "🩺", "💊")
        assertThat(MultilingualEmojiSuggester.suggest("Isi bensin mobil sebelum berangkat").candidates).containsAtLeast("⛽", "🚗")
        assertThat(MultilingualEmojiSuggester.suggest("Bayar tagihan bank dan sekolah").candidates).containsAtLeast("🧾", "🏦", "🏫")
    }

    @Test
    fun `emoji suggester runs well under 1 ms per query on average`() {
        val samples = listOf(
            "Buy milk and groceries",
            "去超市买牛奶",
            "اتصال بالطبيب وشراء الدواء",
            "Позвонить врачу и купить таблетки",
            "বাজার থেকে দুধ কিনতে হবে",
            "Isi bensin mobil"
        )
        // Warmup JIT
        repeat(50) { samples.forEach { MultilingualEmojiSuggester.suggest(it) } }

        val startNs = System.nanoTime()
        val iterations = 100
        repeat(iterations) {
            samples.forEach { MultilingualEmojiSuggester.suggest(it) }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        val avgMsPerCall = elapsedMs / (iterations * samples.size)
        assertThat(avgMsPerCall).isLessThan(1.0)
    }

    @Test
    fun `active language boost disambiguates short words and supports romanian`() {
        // Spanish "pan" -> bread 🍞, English "pan" -> frying pan 🍳
        assertThat(MultilingualEmojiSuggester.suggest("Comprar pan", preferredLanguageTag = "es").primaryEmoji)
            .isEqualTo("🍞")
        assertThat(MultilingualEmojiSuggester.suggest("Buy non-stick pan", preferredLanguageTag = "en").primaryEmoji)
            .isEqualTo("🍳")

        // Romanian keywords with diacritics stripped cleanly
        assertThat(MultilingualEmojiSuggester.suggest("Cumpără lapte de la piață", preferredLanguageTag = "ro").candidates)
            .containsAtLeast("🥛", "🛒")
        assertThat(MultilingualEmojiSuggester.suggest("Plătește factura la bancă", preferredLanguageTag = "ro").primaryEmoji)
            .isEqualTo("🧾")
        assertThat(MultilingualEmojiSuggester.suggest("Du copiii la școală", preferredLanguageTag = "ro").primaryEmoji)
            .isEqualTo("🏫")
    }
}
