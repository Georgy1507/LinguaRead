package com.geshi.linguaread

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.ui.LibraryScreen
import com.geshi.linguaread.ui.ReaderScreen
import com.geshi.linguaread.ui.sampleBooks
import com.geshi.linguaread.ui.theme.LinguaReadTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LinguaReadTheme {
                LinguaReadApp()
            }
        }
    }
}

@Composable
fun LinguaReadApp() {
    // remember { mutableStateOf(...) } — это «память» приложения.
    // Пока selectedBook == null — показываем Библиотеку.
    // Как только пользователь нажал на книгу — записываем её сюда, и экран сам переключается на Читалку!
    var selectedBook by remember { mutableStateOf<Book?>(null) }

    val currentBook = selectedBook
    if (currentBook == null) {
        LibraryScreen(
            books = sampleBooks,
            onBookClick = { clickedBook ->
                selectedBook = clickedBook
            }
        )
    } else {
        ReaderScreen(
            book = currentBook,
            onBackClick = {
                selectedBook = null
            }
        )
    }
}