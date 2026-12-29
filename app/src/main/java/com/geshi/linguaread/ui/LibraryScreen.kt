package com.geshi.linguaread.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.geshi.linguaread.data.importBook
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.ui.theme.LinguaReadTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    books: List<Book>,
    onBookClick: (Book) -> Unit,
    onBookLoaded: (Book) -> Unit,
    onOpenVocabulary: () -> Unit,
    onDeleteBook: (Book) -> Unit
) {
    val context = LocalContext.current

    // Книга, которую пользователь собрался удалить (null — диалог закрыт)
    var bookPendingDelete by remember { mutableStateOf<Book?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val newBook = importBook(context, uri)
                onBookLoaded(newBook)
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    e.message ?: "Не удалось открыть файл",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "LinguaRead") },
                actions = {
                    TextButton(onClick = onOpenVocabulary) {
                        Text(text = "Словарь")
                    }
                    TextButton(onClick = { filePickerLauncher.launch(arrayOf("*/*")) }) {
                        Text(text = "+ Книга")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (books.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Твоя библиотека пуста",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Поддерживаются .fb2, .epub, .docx, .txt — как отдельно, так и в .zip",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(onClick = { filePickerLauncher.launch(arrayOf("*/*")) }) {
                        Text(text = "Открыть первую книгу")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Ключ ВСЕГДА уникален: даже если из базы придёт id = 0,
                // индекс в ключе не даст двум элементам совпасть.
                itemsIndexed(
                    items = books,
                    key = { index, book ->
                        if (book.id > 0L) "book_${book.id}" else "book_tmp_$index"
                    }
                ) { _, book ->
                    BookCard(
                        book = book,
                        onClick = { onBookClick(book) },
                        onLongClick = { bookPendingDelete = book }
                    )
                }
            }
        }
    }

    // --- ДИАЛОГ ПОДТВЕРЖДЕНИЯ УДАЛЕНИЯ ---
    val bookToDelete = bookPendingDelete
    if (bookToDelete != null) {
        AlertDialog(
            onDismissRequest = { bookPendingDelete = null },
            title = { Text(text = "Удалить книгу?") },
            text = {
                Text(
                    text = "«${bookToDelete.title}» пропадёт из библиотеки вместе с текстом, " +
                            "оглавлением и картинками. Прогресс чтения тоже сбросится.\n\n" +
                            "Слова, сохранённые в словарь из этой книги, останутся."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteBook(bookToDelete)
                        bookPendingDelete = null
                    }
                ) {
                    Text(
                        text = "Удалить",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { bookPendingDelete = null }) {
                    Text(text = "Отмена")
                }
            }
        )
    }
}

@Preview(showBackground = true)
@Composable
fun LibraryScreenPreview() {
    LinguaReadTheme {
        LibraryScreen(
            books = emptyList(),
            onBookClick = {},
            onBookLoaded = {},
            onOpenVocabulary = {},
            onDeleteBook = {}
        )
    }
}