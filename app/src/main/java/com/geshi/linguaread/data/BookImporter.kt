package com.geshi.linguaread.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Html
import android.util.Xml
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.model.parseFb2
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.util.UUID
import java.util.zip.ZipFile

// Главная точка входа: копирует выбранный файл во временный кэш и определяет формат
fun importBook(context: Context, uri: Uri): Book {
    val displayName = getDisplayName(context, uri)
    val tempFile = File(context.cacheDir, "import_${UUID.randomUUID()}.tmp")

    try {
        val rawStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Не удалось открыть файл")
        rawStream.use { input ->
            FileOutputStream(tempFile).use { output ->
                input.copyTo(output)
            }
        }
        return importBookFromFile(context, tempFile, displayName)
    } finally {
        tempFile.delete()
    }
}

private fun importBookFromFile(
    context: Context,
    file: File,
    displayName: String?
): Book {
    // Смотрим первые 2 байта: любой ZIP (а также .epub и .docx!) начинается с 'P' (0x50) и 'K' (0x4B)
    val header = ByteArray(2)
    val bytesRead = FileInputStream(file).use { it.read(header) }
    val isZip = bytesRead == 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()

    if (!isZip) {
        val lowerName = displayName?.lowercase().orEmpty()
        return when {
            lowerName.endsWith(".doc") -> {
                throw IllegalArgumentException("Старый формат .doc не поддерживается. Пересохрани его в .docx")
            }
            lowerName.endsWith(".txt") -> {
                FileInputStream(file).use { parseTxt(it, displayName) }
            }
            else -> {
                FileInputStream(file).use { parseFb2(it) }
            }
        }
    }

    ZipFile(file).use { zip ->
        // 1. СНАЧАЛА проверяем, не является ли сам файл книгой .epub или .docx
        // (это важно делать ДО поиска .txt, иначе служебный calibre_bookmarks.txt внутри .epub ломает открытие!)
        val lowerName = displayName?.lowercase().orEmpty()

        if (hasEntryIgnoreCase(zip, "META-INF/container.xml") || lowerName.endsWith(".epub")) {
            return parseEpub(file)
        }

        if (hasEntryIgnoreCase(zip, "word/document.xml") || lowerName.endsWith(".docx")) {
            return parseDocx(file, displayName)
        }

        // 2. Иначе это обычный .zip архив с книгой внутри.
        // Отфильтровываем папки и служебные файлы (META-INF, закладки Calibre, скрытые файлы macOS/Windows)
        val bookEntries = zip.entries().toList().filter { entry ->
            val name = entry.name
            val lowerEntry = name.lowercase()
            !entry.isDirectory &&
                    !lowerEntry.startsWith("meta-inf/") &&
                    !lowerEntry.contains("calibre_bookmarks") &&
                    !lowerEntry.endsWith(".ds_store") &&
                    !lowerEntry.endsWith("thumbs.db")
        }

        val epubEntry = bookEntries.firstOrNull { it.name.trim().endsWith(".epub", ignoreCase = true) }
        if (epubEntry != null) {
            val inner = File(context.cacheDir, "inner_${UUID.randomUUID()}.epub")
            try {
                zip.getInputStream(epubEntry).use { copyToFile(it, inner) }
                return parseEpub(inner)
            } finally {
                inner.delete()
            }
        }

        val docxEntry = bookEntries.firstOrNull { it.name.trim().endsWith(".docx", ignoreCase = true) }
        if (docxEntry != null) {
            val inner = File(context.cacheDir, "inner_${UUID.randomUUID()}.docx")
            try {
                zip.getInputStream(docxEntry).use { copyToFile(it, inner) }
                return parseDocx(inner, docxEntry.name.substringAfterLast('/'))
            } finally {
                inner.delete()
            }
        }

        val fb2Entry = bookEntries.firstOrNull { it.name.trim().endsWith(".fb2", ignoreCase = true) }
        if (fb2Entry != null) {
            return zip.getInputStream(fb2Entry).use { parseFb2(it) }
        }

        val txtEntry = bookEntries.firstOrNull { it.name.trim().endsWith(".txt", ignoreCase = true) }
        if (txtEntry != null) {
            return zip.getInputStream(txtEntry).use {
                parseTxt(it, txtEntry.name.substringAfterLast('/'))
            }
        }

        val docEntry = bookEntries.firstOrNull { it.name.trim().endsWith(".doc", ignoreCase = true) }
        if (docEntry != null) {
            throw IllegalArgumentException("Старый формат .doc не поддерживается. Пересохрани его в .docx")
        }

        // 3. Запасной вариант: если внутри .zip лежит 1 файл вообще без расширения (например, упакованный .epub)
        if (bookEntries.size == 1) {
            val singleEntry = bookEntries.first()
            val inner = File(context.cacheDir, "inner_${UUID.randomUUID()}.tmp")
            try {
                zip.getInputStream(singleEntry).use { copyToFile(it, inner) }
                return importBookFromFile(context, inner, singleEntry.name.substringAfterLast('/'))
            } finally {
                inner.delete()
            }
        }

        throw IllegalArgumentException("Неподдерживаемый формат файла")
    }
}

private fun hasEntryIgnoreCase(zip: ZipFile, targetPath: String): Boolean {
    if (zip.getEntry(targetPath) != null) return true
    return zip.entries().toList().any { it.name.equals(targetPath, ignoreCase = true) }
}

private fun getDisplayName(context: Context, uri: Uri): String? {
    return context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}

private fun copyToFile(input: InputStream, target: File) {
    FileOutputStream(target).use { output ->
        input.copyTo(output)
    }
}

// --- ПАРСЕР .TXT ---

private fun parseTxt(inputStream: InputStream, fileName: String?): Book {
    val text = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    val paragraphs = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (paragraphs.isEmpty()) {
        throw IllegalArgumentException("Файл .txt пуст")
    }
    val title = fileName?.substringBeforeLast(".")?.trim()?.ifEmpty { "Книга" } ?: "Книга"
    return Book(
        id = UUID.randomUUID().toString(),
        title = title,
        author = "TXT документ",
        language = "en",
        currentParagraph = 0,
        totalParagraphs = paragraphs.size,
        paragraphs = paragraphs
    )
}

// --- ПАРСЕР .EPUB ---

private data class EpubInfo(
    val title: String,
    val author: String,
    val language: String,
    val chapterPaths: List<String>
)

private fun parseEpub(epubFile: File): Book {
    ZipFile(epubFile).use { zip ->
        val info = readEpubInfo(zip)

        val paths = if (info.chapterPaths.isNotEmpty()) {
            info.chapterPaths
        } else {
            zip.entries().toList()
                .filter {
                    !it.isDirectory && (
                            it.name.endsWith(".xhtml", ignoreCase = true) ||
                                    it.name.endsWith(".html", ignoreCase = true) ||
                                    it.name.endsWith(".htm", ignoreCase = true)
                            )
                }
                .sortedBy { it.name }
                .map { it.name }
        }

        val paragraphs = mutableListOf<String>()
        for (path in paths) {
            val entry = zip.getEntry(path)
                ?: zip.getEntry(URLDecoder.decode(path, "UTF-8"))
                ?: zip.entries().toList().firstOrNull {
                    it.name.equals(path, ignoreCase = true) ||
                            it.name.equals(URLDecoder.decode(path, "UTF-8"), ignoreCase = true)
                }
                ?: continue

            val html = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            paragraphs.addAll(htmlToParagraphs(html))
        }

        if (paragraphs.isEmpty()) {
            throw IllegalArgumentException("В файле .epub не найден текст")
        }

        return Book(
            id = UUID.randomUUID().toString(),
            title = info.title,
            author = info.author,
            language = info.language,
            currentParagraph = 0,
            totalParagraphs = paragraphs.size,
            paragraphs = paragraphs
        )
    }
}

private fun readEpubInfo(zip: ZipFile): EpubInfo {
    var title = "Без названия"
    var author = "Неизвестный автор"
    var language = "en"
    val chapterPaths = mutableListOf<String>()

    // 1. Находим путь к файлу .opf внутри META-INF/container.xml
    val containerEntry = zip.getEntry("META-INF/container.xml")
        ?: zip.entries().toList().firstOrNull { it.name.equals("META-INF/container.xml", ignoreCase = true) }

    var opfPath: String? = null
    if (containerEntry != null) {
        opfPath = zip.getInputStream(containerEntry).use { stream ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(stream, null)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name?.substringAfter(':') == "rootfile") {
                    val path = parser.getAttributeValue(null, "full-path")
                    if (!path.isNullOrEmpty()) return@use path
                }
                event = parser.next()
            }
            null
        }
    }
    if (opfPath == null) {
        opfPath = zip.entries().toList().firstOrNull {
            !it.isDirectory && it.name.endsWith(".opf", ignoreCase = true)
        }?.name
    }

    // 2. Читаем название, автора, язык и правильный порядок глав из .opf
    if (opfPath != null) {
        val decodedOpfPath = URLDecoder.decode(opfPath, "UTF-8")
        val opfEntry = zip.getEntry(opfPath)
            ?: zip.getEntry(decodedOpfPath)
            ?: zip.entries().toList().firstOrNull {
                it.name.equals(opfPath, ignoreCase = true) ||
                        it.name.equals(decodedOpfPath, ignoreCase = true)
            }

        val actualOpfPath = opfEntry?.name ?: opfPath
        val opfDir = if (actualOpfPath.contains('/')) actualOpfPath.substringBeforeLast('/') + "/" else ""

        if (opfEntry != null) {
            val manifest = mutableMapOf<String, String>()
            val spineIds = mutableListOf<String>()

            zip.getInputStream(opfEntry).use { stream ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(stream, null)

                var tag = ""
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            tag = parser.name?.substringAfter(':') ?: ""
                            when (tag) {
                                "item" -> {
                                    val id = parser.getAttributeValue(null, "id")
                                    val href = parser.getAttributeValue(null, "href")
                                    val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
                                    if (id != null && href != null &&
                                        (mediaType.contains("html") || href.endsWith(".xhtml", true) || href.endsWith(".html", true) || href.endsWith(".htm", true))
                                    ) {
                                        manifest[id] = opfDir + href
                                    }
                                }
                                "itemref" -> {
                                    val idref = parser.getAttributeValue(null, "idref")
                                    if (idref != null) spineIds.add(idref)
                                }
                            }
                        }
                        XmlPullParser.TEXT -> {
                            val text = parser.text?.trim().orEmpty()
                            if (text.isNotEmpty()) {
                                when (tag) {
                                    "title" -> if (title == "Без названия") title = text
                                    "creator" -> if (author == "Неизвестный автор") author = text
                                    "language" -> if (language == "en") language = text.uppercase()
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> tag = ""
                    }
                    event = parser.next()
                }
            }

            for (id in spineIds) {
                manifest[id]?.let { chapterPaths.add(it) }
            }
        }
    }

    return EpubInfo(title, author, language, chapterPaths)
}

private fun htmlToParagraphs(html: String): List<String> {
    val cleaned = html
        .replace(Regex("<head[^>]*>.*?</head>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
        .replace(Regex("</(p|div|h1|h2|h3|h4|h5|h6|li|blockquote)>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")

    val plainText = Html.fromHtml(cleaned, Html.FROM_HTML_MODE_COMPACT).toString()

    return plainText
        .lines()
        .map { it.replace('\u00A0', ' ').trim() }
        .filter { it.isNotEmpty() }
}

// --- ПАРСЕР .DOCX ---

private fun parseDocx(docxFile: File, fileName: String?): Book {
    ZipFile(docxFile).use { zip ->
        var title = fileName?.substringAfterLast('/')?.substringBeforeLast(".")?.trim()
            ?.ifEmpty { "Документ Word" }
            ?: "Документ Word"
        var author = "DOCX документ"

        val coreEntry = zip.getEntry("docProps/core.xml")
        if (coreEntry != null) {
            zip.getInputStream(coreEntry).use { stream ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(stream, null)
                var tag = ""
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> tag = parser.name?.substringAfter(':') ?: ""
                        XmlPullParser.TEXT -> {
                            val text = parser.text?.trim().orEmpty()
                            if (text.isNotEmpty()) {
                                if (tag == "title") title = text
                                if (tag == "creator") author = text
                            }
                        }
                        XmlPullParser.END_TAG -> tag = ""
                    }
                    event = parser.next()
                }
            }
        }

        val docEntry = zip.getEntry("word/document.xml")
            ?: throw IllegalArgumentException("Не найден текст внутри .docx")

        val paragraphs = mutableListOf<String>()
        zip.getInputStream(docEntry).use { stream ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(stream, null)

            var inParagraph = false
            var inText = false
            val currentParagraph = StringBuilder()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                val rawName = parser.name.orEmpty()
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when {
                            rawName == "w:p" || rawName.endsWith(":p") || rawName == "p" -> {
                                inParagraph = true
                                currentParagraph.clear()
                            }
                            rawName == "w:t" || rawName.endsWith(":t") || rawName == "t" -> {
                                inText = true
                            }
                            rawName.endsWith("tab") || rawName.endsWith("br") -> {
                                if (inParagraph) currentParagraph.append(" ")
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inParagraph && inText) {
                            currentParagraph.append(parser.text)
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when {
                            rawName == "w:t" || rawName.endsWith(":t") || rawName == "t" -> {
                                inText = false
                            }
                            rawName == "w:p" || rawName.endsWith(":p") || rawName == "p" -> {
                                inParagraph = false
                                inText = false
                                val text = currentParagraph.toString().trim()
                                if (text.isNotEmpty()) {
                                    paragraphs.add(text)
                                }
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }

        if (paragraphs.isEmpty()) {
            throw IllegalArgumentException("В файле .docx не найден текст")
        }

        return Book(
            id = UUID.randomUUID().toString(),
            title = title,
            author = author,
            language = "en",
            currentParagraph = 0,
            totalParagraphs = paragraphs.size,
            paragraphs = paragraphs
        )
    }
}