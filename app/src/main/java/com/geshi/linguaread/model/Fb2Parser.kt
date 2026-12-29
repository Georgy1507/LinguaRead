package com.geshi.linguaread.model

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.util.UUID

// Читает .fb2 файл (XML) и собирает из него объект Book с названием, автором и списком абзацев
fun parseFb2(inputStream: InputStream): Book {
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    parser.setInput(inputStream, null) // null = кодировку (UTF-8, Windows-1251 и т.д.) определит сам

    // Флажки-закладки: внутри какого тега мы сейчас находимся
    var inDescription = false
    var inTitleInfo = false
    var inBody = false
    var inBinary = false
    var inBookTitle = false
    var inFirstName = false
    var inLastName = false
    var inLang = false
    var inParagraph = false

    val titleBuilder = StringBuilder()
    val firstNameBuilder = StringBuilder()
    val lastNameBuilder = StringBuilder()
    val langBuilder = StringBuilder()
    val currentParagraph = StringBuilder()
    val paragraphs = mutableListOf<String>()

    // Идём по файлу тег за тегом до самого конца
    var eventType = parser.eventType
    while (eventType != XmlPullParser.END_DOCUMENT) {
        when (eventType) {
            // Открылся тег, например <p> или <book-title>
            XmlPullParser.START_TAG -> {
                when (parser.name) {
                    "binary" -> inBinary = true // картинки пропускаем
                    "description" -> inDescription = true
                    "title-info" -> inTitleInfo = true
                    "body" -> inBody = true
                    "book-title" -> if (inTitleInfo) inBookTitle = true
                    "first-name" -> if (inTitleInfo) inFirstName = true
                    "last-name" -> if (inTitleInfo) inLastName = true
                    "lang" -> if (inTitleInfo) inLang = true
                    "p" -> if (inBody && !inBinary) {
                        inParagraph = true
                        currentParagraph.clear() // начинаем собирать новый абзац с нуля
                    }
                }
            }

            // Текст внутри открытого тега
            XmlPullParser.TEXT -> {
                if (!inBinary) {
                    when {
                        inBookTitle -> titleBuilder.append(parser.text)
                        inFirstName -> firstNameBuilder.append(parser.text)
                        inLastName -> lastNameBuilder.append(parser.text)
                        inLang -> langBuilder.append(parser.text)
                        inParagraph -> currentParagraph.append(parser.text)
                    }
                }
            }

            // Закрылся тег, например </p>
            XmlPullParser.END_TAG -> {
                when (parser.name) {
                    "binary" -> inBinary = false
                    "description" -> inDescription = false
                    "title-info" -> inTitleInfo = false
                    "body" -> inBody = false
                    "book-title" -> inBookTitle = false
                    "first-name" -> inFirstName = false
                    "last-name" -> inLastName = false
                    "lang" -> inLang = false
                    "p" -> if (inParagraph) {
                        inParagraph = false
                        val text = currentParagraph.toString().trim()
                        if (text.isNotEmpty()) {
                            paragraphs.add(text) // сохраняем готовый абзац в список
                        }
                    }
                }
            }
        }
        eventType = parser.next() // переходим к следующему кусочку XML
    }

    val title = titleBuilder.toString().trim().ifEmpty { "Без названия" }
    val firstName = firstNameBuilder.toString().trim()
    val lastName = lastNameBuilder.toString().trim()
    val author = listOf(firstName, lastName)
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .ifEmpty { "Неизвестный автор" }
    val language = langBuilder.toString().trim().uppercase().ifEmpty { "??" }

    if (paragraphs.isEmpty()) {
        throw IllegalArgumentException("В файле не найден текст книги")
    }

    return Book(
        id = UUID.randomUUID().toString(),
        title = title,
        author = author,
        language = language,
        currentParagraph = 0,
        totalParagraphs = paragraphs.size,
        paragraphs = paragraphs
    )
}