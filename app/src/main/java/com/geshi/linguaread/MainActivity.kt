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
import androidx.compose.ui.platform.LocalContext
import com.geshi.linguaread.data.BookStorage
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.ui.LibraryScreen
import com.geshi.linguaread.ui.ReaderScreen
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
    val context = LocalContext.current
    val storage = remember { BookStorage(context.applicationContext) }

    // При запуске сразу загружаем все сохранённые книги из базы данных SQLite
    var books by remember { mutableStateOf(storage.getAllBooks()) }
    var selectedBook by remember { mutableStateOf<Book?>(null) }

    val currentBook = selectedBook
    if (currentBook == null) {
        LibraryScreen(
            books = books,
            onBookClick = { clickedBook ->
                // Подгружаем текст абзацев книги с диска и открываем Читалку
                val loadedBook = clickedBook.copy(
                    paragraphs = storage.loadParagraphs(clickedBook.id)
                )
                selectedBook = loadedBook
            },
            onBookLoaded = { newBook ->
                // Сохраняем новую книгу в базу и на диск
                storage.saveBook(newBook)
                books = storage.getAllBooks()
                selectedBook = newBook
            }
        )
    } else {
        ReaderScreen(
            book = currentBook,
            onBackClick = {
                books = storage.getAllBooks() // обновим проценты на карточках!
                selectedBook = null
            },
            onSaveProgress = { currentParagraph ->
                storage.updateProgress(currentBook.id, currentParagraph)
                books = storage.getAllBooks()
            }
        )
    }
}