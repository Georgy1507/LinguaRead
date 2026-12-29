package com.geshi.linguaread.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.model.SavedWord
import java.io.File

// Подняли версию базы с 1 до 2 — добавится таблица saved_words без потери старых книг!
class BookStorage(private val context: Context) :
    SQLiteOpenHelper(context, "linguaread.db", null, 2) {

    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }

    // Для новых установок сразу создаём обе таблицы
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
        createSavedWordsTable(db)
    }

    // Для уже установленного приложения: при обновлении с версии 1 на 2 создаём таблицу словаря
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createSavedWordsTable(db)
        }
    }

    private fun createSavedWordsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_words (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                text TEXT NOT NULL,
                translation TEXT NOT NULL,
                book_title TEXT NOT NULL,
                UNIQUE(text, book_title)
            )
            """.trimIndent()
        )
    }

    // --- КНИГИ ---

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

    fun getAllBooks(): List<Book> {
        val result = mutableListOf<Book>()
        val cursor = readableDatabase.query(
            "books", null, null, null, null, null, "rowid DESC"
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

    fun loadParagraphs(bookId: String): List<String> {
        val file = File(booksDir, "$bookId.txt")
        return if (file.exists()) file.readLines() else emptyList()
    }

    fun updateProgress(bookId: String, currentParagraph: Int) {
        val values = ContentValues().apply {
            put("current_paragraph", currentParagraph)
        }
        writableDatabase.update("books", values, "id = ?", arrayOf(bookId))
    }

    // --- СЛОВАРЬ ---

    fun saveWord(text: String, translation: String, bookTitle: String) {
        val values = ContentValues().apply {
            put("text", text)
            put("translation", translation)
            put("book_title", bookTitle)
        }
        writableDatabase.insertWithOnConflict(
            "saved_words",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun deleteWord(id: Long) {
        writableDatabase.delete("saved_words", "id = ?", arrayOf(id.toString()))
    }

    fun deleteWordByText(text: String, bookTitle: String) {
        writableDatabase.delete(
            "saved_words",
            "text = ? AND book_title = ?",
            arrayOf(text, bookTitle)
        )
    }

    fun isWordSaved(text: String, bookTitle: String): Boolean {
        val cursor = readableDatabase.rawQuery(
            "SELECT 1 FROM saved_words WHERE text = ? AND book_title = ? LIMIT 1",
            arrayOf(text, bookTitle)
        )
        return cursor.use { it.moveToFirst() }
    }

    fun getAllSavedWords(): List<SavedWord> {
        val result = mutableListOf<SavedWord>()
        val cursor = readableDatabase.query(
            "saved_words", null, null, null, null, null, "id DESC"
        )
        cursor.use {
            val idIdx = it.getColumnIndexOrThrow("id")
            val textIdx = it.getColumnIndexOrThrow("text")
            val transIdx = it.getColumnIndexOrThrow("translation")
            val bookIdx = it.getColumnIndexOrThrow("book_title")

            while (it.moveToNext()) {
                result.add(
                    SavedWord(
                        id = it.getLong(idIdx),
                        text = it.getString(textIdx),
                        translation = it.getString(transIdx),
                        bookTitle = it.getString(bookIdx)
                    )
                )
            }
        }
        return result
    }
}