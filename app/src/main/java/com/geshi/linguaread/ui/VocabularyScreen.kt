package com.geshi.linguaread.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geshi.linguaread.model.SavedWord

// Тёмно-жёлтая + коричневая гамма — как у библиотеки
private object VocabularyPalette {
    val BackgroundTop = Color(0xFF2B1E12)
    val BackgroundBottom = Color(0xFF1B120A)
    val Surface = Color(0xFF372817)
    val Border = Color(0xFF7A5A2E)
    val Gold = Color(0xFFD9A648)
    val GoldBright = Color(0xFFECC97E)
    val Cream = Color(0xFFF1E4C8)
    val Tan = Color(0xFFB99B6B)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VocabularyScreen(
    words: List<SavedWord>,
    onBackClick: () -> Unit,
    onDeleteWord: (Long) -> Unit
) {
    Scaffold(
        containerColor = VocabularyPalette.BackgroundBottom,
        topBar = {
            Surface(
                color = VocabularyPalette.Surface,
                shadowElevation = 10.dp,
                border = BorderStroke(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            VocabularyPalette.Border,
                            VocabularyPalette.Gold.copy(alpha = 0.35f)
                        )
                    )
                )
            ) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = VocabularyPalette.Cream,
                        navigationIconContentColor = VocabularyPalette.Gold
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Text(
                                text = "←",
                                style = MaterialTheme.typography.titleLarge,
                                color = VocabularyPalette.Gold
                            )
                        }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = "📚", fontSize = 20.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Мой словарь (${words.size})",
                                style = MaterialTheme.typography.titleLarge,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold,
                                color = VocabularyPalette.GoldBright,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            VocabularyPalette.BackgroundTop,
                            VocabularyPalette.BackgroundBottom
                        )
                    )
                )
        ) {
            if (words.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = "📚", fontSize = 44.sp)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Словарь пока пуст",
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            color = VocabularyPalette.Cream
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Нажми ☆ на карточке перевода в книге, чтобы сохранить слово или фразу сюда.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = VocabularyPalette.Tan,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(
                        items = words,
                        key = { index, item ->
                            if (item.id > 0L) "word_${item.id}" else "word_tmp_$index"
                        }
                    ) { _, item ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = VocabularyPalette.Surface,
                            shadowElevation = 4.dp,
                            border = BorderStroke(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    listOf(
                                        VocabularyPalette.Border,
                                        VocabularyPalette.Gold.copy(alpha = 0.35f)
                                    )
                                )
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
                                        text = item.text,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.SemiBold,
                                        color = VocabularyPalette.Cream,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = item.translation,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = VocabularyPalette.Gold
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Из книги: ${item.bookTitle}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = VocabularyPalette.Tan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                IconButton(onClick = { onDeleteWord(item.id) }) {
                                    Text(
                                        text = "✕",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = VocabularyPalette.Tan
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
