package com.geshi.linguaread.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.model.parseFb2
import com.geshi.linguaread.ui.theme.LinguaReadTheme
import java.util.zip.ZipInputStream

val sampleBooks = listOf(
    Book("1", "The Hobbit", "J.R.R. Tolkien", "EN", 35),
    Book("2", "Harry Potter and the Philosopher's Stone", "J.K. Rowling", "EN", 80),
    Book("3", "Der Kleine Prinz", "Antoine de Saint-Exupéry", "DE", 10),
    Book("4", "Le Petit Prince", "Antoine de Saint-Exupéry", "FR", 0),
    Book("5", "1984", "George Orwell", "EN", 100),
    Book("6", "Don Quijote de la Mancha", "Miguel de Cervantes", "ES", 5)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    books: List<Book>,
    onBookClick: (Book) -> Unit,
    onBookLoaded: (Book) -> Unit
) {
    val context = LocalContext.current

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val buffered = stream.buffered()
                    // Подсматриваем первые 2 байта файла и отматываем назад
                    buffered.mark(2)
                    val b1 = buffered.read()
                    val b2 = buffered.read()
                    buffered.reset()

                    // Любой ZIP начинается с байтов 'P' (0x50) и 'K' (0x4B)
                    val isZip = (b1 == 0x50 && b2 == 0x4B)

                    val newBook = if (isZip) {
                        ZipInputStream(buffered).use { zipStream ->
                            // Пропускаем папки и ищем внутри архива именно файл .fb2
                            var entry = zipStream.nextEntry
                            while (
                                entry != null &&
                                (entry.isDirectory || !entry.name.endsWith(".fb2", ignoreCase = true))
                            ) {
                                entry = zipStream.nextEntry
                            }
                            if (entry == null) {
                                throw IllegalArgumentException("В архиве .zip не найден файл .fb2")
                            }
                            // Отдаём распакованный поток в наш обычный parseFb2!
                            parseFb2(zipStream)
                        }
                    } else {
                        // Это обычный .fb2 без архива
                        parseFb2(buffered)
                    }

                    onBookLoaded(newBook)
                }
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "Не удалось открыть книгу. Поддерживаются .fb2 и .fb2.zip",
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
                    TextButton(onClick = { filePickerLauncher.launch(arrayOf("*/*")) }) {
                        Text(text = "Открыть книгу")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(books) { book ->
                BookCard(
                    book = book,
                    onClick = { onBookClick(book) }
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun LibraryScreenPreview() {
    LinguaReadTheme {
        LibraryScreen(
            books = sampleBooks,
            onBookClick = {},
            onBookLoaded = {}
        )
    }
}