package com.geshi.linguaread.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.geshi.linguaread.data.translateText
import com.geshi.linguaread.model.Book
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    book: Book,
    onBackClick: () -> Unit
) {
    val paragraphs = if (book.paragraphs.isNotEmpty()) {
        book.paragraphs
    } else {
        listOf(
            "In a hole in the ground there lived a hobbit. " +
                    "It was a comfortable hole with a round green door and a bright warm kitchen inside."
        )
    }

    // Какое слово сейчас выбрано
    var selectedWord by remember { mutableStateOf<String?>(null) }
    // Текст перевода, который показываем внизу
    var translation by remember { mutableStateOf("") }
    // Крутится ли индикатор загрузки прямо сейчас
    var isLoading by remember { mutableStateOf(false) }

    // Кэш переводов: если уже переводили это слово, второй раз берём мгновенно из памяти
    val translationCache = remember { mutableStateMapOf<String, String>() }

    // Инструмент для запуска фоновых задач (сетевых запросов)
    val coroutineScope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Text(
                            text = "←",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                title = {
                    Text(
                        text = book.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                items(paragraphs) { paragraph ->
                    val words = paragraph.split(" ")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        words.forEach { rawWord ->
                            val cleanWord = rawWord
                                .trim(',', '.', '!', '?', ';', ':', '"', '«', '»', '(', ')', '—')
                                .lowercase()

                            val isSelected = (selectedWord == cleanWord && cleanWord.isNotEmpty())

                            Text(
                                text = rawWord,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .background(
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            Color.Transparent
                                        },
                                        shape = RoundedCornerShape(4.dp)
                                    )
                                    .clickable {
                                        if (cleanWord.isNotEmpty()) {
                                            selectedWord = cleanWord

                                            // Если слово уже есть в кэше — показываем сразу без интернета
                                            val cached = translationCache[cleanWord]
                                            if (cached != null) {
                                                translation = cached
                                                isLoading = false
                                            } else {
                                                isLoading = true
                                                translation = ""
                                                // Запускаем запрос в фоне
                                                coroutineScope.launch {
                                                    val result = try {
                                                        translateText(
                                                            text = cleanWord,
                                                            sourceLang = book.language
                                                        ).also {
                                                            translationCache[cleanWord] = it
                                                        }
                                                    } catch (e: Exception) {
                                                        "Ошибка: ${e.message}"
                                                    }

                                                    // Показываем ответ, только если пользователь всё ещё ждёт это слово
                                                    if (selectedWord == cleanWord) {
                                                        translation = result
                                                        isLoading = false
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    .padding(horizontal = 2.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }

            // Нижняя карточка с переводом
            val currentWord = selectedWord
            if (currentWord != null) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentWord,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.height(4.dp))

                            if (isLoading) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .width(16.dp)
                                            .height(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Переводим...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            } else {
                                Text(
                                    text = translation,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        // Кнопка закрыть карточку перевода
                        IconButton(onClick = { selectedWord = null }) {
                            Text(
                                text = "✕",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}