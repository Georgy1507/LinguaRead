package com.geshi.linguaread.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.geshi.linguaread.model.Book
import java.io.File

class BookStorage(private val context: Context) :
    SQLiteOpenHelper(context, "linguaread.db", null, 1) {

    // Закрытая папка приложения на телефоне, куда сохраняются тексты книг
    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }

    // Вызывается 1 раз при самом первом запуске приложения — создаёт таблицу books
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE books (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                author TEXT NOT NULL,
                language TEXT NOT NULL,
                current_paragraph INTEGER NOT NULL DEFAULT 0,
                total_paragraphs INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Пока версия базы 1, обновлять нечего
    }

    // Сохраняет новую книгу: текст — в файл, а название/автора/язык — в базу SQLite
    fun saveBook(book: Book) {
        val safeText = book.paragraphs.joinToString("\n") {
            it.replace("\n", " ").replace("\r", " ")
        }
        File(booksDir, "${book.id}.txt").writeText(safeText)

        val values = ContentValues().apply {
            put("id", book.id)
            put("title", book.title)
            put("author", book.author)
            put("language", book.language)
            put("current_paragraph", book.currentParagraph)
            put("total_paragraphs", book.totalParagraphs)
        }
        writableDatabase.insertWithOnConflict(
            "books",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    // Загружает список всех сохранённых книг для экрана Библиотеки (свежие сверху)
    fun getAllBooks(): List<Book> {
        val result = mutableListOf<Book>()
        val cursor = readableDatabase.query(
            "books",
            null,
            null,
            null,
            null,
            null,
            "rowid DESC"
        )

        cursor.use {
            val idIdx = it.getColumnIndexOrThrow("id")
            val titleIdx = it.getColumnIndexOrThrow("title")
            val authorIdx = it.getColumnIndexOrThrow("author")
            val langIdx = it.getColumnIndexOrThrow("language")
            val curParaIdx = it.getColumnIndexOrThrow("current_paragraph")
            val totalParaIdx = it.getColumnIndexOrThrow("total_paragraphs")

            while (it.moveToNext()) {
                result.add(
                    Book(
                        id = it.getString(idIdx),
                        title = it.getString(titleIdx),
                        author = it.getString(authorIdx),
                        language = it.getString(langIdx),
                        currentParagraph = it.getInt(curParaIdx),
                        totalParagraphs = it.getInt(totalParaIdx)
                    )
                )
            }
        }
        return result
    }

    // Загружает текст абзацев книги с диска, когда пользователь открыл книгу
    fun loadParagraphs(bookId: String): List<String> {
        val file = File(booksDir, "$bookId.txt")
        return if (file.exists()) file.readLines() else emptyList()
    }

    // Обновляет номер абзаца, на котором остановился читатель
    fun updateProgress(bookId: String, currentParagraph: Int) {
        val values = ContentValues().apply {
            put("current_paragraph", currentParagraph)
        }
        writableDatabase.update("books", values, "id = ?", arrayOf(bookId))
    }
}