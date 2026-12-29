package com.geshi.linguaread.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.ui.theme.LinguaReadTheme

// @Composable — это функция, которая рисует кусочек экрана (виджет)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookCard(
    book: Book, // данные книги, которые нужно нарисовать
    onClick: () -> Unit, // действие при обычном нажатии
    modifier: Modifier = Modifier, // настройки расположения/отступов снаружи
    onLongClick: () -> Unit = {} // действие при долгом нажатии (удаление)
) {
    // ElevatedCard — стандартная карточка с лёгкой тенью из Material 3
    ElevatedCard(
        modifier = modifier.fillMaxWidth()
    ) {
        // Column складывает элементы внутри друг ПОД другом (сверху вниз).
        // combinedClickable умеет и обычное нажатие, и долгое.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .padding(16.dp)
        ) {

            // Row выстраивает элементы в строку СЛЕВА НАПРАВО:
            // слева — название книги, справа — бейдж языка ("EN")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween, // раздвинуть по краям
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f) // занимает всё свободное место слева
                )

                // Небольшой цветной ярлычок с кодом языка
                Text(
                    text = book.language,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .background(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp)) // пустой промежуток 4dp

            // Имя автора чуть более тусклым цветом
            Text(
                text = book.author,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Полоска прогресса чтения (делит 0..100 на 100, чтобы получить 0.0..1.0)
            LinearProgressIndicator(
                progress = { book.progressPercent / 100f },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Подпись "Прочитано: 35%"
            Text(
                text = "Прочитано: ${book.progressPercent}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// @Preview позволяет видеть карточку прямо в окне Android Studio без запуска телефона
@Preview(showBackground = true)
@Composable
fun BookCardPreview() {
    LinguaReadTheme {
        BookCard(
            book = Book(
                id = 1L,
                title = "The Hobbit",
                author = "J.R.R. Tolkien",
                language = "EN",
                progressPercent = 35
            ),
            onClick = {}
        )
    }
}