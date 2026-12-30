package com.geshi.linguaread.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.geshi.linguaread.model.Book
import com.geshi.linguaread.model.BookImage
import com.geshi.linguaread.model.Chapter
import com.geshi.linguaread.model.SavedWord
import java.io.File
import android.util.Log

private const val TAG = "BookStorage"
private const val DB_NAME = "linguaread.db"
private const val DB_VERSION = 5

private val BOOKS_TABLE_SQL = """
    CREATE TABLE IF NOT EXISTS books (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        title TEXT NOT NULL,
        author TEXT NOT NULL,
        language TEXT NOT NULL,
        current_paragraph INTEGER NOT NULL DEFAULT 0,
        total_paragraphs INTEGER NOT NULL DEFAULT 0,
        content_hash TEXT NOT NULL DEFAULT '',
        last_opened_at INTEGER NOT NULL DEFAULT 0
    )
""".trimIndent()

private val WORDS_TABLE_SQL = """
    CREATE TABLE IF NOT EXISTS saved_words (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        text TEXT NOT NULL UNIQUE,
        translation TEXT NOT NULL,
        book_title TEXT NOT NULL
    )
""".trimIndent()

class BookStorage(private val context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(WORDS_TABLE_SQL)
        db.execSQL(BOOKS_TABLE_SQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(WORDS_TABLE_SQL)
        }
        if (oldVersion < 3) {
            repairBooksTableIfBroken(db)
        }
        if (oldVersion < 4) {
            addContentHashColumnIfMissing(db)
        }
        if (oldVersion < 5) {
            addLastOpenedColumnIfMissing(db)
        }
    }

    /**
     * Чинит таблицу books, у которой колонка id перестала быть настоящим PRIMARY KEY.
     * Из-за такой таблицы все книги читались с id = 0, а LazyColumn падал
     * с "Key "0" was already used".
     */
    private fun repairBooksTableIfBroken(db: SQLiteDatabase) {
        val brokenRows = try {
            db.rawQuery("SELECT COUNT(*) FROM books WHERE id IS NULL OR id = 0", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        } catch (e: Exception) {
            Log.e(TAG, "Не удалось проверить таблицу books", e)
            0
        }

        val hasPrimaryKey = try {
            db.rawQuery("PRAGMA table_info(books)", null).use { c ->
                val nameIdx = c.getColumnIndexOrThrow("name")
                val pkIdx = c.getColumnIndexOrThrow("pk")
                var found = false
                while (c.moveToNext()) {
                    if (c.getString(nameIdx).equals("id", ignoreCase = true) && c.getInt(pkIdx) > 0) {
                        found = true
                    }
                }
                found
            }
        } catch (e: Exception) {
            Log.e(TAG, "Не удалось прочитать схему books", e)
            false
        }

        if (brokenRows == 0 && hasPrimaryKey) return

        Log.w(
            TAG,
            "Таблица books повреждена (строк с id = 0/NULL: $brokenRows, id PRIMARY KEY: $hasPrimaryKey). Пересоздаю."
        )

        db.beginTransaction()
        try {
            db.execSQL("DROP TABLE IF EXISTS books_broken")
            db.execSQL("ALTER TABLE books RENAME TO books_broken")
            db.execSQL(BOOKS_TABLE_SQL)

            // Переносим только строки с настоящим id.
            db.execSQL(
                """
                INSERT INTO books (title, author, language, current_paragraph, total_paragraphs)
                SELECT title, author, language, current_paragraph, total_paragraphs
                FROM books_broken
                WHERE id IS NOT NULL AND id > 0
                """.trimIndent()
            )
            db.execSQL("DROP TABLE books_broken")
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Log.e(TAG, "Не удалось пересобрать таблицу books", e)
        } finally {
            db.endTransaction()
        }

        // Файлы, привязанные к id = 0, больше никому не нужны
        try {
            File(context.filesDir, "books").listFiles()?.forEach { file ->
                if (file.name == "0.txt" || file.name == "0_toc.txt" || file.name == "0_images") {
                    file.deleteRecursively()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось удалить старые файлы книги 0", e)
        }
    }

    private fun addContentHashColumnIfMissing(db: SQLiteDatabase) {
        addColumnIfMissing(db, "content_hash", "TEXT NOT NULL DEFAULT ''")
    }

    private fun addLastOpenedColumnIfMissing(db: SQLiteDatabase) {
        addColumnIfMissing(db, "last_opened_at", "INTEGER NOT NULL DEFAULT 0")
    }

    private fun addColumnIfMissing(db: SQLiteDatabase, column: String, definition: String) {
        val exists = try {
            db.rawQuery("PRAGMA table_info(books)", null).use { c ->
                val nameIdx = c.getColumnIndexOrThrow("name")
                var found = false
                while (c.moveToNext()) {
                    if (c.getString(nameIdx).equals(column, ignoreCase = true)) {
                        found = true
                    }
                }
                found
            }
        } catch (e: Exception) {
            Log.e(TAG, "Не удалось проверить колонку $column", e)
            false
        }

        if (!exists) {
            try {
                db.execSQL("ALTER TABLE books ADD COLUMN $column $definition")
                Log.d(TAG, "Добавлена колонка $column")
            } catch (e: Exception) {
                Log.e(TAG, "Не удалось добавить колонку $column", e)
            }
        }
    }

    fun saveBook(book: Book): Long {
        val values = ContentValues().apply {
            put("title", book.title)
            put("author", book.author)
            put("language", book.language)
            put("current_paragraph", book.currentParagraph)
            put("total_paragraphs", book.paragraphs.size)
            put("content_hash", book.sourceHash)
            put("last_opened_at", book.lastOpenedAt)
        }

        val id = writableDatabase.insert("books", null, values)
        if (id <= 0L) {
            Log.e(TAG, "Не удалось сохранить книгу «${book.title}» (insert вернул $id)")
            return -1L
        }

        saveParagraphs(id, book.paragraphs)
        saveChapters(id, book.chapters)
        saveBookImages(id, book.images)
        Log.d(TAG, "Книга «${book.title}» сохранена с id = $id")
        return id
    }

    /**
     * Удаляет книгу из библиотеки: запись в базе, текст, оглавление и картинки.
     * Записанные слова из словаря остаются — они привязаны к названию книги, а не к её id.
     */
    fun deleteBook(bookId: Long) {
        if (bookId <= 0L) return
        try {
            val deleted = writableDatabase.delete("books", "id = ?", arrayOf(bookId.toString()))
            getBookTextFile(bookId).delete()
            getBookTocFile(bookId).delete()
            getBookImagesDir(bookId).deleteRecursively()
            Log.d(TAG, "Книга id = $bookId удалена (строк из базы: $deleted)")
        } catch (e: Exception) {
            Log.e(TAG, "Не удалось удалить книгу id = $bookId", e)
        }
    }

    /**
     * Отмечает книгу как открытую только что — по этому времени строится список «Читаю сейчас».
     */
    fun markOpened(bookId: Long) {
        if (bookId <= 0L) return
        try {
            val values = ContentValues().apply {
                put("last_opened_at", System.currentTimeMillis())
            }
            writableDatabase.update("books", values, "id = ?", arrayOf(bookId.toString()))
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось отметить открытие книги id = $bookId", e)
        }
    }

    /**
     * Ищет уже импортированную книгу.
     * 1) по хешу содержимого файла — самый надёжный способ;
     * 2) если хеша нет (книга импортирована старой версией) — по названию и автору.
     * Из дублей берём ту запись, где прочитано дальше всего.
     */
    fun findBookForImport(hash: String, title: String, author: String): Book? {
        val db = readableDatabase

        if (hash.isNotEmpty()) {
            db.query(
                "books",
                null,
                "content_hash = ?",
                arrayOf(hash),
                null, null,
                "current_paragraph DESC, id DESC",
                "1"
            ).use { c ->
                if (c.moveToFirst()) return readBook(c)
            }
        }

        // Старые записи без хеша: сверяем по названию и автору
        db.query(
            "books",
            null,
            "title = ? AND author = ? AND (content_hash = '' OR content_hash IS NULL)",
            arrayOf(title, author),
            null, null,
            "current_paragraph DESC, id DESC",
            "1"
        ).use { c ->
            if (c.moveToFirst()) return readBook(c)
        }

        return null
    }

    /**
     * Все книги: сначала те, которые открывали недавно, потом ни разу не открытые
     * (у них last_opened_at = 0), свежедобавленные выше.
     */
    fun getAllBooks(): List<Book> {
        val result = mutableListOf<Book>()
        val cursor = readableDatabase.query(
            "books",
            null,
            null, null, null, null,
            "last_opened_at DESC, id DESC"
        )

        cursor.use { c ->
            while (c.moveToNext()) {
                result.add(readBook(c))
            }
        }
        return result
    }

    private fun readBook(c: Cursor): Book {
        val id = c.getLong(c.getColumnIndexOrThrow("id"))
        val title = c.getString(c.getColumnIndexOrThrow("title"))
        val author = c.getString(c.getColumnIndexOrThrow("author"))
        val language = c.getString(c.getColumnIndexOrThrow("language"))
        val current = c.getInt(c.getColumnIndexOrThrow("current_paragraph"))
        val total = c.getInt(c.getColumnIndexOrThrow("total_paragraphs"))

        val hashIndex = c.getColumnIndex("content_hash")
        val hash = if (hashIndex >= 0) c.getString(hashIndex) ?: "" else ""

        val openedIndex = c.getColumnIndex("last_opened_at")
        val lastOpened = if (openedIndex >= 0) c.getLong(openedIndex) else 0L

        if (id <= 0L) {
            Log.w(TAG, "В books найдена строка с id = $id (title = $title)")
        }

        return Book(
            id = id,
            title = title,
            author = author,
            language = language,
            currentParagraph = current,
            totalParagraphs = total,
            sourceHash = hash,
            lastOpenedAt = lastOpened
        )
    }

    fun loadParagraphs(bookId: Long): List<String> {
        if (bookId <= 0L) return emptyList()
        val file = getBookTextFile(bookId)
        if (!file.exists()) return emptyList()
        return try {
            file.readLines(Charsets.UTF_8)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun loadChapters(bookId: Long): List<Chapter> {
        if (bookId <= 0L) return emptyList()

        val tocFile = getBookTocFile(bookId)
        if (tocFile.exists()) {
            val saved = try {
                tocFile.readLines(Charsets.UTF_8).mapNotNull { line ->
                    val sep = line.indexOf('|')
                    if (sep <= 0) return@mapNotNull null
                    val index = line.substring(0, sep).toIntOrNull() ?: return@mapNotNull null
                    val title = line.substring(sep + 1).trim()
                    if (title.isEmpty()) null else Chapter(title, index)
                }
            } catch (_: Exception) {
                emptyList()
            }
            if (saved.isNotEmpty()) return saved
        }

        // Запасной автопоиск глав для книг, добавленных до Шага 9
        val paragraphs = loadParagraphs(bookId)
        val headingRegex = Regex(
            "^(chapter|глава|part|часть|prologue|эпилог|epilogue|пролог)\\b.*",
            RegexOption.IGNORE_CASE
        )
        val detected = mutableListOf<Chapter>()
        paragraphs.forEachIndexed { index, text ->
            if (text.length in 3..80 && headingRegex.containsMatchIn(text.trim())) {
                detected.add(Chapter(title = text.trim(), paragraphIndex = index))
            }
        }
        return detected
    }

    fun updateProgress(bookId: Long, currentParagraph: Int) {
        if (bookId <= 0L) return
        val values = ContentValues().apply {
            put("current_paragraph", currentParagraph)
        }
        writableDatabase.update("books", values, "id = ?", arrayOf(bookId.toString()))
    }

    // --- ЛИЧНЫЙ СЛОВАРЬ ---

    fun saveWord(text: String, translation: String, bookTitle: String): Long {
        val values = ContentValues().apply {
            put("text", text.trim().lowercase())
            put("translation", translation.trim())
            put("book_title", bookTitle)
        }
        return writableDatabase.insertWithOnConflict(
            "saved_words",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun deleteWord(id: Long) {
        writableDatabase.delete("saved_words", "id = ?", arrayOf(id.toString()))
    }

    fun deleteWordByText(text: String) {
        writableDatabase.delete("saved_words", "text = ?", arrayOf(text.trim().lowercase()))
    }

    fun isWordSaved(text: String): Boolean {
        val cursor = readableDatabase.query(
            "saved_words",
            arrayOf("id"),
            "text = ?",
            arrayOf(text.trim().lowercase()),
            null, null, null, "1"
        )
        return cursor.use { it.moveToFirst() }
    }

    fun getAllSavedWords(): List<SavedWord> {
        val result = mutableListOf<SavedWord>()
        val cursor = readableDatabase.query(
            "saved_words",
            null,
            null, null, null, null,
            "id DESC"
        )
        cursor.use { c ->
            while (c.moveToNext()) {
                result.add(
                    SavedWord(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        text = c.getString(c.getColumnIndexOrThrow("text")),
                        translation = c.getString(c.getColumnIndexOrThrow("translation")),
                        bookTitle = c.getString(c.getColumnIndexOrThrow("book_title"))
                    )
                )
            }
        }
        return result
    }

    // --- ФАЙЛЫ НА ДИСКЕ (ТЕКСТ, ОГЛАВЛЕНИЕ, КАРТИНКИ) ---

    fun getBookImagesDir(bookId: Long): File {
        return File(File(context.filesDir, "books"), "${bookId}_images")
    }

    private fun getBookTextFile(bookId: Long): File {
        val dir = File(context.filesDir, "books")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$bookId.txt")
    }

    private fun getBookTocFile(bookId: Long): File {
        val dir = File(context.filesDir, "books")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "${bookId}_toc.txt")
    }

    private fun saveParagraphs(bookId: Long, paragraphs: List<String>) {
        val file = getBookTextFile(bookId)
        file.bufferedWriter(Charsets.UTF_8).use { writer ->
            for (p in paragraphs) {
                writer.write(p.replace("\n", " "))
                writer.newLine()
            }
        }
    }

    private fun saveChapters(bookId: Long, chapters: List<Chapter>) {
        val file = getBookTocFile(bookId)
        file.bufferedWriter(Charsets.UTF_8).use { writer ->
            for (ch in chapters) {
                val cleanTitle = ch.title.replace("\n", " ").trim()
                if (cleanTitle.isNotEmpty()) {
                    writer.write("${ch.paragraphIndex}|$cleanTitle")
                    writer.newLine()
                }
            }
        }
    }

    private fun saveBookImages(bookId: Long, images: List<BookImage>) {
        val imagesDir = getBookImagesDir(bookId)
        if (images.isEmpty()) {
            if (imagesDir.exists()) {
                imagesDir.deleteRecursively()
            }
            return
        }
        if (!imagesDir.exists()) {
            imagesDir.mkdirs()
        }
        for (img in images) {
            try {
                File(imagesDir, img.fileName).writeBytes(img.bytes)
            } catch (e: Exception) {
                Log.w(TAG, "Не удалось записать картинку ${img.fileName}", e)
            }
        }
    }
}