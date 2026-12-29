package com.geshi.linguaread.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Xml
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.model.BookImage
import com.geshi.linguaread.model.Chapter
import com.geshi.linguaread.model.Fb2Parser
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.zip.ZipFile

private data class EpubManifestItem(
    val href: String,
    val mediaType: String,
    val properties: String
)

fun importBook(context: Context, uri: Uri): Book {
    val originalFileName = resolveDisplayName(context, uri)
    val tempFile = File(context.cacheDir, "import_${System.currentTimeMillis()}")

    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Не удалось открыть файл")

        // Хеш содержимого: по нему узнаём, что эта книга уже есть в библиотеке
        val contentHash = sha256Hex(tempFile)

        val parsed = parseImportedFile(context, tempFile, originalFileName)
        return fixLanguageIfUnknown(parsed).copy(sourceHash = contentHash)
    } finally {
        tempFile.delete()
    }
}

/**
 * У .txt и .docx язык раньше был зашит как "en", у EPUB без <dc:language> — тоже.
 * Из-за этого французская книга уходила в переводчик как английская.
 * Если язык остался дефолтным — определяем его по первым абзацам текста.
 */
private fun fixLanguageIfUnknown(book: Book): Book {
    if (book.language.isNotBlank() && book.language != "en") return book

    val sample = book.paragraphs.asSequence()
        .filter { !it.startsWith("[[IMG:") }
        .take(80)
        .joinToString(" ")
    if (sample.isBlank()) return book

    val detected = LanguageDetector.detect(sample, book.language)
    return if (detected != book.language) {
        book.copy(language = detected)
    } else {
        book
    }
}

private fun parseImportedFile(
    context: Context,
    tempFile: File,
    originalFileName: String
): Book {
    val isZip = isZipFile(tempFile)
    val lowerName = originalFileName.lowercase()

    if (isZip) {
        ZipFile(tempFile).use { zip ->
            val entryNames = zip.entries().asSequence().map { it.name }.toList()
            val lowerEntries = entryNames.map { it.lowercase() }

            // 1. Сначала проверяем сигнатуры EPUB и DOCX (защита от Calibre bookmarks и т.п.)
            val isEpub = lowerEntries.any { it == "meta-inf/container.xml" }
            if (isEpub || lowerName.endsWith(".epub") || lowerName.endsWith(".epub.zip")) {
                return parseEpub(zip, originalFileName)
            }

            val isDocx = lowerEntries.any { it == "word/document.xml" }
            if (isDocx || lowerName.endsWith(".docx") || lowerName.endsWith(".docx.zip")) {
                return parseDocx(zip, originalFileName)
            }

            if (lowerName.endsWith(".doc")) {
                throw IllegalStateException(
                    "Старый формат .doc (Word 97–2003) не поддерживается. Пересохрани файл в .docx."
                )
            }

            // 2. Ищем книгу внутри обычного ZIP (fb2, epub, docx, txt)
            val candidates = entryNames.filter { name ->
                !name.endsWith("/") &&
                        !name.startsWith("__MACOSX/") &&
                        !name.startsWith("META-INF/", ignoreCase = true) &&
                        !name.substringAfterLast('/').lowercase().startsWith("calibre_bookmarks")
            }

            val innerBookEntry = candidates.firstOrNull { name ->
                val low = name.lowercase()
                low.endsWith(".fb2") || low.endsWith(".epub") ||
                        low.endsWith(".docx") || low.endsWith(".txt") ||
                        low.endsWith(".mobi") || low.endsWith(".azw") || low.endsWith(".prc")
            } ?: candidates.singleOrNull()
            ?: throw IllegalStateException("В ZIP-архиве не найден файл книги (.fb2, .epub, .docx, .txt, .mobi)")

            val innerFile = File(context.cacheDir, "inner_${System.currentTimeMillis()}")
            try {
                val entry = zip.getEntry(innerBookEntry)
                    ?: throw IllegalStateException("Файл внутри архива не найден")
                zip.getInputStream(entry).use { input ->
                    innerFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                val innerName = innerBookEntry.substringAfterLast('/')
                val innerLower = innerName.lowercase()

                return when {
                    innerLower.endsWith(".fb2") || looksLikeFb2(innerFile) -> {
                        val parsed = FileInputStream(innerFile).use { Fb2Parser.parseFb2(it) }
                        parsed.copy(title = fallbackTitle(parsed.title, innerName))
                    }
                    innerLower.endsWith(".epub") -> {
                        ZipFile(innerFile).use { innerZip ->
                            parseEpub(innerZip, innerName)
                        }
                    }
                    innerLower.endsWith(".docx") -> {
                        ZipFile(innerFile).use { innerZip ->
                            parseDocx(innerZip, innerName)
                        }
                    }
                    innerLower.endsWith(".doc") -> {
                        throw IllegalStateException(
                            "Старый формат .doc не поддерживается. Пересохрани файл в .docx."
                        )
                    }
                    innerLower.endsWith(".mobi") ||
                            innerLower.endsWith(".azw") ||
                            innerLower.endsWith(".prc") ||
                            looksLikeMobi(innerFile) -> {
                        parseMobi(innerFile, innerName)
                    }
                    else -> {
                        parseTxt(innerFile, innerName)
                    }
                }
            } finally {
                innerFile.delete()
            }
        }
    }

    // Не ZIP — обычный файл
    return when {
        lowerName.endsWith(".fb2") || looksLikeFb2(tempFile) -> {
            val parsed = FileInputStream(tempFile).use { Fb2Parser.parseFb2(it) }
            parsed.copy(title = fallbackTitle(parsed.title, originalFileName))
        }
        lowerName.endsWith(".mobi") ||
                lowerName.endsWith(".azw") ||
                lowerName.endsWith(".prc") ||
                looksLikeMobi(tempFile) -> {
            parseMobi(tempFile, originalFileName)
        }
        lowerName.endsWith(".txt") -> {
            parseTxt(tempFile, originalFileName)
        }
        lowerName.endsWith(".doc") -> {
            throw IllegalStateException(
                "Старый формат .doc (Word 97–2003) не поддерживается. Пересохрани файл в .docx."
            )
        }
        else -> {
            // Пробуем как текст
            parseTxt(tempFile, originalFileName)
        }
    }
}

// ==================== EPUB ====================

private fun parseEpub(zip: ZipFile, fileName: String): Book {
    val containerEntry = zip.getEntry("META-INF/container.xml")
        ?: throw IllegalStateException("Некорректный EPUB: отсутствует META-INF/container.xml")

    val opfPath = zip.getInputStream(containerEntry).use { stream ->
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)
        var path: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "rootfile") {
                path = getXmlAttr(parser, "full-path")
                if (!path.isNullOrBlank()) break
            }
            event = parser.next()
        }
        path
    } ?: throw IllegalStateException("Некорректный EPUB: не найден путь к OPF")

    val opfEntry = findZipEntry(zip, opfPath)
        ?: throw IllegalStateException("Некорректный EPUB: файл $opfPath не найден")
    val opfDir = opfPath.substringBeforeLast('/', "")

    var title = ""
    val authors = mutableListOf<String>()
    var language = "en"
    var coverMetaId: String? = null

    val manifestById = linkedMapOf<String, EpubManifestItem>()
    val spineIds = mutableListOf<String>()

    zip.getInputStream(opfEntry).use { stream ->
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)

        var inMetadata = false
        var currentTag = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name ?: ""
                    currentTag = tag
                    when {
                        tag == "metadata" -> inMetadata = true
                        tag == "meta" && inMetadata -> {
                            if (getXmlAttr(parser, "name")?.equals("cover", ignoreCase = true) == true) {
                                coverMetaId = getXmlAttr(parser, "content")
                            }
                        }
                        tag == "item" -> {
                            val id = getXmlAttr(parser, "id") ?: ""
                            val href = getXmlAttr(parser, "href") ?: ""
                            val mediaType = getXmlAttr(parser, "media-type") ?: ""
                            val properties = getXmlAttr(parser, "properties") ?: ""
                            if (id.isNotEmpty() && href.isNotEmpty()) {
                                manifestById[id] = EpubManifestItem(href, mediaType, properties)
                            }
                        }
                        tag == "itemref" -> {
                            val idref = getXmlAttr(parser, "idref")
                            if (!idref.isNullOrBlank()) spineIds.add(idref)
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text ?: ""
                    if (inMetadata) {
                        when {
                            currentTag == "title" -> title += text
                            currentTag == "creator" -> authors.add(text)
                            currentTag == "language" -> {
                                val clean = text.trim().lowercase()
                                if (clean.length >= 2) language = clean.take(2)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "metadata") inMetadata = false
                    currentTag = ""
                }
            }
            event = parser.next()
        }
    }

    // Ищем обложку (из <meta name="cover"> или properties="cover-image")
    val coverItem = (coverMetaId?.let { manifestById[it] })
        ?: manifestById.values.firstOrNull { it.properties.contains("cover-image", ignoreCase = true) }

    var coverImage: BookImage? = null
    var coverZipPath: String? = null
    if (coverItem != null && !coverItem.mediaType.contains("svg", ignoreCase = true) &&
        !coverItem.href.endsWith(".svg", ignoreCase = true)
    ) {
        val resolvedCover = resolveZipPath(opfDir, coverItem.href)
        val entry = findZipEntry(zip, resolvedCover)
        if (entry != null) {
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            if (bytes.isNotEmpty()) {
                val ext = extensionFromMimeOrPath(coverItem.mediaType, entry.name)
                val coverFileName = "cover.$ext"
                coverImage = BookImage(coverFileName, bytes)
                coverZipPath = entry.name
            }
        }
    }

    // Если spine пустой — собираем все HTML-файлы из manifest
    val chapterPaths = if (spineIds.isNotEmpty()) {
        spineIds.mapNotNull { id ->
            manifestById[id]?.let { resolveZipPath(opfDir, it.href) }
        }
    } else {
        zip.entries().asSequence()
            .map { it.name }
            .filter { it.endsWith(".xhtml", true) || it.endsWith(".html", true) || it.endsWith(".htm", true) }
            .sorted()
            .toList()
    }

    val paragraphs = mutableListOf<String>()
    val chapters = mutableListOf<Chapter>()
    val imagesMap = linkedMapOf<String, ByteArray>()
    var imageCounter = 1
    var coverAlreadyRendered = false

    val dataUriRegex = Regex("^data:(image/[a-zA-Z0-9.+-]+);base64,(.+)$", RegexOption.IGNORE_CASE)

    for ((index, chPath) in chapterPaths.withIndex()) {
        val entry = findZipEntry(zip, chPath) ?: continue
        val html = zip.getInputStream(entry).use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        }

        val chapterTitle = extractHtmlChapterTitle(html)
        if (!chapterTitle.isNullOrBlank()) {
            chapters.add(Chapter(title = chapterTitle, paragraphIndex = paragraphs.size))
        } else if (chapterPaths.size > 1) {
            val cleanFallback = chPath.substringAfterLast('/').substringBeforeLast('.')
            if (cleanFallback.isNotBlank() && !cleanFallback.equals("cover", ignoreCase = true)) {
                chapters.add(Chapter(title = "Глава ${index + 1}", paragraphIndex = paragraphs.size))
            }
        }

        val chapterDir = entry.name.substringBeforeLast('/', "")
        val blocks = extractHtmlBlocks(html)

        for (block in blocks) {
            if (block.startsWith("[[IMG_SRC:") && block.endsWith("]]")) {
                val rawSrc = block.removePrefix("[[IMG_SRC:").removeSuffix("]]").trim()
                if (rawSrc.isEmpty()) continue

                val dataMatch = dataUriRegex.matchEntire(rawSrc)
                if (dataMatch != null) {
                    val mime = dataMatch.groupValues[1]
                    if (mime.contains("svg", ignoreCase = true)) continue
                    val ext = extensionFromMimeOrPath(mime, "")
                    try {
                        val bytes = Base64.decode(dataMatch.groupValues[2], Base64.DEFAULT)
                        if (bytes.isNotEmpty()) {
                            val fileNameImg = "img_${imageCounter++}.$ext"
                            imagesMap[fileNameImg] = bytes
                            paragraphs.add("[[IMG:$fileNameImg]]")
                        }
                    } catch (_: Exception) {
                    }
                    continue
                }

                val resolvedImgPath = resolveZipPath(chapterDir, rawSrc)
                val imgEntry = findZipEntry(zip, resolvedImgPath) ?: continue
                if (imgEntry.name.endsWith(".svg", ignoreCase = true)) continue

                val bytes = zip.getInputStream(imgEntry).use { it.readBytes() }
                if (bytes.isEmpty()) continue

                val ext = extensionFromMimeOrPath("", imgEntry.name)
                val fileNameImg = "img_${imageCounter++}.$ext"
                imagesMap[fileNameImg] = bytes
                paragraphs.add("[[IMG:$fileNameImg]]")

                if (coverZipPath != null && imgEntry.name.equals(coverZipPath, ignoreCase = true)) {
                    coverAlreadyRendered = true
                }
            } else {
                paragraphs.add(block)
            }
        }
    }

    // Если обложка была в манифесте, но не встретилась в главах — ставим её первой
    if (coverImage != null && !coverAlreadyRendered) {
        imagesMap[coverImage.fileName] = coverImage.bytes
        paragraphs.add(0, "[[IMG:${coverImage.fileName}]]")
        for (i in chapters.indices) {
            chapters[i] = chapters[i].copy(paragraphIndex = chapters[i].paragraphIndex + 1)
        }
    }

    val cleanTitle = title.trim().ifBlank { fallbackTitle("", fileName) }
    val cleanAuthor = authors.map { it.trim() }.filter { it.isNotEmpty() }
        .joinToString(", ")
        .ifBlank { "Неизвестный автор" }

    return Book(
        title = cleanTitle,
        author = cleanAuthor,
        language = language,
        totalParagraphs = paragraphs.size,
        paragraphs = paragraphs,
        chapters = chapters,
        images = imagesMap.map { BookImage(it.key, it.value) }
    )
}

private fun extractHtmlChapterTitle(html: String): String? {
    val tagPatterns = listOf(
        Regex("<h1\\b[^>]*>([\\s\\S]*?)</h1>", RegexOption.IGNORE_CASE),
        Regex("<h2\\b[^>]*>([\\s\\S]*?)</h2>", RegexOption.IGNORE_CASE),
        Regex("<h3\\b[^>]*>([\\s\\S]*?)</h3>", RegexOption.IGNORE_CASE),
        Regex("<title\\b[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
    )
    for (regex in tagPatterns) {
        val match = regex.find(html) ?: continue
        val cleaned = decodeHtmlEntities(match.groupValues[1].replace(Regex("<[^>]+>"), " "))
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isNotEmpty() && cleaned.length <= 120) {
            return cleaned
        }
    }
    return null
}

private fun extractHtmlBlocks(html: String): List<String> {
    // 1. Убираем <head>...</head> и <script>/<style>
    var body = html
        .replace(Regex("<head\\b[^>]*>[\\s\\S]*?</head>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<style\\b[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<script\\b[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")

    // 2. Достаём картинки из <svg><image xlink:href="..."/></svg> (часто так делают обложки в EPUB3)
    val svgRegex = Regex("<svg\\b[^>]*>([\\s\\S]*?)</svg>", RegexOption.IGNORE_CASE)
    val svgImageHrefRegex = Regex("(?:xlink:)?href\\s*=\\s*(?:[\"']([^\"']+)[\"']|([^\\s/>]+))", RegexOption.IGNORE_CASE)
    body = svgRegex.replace(body) { match ->
        val inner = match.groupValues[1]
        val imgMatch = svgImageHrefRegex.find(inner)
        if (imgMatch != null) {
            val src = imgMatch.groupValues[1].ifEmpty { imgMatch.groupValues[2] }
            "\n[[IMG_SRC:$src]]\n"
        } else {
            " "
        }
    }

    // 3. Достаём обычные теги <img> и <image>
    val imgTagRegex = Regex("<(?:img|image)\\b[^>]*>", RegexOption.IGNORE_CASE)
    val srcOrHrefRegex = Regex("(?:src|(?:xlink:)?href)\\s*=\\s*(?:[\"']([^\"']+)[\"']|([^\\s/>]+))", RegexOption.IGNORE_CASE)
    body = imgTagRegex.replace(body) { match ->
        val imgTag = match.value
        val srcMatch = srcOrHrefRegex.find(imgTag)
        if (srcMatch != null) {
            val src = srcMatch.groupValues[1].ifEmpty { srcMatch.groupValues[2] }
            "\n[[IMG_SRC:$src]]\n"
        } else {
            " "
        }
    }

    // 4. Разбиваем по блочным HTML-тегам и переносам строк
    val blockSplitRegex = Regex(
        "(?:</?(?:p|div|h[1-6]|li|blockquote|tr|section|article|figcaption|figure|hr)|<br)\\b[^>]*>|\\n",
        RegexOption.IGNORE_CASE
    )

    return body.split(blockSplitRegex)
        .map { raw ->
            val trimmed = raw.trim()
            if (trimmed.startsWith("[[IMG_SRC:") && trimmed.endsWith("]]")) {
                trimmed
            } else {
                val noTags = trimmed.replace(Regex("<[^>]+>"), " ")
                decodeHtmlEntities(noTags)
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }
        }
        .filter { it.isNotEmpty() }
}

private fun decodeHtmlEntities(text: String): String {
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

    // Декодируем числовые сущности &#8212; и &#x2014;
    val numericRegex = Regex("&#(x?[0-9a-fA-F]+);")
    result = numericRegex.replace(result) { match ->
        val codeStr = match.groupValues[1]
        try {
            val code = if (codeStr.startsWith("x", ignoreCase = true)) {
                codeStr.substring(1).toInt(16)
            } else {
                codeStr.toInt(10)
            }
            String(Character.toChars(code))
        } catch (_: Exception) {
            match.value
        }
    }
    return result
}

// ==================== DOCX ====================

private fun parseDocx(zip: ZipFile, fileName: String): Book {
    val docEntry = zip.getEntry("word/document.xml")
        ?: throw IllegalStateException("Некорректный DOCX: отсутствует word/document.xml")

    val paragraphs = mutableListOf<String>()

    zip.getInputStream(docEntry).use { stream ->
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, null)

        var inParagraph = false
        val currentPara = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name ?: ""
                    if (tag == "w:p" || tag == "p") {
                        inParagraph = true
                        currentPara.clear()
                    } else if (inParagraph && (tag == "w:tab" || tag == "tab")) {
                        currentPara.append(' ')
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inParagraph) {
                        currentPara.append(parser.text ?: "")
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name ?: ""
                    if (tag == "w:p" || tag == "p") {
                        val text = currentPara.toString()
                            .replace(Regex("\\s+"), " ")
                            .trim()
                        if (text.isNotEmpty()) {
                            paragraphs.add(text)
                        }
                        inParagraph = false
                        currentPara.clear()
                    }
                }
            }
            event = parser.next()
        }
    }

    return Book(
        title = fallbackTitle("", fileName),
        author = "DOCX документ",
        language = "en",
        totalParagraphs = paragraphs.size,
        paragraphs = paragraphs
    )
}

// ==================== TXT ====================

private fun parseTxt(file: File, fileName: String): Book {
    val rawText = file.readText(Charsets.UTF_8)
    val byBlankLine = rawText.split(Regex("\\r?\\n\\s*\\r?\\n"))
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotEmpty() }

    val paragraphs = if (byBlankLine.size >= 3) {
        byBlankLine
    } else {
        rawText.lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
    }

    return Book(
        title = fallbackTitle("", fileName),
        author = "Текстовый файл",
        language = "en",
        totalParagraphs = paragraphs.size,
        paragraphs = paragraphs
    )
}

// ==================== ВСПОМОГАТЕЛЬНЫЕ ФУНКЦИИ ====================

private fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private fun resolveDisplayName(context: Context, uri: Uri): String {
    var name = "book"
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && cursor.moveToFirst()) {
            name = cursor.getString(idx) ?: "book"
        }
    }
    return name
}

private fun isZipFile(file: File): Boolean {
    return try {
        FileInputStream(file).use { input ->
            val header = ByteArray(4)
            val read = input.read(header)
            read >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
        }
    } catch (_: Exception) {
        false
    }
}

private fun looksLikeFb2(file: File): Boolean {
    return try {
        FileInputStream(file).use { input ->
            val buffer = ByteArray(512)
            val read = input.read(buffer)
            if (read <= 0) return false
            val head = String(buffer, 0, read, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
            head.startsWith("<?xml") || head.startsWith("<FictionBook")
        }
    } catch (_: Exception) {
        false
    }
}

private fun fallbackTitle(parsedTitle: String, fileName: String): String {
    if (parsedTitle.isNotBlank() &&
        !parsedTitle.equals("Без названия", ignoreCase = true) &&
        !parsedTitle.equals("book", ignoreCase = true)
    ) {
        return parsedTitle
    }
    return fileName
        .replace(Regex("\\.(fb2|epub|docx|doc|txt|zip)+$", RegexOption.IGNORE_CASE), "")
        .replace('_', ' ')
        .trim()
        .ifBlank { "Без названия" }
}

private fun getXmlAttr(parser: XmlPullParser, targetName: String): String? {
    for (i in 0 until parser.attributeCount) {
        val attrName = parser.getAttributeName(i) ?: continue
        if (attrName == targetName || attrName.endsWith(":$targetName")) {
            return parser.getAttributeValue(i)
        }
    }
    return null
}

private fun resolveZipPath(baseDir: String, relativePath: String): String {
    val cleanRel = try {
        URLDecoder.decode(relativePath.trim(), "UTF-8")
    } catch (_: Exception) {
        relativePath.trim()
    }.substringBefore('#').substringBefore('?')

    val normalizedBase = if (baseDir.isEmpty() || baseDir.endsWith("/")) baseDir else "$baseDir/"
    val combined = if (cleanRel.startsWith("/")) cleanRel.removePrefix("/") else normalizedBase + cleanRel

    val stack = mutableListOf<String>()
    for (part in combined.split('/')) {
        when {
            part.isEmpty() || part == "." -> continue
            part == ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
            else -> stack.add(part)
        }
    }
    return stack.joinToString("/")
}

private fun findZipEntry(zip: ZipFile, targetPath: String): java.util.zip.ZipEntry? {
    val cleanTarget = targetPath.removePrefix("/")
    zip.getEntry(cleanTarget)?.let { return it }

    val decoded = try {
        URLDecoder.decode(cleanTarget, "UTF-8")
    } catch (_: Exception) {
        cleanTarget
    }
    zip.getEntry(decoded)?.let { return it }

    // Поиск без учёта регистра
    val entries = zip.entries().asSequence().toList()
    entries.firstOrNull { it.name.equals(cleanTarget, ignoreCase = true) }?.let { return it }
    entries.firstOrNull { it.name.equals(decoded, ignoreCase = true) }?.let { return it }

    // Запасной поиск по имени файла
    val targetBase = decoded.substringAfterLast('/')
    if (targetBase.isNotEmpty()) {
        entries.firstOrNull { entry ->
            !entry.isDirectory && entry.name.substringAfterLast('/').equals(targetBase, ignoreCase = true)
        }?.let { return it }
    }

    return null
}

private fun extensionFromMimeOrPath(mimeType: String, path: String): String {
    val lowerPath = path.lowercase()
    when {
        lowerPath.endsWith(".png") -> return "png"
        lowerPath.endsWith(".webp") -> return "webp"
        lowerPath.endsWith(".gif") -> return "gif"
        lowerPath.endsWith(".bmp") -> return "bmp"
        lowerPath.endsWith(".jpg") || lowerPath.endsWith(".jpeg") -> return "jpg"
    }
    return when {
        mimeType.contains("png", ignoreCase = true) -> "png"
        mimeType.contains("webp", ignoreCase = true) -> "webp"
        mimeType.contains("gif", ignoreCase = true) -> "gif"
        mimeType.contains("bmp", ignoreCase = true) -> "bmp"
        else -> "jpg"
    }
}