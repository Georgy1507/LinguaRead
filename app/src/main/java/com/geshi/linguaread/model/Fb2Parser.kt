package com.geshi.linguaread.model

import android.util.Base64
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

object Fb2Parser {

    fun parseFb2(inputStream: InputStream): Book {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(inputStream, null)

        var bookTitle = ""
        val authorParts = mutableListOf<String>()
        var language = "en"

        val paragraphs = mutableListOf<String>()
        val chapters = mutableListOf<Chapter>()
        val imagesMap = linkedMapOf<String, ByteArray>()

        var currentTag = ""
        var inBody = false
        var inCoverpage = false
        var sectionDepth = 0
        var inChapterTitle = false
        val chapterTitleParts = mutableListOf<String>()

        var inParagraph = false
        val currentParagraph = StringBuilder()

        var inBinary = false
        var currentBinaryId: String? = null
        var currentBinaryContentType = ""
        val binaryBuffer = StringBuilder()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val name = parser.name ?: ""
                    currentTag = name

                    when (name) {
                        "body" -> inBody = true
                        "coverpage" -> inCoverpage = true
                        "section" -> if (inBody) sectionDepth++
                        "title" -> {
                            if (inBody && sectionDepth > 0 && !inChapterTitle) {
                                inChapterTitle = true
                                chapterTitleParts.clear()
                            }
                        }
                        "p" -> {
                            if (inBody && !inBinary) {
                                inParagraph = true
                                currentParagraph.clear()
                            }
                        }
                        "image" -> {
                            if (!inBinary && (inCoverpage || inBody) && !inChapterTitle) {
                                val href = getImageHref(parser)
                                if (!href.isNullOrBlank()) {
                                    val cleanName = sanitizeFileName(href.removePrefix("#"))
                                    if (cleanName.isNotEmpty()) {
                                        if (inParagraph && currentParagraph.isNotBlank()) {
                                            paragraphs.add(currentParagraph.toString().trim())
                                            currentParagraph.clear()
                                        }
                                        paragraphs.add("[[IMG:$cleanName]]")
                                    }
                                }
                            }
                        }
                        "binary" -> {
                            inBinary = true
                            currentBinaryId = getAttribute(parser, "id")
                            currentBinaryContentType = getAttribute(parser, "content-type") ?: ""
                            binaryBuffer.clear()
                        }
                    }
                }

                XmlPullParser.TEXT -> {
                    val text = parser.text ?: ""
                    when {
                        inBinary -> binaryBuffer.append(text)
                        inChapterTitle && currentTag == "p" -> chapterTitleParts.add(text)
                        inBody && inParagraph -> currentParagraph.append(text)
                        !inBody && currentTag == "book-title" -> bookTitle += text
                        !inBody && currentTag == "first-name" -> authorParts.add(text)
                        !inBody && currentTag == "middle-name" -> authorParts.add(text)
                        !inBody && currentTag == "last-name" -> authorParts.add(text)
                        !inBody && currentTag == "nickname" && authorParts.isEmpty() -> authorParts.add(text)
                        !inBody && currentTag == "lang" -> {
                            val cleanLang = text.trim().lowercase()
                            if (cleanLang.length >= 2) {
                                language = cleanLang.take(2)
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val name = parser.name ?: ""
                    when (name) {
                        "body" -> inBody = false
                        "coverpage" -> inCoverpage = false
                        "section" -> if (inBody && sectionDepth > 0) sectionDepth--
                        "title" -> {
                            if (inChapterTitle) {
                                val title = chapterTitleParts
                                    .joinToString(" ") { it.trim() }
                                    .replace(Regex("\\s+"), " ")
                                    .trim()
                                if (title.isNotEmpty()) {
                                    chapters.add(Chapter(title = title, paragraphIndex = paragraphs.size))
                                }
                                inChapterTitle = false
                                chapterTitleParts.clear()
                            }
                        }
                        "p" -> {
                            if (inBody && inParagraph) {
                                if (inChapterTitle) {
                                    val piece = currentParagraph.toString()
                                        .replace(Regex("\\s+"), " ")
                                        .trim()
                                    if (piece.isNotEmpty()) chapterTitleParts.add(piece)
                                } else {
                                    val text = currentParagraph.toString()
                                        .replace(Regex("\\s+"), " ")
                                        .trim()
                                    if (text.isNotEmpty()) {
                                        paragraphs.add(text)
                                    }
                                }
                                inParagraph = false
                                currentParagraph.clear()
                            }
                        }
                        "binary" -> {
                            if (inBinary) {
                                val rawId = currentBinaryId
                                if (!rawId.isNullOrBlank() && !isVectorImage(rawId, currentBinaryContentType)) {
                                    val fileName = ensureImageExtension(
                                        sanitizeFileName(rawId),
                                        currentBinaryContentType
                                    )
                                    try {
                                        val decoded = Base64.decode(
                                            binaryBuffer.toString(),
                                            Base64.DEFAULT
                                        )
                                        if (decoded.isNotEmpty()) {
                                            imagesMap[fileName] = decoded
                                        }
                                    } catch (_: Exception) {
                                    }
                                }
                                inBinary = false
                                currentBinaryId = null
                                currentBinaryContentType = ""
                                binaryBuffer.clear()
                            }
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }

        val author = authorParts
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifBlank { "Неизвестный автор" }

        return Book(
            title = bookTitle.trim().ifBlank { "Без названия" },
            author = author,
            language = language,
            totalParagraphs = paragraphs.size,
            paragraphs = paragraphs,
            chapters = chapters,
            images = imagesMap.map { BookImage(it.key, it.value) }
        )
    }

    private fun getAttribute(parser: XmlPullParser, targetName: String): String? {
        for (i in 0 until parser.attributeCount) {
            val attrName = parser.getAttributeName(i) ?: continue
            if (attrName == targetName || attrName.endsWith(":$targetName")) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun getImageHref(parser: XmlPullParser): String? {
        return getAttribute(parser, "href")
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.trim()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }

    private fun isVectorImage(name: String, contentType: String): Boolean {
        val lowerName = name.lowercase()
        val lowerType = contentType.lowercase()
        return lowerName.endsWith(".svg") || lowerType.contains("svg")
    }

    private fun ensureImageExtension(fileName: String, contentType: String): String {
        val lower = fileName.lowercase()
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".png") || lower.endsWith(".webp") ||
            lower.endsWith(".gif") || lower.endsWith(".bmp")
        ) {
            return fileName
        }
        val ext = when {
            contentType.contains("png", ignoreCase = true) -> "png"
            contentType.contains("webp", ignoreCase = true) -> "webp"
            contentType.contains("gif", ignoreCase = true) -> "gif"
            else -> "jpg"
        }
        return "$fileName.$ext"
    }
}