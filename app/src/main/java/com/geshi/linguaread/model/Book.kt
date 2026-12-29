package com.geshi.linguaread.model

data class Book(
    val id: String,
    val title: String,
    val author: String,
    val language: String,
    val progressPercent: Int,
    val paragraphs: List<String> = emptyList() // список абзацев настоящей книги (у демо-книг пока пустой)
)