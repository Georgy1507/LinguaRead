package com.geshi.linguaread.model

// data class — это удобный способ в Kotlin хранить данные (название, автор и т.д.)
data class Book(
    val id: String,
    val title: String,
    val author: String,
    val language: String,        // например "EN" или "DE"
    val progressPercent: Int     // от 0 до 100
)