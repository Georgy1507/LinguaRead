package com.geshi.linguaread.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geshi.linguaread.data.ReaderFontStyle
import com.geshi.linguaread.data.ReaderSettingsState
import com.geshi.linguaread.data.ReaderTextAlign
import com.geshi.linguaread.data.ReaderThemeMode
import com.geshi.linguaread.data.translateText
import com.geshi.linguaread.model.Book
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.math.roundToInt
import java.io.File

// --- МОДЕЛЬ СТРАНИЦ ---

private sealed interface BookBlock {
    val paragraphIndex: Int

    data class Text(
        override val paragraphIndex: Int,
        val start: Int,
        val end: Int
    ) : BookBlock

    data class Image(
        override val paragraphIndex: Int,
        val fileName: String
    ) : BookBlock
}

private data class BookContent(
    val fullText: String,
    val blocks: List<BookBlock>
)

private sealed interface ReaderPage {
    val firstParagraph: Int
    val lastParagraph: Int

    data class TextPage(
        val start: Int,
        val end: Int,
        override val firstParagraph: Int,
        override val lastParagraph: Int
    ) : ReaderPage

    data class ImagePage(
        val fileName: String,
        override val firstParagraph: Int
    ) : ReaderPage {
        override val lastParagraph: Int get() = firstParagraph
    }
}

private val whitespaceRegex = Regex("\\s+")

// Коричневая шапка, блок «Содержание» и листы настроек — в гамме библиотеки
private object ReaderChrome {
    val Surface = Color(0xFF372817)
    val SurfaceLight = Color(0xFF40301C)
    val Border = Color(0xFF7A5A2E)
    val Gold = Color(0xFFD9A648)
    val GoldBright = Color(0xFFECC97E)
    val Cream = Color(0xFFF1E4C8)
    val Tan = Color(0xFFB99B6B)
}

private fun extractImageMarker(paragraph: String): String? {
    if (paragraph.startsWith("[[IMG:") && paragraph.endsWith("]]")) {
        return paragraph.removePrefix("[[IMG:").removeSuffix("]]").trim()
    }
    return null
}

/**
 * Разбивает книгу на страницы точно по размеру экрана.
 * Абзацы меряются тем же стилем, которым потом рисуются, поэтому
 * страница никогда не переполняется и текст не обрезается.
 */
private suspend fun paginateBook(
    fullText: String,
    blocks: List<BookBlock>,
    measurer: TextMeasurer,
    style: TextStyle,
    pageWidthPx: Int,
    pageHeightPx: Float
): List<ReaderPage> {
    if (pageWidthPx <= 0 || pageHeightPx <= 0f) return emptyList()

    val constraints = Constraints(maxWidth = pageWidthPx)
    val usableHeight = pageHeightPx - 2f

    // Высота пустой строки между абзацами ("\n\n")
    val singleLine = measurer.measure("A", style, constraints = constraints)
    val withBlankLine = measurer.measure("A\n\nA", style, constraints = constraints)
    val paragraphGapPx =
        (withBlankLine.size.height - 2 * singleLine.size.height).toFloat().coerceAtLeast(0f)

    val pages = mutableListOf<ReaderPage>()
    var pageStart = -1
    var pageEnd = -1
    var firstPara = -1
    var lastPara = -1
    var usedHeight = 0f

    fun flushPage() {
        if (pageStart >= 0) {
            pages.add(ReaderPage.TextPage(pageStart, pageEnd, firstPara, lastPara))
            pageStart = -1
            pageEnd = -1
            usedHeight = 0f
        }
    }

    for (block in blocks) {
        yield()

        if (block is BookBlock.Image) {
            flushPage()
            pages.add(ReaderPage.ImagePage(block.fileName, block.paragraphIndex))
            continue
        }
        block as BookBlock.Text

        var sliceStart = block.start
        var remaining = fullText.substring(block.start, block.end)

        while (remaining.isNotEmpty()) {
            val gap = if (pageStart >= 0) paragraphGapPx else 0f
            val layout = measurer.measure(
                text = remaining,
                style = style,
                constraints = constraints,
                overflow = TextOverflow.Clip,
                softWrap = true
            )
            val available = usableHeight - usedHeight - gap

            if (layout.size.height.toFloat() <= available) {
                if (pageStart < 0) {
                    pageStart = sliceStart
                    firstPara = block.paragraphIndex
                }
                pageEnd = block.end
                lastPara = block.paragraphIndex
                usedHeight += gap + layout.size.height.toFloat()
                break
            }

            var fitLines = 0
            while (fitLines < layout.lineCount && layout.getLineBottom(fitLines) <= available) {
                fitLines++
            }
            if (fitLines == 0) {
                if (pageStart >= 0) {
                    flushPage()
                    continue
                }
                fitLines = 1
            }

            var endChar = layout.getLineEnd(fitLines - 1, visibleEnd = true)
            if (endChar <= 0) endChar = layout.getLineEnd(fitLines - 1).coerceAtLeast(1)

            if (pageStart < 0) {
                pageStart = sliceStart
                firstPara = block.paragraphIndex
            }
            pageEnd = sliceStart + endChar
            lastPara = block.paragraphIndex
            flushPage()

            sliceStart += endChar
            remaining = remaining.substring(endChar)
            while (remaining.isNotEmpty() && remaining[0].isWhitespace()) {
                sliceStart++
                remaining = remaining.substring(1)
            }
        }
    }
    flushPage()
    return pages
}

private fun findPageForParagraph(pages: List<ReaderPage>, paragraph: Int): Int {
    if (pages.isEmpty()) return 0
    val exact = pages.indexOfFirst { paragraph in it.firstParagraph..it.lastParagraph }
    if (exact >= 0) return exact
    val next = pages.indexOfFirst { it.firstParagraph > paragraph }
    return if (next >= 0) next else pages.lastIndex
}

/**
 * Поиск слова по тапу. Координаты приходят уже в системе координат самого Text,
 * поэтому никаких пересчётов через отступы списка не нужно — выделяется ровно
 * то слово, по которому тапнули.
 */
private fun findWordRange(
    text: String,
    tapOffset: Offset,
    layoutResult: TextLayoutResult
): IntRange? {
    if (text.isEmpty()) return null
    if (tapOffset.y < 0f || tapOffset.y > layoutResult.size.height.toFloat()) return null

    val line = layoutResult.getLineForVerticalPosition(tapOffset.y)
    if (tapOffset.x > layoutResult.getLineRight(line) + 24f) return null

    val rawOffset = offsetAtPosition(layoutResult, tapOffset, text.length)

    val targetOffset = if (
        !text[rawOffset].isLetterOrDigit() &&
        rawOffset > 0 &&
        text[rawOffset - 1].isLetterOrDigit()
    ) {
        rawOffset - 1
    } else {
        rawOffset
    }

    if (!text[targetOffset].isLetterOrDigit()) return null

    val wordRange = layoutResult.getWordBoundary(targetOffset)
    val start = wordRange.min.coerceIn(0, text.length)
    val endExclusive = wordRange.max.coerceIn(0, text.length)
    if (start >= endExclusive) return null

    val wordText = text.substring(start, endExclusive)
    return if (wordText.any { it.isLetterOrDigit() }) {
        start until endExclusive
    } else {
        null
    }
}

private fun offsetAtPosition(
    layoutResult: TextLayoutResult,
    pos: Offset,
    textLength: Int
): Int {
    if (textLength <= 0) return 0
    val clamped = Offset(
        x = pos.x.coerceIn(0f, layoutResult.size.width.toFloat()),
        y = pos.y.coerceIn(0f, (layoutResult.size.height - 1).coerceAtLeast(0).toFloat())
    )
    return layoutResult.getOffsetForPosition(clamped).coerceIn(0, textLength - 1)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    book: Book,
    imagesDir: File? = null,
    settings: ReaderSettingsState,
    onSettingsChange: (ReaderSettingsState) -> Unit,
    onBackClick: () -> Unit,
    onSaveProgress: (Int) -> Unit,
    isWordSaved: (String) -> Boolean,
    onToggleSaveWord: (text: String, translation: String) -> Boolean
) {
    // Системная кнопка "назад" должна возвращать в библиотеку, а не закрывать приложение
    BackHandler { onBackClick() }

    val paragraphs = remember(book.id) {
        if (book.paragraphs.isNotEmpty()) book.paragraphs else listOf("Текст книги не найден.")
    }

    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer(cacheSize = 512)

    // Единый текст книги: абзацы разделены пустой строкой.
    // Страницы — это диапазоны символов в этом тексте.
    val bookContent = remember(book.id, imagesDir) {
        val sb = StringBuilder()
        val blocks = mutableListOf<BookBlock>()
        var hasText = false
        paragraphs.forEachIndexed { index, paragraph ->
            val imageFileName = extractImageMarker(paragraph)
            when {
                imageFileName != null -> {
                    if (imagesDir != null) blocks.add(BookBlock.Image(index, imageFileName))
                }
                paragraph.isBlank() -> Unit
                else -> {
                    if (hasText) sb.append("\n\n")
                    val start = sb.length
                    sb.append(paragraph)
                    blocks.add(BookBlock.Text(index, start, sb.length))
                    hasText = true
                }
            }
        }
        if (blocks.isEmpty()) {
            sb.append("Текст книги не найден.")
            blocks.add(BookBlock.Text(0, 0, sb.length))
        }
        BookContent(sb.toString(), blocks)
    }

    var pages by remember(book.id) { mutableStateOf<List<ReaderPage>>(emptyList()) }
    var pageIndex by remember(book.id) { mutableIntStateOf(0) }
    var isPaginating by remember(book.id) { mutableStateOf(true) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // Выделение живёт в координатах текущей страницы
    var currentSelection by remember(book.id) { mutableStateOf<IntRange?>(null) }
    var displayedTitle by remember(book.id) { mutableStateOf("") }
    var translation by remember(book.id) { mutableStateOf("") }
    var isLoading by remember(book.id) { mutableStateOf(false) }
    var isCurrentSaved by remember(book.id) { mutableStateOf(false) }

    var showChaptersSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }

    val translationCache = remember { mutableStateMapOf<String, String>() }

    val readerBackground = if (settings.themeMode.isSystem) {
        MaterialTheme.colorScheme.background
    } else {
        settings.themeMode.background
    }
    val readerTextColor = if (settings.themeMode.isSystem) {
        MaterialTheme.colorScheme.onBackground
    } else {
        settings.themeMode.textColor
    }
    val highlightColor = if (settings.themeMode.isSystem) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        settings.themeMode.highlightColor
    }
    val readerCardBg = if (settings.themeMode.isSystem) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        settings.themeMode.cardColor
    }
    val readerCardTextColor = if (settings.themeMode.isSystem) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        settings.themeMode.textColor
    }
    val readerFontFamily = settings.fontStyle.fontFamily
    val readerTextAlign: TextAlign = settings.textAlign.compose

    // Один и тот же стиль для замера страниц и для отрисовки — иначе страницы "поплывут"
    val textStyle = TextStyle(
        fontSize = settings.fontSizeSp.sp,
        lineHeight = (settings.fontSizeSp * 1.45f).sp,
        fontFamily = readerFontFamily,
        textAlign = readerTextAlign
    )

    // Разбивка на страницы. При смене шрифта/размера/выравнивания пересобираем,
    // сохраняя место чтения по номеру абзаца.
    LaunchedEffect(
        book.id,
        bookContent,
        viewportSize,
        settings.fontSizeSp,
        settings.fontStyle,
        settings.textAlign,
        density.fontScale
    ) {
        if (viewportSize.width == 0 || viewportSize.height == 0) return@LaunchedEffect

        val textWidthPx = viewportSize.width - with(density) { 32.dp.roundToPx() }
        val textHeightPx = viewportSize.height - with(density) { 16.dp.toPx() }
        if (textWidthPx <= 0 || textHeightPx <= 0f) return@LaunchedEffect

        val anchorParagraph = pages.getOrNull(pageIndex)?.firstParagraph ?: book.currentParagraph

        isPaginating = true
        val newPages = paginateBook(
            fullText = bookContent.fullText,
            blocks = bookContent.blocks,
            measurer = measurer,
            style = textStyle,
            pageWidthPx = textWidthPx,
            pageHeightPx = textHeightPx
        )
        pages = newPages
        pageIndex = findPageForParagraph(newPages, anchorParagraph)
        currentSelection = null
        isPaginating = false
    }

    // Прогресс сохраняем в абзацах — как раньше, библиотека ничего не заметит
    LaunchedEffect(pageIndex, pages) {
        val page = pages.getOrNull(pageIndex) ?: return@LaunchedEffect
        onSaveProgress(page.firstParagraph)
    }

    fun goToPage(index: Int) {
        val clamped = index.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
        if (clamped != pageIndex) {
            pageIndex = clamped
            currentSelection = null
        }
    }

    fun requestTranslation(textToTranslate: String, titleToShow: String) {
        displayedTitle = titleToShow
        isCurrentSaved = isWordSaved(textToTranslate)

        val cached = translationCache[textToTranslate]
        if (cached != null) {
            translation = cached
            isLoading = false
        } else {
            isLoading = true
            translation = ""
            coroutineScope.launch {
                val result = try {
                    translateText(
                        text = textToTranslate,
                        sourceLang = book.language
                    ).also {
                        translationCache[textToTranslate] = it
                    }
                } catch (e: Exception) {
                    "Ошибка: ${e.message}"
                }

                if (displayedTitle == titleToShow) {
                    translation = result
                    isLoading = false
                }
            }
        }
    }

    fun clearSelection() {
        currentSelection = null
        displayedTitle = ""
        translation = ""
        isLoading = false
        isCurrentSaved = false
    }

    val activeSelection = currentSelection
    val currentTitle = displayedTitle
    val showTranslationCard = currentTitle.isNotEmpty() && (isLoading || translation.isNotEmpty())
    val canSaveCurrent = !isLoading && translation.isNotEmpty() && !translation.startsWith("Ошибка:")

    val currentFirstParagraph = pages.getOrNull(pageIndex)?.firstParagraph ?: 0
    val currentChapterTitle = book.chapters.lastOrNull {
        it.paragraphIndex <= currentFirstParagraph
    }?.title ?: book.author

    Scaffold(
        containerColor = readerBackground,
        topBar = {
            Surface(
                color = ReaderChrome.Surface,
                shadowElevation = 10.dp,
                border = BorderStroke(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(ReaderChrome.Border, ReaderChrome.Gold.copy(alpha = 0.35f))
                    )
                )
            ) {
                Column {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            titleContentColor = ReaderChrome.Cream,
                            navigationIconContentColor = ReaderChrome.Gold
                        ),
                        navigationIcon = {
                            IconButton(onClick = onBackClick) {
                                Text(
                                    text = "←",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = ReaderChrome.Gold
                                )
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = book.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ReaderChrome.Cream,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (book.author.isNotBlank()) {
                                    Text(
                                        text = book.author,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ReaderChrome.Tan,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        },
                        actions = {
                            // Мишень — перейти к странице по номеру или проценту книги.
                            // Нарисована вручную (Canvas), чтобы стоять ровно по центру
                            // на одной высоте с шестерёнкой при любом шрифте.
                            IconButton(onClick = { showJumpDialog = true }) {
                                Canvas(modifier = Modifier.size(26.dp)) {
                                    val ringWidth = 2.dp.toPx()
                                    drawCircle(
                                        color = ReaderChrome.Gold,
                                        radius = size.minDimension / 2f - ringWidth / 2f,
                                        style = Stroke(width = ringWidth)
                                    )
                                    drawCircle(
                                        color = ReaderChrome.Gold,
                                        radius = size.minDimension / 8f,
                                        style = Fill
                                    )
                                }
                            }
                            IconButton(onClick = { showSettingsSheet = true }) {
                                Text(
                                    text = "⚙︎",
                                    fontSize = 22.sp,
                                    color = ReaderChrome.Gold
                                )
                            }
                        }
                    )

                    // Тонкая линия-разделитель между шапкой и «Содержанием»
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        ReaderChrome.Border.copy(alpha = 0.9f),
                                        ReaderChrome.Gold.copy(alpha = 0.35f)
                                    )
                                )
                            )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showChaptersSheet = true }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = "☰", color = ReaderChrome.Gold, fontSize = 16.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Содержание",
                            style = MaterialTheme.typography.titleSmall,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.SemiBold,
                            color = ReaderChrome.GoldBright
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // --- ОБЛАСТЬ СТРАНИЦЫ ---
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(pages.size) {
                        val swipeThresholdPx = with(density) { 48.dp.toPx() }
                        var dragTotal = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dragTotal = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                dragTotal += dragAmount
                            },
                            onDragEnd = {
                                when {
                                    dragTotal <= -swipeThresholdPx -> goToPage(pageIndex + 1)
                                    dragTotal >= swipeThresholdPx -> goToPage(pageIndex - 1)
                                }
                            },
                            onDragCancel = { dragTotal = 0f }
                        )
                    }
            ) {
                if (pages.isEmpty()) {
                    if (isPaginating) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = readerTextColor
                        )
                    }
                } else {
                    AnimatedContent(
                        targetState = pageIndex,
                        transitionSpec = {
                            val direction = if (targetState >= initialState) 1 else -1
                            (slideInHorizontally(tween(220)) { it / 4 * direction } +
                                    fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(220)) { -it / 4 * direction } +
                                            fadeOut(tween(220)))
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        label = "readerPage"
                    ) { idx ->
                        when (val page = pages.getOrNull(idx)) {
                            is ReaderPage.TextPage -> {
                                val pageText = remember(page) {
                                    bookContent.fullText.substring(page.start, page.end)
                                }
                                PageTextView(
                                    pageText = pageText,
                                    textStyle = textStyle,
                                    textColor = readerTextColor,
                                    selection = activeSelection,
                                    highlightColor = highlightColor,
                                    onSelectionChange = { currentSelection = it },
                                    onWordTap = { range ->
                                        val cleanWord = pageText.substring(range)
                                            .trim(',', '.', '!', '?', ';', ':', '"', '«', '»', '(', ')', '—')
                                            .lowercase()
                                        if (cleanWord.isNotEmpty()) {
                                            currentSelection = range
                                            requestTranslation(cleanWord, cleanWord)
                                        }
                                    },
                                    onPhraseSelected = { range ->
                                        val phrase = pageText.substring(range)
                                            .replace('\n', ' ')
                                            .replace(whitespaceRegex, " ")
                                            .trim()
                                        if (phrase.isNotEmpty()) {
                                            requestTranslation(phrase, phrase)
                                        }
                                    }
                                )
                            }
                            is ReaderPage.ImagePage -> {
                                if (imagesDir != null) {
                                    ImagePageView(
                                        imageFile = File(imagesDir, page.fileName)
                                    )
                                }
                            }
                            null -> Unit
                        }
                    }
                }

                // Пока карточка перевода открыта, тап в любом месте страницы
                // (мимо самой карточки) закрывает её
                if (showTranslationCard) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) { detectTapGestures { clearSelection() } }
                    )
                }

                // Карточка перевода — поверх страницы, чтобы её появление
                // не меняло размер страницы и не сбивало разбивку
                if (showTranslationCard) {
                    Card(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(16.dp)
                            .pointerInput(Unit) { detectTapGestures { clearSelection() } },
                        colors = CardDefaults.cardColors(containerColor = readerCardBg)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = readerCardTextColor,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))

                                if (isLoading) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(
                                            modifier = Modifier
                                                .width(16.dp)
                                                .height(16.dp),
                                            strokeWidth = 2.dp,
                                            color = readerCardTextColor
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Переводим...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = readerCardTextColor
                                        )
                                    }
                                } else {
                                    Text(
                                        text = translation,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = readerCardTextColor
                                    )
                                }
                            }

                            if (canSaveCurrent) {
                                IconButton(
                                    onClick = {
                                        isCurrentSaved = onToggleSaveWord(currentTitle, translation)
                                    }
                                ) {
                                    Text(
                                        text = if (isCurrentSaved) "★" else "☆",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = if (isCurrentSaved) Color(0xFFFFB300) else readerCardTextColor
                                    )
                                }
                            }

                            IconButton(onClick = { clearSelection() }) {
                                Text(
                                    text = "✕",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = readerCardTextColor
                                )
                            }
                        }
                    }
                }
            }

            // --- ПРОГРЕСС ЧТЕНИЯ (виден всегда; место зарезервировано сразу,
            // чтобы появление панели не меняло высоту страницы) ---
            run {
                val fraction = if (pages.isEmpty()) 0f else (pageIndex + 1f) / pages.size
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 4.dp, bottom = 8.dp)
                ) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = readerTextColor.copy(alpha = 0.55f),
                        trackColor = readerTextColor.copy(alpha = 0.12f)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = currentChapterTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = readerTextColor.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (pages.isEmpty()) {
                                "загрузка..."
                            } else {
                                "стр. ${pageIndex + 1}/${pages.size} · ${(fraction * 100).toInt()}%"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = readerTextColor.copy(alpha = 0.6f)
                        )
                    }
                }
            }
        }
    }

    // --- ОКНО ОГЛАВЛЕНИЯ ---
    if (showChaptersSheet) {
        ModalBottomSheet(
            onDismissRequest = { showChaptersSheet = false },
            containerColor = ReaderChrome.SurfaceLight,
            contentColor = ReaderChrome.Cream,
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = ReaderChrome.Gold.copy(alpha = 0.6f))
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "Оглавление",
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = ReaderChrome.GoldBright
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (book.chapters.isEmpty()) {
                    Text(
                        text = "В этой книге оглавление не найдено.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ReaderChrome.Tan,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    var activeChapterIdx = 0
                    book.chapters.forEachIndexed { idx, ch ->
                        if (ch.paragraphIndex <= currentFirstParagraph) activeChapterIdx = idx
                    }

                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        itemsIndexed(book.chapters) { idx, chapter ->
                            val isCurrent = (idx == activeChapterIdx)
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isCurrent) {
                                    ReaderChrome.Gold
                                } else {
                                    ReaderChrome.Cream
                                },
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showChaptersSheet = false
                                        clearSelection()
                                        goToPage(findPageForParagraph(pages, chapter.paragraphIndex))
                                    }
                                    .padding(vertical = 12.dp, horizontal = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // --- ОКНО НАСТРОЕК ШРИФТА И ТЕМЫ ---
    if (showSettingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            containerColor = ReaderChrome.SurfaceLight,
            contentColor = ReaderChrome.Cream,
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = ReaderChrome.Gold.copy(alpha = 0.6f))
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Настройки чтения",
                    style = MaterialTheme.typography.titleLarge,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    color = ReaderChrome.GoldBright
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Размер текста",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ReaderChrome.Cream
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                val newSize = (settings.fontSizeSp - 2f).coerceAtLeast(14f)
                                onSettingsChange(settings.copy(fontSizeSp = newSize))
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = ReaderChrome.Gold
                            ),
                            border = BorderStroke(1.dp, ReaderChrome.Border)
                        ) { Text("A-") }

                        Text(
                            text = "${settings.fontSizeSp.toInt()}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = ReaderChrome.GoldBright,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )

                        OutlinedButton(
                            onClick = {
                                val newSize = (settings.fontSizeSp + 2f).coerceAtMost(28f)
                                onSettingsChange(settings.copy(fontSizeSp = newSize))
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = ReaderChrome.Gold
                            ),
                            border = BorderStroke(1.dp, ReaderChrome.Border)
                        ) { Text("A+") }
                    }
                }

                // --- ВЫРАВНИВАНИЕ ТЕКСТА ---
                Column {
                    Text(
                        text = "Выравнивание",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ReaderChrome.Cream
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReaderTextAlign.entries.forEach { align ->
                            val isSelected = (settings.textAlign == align)
                            if (isSelected) {
                                Button(
                                    onClick = { onSettingsChange(settings.copy(textAlign = align)) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ReaderChrome.Gold,
                                        contentColor = Color(0xFF2B1E12)
                                    )
                                ) {
                                    Text(
                                        text = align.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onSettingsChange(settings.copy(textAlign = align)) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = ReaderChrome.Cream
                                    ),
                                    border = BorderStroke(1.dp, ReaderChrome.Border)
                                ) {
                                    Text(
                                        text = align.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Column {
                    Text(
                        text = "Тема: ${settings.themeMode.title}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ReaderChrome.Cream
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    val lightThemes = listOf(
                        ReaderThemeMode.SYSTEM,
                        ReaderThemeMode.LIGHT,
                        ReaderThemeMode.SEPIA,
                        ReaderThemeMode.LIGHT_YELLOW,
                        ReaderThemeMode.LIGHT_GREEN,
                        ReaderThemeMode.LIGHT_BLUE
                    )
                    val darkThemes = listOf(
                        ReaderThemeMode.DARK,
                        ReaderThemeMode.DARK_BLUE,
                        ReaderThemeMode.GRAPHITE
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        lightThemes.forEach { mode ->
                            ThemeCircle(
                                mode = mode,
                                isSelected = (settings.themeMode == mode),
                                onClick = { onSettingsChange(settings.copy(themeMode = mode)) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        darkThemes.forEach { mode ->
                            ThemeCircle(
                                mode = mode,
                                isSelected = (settings.themeMode == mode),
                                onClick = { onSettingsChange(settings.copy(themeMode = mode)) }
                            )
                        }
                    }
                }

                Column {
                    Text(
                        text = "Шрифт",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ReaderChrome.Cream
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier.heightIn(max = 200.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val fontRows = ReaderFontStyle.entries.chunked(2)
                        items(fontRows.size) { rowIdx ->
                            val pair = fontRows[rowIdx]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { styleOption ->
                                    val isSelected = (settings.fontStyle == styleOption)
                                    if (isSelected) {
                                        Button(
                                            onClick = { onSettingsChange(settings.copy(fontStyle = styleOption)) },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = ReaderChrome.Gold,
                                                contentColor = Color(0xFF2B1E12)
                                            )
                                        ) {
                                            Text(
                                                text = styleOption.title,
                                                fontFamily = styleOption.fontFamily,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = { onSettingsChange(settings.copy(fontStyle = styleOption)) },
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = ReaderChrome.Cream
                                            ),
                                            border = BorderStroke(1.dp, ReaderChrome.Border)
                                        ) {
                                            Text(
                                                text = styleOption.title,
                                                fontFamily = styleOption.fontFamily,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // --- ОКНО ПЕРЕХОДА ПО НОМЕРУ СТРАНИЦЫ ИЛИ ПРОЦЕНТУ ---
    if (showJumpDialog) {
        JumpToPageDialog(
            pageCount = pages.size,
            currentPageIndex = pageIndex,
            onDismiss = { showJumpDialog = false },
            onJump = { target ->
                clearSelection()
                goToPage(target)
            }
        )
    }
}

/**
 * Одна текстовая страница. Жесты висят прямо на Text, поэтому координаты
 * тапа/пальца совпадают с координатами текста один-в-один.
 * Тап по слову — перевод; тап по пустому месту ничего не делает
 * (листание — только свайпом влево-вправо);
 * долгое нажатие + протяжка — выделение фразы.
 */
@Composable
private fun PageTextView(
    pageText: String,
    textStyle: TextStyle,
    textColor: Color,
    selection: IntRange?,
    highlightColor: Color,
    onSelectionChange: (IntRange?) -> Unit,
    onWordTap: (IntRange) -> Unit,
    onPhraseSelected: (IntRange) -> Unit
) {
    var layoutResult by remember(pageText) { mutableStateOf<TextLayoutResult?>(null) }
    var dragAnchor by remember(pageText) { mutableStateOf<Int?>(null) }
    val latestSelection by rememberUpdatedState(selection)
    val haptic = LocalHapticFeedback.current

    val annotated = remember(pageText, selection, highlightColor) {
        buildAnnotatedString {
            append(pageText)
            if (selection != null && !selection.isEmpty()) {
                addStyle(
                    style = SpanStyle(background = highlightColor),
                    start = selection.first.coerceIn(0, pageText.length),
                    end = (selection.last + 1).coerceIn(0, pageText.length)
                )
            }
        }
    }

    Text(
        text = annotated,
        style = textStyle,
        color = textColor,
        softWrap = true,
        overflow = TextOverflow.Clip,
        onTextLayout = { layoutResult = it },
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(pageText) {
                detectTapGestures { pos ->
                    val layout = layoutResult
                    val range = if (layout != null) findWordRange(pageText, pos, layout) else null
                    if (range != null) {
                        onWordTap(range)
                    }
                }
            }
            .pointerInput(pageText) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { startPos ->
                        val layout = layoutResult ?: return@detectDragGesturesAfterLongPress
                        val range = findWordRange(pageText, startPos, layout)
                            ?: return@detectDragGesturesAfterLongPress
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        dragAnchor = range.first
                        onSelectionChange(range)
                    },
                    onDrag = { change, _ ->
                        val layout = layoutResult ?: return@detectDragGesturesAfterLongPress
                        val anchor = dragAnchor ?: return@detectDragGesturesAfterLongPress
                        change.consume()
                        val offset = offsetAtPosition(layout, change.position, pageText.length)
                        onSelectionChange(minOf(anchor, offset)..maxOf(anchor, offset))
                    },
                    onDragEnd = {
                        dragAnchor = null
                        val sel = latestSelection
                        if (sel != null && !sel.isEmpty()) {
                            onPhraseSelected(sel)
                        }
                    },
                    onDragCancel = {
                        dragAnchor = null
                    }
                )
            }
    )
}

@Composable
private fun ImagePageView(
    imageFile: File
) {
    val bitmap = remember(imageFile.absolutePath) {
        decodeSampledBitmap(imageFile, reqWidth = 1600, reqHeight = 2400)
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Иллюстрация из книги",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(10.dp))
            )
        } else {
            Text(
                text = "Не удалось загрузить иллюстрацию",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Gray
            )
        }
    }
}

private fun decodeSampledBitmap(
    file: File,
    reqWidth: Int,
    reqHeight: Int
): ImageBitmap? {
    if (!file.exists() || !file.isFile) return null
    return try {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(file.absolutePath, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null

        options.inSampleSize = calculateInSampleSize(
            width = options.outWidth,
            height = options.outHeight,
            reqWidth = reqWidth,
            reqHeight = reqHeight
        )
        options.inJustDecodeBounds = false
        BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

private fun calculateInSampleSize(
    width: Int,
    height: Int,
    reqWidth: Int,
    reqHeight: Int
): Int {
    var inSampleSize = 1
    if (height > reqHeight || width > reqWidth) {
        val halfHeight = height / 2
        val halfWidth = width / 2
        while (halfHeight / inSampleSize >= reqHeight || halfWidth / inSampleSize >= reqWidth) {
            inSampleSize *= 2
        }
    }
    return inSampleSize
}

@Composable
private fun ThemeCircle(
    mode: ReaderThemeMode,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val fillBrush = if (mode.isSystem) {
        Brush.linearGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFF222222)),
            start = Offset(0f, 0f),
            end = Offset(120f, 120f)
        )
    } else {
        Brush.linearGradient(listOf(mode.background, mode.background))
    }

    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(fillBrush)
            .border(
                width = if (isSelected) 3.dp else 1.dp,
                color = if (isSelected) {
                    ReaderChrome.Gold
                } else {
                    ReaderChrome.Border.copy(alpha = 0.6f)
                },
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isSelected) {
            val checkColor = if (mode.isDark && !mode.isSystem) Color.White else Color(0xFF1565C0)
            Text(
                text = "✓",
                color = checkColor,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

// ==================== ПЕРЕХОД ПО СТРАНИЦЕ / ПРОЦЕНТУ ====================

private enum class JumpMode(val title: String) {
    PAGE("Страница"),
    PERCENT("Проценты")
}

/**
 * Диалог «Перейти к месту в книге».
 * Можно ввести номер страницы (1..N) или процент прочитанного (0–100) —
 * читалка перелистнёт ровно туда, куда указал пользователь.
 */
@Composable
private fun JumpToPageDialog(
    pageCount: Int,
    currentPageIndex: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit
) {
    var mode by remember { mutableStateOf(JumpMode.PAGE) }
    var input by remember { mutableStateOf("") }

    val pagesReady = pageCount > 0
    val currentPercent = if (pagesReady) {
        (((currentPageIndex + 1f) / pageCount) * 100f).roundToInt()
    } else {
        0
    }

    val number = input.toIntOrNull()
    // Индекс страницы, куда нужно перейти (null — введено что-то некорректное)
    val targetIndex: Int? = when {
        !pagesReady || number == null -> null
        mode == JumpMode.PAGE ->
            if (number in 1..pageCount) number - 1 else null
        else ->
            if (number in 0..100) {
                ((number / 100f) * (pageCount - 1)).roundToInt()
            } else {
                null
            }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ReaderChrome.SurfaceLight,
        titleContentColor = ReaderChrome.GoldBright,
        textContentColor = ReaderChrome.Cream,
        title = {
            Text(
                text = "Перейти к месту в книге",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column {
                Text(
                    text = if (pagesReady) {
                        "Сейчас: стр. ${currentPageIndex + 1} из $pageCount ($currentPercent%)"
                    } else {
                        "Страницы ещё загружаются — подождите немного."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ReaderChrome.Tan
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Переключатель: вводим номер страницы или проценты
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    JumpMode.entries.forEach { option ->
                        val isSelected = (mode == option)
                        if (isSelected) {
                            Button(
                                onClick = { mode = option },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ReaderChrome.Gold,
                                    contentColor = Color(0xFF2B1E12)
                                )
                            ) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { mode = option },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = ReaderChrome.Cream
                                ),
                                border = BorderStroke(1.dp, ReaderChrome.Border)
                            ) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = if (mode == JumpMode.PAGE) "Номер страницы" else "Проценты",
                    style = MaterialTheme.typography.labelMedium,
                    color = ReaderChrome.Tan
                )
                Spacer(modifier = Modifier.height(6.dp))

                OutlinedTextField(
                    value = input,
                    onValueChange = { typed ->
                        input = typed.filter { it.isDigit() }.take(4)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    suffix = {
                        if (mode == JumpMode.PERCENT) {
                            Text("%", color = Color(0xFF5A4632))
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = Color.Black,
                        unfocusedTextColor = Color.Black,
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White,
                        focusedIndicatorColor = ReaderChrome.Gold,
                        unfocusedIndicatorColor = ReaderChrome.Border,
                        cursorColor = Color(0xFF372817)
                    )
                )

                if (pagesReady && input.isNotEmpty() && targetIndex == null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (mode == JumpMode.PAGE) {
                            "Введите номер от 1 до $pageCount"
                        } else {
                            "Введите число от 0 до 100"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFE07856)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    targetIndex?.let(onJump)
                    onDismiss()
                },
                enabled = (targetIndex != null)
            ) {
                Text(
                    text = "Перейти",
                    color = if (targetIndex != null) ReaderChrome.Gold else ReaderChrome.Tan,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Отмена", color = ReaderChrome.Gold)
            }
        }
    )
}
