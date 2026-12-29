package com.geshi.linguaread.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.ui.theme.LinguaReadTheme

// Временный список тестовых книг (в будущем будем загружать настоящие .fb2 файлы)
val sampleBooks = listOf(
    Book("1", "The Hobbit", "J.R.R. Tolkien", "EN", 35),
    Book("2", "Harry Potter and the Philosopher's Stone", "J.K. Rowling", "EN", 80),
    Book("3", "Der Kleine Prinz", "Antoine de Saint-Exupéry", "DE", 10),
    Book("4", "Le Petit Prince", "Antoine de Saint-Exupéry", "FR", 0),
    Book("5", "1984", "George Orwell", "EN", 100),
    Book("6", "Don Quijote de la Mancha", "Miguel de Cervantes", "ES", 5)
)

// @OptIn нужен, потому что компонент TopAppBar в Material 3 пока помечен как экспериментальный
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(books: List<Book>) {
    // Получаем доступ к системе Android, чтобы показать всплывающее сообщение (Toast)
    val context = LocalContext.current

    // Scaffold — это «каркас» экрана: сверху шапка (topBar), под ней — основной контент
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "LinguaRead") }
            )
        }
    ) { innerPadding ->
        // LazyColumn — прокручиваемый список (рисует только те карточки, которые видны на экране)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding), // отступ сверху, чтобы список не залез под шапку
            contentPadding = PaddingValues(16.dp), // отступы по краям списка
            verticalArrangement = Arrangement.spacedBy(12.dp) // расстояние 12dp между карточками
        ) {
            // Для каждой книги из списка рисуем BookCard
            items(books) { book ->
                BookCard(
                    book = book,
                    onClick = {
                        // При нажатии показываем всплывающую плашку внизу экрана
                        Toast.makeText(
                            context,
                            "Открыта книга: ${book.title}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun LibraryScreenPreview() {
    LinguaReadTheme {
        LibraryScreen(books = sampleBooks)
    }
}