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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.model.parseFb2
import com.geshi.linguaread.ui.theme.LinguaReadTheme
import java.util.zip.ZipInputStream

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
                    buffered.mark(2)
                    val b1 = buffered.read()
                    val b2 = buffered.read()
                    buffered.reset()

                    val isZip = (b1 == 0x50 && b2 == 0x4B)

                    val newBook = if (isZip) {
                        ZipInputStream(buffered).use { zipStream ->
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
                            parseFb2(zipStream)
                        }
                    } else {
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
        if (books.isEmpty()) {
            // Красивый пустой экран, пока пользователь не добавил ни одной книги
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
                        text = "Загрузи книгу на иностранном языке в формате .fb2 или .fb2.zip",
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
                items(books, key = { it.id }) { book ->
                    BookCard(
                        book = book,
                        onClick = { onBookClick(book) }
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun LibraryScreenPreview() {
    LinguaReadTheme {
        LibraryScreen(
            books = emptyList(),
            onBookClick = {},
            onBookLoaded = {}
        )
    }
}