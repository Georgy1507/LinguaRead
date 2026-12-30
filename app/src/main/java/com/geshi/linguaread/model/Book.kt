package com.geshi.linguaread.model

class BookImage(
    val fileName: String,
    val bytes: ByteArray
)

data class Book(
    val id: Long = 0L,
    val title: String,
    val author: String,
    val language: String = "en",
    val currentParagraph: Int = 0,
    val totalParagraphs: Int = 0,
    val paragraphs: List<String> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val images: List<BookImage> = emptyList(),
    // SHA-256 содержимого файла, из которого книга импортирована.
    // Нужен, чтобы один и тот же файл не добавлялся в библиотеку дважды.
    val sourceHash: String = "",
    // Когда книгу последний раз открывали (миллисекунды, 0 — ни разу).
    // По этому полю строится список «Читаю сейчас».
    val lastOpenedAt: Long = 0L
) {
    val progressPercent: Int
        get() = if (totalParagraphs <= 0) {
            0
        } else {
            ((currentParagraph.toFloat() / totalParagraphs.toFloat()) * 100f)
                .toInt()
                .coerceIn(0, 100)
        }

    constructor(
        id: Long = 0L,
        title: String,
        author: String,
        language: String = "en",
        progressPercent: Int
    ) : this(
        id = id,
        title = title,
        author = author,
        language = language,
        currentParagraph = 0,
        totalParagraphs = progressPercent
    )
}