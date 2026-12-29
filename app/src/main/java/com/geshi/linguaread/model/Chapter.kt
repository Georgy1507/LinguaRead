package com.geshi.linguaread.model

data class Chapter(
    val title: String,          // название главы (например "Chapter 1")
    val paragraphIndex: Int     // номер абзаца в книге, с которого начинается глава
)