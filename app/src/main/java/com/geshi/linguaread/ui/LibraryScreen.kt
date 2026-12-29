package com.geshi.linguaread.ui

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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.ui.theme.LinguaReadTheme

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
    onBookClick: (Book) -> Unit // функция, которая вызовется при клике на книгу
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "LinguaRead") }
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
                    onClick = { onBookClick(book) } // передаём нажатую книгу наверх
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
            onBookClick = {}
        )
    }
}