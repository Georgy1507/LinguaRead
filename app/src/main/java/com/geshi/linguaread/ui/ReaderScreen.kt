package com.geshi.linguaread.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.geshi.linguaread.model.Book

// Временный мини-словарь для проверки (на Шаге 5 заменим на настоящий переводчик из интернета)
private val sampleTranslations = mapOf(
    "in" to "в",
    "a" to "один (артикль)",
    "hole" to "нора, дыра",
    "the" to "этот (артикль)",
    "ground" to "земля, почва",
    "there" to "там",
    "lived" to "жил",
    "hobbit" to "хоббит",
    "it" to "это, оно",
    "was" to "был",
    "comfortable" to "уютная, удобная",
    "with" to "с",
    "round" to "круглая",
    "green" to "зелёная",
    "door" to "дверь",
    "and" to "и",
    "bright" to "светлая, яркая",
    "warm" to "тёплая",
    "kitchen" to "кухня",
    "inside" to "внутри"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    book: Book,
    onBackClick: () -> Unit
) {
    val sampleParagraph =
        "In a hole in the ground there lived a hobbit. " +
                "It was a comfortable hole with a round green door and a bright warm kitchen inside."

    val words = sampleParagraph.split(" ")

    var selectedWord by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        // Простая стрелка вместо иконки из библиотеки icons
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
            // Верхняя часть — текст книги
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    words.forEach { rawWord ->
                        val cleanWord = rawWord
                            .trim(',', '.', '!', '?', ';', ':', '"')
                            .lowercase()

                        val isSelected = (selectedWord == cleanWord)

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
                                    selectedWord = cleanWord
                                }
                                .padding(horizontal = 2.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            // Копируем selectedWord в обычную val — теперь Kotlin уверен, что она не станет null внезапно
            val currentWord = selectedWord
            if (currentWord != null) {
                val translation = sampleTranslations[currentWord] ?: "Перевод не найден"

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = currentWord,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = translation,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}