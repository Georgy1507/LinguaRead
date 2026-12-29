package com.geshi.linguaread.data

import com.geshi.linguaread.model.Book
import com.geshi.linguaread.model.BookImage
import java.io.File
import java.nio.charset.Charset

/**
 * Чтение книг MOBI (Mobipocket), а также AZW/PRC без защиты.
 *
 * MOBI — это не текст, а база данных Palm: в начале файла таблица записей,
 * дальше текст, сжатый алгоритмом PalmDOC (LZ77), внутри текста — старый HTML.
 * Если прочитать такой файл как обычный txt, получится та самая абракадабра.
 */

fun looksLikeMobi(file: File): Boolean {
    return try {
        val header = ByteArray(68)
        val read = file.inputStream().use { it.read(header) }
        read >= 68 &&
                asciiAt(header, 60, 4) == "BOOK" &&
                asciiAt(header, 64, 4) == "MOBI"
    } catch (_: Exception) {
        false
    }
}

fun parseMobi(file: File, fileName: String): Book {
    val data = file.readBytes()
    if (data.size < 86) throw IllegalStateException("Файл MOBI повреждён: слишком короткий")

    if (asciiAt(data, 60, 4) != "BOOK") {
        throw IllegalStateException("Это не файл MOBI (или у него нестандартный заголовок)")
    }

    val recordCount = u16At(data, 76)
    if (recordCount < 2) throw IllegalStateException("Файл MOBI повреждён: нет текстовых записей")

    // Таблица записей: по 8 байт на запись, первые 4 — смещение в файле
    val offsets = IntArray(recordCount)
    for (i in 0 until recordCount) {
        val pos = 78 + i * 8
        if (pos + 4 > data.size) throw IllegalStateException("Файл MOBI повреждён: обрезана таблица записей")
        val offset = s32At(data, pos)
        if (offset <= 0 || offset > data.size) {
            throw IllegalStateException("Файл MOBI повреждён: неверные смещения записей")
        }
        if (i > 0 && offset < offsets[i - 1]) {
            throw IllegalStateException("Файл MOBI повреждён: смещения записей идут не по порядку")
        }
        offsets[i] = offset
    }

    fun recordBytes(index: Int): ByteArray {
        val start = offsets[index]
        val end = if (index + 1 < recordCount) offsets[index + 1] else data.size
        return if (end > start) data.copyOfRange(start, end) else ByteArray(0)
    }

    val record0 = recordBytes(0)
    if (record0.size < 16) throw IllegalStateException("Файл MOBI повреждён: пустой заголовок")

    val compression = u16At(record0, 0)
    val textLength = s32At(record0, 4)
    val textRecordCount = u16At(record0, 8)
    val encryption = u16At(record0, 12)

    if (encryption != 0) {
        throw IllegalStateException(
            "Книга защищена DRM — такой MOBI открыть нельзя. " +
                    "Найди файл без защиты или сконвертируй его в EPUB."
        )
    }
    if (textRecordCount <= 0) throw IllegalStateException("Файл MOBI повреждён: нет текста")

    if (compression == 17480) {
        throw IllegalStateException(
            "Эта книга сжата алгоритмом HUFF/CDIC — такое пока не поддерживается. " +
                    "Сконвертируй её в EPUB (например, в Calibre) и импортируй заново."
        )
    }
    if (compression != 1 && compression != 2) {
        throw IllegalStateException("Неизвестный тип сжатия MOBI: $compression")
    }

    // Заголовок MOBI начинается сразу после 16 байт заголовка PalmDOC
    val hasMobiHeader = record0.size >= 24 && asciiAt(record0, 16, 4) == "MOBI"
    val headerLength = if (hasMobiHeader) s32At(record0, 0x14) else 0
    val textEncoding = if (hasMobiHeader) s32At(record0, 0x1C) else 1252
    val minVersion = if (hasMobiHeader) s32At(record0, 0x68) else 0
    val fullNameOffset = if (hasMobiHeader) s32At(record0, 0x54) else 0
    val fullNameLength = if (hasMobiHeader) s32At(record0, 0x58) else 0
    val firstImageIndex = if (hasMobiHeader) s32At(record0, 0x6C) else 0

    // В новых файлах каждая запись текста заканчивается служебными байтами
    val extraFlags = if (hasMobiHeader && headerLength >= 0xE4 && minVersion > 5 && record0.size >= 0xF4) {
        u16At(record0, 0xF2)
    } else {
        0
    }

    val charset = if (textEncoding == 65001) Charsets.UTF_8 else Charset.forName("windows-1252")

    // ---------- Распаковка текста ----------

    val textBuffer = ByteBuilder(textLength.coerceIn(4096, 16 * 1024 * 1024))

    for (i in 0 until textRecordCount) {
        val index = i + 1
        if (index >= recordCount) break

        val raw = recordBytes(index)
        if (raw.isEmpty()) continue

        // Служебный хвост лежит в записи как есть, поверх сжатых данных,
        // поэтому сначала отрезаем его, и только потом распаковываем.
        val trailing = if (extraFlags != 0) trailingDataSize(raw, raw.size, extraFlags) else 0
        val safeTrailing = if (trailing in 1..512) trailing else 0
        val stored = if (safeTrailing > 0) raw.copyOf(raw.size - safeTrailing) else raw
        if (stored.isEmpty()) continue

        val plain = if (compression == 2) decompressPalmDoc(stored) else stored
        textBuffer.add(plain, 0, plain.size)
    }

    var textBytes = textBuffer.toByteArray()
    if (textLength in 1..textBytes.size) {
        textBytes = textBytes.copyOf(textLength)
    }
    if (textBytes.isEmpty()) throw IllegalStateException("В файле MOBI не нашлось текста")

    var html = String(textBytes, charset).removePrefix("\uFEFF")

    // Некоторые книги объявляют windows-1252, а внутри UTF-8.
    // UTF-8 с неверной кодировкой даёт «кракозябры», а обратный случай легко отличить по символам замены.
    if (textEncoding != 65001) {
        val asUtf8 = String(textBytes, Charsets.UTF_8)
        if (!asUtf8.contains('\uFFFD')) {
            html = asUtf8
        }
    }

    // ---------- Метаданные ----------

    var title = ""
    var author = ""
    var language = ""

    if (hasMobiHeader && headerLength > 0) {
        val exthOffset = 16 + headerLength
        if (exthOffset >= 0 && exthOffset + 12 <= record0.size && asciiAt(record0, exthOffset, 4) == "EXTH") {
            val count = s32At(record0, exthOffset + 8)
            var pos = exthOffset + 12
            var i = 0
            while (i < count && pos + 8 <= record0.size) {
                val type = s32At(record0, pos)
                val length = s32At(record0, pos + 4)
                if (length < 8 || pos + length > record0.size) break

                // В конце значения лежат нулевые байты выравнивания — их тоже убираем
                val value = runCatching {
                    String(record0, pos + 8, length - 8, charset).trim('\u0000', ' ', '\n', '\r', '\t')
                }.getOrDefault("")

                when (type) {
                    100 -> if (author.isBlank()) author = value   // автор
                    503 -> if (title.isBlank()) title = value     // уточнённое название
                    524 -> if (language.isBlank() && value.length >= 2) {
                        language = value.lowercase().take(2)
                    }
                }

                pos += length
                i++
            }
        }
    }

    if (title.isBlank() && fullNameOffset > 0 && fullNameLength > 0 &&
        fullNameOffset + fullNameLength <= record0.size
    ) {
        title = String(record0, fullNameOffset, fullNameLength, charset)
            .trim('\u0000', ' ', '\n', '\r', '\t')
    }
    if (title.isBlank()) {
        title = asciiAt(data, 0, 32).trim('\u0000', ' ')
    }
    if (title.isBlank()) {
        title = fileName.substringBeforeLast('.').trim().ifBlank { "Без названия" }
    }

    // ---------- Картинки ----------

    val images = linkedMapOf<String, ByteArray>()
    var imageCounter = 1

    fun imageNameForRecord(recordIndex: Int): String? {
        if (firstImageIndex <= 0 || firstImageIndex >= recordCount) return null

        val index = firstImageIndex + recordIndex - 1
        if (index !in 0 until recordCount) return null

        val bytes = recordBytes(index)
        if (bytes.size < 16) return null

        val ext = when {
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "png"
            bytes[0] == 0x47.toByte() && bytes[1] == 0x49.toByte() -> "gif"
            else -> return null
        }

        val name = "img_${imageCounter++}.$ext"
        images[name] = bytes
        return name
    }

    // В MOBI картинка в тексте выглядит как <img recindex="00001"> —
    // сначала превращаем такие теги в отдельные маркеры
    val imgTagRegex = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE)
    val recIndexRegex = Regex("recindex\\s*=\\s*[\"']?(\\d+)", RegexOption.IGNORE_CASE)
    val preparedHtml = imgTagRegex.replace(html) { match ->
        val index = recIndexRegex.find(match.value)?.groupValues?.get(1)?.toIntOrNull()
        if (index != null) "\n[[MOBI_IMG:$index]]\n" else " "
    }

    // ---------- Текст в абзацы ----------

    val paragraphs = mutableListOf<String>()

    for (block in extractMobiBlocks(preparedHtml)) {
        if (block.startsWith("[[MOBI_IMG:") && block.endsWith("]]")) {
            val recordIndex = block.removePrefix("[[MOBI_IMG:").removeSuffix("]]").trim().toIntOrNull()
            if (recordIndex != null) {
                val name = imageNameForRecord(recordIndex)
                if (name != null) paragraphs.add("[[IMG:$name]]")
            }
            continue
        }
        paragraphs.add(block)
    }

    if (paragraphs.isEmpty()) throw IllegalStateException("В файле MOBI не нашлось текста для чтения")

    return Book(
        title = title,
        author = author.ifBlank { "Неизвестный автор" },
        language = language.ifBlank { "en" },
        totalParagraphs = paragraphs.size,
        paragraphs = paragraphs,
        chapters = emptyList(),
        images = images.map { BookImage(it.key, it.value) }
    )
}

// ==================== РАСПАКОВКА PALMDOC ====================

/**
 * PalmDOC (LZ77). Сжатие простое: обычный байт — как есть,
 * 1..8 — столько байт идут без изменений, 0xC0..0xFF — пробел + символ,
 * 0x80..0xBF — ссылка на уже распакованный кусок (расстояние + длина).
 */
private fun decompressPalmDoc(source: ByteArray): ByteArray {
    val out = ByteBuilder(source.size * 3)
    var i = 0

    while (i < source.size) {
        val current = source[i].toInt() and 0xFF
        i++

        when {
            current == 0 -> out.add(0)

            current <= 8 -> {
                val count = minOf(current, source.size - i)
                out.add(source, i, count)
                i += count
            }

            current <= 0x7F -> out.add(current)

            current <= 0xBF -> {
                if (i >= source.size) break
                val next = source[i].toInt() and 0xFF
                i++

                val pair = ((current and 0x3F) shl 8) or next
                val distance = pair shr 3
                val length = (pair and 0x07) + 3

                if (distance in 1..out.length) {
                    var from = out.length - distance
                    repeat(length) {
                        out.add(out.get(from))
                        from++
                    }
                }
            }

            else -> {
                out.add(' '.code)
                out.add(current xor 0x80)
            }
        }
    }

    return out.toByteArray()
}

/**
 * В записях новых MOBI в конце лежат служебные байты (метаданные, оглавление, мультибайтовые символы).
 * Если их не отрезать, на экран попадают мусорные символы в конце каждого куска.
 * Размер каждого такого хвоста записан в его последнем байте.
 */
private fun trailingDataSize(data: ByteArray, endExclusive: Int, flags: Int): Int {
    fun entrySize(end: Int): Int {
        var size = end
        if (size <= 0) return 0

        var bitPos = 0
        var result = 0
        while (true) {
            val value = data[size - 1].toInt() and 0xFF
            result = result or ((value and 0x7F) shl bitPos)
            bitPos += 7
            size--
            if ((value and 0x80) != 0 || bitPos >= 28 || size == 0) return result
        }
    }

    var total = 0
    var testFlags = flags shr 1
    while (testFlags != 0) {
        if ((testFlags and 1) != 0) {
            val size = endExclusive - total
            if (size <= 0) break
            total += entrySize(size)
        }
        testFlags = testFlags shr 1
    }

    val multibyteIndex = endExclusive - total - 1
    if ((flags and 1) != 0 && multibyteIndex >= 0) {
        total += ((data[multibyteIndex].toInt() and 0x03) + 1)
    }

    return total.coerceIn(0, endExclusive)
}

// ==================== HTML ====================

private fun extractMobiBlocks(html: String): List<String> {
    val body = html
        .replace(Regex("<head\\b[^>]*>[\\s\\S]*?</head>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<style\\b[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<script\\b[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")

    val blockSplitRegex = Regex(
        "(?:</?(?:p|div|h[1-6]|li|blockquote|tr|td|section|article|figcaption|figure|hr|mbp:pagebreak)\\b[^>]*>|<br\\b[^>]*>|\\n)",
        RegexOption.IGNORE_CASE
    )

    return body.split(blockSplitRegex)
        .map { raw ->
            val noTags = raw.replace(Regex("<[^>]+>"), " ")
            decodeMobiEntities(noTags)
                .replace(Regex("[\\s\\u00A0]+"), " ")
                .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]"), "")
                .trim()
        }
        .filter { it.isNotEmpty() }
}

private fun decodeMobiEntities(text: String): String {
    var result = text
        .replace("&nbsp;", " ")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")
        .replace("&laquo;", "«")
        .replace("&raquo;", "»")
        .replace("&ldquo;", "“")
        .replace("&rdquo;", "”")
        .replace("&lsquo;", "‘")
        .replace("&rsquo;", "’")
        .replace("&hellip;", "…")
        .replace("&apos;", "'")
        .replace("&quot;", "\"")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")

    result = Regex("&#(x?[0-9a-fA-F]+);").replace(result) { match ->
        val code = match.groupValues[1]
        try {
            val value = if (code.startsWith("x", ignoreCase = true)) {
                code.substring(1).toInt(16)
            } else {
                code.toInt(10)
            }
            String(Character.toChars(value))
        } catch (_: Exception) {
            match.value
        }
    }

    return result
}

// ==================== ВСПОМОГАТЕЛЬНОЕ ====================

private fun u16At(data: ByteArray, offset: Int): Int {
    if (offset < 0 || offset + 2 > data.size) return 0
    return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
}

private fun s32At(data: ByteArray, offset: Int): Int {
    if (offset < 0 || offset + 4 > data.size) return 0
    return ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)
}

private fun asciiAt(data: ByteArray, offset: Int, length: Int): String {
    if (offset < 0 || offset + length > data.size) return ""
    return String(data, offset, length, Charsets.US_ASCII)
}

/** Растущий буфер байтов: нужен, чтобы разжимать куски, ссылающиеся сами на себя. */
private class ByteBuilder(initialCapacity: Int) {
    private var data = ByteArray(if (initialCapacity > 0) initialCapacity else 4096)
    private var size = 0

    val length: Int get() = size

    private fun ensure(extra: Int) {
        if (size + extra <= data.size) return
        var newSize = if (data.isEmpty()) 4096 else data.size
        while (newSize < size + extra) newSize *= 2
        data = data.copyOf(newSize)
    }

    fun add(byte: Int) {
        ensure(1)
        data[size] = byte.toByte()
        size++
    }

    fun add(source: ByteArray, offset: Int, length: Int) {
        if (length <= 0) return
        ensure(length)
        System.arraycopy(source, offset, data, size, length)
        size += length
    }

    fun get(index: Int): Int = data[index].toInt() and 0xFF

    fun toByteArray(): ByteArray = data.copyOf(size)
}