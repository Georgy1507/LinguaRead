package com.geshi.linguaread.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// suspend означает, что функция работает в фоновом потоке и не замораживает экран
suspend fun translateText(text: String, sourceLang: String = "en"): String =
    withContext(Dispatchers.IO) {
        // Сначала пробуем Google Translate (он даёт сразу несколько значений слова).
        // Если Google недоступен или вернул ошибку (например, 429) — автоматически переходим на MyMemory!
        try {
            translateWithGoogle(text)
        } catch (googleError: Exception) {
            try {
                translateWithMyMemory(text, sourceLang)
            } catch (myMemoryError: Exception) {
                // Если не сработало вообще ничего — выбрасываем точный текст обеих ошибок
                throw IOException(
                    "Google (${googleError.message}) / MyMemory (${myMemoryError.message})"
                )
            }
        }
    }

private fun translateWithGoogle(text: String): String {
    val encodedText = URLEncoder.encode(text, "UTF-8")
    val urlString = "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=auto&tl=ru&dt=t&dt=bd&q=$encodedText"

    val jsonText = httpGet(urlString)
    val root = JSONArray(jsonText)

    val sentences = root.optJSONArray(0)
    val mainTranslation = StringBuilder()
    if (sentences != null) {
        for (i in 0 until sentences.length()) {
            val part = sentences.optJSONArray(i)
            if (part != null) {
                mainTranslation.append(part.optString(0, ""))
            }
        }
    }

    val extraMeanings = mutableListOf<String>()
    val dictArray = root.optJSONArray(1)
    if (dictArray != null) {
        for (i in 0 until dictArray.length()) {
            val entry = dictArray.optJSONArray(i) ?: continue
            val terms = entry.optJSONArray(1) ?: continue
            for (j in 0 until terms.length()) {
                val term = terms.optString(j, "")
                if (term.isNotEmpty() && !extraMeanings.contains(term)) {
                    extraMeanings.add(term)
                }
                if (extraMeanings.size >= 5) break
            }
            if (extraMeanings.size >= 5) break
        }
    }

    val primary = mainTranslation.toString().trim()
    return when {
        extraMeanings.isNotEmpty() -> extraMeanings.joinToString(", ")
        primary.isNotEmpty() -> primary
        else -> throw IOException("Пустой ответ от Google")
    }
}

// Запасной бесплатный переводчик MyMemory (работает без VPN)
private fun translateWithMyMemory(text: String, sourceLang: String): String {
    // Берём первые 2 буквы кода языка книги ("EN" -> "en", "DE" -> "de", если пусто -> "en")
    val lang = sourceLang.trim().lowercase().take(2).ifEmpty { "en" }
    val encodedText = URLEncoder.encode(text, "UTF-8")
    val urlString = "https://api.mymemory.translated.net/get?q=$encodedText&langpair=$lang|ru"

    val jsonText = httpGet(urlString)
    val json = JSONObject(jsonText)
    val translated = json.optJSONObject("responseData")
        ?.optString("translatedText", "")
        ?.trim()
        .orEmpty()

    if (translated.isEmpty() || translated.startsWith("MYMEMORY WARNING")) {
        throw IOException("MyMemory не смог перевести")
    }
    return translated
}

// Общая функция для отправки GET-запроса в интернет
private fun httpGet(urlString: String): String {
    val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 5000
        readTimeout = 5000
        setRequestProperty("User-Agent", "LinguaRead/1.0")
    }

    return try {
        val responseCode = connection.responseCode
        if (responseCode != HttpURLConnection.HTTP_OK) {
            throw IOException("HTTP $responseCode")
        }
        connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}