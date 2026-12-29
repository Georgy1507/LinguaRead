package com.geshi.linguaread.model

data class SavedWord(
    val id: Long = 0L,
    val text: String,         // само слово или выделенная фраза
    val translation: String,  // перевод
    val bookTitle: String     // из какой книги выписано
)