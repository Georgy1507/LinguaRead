package com.geshi.linguaread.data

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Слишком длинный кусок не влезет в GET-запрос и переведётся хуже — обрезаем
private const val MAX_QUERY_LENGTH = 1200

/**
 * Перевод слова или фразы.
 *
 * Одно слово  → ML Kit на устройстве: мгновенно, офлайн, плюс словарные значения из Google.
 * Фраза/предложение → сначала облако (Google): оно переводит fr→ru напрямую,
 *                     а ML Kit для не-английских пар идёт через английский и на длинном тексте врёт.
 * Нет сети → всё равно пробуем ML Kit, чтобы хоть что-то показать.
 */
suspend fun translateText(
    text: String,
    sourceLang: String = "en",
    onProgress: (String) -> Unit = {}
): String = withContext(Dispatchers.IO) {
    var query = text.trim()
    if (query.isEmpty()) throw IOException("Нечего переводить")

    if (query.length > MAX_QUERY_LENGTH) {
        val cut = query.take(MAX_QUERY_LENGTH)
        val lastSpace = cut.lastIndexOf(' ')
        query = (if (lastSpace > MAX_QUERY_LENGTH / 2) cut.substring(0, lastSpace) else cut) + "…"
    }

    val lang = LanguageDetector.detect(query, sourceLang)
    if (lang == "ru") throw IOException("Это уже на русском")

    val isSingleWord = !query.contains(' ')
    var lastError: Exception? = null

    // --- ОДНО СЛОВО: модель на устройстве ---
    if (isSingleWord && MlKitTranslator.isSupported(lang)) {
        try {
            val translated = MlKitTranslator.translate(query, lang, onProgress)
            return@withContext addMeanings(translated, query, lang)
        } catch (e: Exception) {
            lastError = e
        }
    }

    // --- ФРАЗА: облако, оно точнее на длинном тексте ---
    onProgress("Переводим…")
    try {
        return@withContext translateWithGoogle(query, "auto")
    } catch (e: Exception) {
        lastError = e
    }
    try {
        return@withContext translateWithGoogle(query, lang)
    } catch (e: Exception) {
        lastError = e
    }

    // --- СЕТИ НЕТ: офлайн-резерв на устройстве ---
    if (!isSingleWord && MlKitTranslator.isSupported(lang)) {
        try {
            return@withContext MlKitTranslator.translate(query, lang, onProgress)
        } catch (e: Exception) {
            lastError = e
        }
    }

    // --- Последний шанс ---
    try {
        return@withContext translateWithMyMemory(query, lang)
    } catch (e: Exception) {
        lastError = e
    }

    throw IOException(lastError?.message ?: "Не удалось перевести")
}

/**
 * Тихо готовит модель перевода, пока пользователь листает книгу.
 * Вызывается при открытии книги, ошибки игнорируются.
 */
suspend fun prepareTranslation(sourceLang: String) {
    val lang = sourceLang.trim().lowercase().take(2)
    if (!MlKitTranslator.isSupported(lang)) return
    runCatching { MlKitTranslator.ensureModel(lang) }
}

// ==================== ML KIT (НА УСТРОЙСТВЕ) ====================

private object MlKitTranslator {

    private val conditions = DownloadConditions.Builder().build()

    private val clients = mutableMapOf<String, Translator>()
    private val readyPairs = mutableSetOf<String>()

    fun isSupported(lang: String): Boolean =
        TranslateLanguage.fromLanguageTag(lang) != null

    private fun clientFor(source: String, target: String): Translator {
        val key = "$source>$target"
        return synchronized(clients) {
            clients.getOrPut(key) {
                Translation.getClient(
                    TranslatorOptions.Builder()
                        .setSourceLanguage(source)
                        .setTargetLanguage(target)
                        .build()
                )
            }
        }
    }

    private fun pairKey(sourceLang: String): String? {
        val source = TranslateLanguage.fromLanguageTag(sourceLang) ?: return null
        val target = TranslateLanguage.RUSSIAN
        if (source == target) return null
        return "$source>$target"
    }

    suspend fun ensureModel(sourceLang: String) {
        val key = pairKey(sourceLang) ?: return
        if (key in readyPairs) return

        val source = TranslateLanguage.fromLanguageTag(sourceLang) ?: return
        clientFor(source, TranslateLanguage.RUSSIAN)
            .downloadModelIfNeeded(conditions)
            .awaitTask()

        synchronized(readyPairs) { readyPairs.add(key) }
    }

    suspend fun translate(
        text: String,
        sourceLang: String,
        onProgress: (String) -> Unit
    ): String {
        val key = pairKey(sourceLang) ?: throw IOException("Нет модели для языка «$sourceLang»")
        val source = TranslateLanguage.fromLanguageTag(sourceLang)
            ?: throw IOException("Нет модели для языка «$sourceLang»")
        val translator = clientFor(source, TranslateLanguage.RUSSIAN)

        if (key !in readyPairs) {
            onProgress("Готовлю переводчик «$sourceLang» (первый раз — модель ≈30 МБ)…")
            translator.downloadModelIfNeeded(conditions).awaitTask()
            synchronized(readyPairs) { readyPairs.add(key) }
        }

        onProgress("Переводим…")
        return translator.translate(text).awaitTask()
    }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
    addOnFailureListener { error -> if (cont.isActive) cont.resumeWithException(error) }
    addOnCanceledListener { cont.cancel() }
}

// ==================== СЛОВАРНЫЕ ЗНАЧЕНИЯ ====================

/**
 * ML Kit отдаёт один вариант перевода. Если есть сеть и это одно слово,
 * быстро спрашиваем у Google дополнительные значения. Не дольше ~1.5 с,
 * любая ошибка просто игнорируется — основной перевод важнее.
 */
private suspend fun addMeanings(translation: String, query: String, lang: String): String {
    if (query.contains(' ')) return translation

    val meanings = runCatching { googleMeanings(query, lang) }.getOrNull() ?: return translation

    val extra = meanings
        .filter { !it.equals(translation.trim(), ignoreCase = true) }
        .distinct()
        .take(3)

    return if (extra.isEmpty()) translation else "$translation\nтакже: ${extra.joinToString(", ")}"
}

private fun googleMeanings(text: String, sourceLang: String): List<String> {
    val encodedText = URLEncoder.encode(text, "UTF-8")
    val urlString = "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=$sourceLang&tl=ru&dt=bd&q=$encodedText"

    val root = JSONArray(httpGet(urlString, timeoutMs = 1500))
    val dict = root.optJSONArray(1) ?: return emptyList()

    val result = mutableListOf<String>()
    for (i in 0 until dict.length()) {
        val entry = dict.optJSONArray(i) ?: continue
        val terms = entry.optJSONArray(1) ?: continue
        for (j in 0 until terms.length()) {
            val term = terms.optString(j, "").trim()
            if (term.isNotEmpty() && result.none { it.equals(term, ignoreCase = true) }) {
                result.add(term)
            }
            if (result.size >= 8) return result
        }
    }
    return result
}

// ==================== GOOGLE ====================

private fun translateWithGoogle(text: String, sourceLang: String): String {
    val encodedText = URLEncoder.encode(text, "UTF-8")
    val urlString = "https://translate.googleapis.com/translate_a/single" +
            "?client=gtx&sl=$sourceLang&tl=ru&dt=t&dt=bd&q=$encodedText"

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
    val primary = mainTranslation.toString().trim()

    val meanings = mutableListOf<String>()
    if (!text.contains(' ')) {
        val dictArray = root.optJSONArray(1)
        if (dictArray != null) {
            for (i in 0 until dictArray.length()) {
                val entry = dictArray.optJSONArray(i) ?: continue
                val terms = entry.optJSONArray(1) ?: continue
                for (j in 0 until terms.length()) {
                    val term = terms.optString(j, "").trim()
                    if (term.isEmpty()) continue
                    if (term.equals(primary, ignoreCase = true)) continue
                    if (meanings.any { it.equals(term, ignoreCase = true) }) continue
                    meanings.add(term)
                    if (meanings.size >= 4) break
                }
                if (meanings.size >= 4) break
            }
        }
    }

    return when {
        primary.isNotEmpty() && meanings.isNotEmpty() ->
            (listOf(primary) + meanings).joinToString(", ")
        primary.isNotEmpty() -> primary
        meanings.isNotEmpty() -> meanings.joinToString(", ")
        else -> throw IOException("Пустой ответ от Google")
    }
}

// ==================== MY MEMORY ====================

private fun translateWithMyMemory(text: String, sourceLang: String): String {
    val lang = sourceLang.trim().lowercase().take(2).ifEmpty { "en" }
    if (lang == "ru") throw IOException("Исходный язык — русский")

    val encodedText = URLEncoder.encode(text, "UTF-8")
    val urlString = "https://api.mymemory.translated.net/get?q=$encodedText&langpair=$lang|ru"

    val json = JSONObject(httpGet(urlString))
    val translated = json.optJSONObject("responseData")
        ?.optString("translatedText", "")
        ?.trim()
        .orEmpty()

    if (translated.isEmpty() || translated.startsWith("MYMEMORY WARNING")) {
        throw IOException("MyMemory не смог перевести")
    }
    return translated
}

// ==================== HTTP ====================

private fun httpGet(urlString: String, timeoutMs: Int = 5000): String {
    val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = timeoutMs
        readTimeout = timeoutMs
        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) LinguaRead/1.0")
        setRequestProperty("Accept-Language", "ru,en;q=0.8")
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