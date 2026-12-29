package com.geshi.linguaread.data

/**
 * Простое офлайн-определение языка.
 *
 * Это не нейросеть: смотрим на алфавит, диакритику и самые частые слова.
 * Для одного короткого слова этого мало ("livre" — и французский, и португальский),
 * поэтому вторым аргументом всегда идёт язык книги, который используется как подсказка.
 */
object LanguageDetector {

    private val STOPWORDS: Map<String, Set<String>> = mapOf(
        "en" to setOf(
            "the", "and", "of", "to", "in", "is", "that", "it", "you", "was", "for", "on",
            "are", "with", "as", "his", "they", "be", "at", "this", "have", "from", "or",
            "had", "by", "not", "but", "what", "we", "can", "were", "all", "when", "your",
            "said", "which", "their", "will", "then", "them", "these", "her", "would",
            "make", "him", "into", "has", "more", "she", "there", "one", "who", "its", "now"
        ),
        "fr" to setOf(
            "le", "la", "les", "un", "une", "des", "du", "et", "est", "que", "qui", "dans",
            "pour", "avec", "sur", "pas", "plus", "au", "aux", "ce", "cette", "il", "elle",
            "ils", "elles", "nous", "vous", "je", "tu", "son", "sa", "ses", "mais", "ou",
            "comme", "tout", "être", "avoir", "fait", "très", "bien", "encore", "aussi",
            "sans", "sous", "entre", "leur", "notre", "votre", "mon", "ton", "était",
            "sont", "ont", "cela"
        ),
        "de" to setOf(
            "der", "die", "das", "und", "ist", "nicht", "ein", "eine", "einen", "einem",
            "mit", "auf", "für", "von", "zu", "den", "dem", "des", "sich", "auch", "werden",
            "wird", "war", "sind", "hat", "haben", "aber", "oder", "wie", "bei", "aus",
            "noch", "nur", "über", "nach", "kann"
        ),
        "es" to setOf(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "y", "es", "que", "en",
            "del", "se", "con", "por", "para", "no", "su", "sus", "al", "como", "más",
            "pero", "le", "ya", "o", "este", "esta", "entre", "cuando", "muy", "sin",
            "sobre", "también", "me", "hasta", "hay", "donde", "quien", "desde"
        ),
        "it" to setOf(
            "il", "lo", "la", "i", "gli", "le", "un", "una", "uno", "e", "è", "che", "di",
            "da", "in", "con", "per", "non", "su", "sono", "come", "più", "ma", "anche",
            "questo", "questa", "del", "della", "dei", "nel", "nella", "si", "al", "allo",
            "se", "tra", "fra", "molto"
        ),
        "pt" to setOf(
            "o", "a", "os", "as", "um", "uma", "uns", "umas", "e", "é", "que", "em", "do",
            "da", "dos", "das", "no", "na", "com", "por", "para", "não", "se", "seu", "sua",
            "ao", "mais", "mas", "como", "ele", "ela", "eles", "elas", "isto", "isso",
            "quando", "muito", "sem", "sobre", "também", "foi", "ser", "tem", "há"
        ),
        "nl" to setOf(
            "de", "het", "een", "en", "van", "is", "dat", "op", "te", "zijn", "met", "voor",
            "niet", "aan", "er", "maar", "om", "hem", "dan", "zou", "of", "wat", "mijn",
            "men", "dit", "zo", "door", "over", "ze", "zich", "bij", "ook", "tot", "je",
            "mij", "uit", "der", "daar", "hun", "was", "als", "nog", "kan"
        )
    )

    // Буквы, которых нет в других языках (или почти нет)
    private val SPECIAL_CHARS: Map<String, String> = mapOf(
        "fr" to "àâçéèêëîïôûùüÿœ",
        "de" to "äöüß",
        "es" to "ñ¿¡",
        "pt" to "ãõáâêôàç",
        "it" to "àèéìòù"
    )

    private val SUFFIXES: Map<String, List<String>> = mapOf(
        "fr" to listOf("tion", "ment", "eux", "eaux", "ait", "aient", "ique", "ance", "ette"),
        "en" to listOf("ing", "tion", "ness", "ould"),
        "de" to listOf("ung", "lich", "heit", "keit", "schaft"),
        "es" to listOf("ción", "dad", "mente", "ado", "ido"),
        "it" to listOf("zione", "mente", "aggio", "ità"),
        "pt" to listOf("ção", "ções", "dade", "mente")
    )

    /**
     * @param bookLanguage язык из метаданных книги — используется как запасной ответ
     * @return двухбуквенный код языка
     */
    fun detect(text: String, bookLanguage: String = "en"): String {
        val clean = text.trim()
        val book = normalize(bookLanguage)
        if (clean.isEmpty()) return book

        // 1. Чужой алфавит однозначнее любых метаданных
        scriptLanguage(clean)?.let { return it }

        // 2. Латиница: считаем очки по частым словам, буквам и окончаниям
        val scores = scoreLatin(clean)
        val best = scores.maxByOrNull { it.value }
        if (best != null && best.value >= 6) {
            val runnerUp = scores.filterKeys { it != best.key }.values.maxOrNull() ?: 0
            if (best.value - runnerUp >= 4) {
                return best.key
            }
        }

        // 3. Не уверены — доверяем языку книги
        return book
    }

    private fun normalize(lang: String): String {
        val clean = lang.trim().lowercase()
        if (clean.length < 2) return "en"
        return when (val two = clean.take(2)) {
            "nb", "nn" -> "no"
            else -> two
        }
    }

    private fun scriptLanguage(text: String): String? {
        var cyrillic = 0
        var greek = 0
        var arabic = 0
        var hebrew = 0
        var hiragana = 0
        var katakana = 0
        var han = 0
        var hangul = 0
        var thai = 0
        var devanagari = 0
        var latin = 0

        for (ch in text) {
            when {
                isCyrillic(ch) -> cyrillic++
                isGreek(ch) -> greek++
                isArabic(ch) -> arabic++
                isHebrew(ch) -> hebrew++
                isHiragana(ch) -> hiragana++
                isKatakana(ch) -> katakana++
                isHan(ch) -> han++
                isHangul(ch) -> hangul++
                isThai(ch) -> thai++
                isDevanagari(ch) -> devanagari++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
            }
        }

        // Один-два случайных символа не считаем: нужно хотя бы 20% текста
        val total = cyrillic + greek + arabic + hebrew + hiragana + katakana +
                han + hangul + thai + devanagari + latin
        if (total == 0) return null
        val threshold = (total * 0.2f).toInt().coerceAtLeast(1)

        return when {
            hiragana >= threshold || katakana >= threshold -> "ja"
            han >= threshold -> "zh"
            hangul >= threshold -> "ko"
            cyrillic >= threshold -> cyrillicLanguage(text)
            greek >= threshold -> "el"
            arabic >= threshold -> "ar"
            hebrew >= threshold -> "he"
            thai >= threshold -> "th"
            devanagari >= threshold -> "hi"
            else -> null
        }
    }

    private fun cyrillicLanguage(text: String): String {
        if (text.any { it == 'ў' }) return "be"
        if (text.any { it == 'і' || it == 'ї' || it == 'є' || it == 'ґ' }) return "uk"
        return "ru"
    }

    private fun scoreLatin(text: String): Map<String, Int> {
        val lower = text.lowercase()
        val tokens = lower.split(Regex("[^\\p{L}']+")).filter { it.isNotEmpty() }
        val scores = mutableMapOf(
            "en" to 0, "fr" to 0, "de" to 0, "es" to 0, "it" to 0, "pt" to 0, "nl" to 0
        )

        for (token in tokens) {
            for ((lang, words) in STOPWORDS) {
                if (token in words) {
                    scores[lang] = (scores[lang] ?: 0) + 3
                }
            }
            for ((lang, suffixes) in SUFFIXES) {
                if (token.length > 5 && suffixes.any { token.endsWith(it) }) {
                    scores[lang] = (scores[lang] ?: 0) + 2
                }
            }
        }

        for ((lang, chars) in SPECIAL_CHARS) {
            for (ch in chars) {
                if (lower.contains(ch)) {
                    scores[lang] = (scores[lang] ?: 0) + 2
                }
            }
        }

        return scores
    }

    private fun isCyrillic(c: Char) = c in '\u0400'..'\u04FF'
    private fun isGreek(c: Char) = c in '\u0370'..'\u03FF'
    private fun isArabic(c: Char) = c in '\u0600'..'\u06FF'
    private fun isHebrew(c: Char) = c in '\u0590'..'\u05FF'
    private fun isHiragana(c: Char) = c in '\u3040'..'\u309F'
    private fun isKatakana(c: Char) = c in '\u30A0'..'\u30FF'
    private fun isHan(c: Char) = c in '\u4E00'..'\u9FFF'
    private fun isHangul(c: Char) = c in '\uAC00'..'\uD7AF'
    private fun isThai(c: Char) = c in '\u0E00'..'\u0E7F'
    private fun isDevanagari(c: Char) = c in '\u0900'..'\u097F'
}