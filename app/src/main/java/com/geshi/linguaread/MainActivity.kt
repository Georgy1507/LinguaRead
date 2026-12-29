package com.geshi.linguaread

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.geshi.linguaread.data.BookStorage
import com.geshi.linguaread.data.ReaderSettings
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
            LinguaReadApp()
        }
    }
}

@Composable
fun LinguaReadApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val bookStorage = remember { BookStorage(context) }
    val settingsStorage = remember { ReaderSettings(context) }

    var books by remember { mutableStateOf(bookStorage.getAllBooks()) }
    var savedWords by remember { mutableStateOf(bookStorage.getAllSavedWords()) }
    var selectedBook by remember { mutableStateOf<Book?>(null) }
    var showVocabulary by remember { mutableStateOf(false) }
    var readerSettings by remember { mutableStateOf(settingsStorage.load()) }

    val useDarkTheme = if (readerSettings.themeMode.isSystem) {
        isSystemInDarkTheme()
    } else {
        readerSettings.themeMode.isDark
    }

    LinguaReadTheme(darkTheme = useDarkTheme) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            val currentBook = selectedBook
            when {
                currentBook != null -> {
                    ReaderScreen(
                        book = currentBook,
                        imagesDir = bookStorage.getBookImagesDir(currentBook.id),
                        settings = readerSettings,
                        onSettingsChange = { newSettings ->
                            readerSettings = newSettings
                            settingsStorage.save(newSettings)
                        },
                        onBackClick = {
                            selectedBook = null
                        },
                        onSaveProgress = { currentPara ->
                            bookStorage.updateProgress(currentBook.id, currentPara)
                            books = books.map { b ->
                                if (b.id == currentBook.id) {
                                    b.copy(currentParagraph = currentPara)
                                } else {
                                    b
                                }
                            }
                        },
                        isWordSaved = { text ->
                            bookStorage.isWordSaved(text)
                        },
                        onToggleSaveWord = { text, translation ->
                            if (bookStorage.isWordSaved(text)) {
                                bookStorage.deleteWordByText(text)
                                savedWords = bookStorage.getAllSavedWords()
                                false
                            } else {
                                bookStorage.saveWord(
                                    text = text,
                                    translation = translation,
                                    bookTitle = currentBook.title
                                )
                                savedWords = bookStorage.getAllSavedWords()
                                true
                            }
                        }
                    )
                }

                showVocabulary -> {
                    VocabularyScreen(
                        words = savedWords,
                        onBackClick = { showVocabulary = false },
                        onDeleteWord = { wordId ->
                            bookStorage.deleteWord(wordId)
                            savedWords = bookStorage.getAllSavedWords()
                        }
                    )
                }

                else -> {
                    LibraryScreen(
                        books = books,
                        onBookClick = { clickedBook ->
                            val paragraphs = bookStorage.loadParagraphs(clickedBook.id)
                            val chapters = bookStorage.loadChapters(clickedBook.id)
                            selectedBook = clickedBook.copy(
                                paragraphs = paragraphs,
                                chapters = chapters
                            )
                        },
                        onBookLoaded = { importedBook ->
                            val bookId = if (importedBook.id > 0L) {
                                importedBook.id
                            } else {
                                bookStorage.saveBook(importedBook)
                            }

                            if (bookId <= 0L) {
                                Toast.makeText(
                                    context,
                                    "Не удалось сохранить книгу",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                books = bookStorage.getAllBooks()
                                val paragraphs = bookStorage.loadParagraphs(bookId)
                                val chapters = bookStorage.loadChapters(bookId)
                                selectedBook = importedBook.copy(
                                    id = bookId,
                                    paragraphs = paragraphs,
                                    chapters = chapters
                                )
                            }
                        },
                        onOpenVocabulary = {
                            savedWords = bookStorage.getAllSavedWords()
                            showVocabulary = true
                        }
                    )
                }
            }
        }
    }
}