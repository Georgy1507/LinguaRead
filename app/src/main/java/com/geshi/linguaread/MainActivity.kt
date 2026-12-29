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
import com.geshi.linguaread.ui.VocabularyScreen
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

    var books by remember { mutableStateOf(storage.getAllBooks()) }
    var savedWords by remember { mutableStateOf(storage.getAllSavedWords()) }
    var selectedBook by remember { mutableStateOf<Book?>(null) }
    var showVocabulary by remember { mutableStateOf(false) }

    val currentBook = selectedBook
    when {
        showVocabulary -> {
            VocabularyScreen(
                words = savedWords,
                onBackClick = { showVocabulary = false },
                onDeleteWord = { wordId ->
                    storage.deleteWord(wordId)
                    savedWords = storage.getAllSavedWords()
                }
            )
        }

        currentBook == null -> {
            LibraryScreen(
                books = books,
                onBookClick = { clickedBook ->
                    val loadedBook = clickedBook.copy(
                        paragraphs = storage.loadParagraphs(clickedBook.id)
                    )
                    selectedBook = loadedBook
                },
                onBookLoaded = { newBook ->
                    storage.saveBook(newBook)
                    books = storage.getAllBooks()
                    selectedBook = newBook
                },
                onOpenVocabulary = {
                    showVocabulary = true
                }
            )
        }

        else -> {
            ReaderScreen(
                book = currentBook,
                onBackClick = {
                    books = storage.getAllBooks()
                    selectedBook = null
                },
                onSaveProgress = { currentParagraph ->
                    storage.updateProgress(currentBook.id, currentParagraph)
                    books = storage.getAllBooks()
                },
                isWordSaved = { text ->
                    storage.isWordSaved(text, currentBook.title)
                },
                onToggleSaveWord = { text, translatedText ->
                    if (storage.isWordSaved(text, currentBook.title)) {
                        storage.deleteWordByText(text, currentBook.title)
                        savedWords = storage.getAllSavedWords()
                        false
                    } else {
                        storage.saveWord(text, translatedText, currentBook.title)
                        savedWords = storage.getAllSavedWords()
                        true
                    }
                }
            )
        }
    }
}