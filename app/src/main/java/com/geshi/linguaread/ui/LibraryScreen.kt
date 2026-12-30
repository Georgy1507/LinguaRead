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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geshi.linguaread.data.importBook
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.ui.theme.LinguaReadTheme

/**
 * Системный провайдер, который отдаёт «Память телефона» и SD-карту в системном выборе файлов.
 * Это стандартный Android-провайдер, разрешения на него не нужны.
 */
private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

// Тёмно-жёлтая + коричневая гамма библиотеки
private object LibraryPalette {
    val BackgroundTop = Color(0xFF2B1E12)
    val BackgroundBottom = Color(0xFF1B120A)
    val Surface = Color(0xFF372817)
    val SurfaceLight = Color(0xFF40301C)
    val Border = Color(0xFF7A5A2E)
    val Gold = Color(0xFFD9A648)
    val GoldBright = Color(0xFFECC97E)
    val Cream = Color(0xFFF1E4C8)
    val Tan = Color(0xFFB99B6B)
    val Danger = Color(0xFFE07856)
}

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
            .background(
                Brush.verticalGradient(
                    listOf(LibraryPalette.BackgroundTop, LibraryPalette.BackgroundBottom)
                )
            )
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        // --- Шапка приложения ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "📖", fontSize = 26.sp)
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LinguaRead",
                    style = MaterialTheme.typography.headlineSmall,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = LibraryPalette.GoldBright
                )
                Text(
                    text = "личная библиотека",
                    style = MaterialTheme.typography.labelMedium,
                    color = LibraryPalette.Tan
                )
            }
        }

        // ==================== БЛОК 1/3 ====================

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)
        ) {
            SectionHeading(title = "Открыть книгу")

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StorageTile(
                    icon = "💾",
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
                    icon = "📁",
                    title = "Память телефона",
                    subtitle = "внутренняя память",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        openSystemFilePicker(context, filePickerLauncher, primaryRootUri())
                    }
                )
            }
        }

        // Декоративный разделитель между блоками
        OrnamentDivider()

        // ==================== БЛОК 2/3 ====================

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(2f)
        ) {
            SectionHeading(
                title = "Читаю сейчас",
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp),
                trailing = {
                    TextButton(onClick = onOpenVocabulary) {
                        Text(
                            text = "📚 Словарь",
                            color = LibraryPalette.Gold,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            )

            if (books.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "📖", fontSize = 44.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Пока ничего не открыто",
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            color = LibraryPalette.Cream
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Выбери книгу сверху — она появится здесь.\n" +
                                    "Поддерживаются .fb2, .epub, .docx, .txt, .mobi, .azw и ZIP-архивы",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LibraryPalette.Tan,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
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
            containerColor = LibraryPalette.SurfaceLight,
            titleContentColor = LibraryPalette.GoldBright,
            textContentColor = LibraryPalette.Cream,
            title = {
                Text(
                    text = "Удалить книгу?",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold
                )
            },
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
                        color = LibraryPalette.Danger,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { bookPendingDelete = null }) {
                    Text(
                        text = "Отмена",
                        color = LibraryPalette.Gold
                    )
                }
            }
        )
    }
}

/**
 * Заголовок раздела: золотая звёздочка, книжный шрифт и затухающая линия снизу.
 */
@Composable
private fun SectionHeading(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "✦",
                color = LibraryPalette.Gold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = LibraryPalette.GoldBright,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                trailing()
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            LibraryPalette.Gold.copy(alpha = 0.7f),
                            LibraryPalette.Gold.copy(alpha = 0.05f)
                        )
                    )
                )
        )
    }
}

/**
 * Декоративный разделитель: две затухающие линии с ромбом посередине.
 */
@Composable
private fun OrnamentDivider() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, LibraryPalette.Border)
                    )
                )
        )
        Text(
            text = "❖",
            color = LibraryPalette.Gold,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(LibraryPalette.Border, Color.Transparent)
                    )
                )
        )
    }
}

/**
 * Плитка раздела памяти: коричневая карточка с золотой каймой.
 */
@Composable
private fun StorageTile(
    icon: String,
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
        color = LibraryPalette.Surface,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    LibraryPalette.Border,
                    LibraryPalette.Gold.copy(alpha = 0.35f)
                )
            )
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(text = icon, fontSize = 22.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    color = LibraryPalette.Cream
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LibraryPalette.Tan
                )
            }

            Text(
                text = "Выбрать файл  ›",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = LibraryPalette.Gold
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
