package com.geshi.linguaread

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.geshi.linguaread.ui.LibraryScreen
import com.geshi.linguaread.ui.sampleBooks
import com.geshi.linguaread.ui.theme.LinguaReadTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LinguaReadTheme {
                // Теперь MainActivity просто запускает наш экран Библиотеки
                LibraryScreen(books = sampleBooks)
            }
        }
    }
}