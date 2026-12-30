package com.geshi.linguaread.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.ui.theme.LinguaReadTheme

// Коричневая карточка с золотыми акцентами — в гамме библиотеки
private object BookCardPalette {
    val Surface = Color(0xFF372817)
    val Border = Color(0xFF7A5A2E)
    val Gold = Color(0xFFD9A648)
    val GoldBright = Color(0xFFECC97E)
    val Cream = Color(0xFFF1E4C8)
    val Tan = Color(0xFFB99B6B)
    val Track = Color(0xFF4A3823)
}

// @Composable — это функция, которая рисует кусочек экрана (виджет)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookCard(
    book: Book, // данные книги, которые нужно нарисовать
    onClick: () -> Unit, // действие при обычном нажатии
    modifier: Modifier = Modifier, // настройки расположения/отступов снаружи
    onLongClick: () -> Unit = {} // действие при долгом нажатии (удаление)
) {
    val shape = RoundedCornerShape(18.dp)

    // Коричневая карточка с золотой каймой и лёгкой тенью.
    // combinedClickable умеет и обычное нажатие, и долгое.
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = shape,
        color = BookCardPalette.Surface,
        shadowElevation = 6.dp,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    BookCardPalette.Border,
                    BookCardPalette.Gold.copy(alpha = 0.4f)
                )
            )
        )
    ) {
        // Column складывает элементы внутри друг ПОД другом (сверху вниз)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Row выстраивает элементы в строку СЛЕВА НАПРАВО:
            // слева — название книги, справа — бейдж языка ("EN")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    color = BookCardPalette.Cream,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                // Небольшой золотой ярлычок с кодом языка
                Text(
                    text = book.language.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = BookCardPalette.GoldBright,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(BookCardPalette.Gold.copy(alpha = 0.16f))
                        .border(
                            width = 1.dp,
                            color = BookCardPalette.Gold.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Имя автора тёплым песочным цветом
            Text(
                text = book.author,
                style = MaterialTheme.typography.bodyMedium,
                color = BookCardPalette.Tan
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Полоска прогресса чтения: золотая по коричневой дорожке
            LinearProgressIndicator(
                progress = { book.progressPercent / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = BookCardPalette.Gold,
                trackColor = BookCardPalette.Track
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Прочитано: ${book.progressPercent}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = BookCardPalette.Tan
                )
                Text(
                    text = "❦",
                    color = BookCardPalette.Gold.copy(alpha = 0.7f),
                    fontSize = 12.sp
                )
            }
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
