package com.geshi.linguaread.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geshi.linguaread.data.ReaderFontStyle
import com.geshi.linguaread.data.ReaderSettingsState
import com.geshi.linguaread.data.ReaderTextAlign
import com.geshi.linguaread.data.ReaderThemeMode
import com.geshi.linguaread.data.translateText
import com.geshi.linguaread.model.Book
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File

private data class TextSelection(
    val startParagraph: Int,
    val startOffset: Int,
    val endParagraph: Int,
    val endOffset: Int
)

private fun extractImageMarker(paragraph: String): String? {
    if (paragraph.startsWith("[[IMG:") && paragraph.endsWith("]]")) {
        return paragraph.removePrefix("[[IMG:").removeSuffix("]]").trim()
    }
    return null
}

private fun extractMultiParagraphPhrase(
    paragraphs: List<String>,
    sel: TextSelection
): String {
    val parts = mutableListOf<String>()
    for (i in sel.startParagraph..sel.endParagraph) {
        // Защита: выделение могло остаться от предыдущего списка абзацев
        if (i !in paragraphs.indices) continue
        val text = paragraphs[i]
        if (text.isEmpty() || extractImageMarker(text) != null) continue
        val slice = when (i) {
            sel.startParagraph -> text.substring(sel.startOffset.coerceIn(0, text.length))
            sel.endParagraph -> text.substring(0, (sel.endOffset + 1).coerceIn(0, text.length))
            else -> text
        }
        val trimmed = slice.trim()
        if (trimmed.isNotEmpty()) {
            parts.add(trimmed)
        }
    }
    return parts.joinToString(" ")
}

private fun findWordRange(
    paragraph: String,
    tapOffset: Offset,
    layoutResult: TextLayoutResult
): IntRange? {
    if (paragraph.isEmpty() || extractImageMarker(paragraph) != null) return null

    val line = layoutResult.getLineForVerticalPosition(tapOffset.y)
    if (tapOffset.x > layoutResult.getLineRight(line) + 24f) return null

    val rawOffset = layoutResult.getOffsetForPosition(tapOffset)
        .coerceIn(0, paragraph.lastIndex)

    val targetOffset = if (
        !paragraph[rawOffset].isLetterOrDigit() &&
        rawOffset > 0 &&
        paragraph[rawOffset - 1].isLetterOrDigit()
    ) {
        rawOffset - 1
    } else {
        rawOffset
    }

    val wordRange = layoutResult.getWordBoundary(targetOffset)
    val start = wordRange.min.coerceIn(0, paragraph.length)
    val endExclusive = wordRange.max.coerceIn(0, paragraph.length)
    if (start >= endExclusive) return null

    val wordText = paragraph.substring(start, endExclusive)
    return if (wordText.any { it.isLetterOrDigit() }) {
        start until endExclusive
    } else {
        null
    }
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

    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    // Ключ book.id обязателен: при открытии другой книги выделение и лэйауты старые
    val paragraphLayouts = remember(book.id) { mutableMapOf<Int, TextLayoutResult>() }

    var currentSelection by remember(book.id) { mutableStateOf<TextSelection?>(null) }
    var displayedTitle by remember(book.id) { mutableStateOf("") }
    var translation by remember(book.id) { mutableStateOf("") }
    var isLoading by remember(book.id) { mutableStateOf(false) }
    var isCurrentSaved by remember(book.id) { mutableStateOf(false) }

    var showChaptersSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val translationCache = remember { mutableStateMapOf<String, String>() }

    val isDraggingState = remember { mutableStateOf(false) }
    val dragPosState = remember { mutableStateOf(Offset.Zero) }
    val viewportHeightState = remember { mutableStateOf(0) }

    LaunchedEffect(book.id) {
        if (book.currentParagraph > 0) {
            val targetItem = (book.currentParagraph + 1).coerceAtMost(paragraphs.lastIndex + 1)
            listState.scrollToItem(targetItem)
        }

        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { firstVisible ->
                val totalItems = paragraphs.size + 1
                val isAtBottom = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index == totalItems - 1
                val currentPara = if (isAtBottom) {
                    paragraphs.lastIndex
                } else {
                    (firstVisible - 1).coerceAtLeast(0)
                }
                onSaveProgress(currentPara)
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

    fun findParagraphAndWord(screenPos: Offset): Pair<Int, IntRange>? {
        val layoutInfo = listState.layoutInfo
        val visibleParagraphs = layoutInfo.visibleItemsInfo.mapNotNull { item ->
            val idx = (item.key as? String)?.removePrefix("para_")?.toIntOrNull()
            if (idx != null && idx in paragraphs.indices) item to idx else null
        }
        if (visibleParagraphs.isEmpty()) return null

        val directMatch = visibleParagraphs.firstOrNull { (item, _) ->
            screenPos.y in item.offset.toFloat()..(item.offset + item.size).toFloat()
        }

        if (directMatch != null) {
            val (item, idx) = directMatch
            if (extractImageMarker(paragraphs[idx]) != null) return null
            val layout = paragraphLayouts[idx] ?: return null
            val localPos = Offset(
                x = screenPos.x - layoutInfo.beforeContentPadding,
                y = screenPos.y - item.offset
            )
            val wordRange = findWordRange(paragraphs[idx], localPos, layout)
            return if (wordRange != null) idx to wordRange else null
        }

        val nearest = visibleParagraphs.minBy { (item, _) ->
            val center = item.offset + item.size / 2f
            kotlin.math.abs(screenPos.y - center)
        }
        val (item, idx) = nearest
        if (extractImageMarker(paragraphs[idx]) != null) return null
        val layout = paragraphLayouts[idx] ?: return null

        val edgePos = if (screenPos.y < item.offset) {
            Offset(0f, 0f)
        } else {
            Offset(layout.size.width.toFloat(), layout.size.height.toFloat())
        }
        val wordRange = findWordRange(paragraphs[idx], edgePos, layout)
        return if (wordRange != null) idx to wordRange else null
    }

    fun updateDragEnd(screenPos: Offset) {
        val anchor = currentSelection ?: return
        val hit = findParagraphAndWord(screenPos) ?: return
        val (hitPara, hitRange) = hit

        currentSelection = normalizeSelection(
            TextSelection(
                startParagraph = anchor.startParagraph,
                startOffset = anchor.startOffset,
                endParagraph = hitPara,
                endOffset = hitRange.last
            )
        )
    }

    LaunchedEffect(paragraphs) {
        val edgeZonePx = with(density) { 72.dp.toPx() }
        val scrollSpeedPx = 18f
        while (true) {
            if (isDraggingState.value && viewportHeightState.value > 0) {
                val pos = dragPosState.value
                val height = viewportHeightState.value.toFloat()
                val delta = when {
                    pos.y > height - edgeZonePx -> scrollSpeedPx
                    pos.y < edgeZonePx -> -scrollSpeedPx
                    else -> 0f
                }
                if (delta != 0f) {
                    listState.scrollBy(delta)
                    updateDragEnd(pos)
                }
            }
            delay(16L)
        }
    }

    val isDarkReader = if (settings.themeMode.isSystem) {
        isSystemInDarkTheme()
    } else {
        settings.themeMode.isDark
    }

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

    Scaffold(
        containerColor = readerBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = readerBackground,
                    titleContentColor = readerTextColor,
                    navigationIconContentColor = readerTextColor
                ),
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Text(
                            text = "←",
                            style = MaterialTheme.typography.titleLarge,
                            color = readerTextColor
                        )
                    }
                },
                title = {
                    Text(
                        text = book.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    TextButton(onClick = { showChaptersSheet = true }) {
                        Text(text = "Главы", color = readerTextColor)
                    }
                    TextButton(onClick = { showSettingsSheet = true }) {
                        Text(text = "Aa", color = readerTextColor, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    ) { innerPadding ->
        val activeSelection = currentSelection
        val currentTitle = displayedTitle
        val showTranslationCard = currentTitle.isNotEmpty() && (isLoading || translation.isNotEmpty())
        val canSaveCurrent = !isLoading && translation.isNotEmpty() && !translation.startsWith("Ошибка:")

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { viewportHeightState.value = it.height }
                    .pointerInput(paragraphs) {
                        detectTapGestures(
                            onTap = { tapPos ->
                                val hit = findParagraphAndWord(tapPos) ?: return@detectTapGestures
                                val (paraIdx, wordRange) = hit
                                val rawWord = paragraphs[paraIdx].substring(wordRange)
                                val cleanWord = rawWord
                                    .trim(',', '.', '!', '?', ';', ':', '"', '«', '»', '(', ')', '—')
                                    .lowercase()
                                if (cleanWord.isNotEmpty()) {
                                    currentSelection = TextSelection(
                                        startParagraph = paraIdx,
                                        startOffset = wordRange.first,
                                        endParagraph = paraIdx,
                                        endOffset = wordRange.last
                                    )
                                    requestTranslation(
                                        textToTranslate = cleanWord,
                                        titleToShow = cleanWord
                                    )
                                }
                            }
                        )
                    }
                    .pointerInput(paragraphs) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startPos ->
                                val hit = findParagraphAndWord(startPos)
                                if (hit != null) {
                                    val (paraIdx, wordRange) = hit
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    isDraggingState.value = true
                                    dragPosState.value = startPos
                                    currentSelection = TextSelection(
                                        startParagraph = paraIdx,
                                        startOffset = wordRange.first,
                                        endParagraph = paraIdx,
                                        endOffset = wordRange.last
                                    )
                                }
                            },
                            onDrag = { change, _ ->
                                if (!isDraggingState.value) return@detectDragGesturesAfterLongPress
                                change.consume()
                                dragPosState.value = change.position
                                updateDragEnd(change.position)
                            },
                            onDragEnd = {
                                isDraggingState.value = false
                                val finalSel = currentSelection
                                if (finalSel != null) {
                                    val phrase = extractMultiParagraphPhrase(paragraphs, finalSel)
                                    if (phrase.isNotEmpty()) {
                                        requestTranslation(
                                            textToTranslate = phrase,
                                            titleToShow = phrase
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                isDraggingState.value = false
                            }
                        )
                    },
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "author") {
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.labelLarge,
                        color = readerTextColor.copy(alpha = 0.7f),
                        textAlign = readerTextAlign,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                items(
                    count = paragraphs.size,
                    key = { index -> "para_$index" }
                ) { index ->
                    val paragraph = paragraphs[index]
                    val imageFileName = extractImageMarker(paragraph)

                    if (imageFileName != null) {
                        if (imagesDir != null) {
                            BookImageItem(
                                imageFile = File(imagesDir, imageFileName),
                                isDark = isDarkReader
                            )
                        }
                    } else {
                        var startOff: Int? = null
                        var endOff: Int? = null
                        if (activeSelection != null && index in activeSelection.startParagraph..activeSelection.endParagraph) {
                            when {
                                activeSelection.startParagraph == activeSelection.endParagraph -> {
                                    startOff = activeSelection.startOffset
                                    endOff = activeSelection.endOffset
                                }
                                index == activeSelection.startParagraph -> {
                                    startOff = activeSelection.startOffset
                                    endOff = paragraph.lastIndex
                                }
                                index == activeSelection.endParagraph -> {
                                    startOff = 0
                                    endOff = activeSelection.endOffset
                                }
                                else -> {
                                    startOff = 0
                                    endOff = paragraph.lastIndex
                                }
                            }
                        }

                        ReaderParagraph(
                            paragraph = paragraph,
                            fontSizeSp = settings.fontSizeSp,
                            fontFamily = readerFontFamily,
                            textColor = readerTextColor,
                            textAlign = readerTextAlign,
                            startOffset = startOff,
                            endOffset = endOff,
                            highlightColor = highlightColor,
                            onTextLayoutReady = { layout -> paragraphLayouts[index] = layout }
                        )
                    }
                }
            }

            if (showTranslationCard) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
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
    }

    // --- ОКНО ОГЛАВЛЕНИЯ ---
    if (showChaptersSheet) {
        ModalBottomSheet(onDismissRequest = { showChaptersSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "Оглавление",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (book.chapters.isEmpty()) {
                    Text(
                        text = "В этой книге оглавление не найдено.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    val currentParaIndex = (listState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                    var activeChapterIdx = 0
                    book.chapters.forEachIndexed { idx, ch ->
                        if (ch.paragraphIndex <= currentParaIndex) activeChapterIdx = idx
                    }

                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        itemsIndexed(book.chapters) { idx, chapter ->
                            val isCurrent = (idx == activeChapterIdx)
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showChaptersSheet = false
                                        clearSelection()
                                        coroutineScope.launch {
                                            val targetItem = (chapter.paragraphIndex + 1)
                                                .coerceAtMost(paragraphs.lastIndex + 1)
                                            listState.scrollToItem(targetItem)
                                        }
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
        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Настройки чтения",
                    style = MaterialTheme.typography.titleLarge
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "Размер текста", style = MaterialTheme.typography.bodyLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = {
                                val newSize = (settings.fontSizeSp - 2f).coerceAtLeast(14f)
                                onSettingsChange(settings.copy(fontSizeSp = newSize))
                            }
                        ) { Text("A-") }

                        Text(
                            text = "${settings.fontSizeSp.toInt()}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )

                        OutlinedButton(
                            onClick = {
                                val newSize = (settings.fontSizeSp + 2f).coerceAtMost(28f)
                                onSettingsChange(settings.copy(fontSizeSp = newSize))
                            }
                        ) { Text("A+") }
                    }
                }

                // --- ВЫРАВНИВАНИЕ ТЕКСТА ---
                Column {
                    Text(text = "Выравнивание", style = MaterialTheme.typography.bodyLarge)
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
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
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
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)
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
                        style = MaterialTheme.typography.bodyLarge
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
                    Text(text = "Шрифт", style = MaterialTheme.typography.bodyLarge)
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
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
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
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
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
}

@Composable
private fun BookImageItem(
    imageFile: File,
    isDark: Boolean
) {
    val bitmap = remember(imageFile.absolutePath) {
        decodeSampledBitmap(imageFile, reqWidth = 1200, reqHeight = 1800)
    }

    if (bitmap != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isDark) Color(0xFF2A2A2A) else Color(0x14000000)
            ) {
                Image(
                    bitmap = bitmap,
                    contentDescription = "Иллюстрация из книги",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            }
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
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Gray.copy(alpha = 0.5f)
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

private fun normalizeSelection(sel: TextSelection): TextSelection {
    return if (sel.startParagraph < sel.endParagraph ||
        (sel.startParagraph == sel.endParagraph && sel.startOffset <= sel.endOffset)
    ) {
        sel
    } else {
        TextSelection(
            startParagraph = sel.endParagraph,
            startOffset = sel.endOffset,
            endParagraph = sel.startParagraph,
            endOffset = sel.startOffset
        )
    }
}

@Composable
private fun ReaderParagraph(
    paragraph: String,
    fontSizeSp: Float,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    textColor: Color,
    textAlign: TextAlign,
    startOffset: Int?,
    endOffset: Int?,
    highlightColor: Color,
    onTextLayoutReady: (TextLayoutResult) -> Unit
) {
    val styledText = remember(paragraph, startOffset, endOffset, highlightColor) {
        buildAnnotatedString {
            append(paragraph)
            if (startOffset != null && endOffset != null && startOffset <= endOffset) {
                addStyle(
                    style = SpanStyle(background = highlightColor),
                    start = startOffset.coerceIn(0, paragraph.length),
                    end = (endOffset + 1).coerceIn(0, paragraph.length)
                )
            }
        }
    }

    Text(
        text = styledText,
        color = textColor,
        fontFamily = fontFamily,
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * 1.45f).sp,
        textAlign = textAlign,
        onTextLayout = onTextLayoutReady,
        modifier = Modifier.fillMaxWidth()
    )
}