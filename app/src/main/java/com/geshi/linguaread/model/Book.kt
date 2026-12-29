package com.geshi.linguaread.model

data class Book(
    val id: String,
    val title: String,
    val author: String,
    val language: String,
    val currentParagraph: Int = 0,      // на каком абзаце остановился читатель
    val totalParagraphs: Int = 0,       // всего абзацев в книге
    val paragraphs: List<String> = emptyList()
) {
    // Вычисляем настоящий процент прочтения (0..100)
    val progressPercent: Int
        get() = if (totalParagraphs > 0) {
            ((currentParagraph * 100) / totalParagraphs).coerceIn(0, 100)
        } else {
            0
        }

    // Вспомогательный конструктор, чтобы превью в BookCard.kt продолжало работать
    constructor(
        id: String,
        title: String,
        author: String,
        language: String,
        progressPercent: Int
    ) : this(
        id = id,
        title = title,
        author = author,
        language = language,
        currentParagraph = progressPercent,
        totalParagraphs = 100
    )
}