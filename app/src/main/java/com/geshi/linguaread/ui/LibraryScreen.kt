package com.geshi.linguaread.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.geshi.linguaread.data.importBook
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.ui.theme.LinguaReadTheme

/**
 * Системный провайдер, который отдаёт «Память телефона» и SD-карту в системном выборе файлов.
 * Это стандартный Android-провайдер, разрешения на него не нужны.
 */
private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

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

    // Открываем системный выбор файлов и сразу импортируем выбранное
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri: Uri? = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            try {
                onBookLoaded(importBook(context, uri))
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    e.message ?: "Не удалось открыть файл",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        // ==================== БЛОК 1/3 ====================

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
        ) {
            Text(
                text = "Открыть книгу из файловой системы",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StorageTile(
                    title = "SD-карта",
                    subtitle = "внешняя память",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val rootUri = sdCardRootUri(context)
                        if (rootUri == null) {
                            Toast.makeText(context, "SD-карта не найдена", Toast.LENGTH_SHORT).show()
                        } else {
                            openSystemFilePicker(context, filePickerLauncher, rootUri)
                        }
                    }
                )

                StorageTile(
                    title = "Память телефона",
                    subtitle = "внутренняя память",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        openSystemFilePicker(context, filePickerLauncher, primaryRootUri())
                    }
                )
            }
        }

        // Тонкая разделительная линия между блоками
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
        )

        // ==================== БЛОК 2/3 ====================

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(2f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Читаю сейчас",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenVocabulary) {
                    Text(text = "Словарь")
                }
            }

            if (books.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Пока ничего не открыто",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Выбери книгу сверху — она появится здесь.\n" +
                                    "Поддерживаются .fb2, .epub, .docx, .txt, .mobi, .azw и ZIP-архивы",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp),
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

/**
 * Плитка раздела памяти: крупная кнопка с названием и подписью.
 */
@Composable
private fun StorageTile(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier
            .fillMaxHeight()
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "Выбрать файл  ›",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

// ==================== ФАЙЛОВЫЙ ДОСТУП ====================

/** Корень «Память телефона» для системного выбора файлов. */
private fun primaryRootUri(): Uri {
    return DocumentsContract.buildRootUri(EXTERNAL_STORAGE_AUTHORITY, "primary")
}

/**
 * Корень SD-карты. Система знает съёмный том по его UUID,
 * он же служит идентификатором корневой папки в проводнике.
 * Возвращает null, если съёмного тома нет.
 */
private fun sdCardRootUri(context: Context): Uri? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return null

    val manager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager ?: return null
    val volume = manager.storageVolumes.firstOrNull { it.isRemovable && !it.isPrimary } ?: return null
    val uuid = volume.uuid ?: return null
    return DocumentsContract.buildRootUri(EXTERNAL_STORAGE_AUTHORITY, uuid)
}

/**
 * Открывает системный выбор файлов сразу в нужном разделе.
 * EXTRA_INITIAL_URI работает с Android 8.0, на старых системах откроется просто последняя папка.
 */
private fun openSystemFilePicker(
    context: Context,
    launcher: ActivityResultLauncher<Intent>,
    rootUri: Uri
) {
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, rootUri)
        }
    }

    try {
        launcher.launch(intent)
    } catch (e: Exception) {
        Toast.makeText(
            context,
            "Не удалось открыть выбор файлов",
            Toast.LENGTH_SHORT
        ).show()
    }
}

@Preview(showBackground = true)
@Composable
fun LibraryScreenEmptyPreview() {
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