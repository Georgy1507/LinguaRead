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
    // Список книг: сначала демо-книги, а твои настоящие .fb2 будут добавляться сверху
    var books by remember { mutableStateOf(sampleBooks) }
    var selectedBook by remember { mutableStateOf<Book?>(null) }

    val currentBook = selectedBook
    if (currentBook == null) {
        LibraryScreen(
            books = books,
            onBookClick = { clickedBook ->
                selectedBook = clickedBook
            },
            onBookLoaded = { newBook ->
                books = listOf(newBook) + books // клаём загруженную книгу в начало списка
                selectedBook = newBook          // и сразу открываем её в Читалке!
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