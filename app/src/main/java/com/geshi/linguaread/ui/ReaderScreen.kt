package com.geshi.linguaread.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.geshi.linguaread.data.translateText
import com.geshi.linguaread.model.Book
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Теперь выделение может начинаться в одном абзаце, а заканчиваться в другом!
private data class TextSelection(
    val startParagraph: Int,
    val startOffset: Int,
    val endParagraph: Int,
    val endOffset: Int
)

// Собирает текст фразы сразу через несколько абзацев
private fun extractMultiParagraphPhrase(
    paragraphs: List<String>,
    sel: TextSelection
): String {
    val parts = mutableListOf<String>()
    for (i in sel.startParagraph..sel.endParagraph) {
        val text = paragraphs[i]
        if (text.isEmpty()) continue
        val slice = when (i) {
            sel.startParagraph -> text.substring(sel.startOffset)
            sel.endParagraph -> text.substring(0, sel.endOffset + 1)
            else -> text // промежуточные абзацы берём целиком
        }
        val trimmed = slice.trim()
        if (trimmed.isNotEmpty()) {
            parts.add(trimmed)
        }
    }
    return parts.joinToString(" ")
}

// Находит границы слова по координатам внутри одного абзаца
private fun findWordRange(
    paragraph: String,
    tapOffset: Offset,
    layoutResult: TextLayoutResult
): IntRange? {
    if (paragraph.isEmpty()) return null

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
    onBackClick: () -> Unit
) {
    val paragraphs = remember(book) {
        if (book.paragraphs.isNotEmpty()) {
            book.paragraphs
        } else {
            listOf(
                "In a hole in the ground there lived a hobbit. " +
                        "It was a comfortable hole with a round green door and a bright warm kitchen inside.",
                "Bilbo was very rich and very peculiar, and had been the wonder of the Shire for sixty years."
            )
        }
    }

    val listState = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    // Храним координаты букв каждого видимого абзаца по его номеру
    val paragraphLayouts = remember { mutableMapOf<Int, TextLayoutResult>() }

    var currentSelection by remember { mutableStateOf<TextSelection?>(null) }
    var displayedTitle by remember { mutableStateOf("") }
    var translation by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    val translationCache = remember { mutableStateMapOf<String, String>() }

    // Вспомогательные состояния для автопрокрутки во время выделения
    val isDraggingState = remember { mutableStateOf(false) }
    val dragPosState = remember { mutableStateOf(Offset.Zero) }
    val viewportHeightState = remember { mutableStateOf(0) }

    fun requestTranslation(textToTranslate: String, titleToShow: String) {
        displayedTitle = titleToShow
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
    }

    // По координате пальца на экране находит нужный абзац и слово под пальцем!
    fun findParagraphAndWord(screenPos: Offset): Pair<Int, IntRange>? {
        val layoutInfo = listState.layoutInfo
        // Отбираем только видимые абзацы (пропускаем шапку с именем автора)
        val visibleParagraphs = layoutInfo.visibleItemsInfo.mapNotNull { item ->
            val idx = (item.key as? String)?.removePrefix("para_")?.toIntOrNull()
            if (idx != null && idx in paragraphs.indices) item to idx else null
        }
        if (visibleParagraphs.isEmpty()) return null

        // 1. Ищем абзац, в вертикальные границы которого попал палец
        val directMatch = visibleParagraphs.firstOrNull { (item, _) ->
            screenPos.y in item.offset.toFloat()..(item.offset + item.size).toFloat()
        }

        if (directMatch != null) {
            val (item, idx) = directMatch
            val layout = paragraphLayouts[idx] ?: return null
            val localPos = Offset(
                x = screenPos.x - layoutInfo.beforeContentPadding,
                y = screenPos.y - item.offset
            )
            val wordRange = findWordRange(paragraphs[idx], localPos, layout)
            return if (wordRange != null) idx to wordRange else null
        }

        // 2. Если палец попал в промежуток между абзацами — берём ближайший абзац
        val nearest = visibleParagraphs.minBy { (item, _) ->
            val center = item.offset + item.size / 2f
            kotlin.math.abs(screenPos.y - center)
        }
        val (item, idx) = nearest
        val layout = paragraphLayouts[idx] ?: return null

        val edgePos = if (screenPos.y < item.offset) {
            Offset(0f, 0f) // начало абзаца
        } else {
            Offset(layout.size.width.toFloat(), layout.size.height.toFloat()) // конец абзаца
        }
        val wordRange = findWordRange(paragraphs[idx], edgePos, layout)
        return if (wordRange != null) idx to wordRange else null
    }

    // Обновляет конец выделяемой фразы при движении пальца или автопрокрутке
    fun updateDragEnd(screenPos: Offset) {
        val anchor = currentSelection ?: return
        val hit = findParagraphAndWord(screenPos) ?: return
        val (hitPara, hitRange) = hit

        val normalized = normalizeSelection(
            TextSelection(
                startParagraph = anchor.startParagraph,
                startOffset = anchor.startOffset,
                endParagraph = hitPara,
                endOffset = hitRange.last
            )
        )
        currentSelection = normalized
    }

    // Автопрокрутка книги, если во время выделения держать палец у верхнего/нижнего края
    LaunchedEffect(paragraphs) {
        val edgeZonePx = with(density) { 72.dp.toPx() }
        val scrollSpeedPx = 18f
        while (true) {
            if (isDraggingState.value && viewportHeightState.value > 0) {
                val pos = dragPosState.value
                val height = viewportHeightState.value.toFloat()
                val delta = when {
                    pos.y > height - edgeZonePx -> scrollSpeedPx   // палец внизу -> листаем вниз
                    pos.y < edgeZonePx -> -scrollSpeedPx           // палец вверху -> листаем вверх
                    else -> 0f
                }
                if (delta != 0f) {
                    listState.scrollBy(delta)
                    updateDragEnd(pos)
                }
            }
            delay(16L) // ~60 раз в секунду
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Text(
                            text = "←",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                title = {
                    Text(
                        text = book.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    ) { innerPadding ->
        val activeSelection = currentSelection
        val currentTitle = displayedTitle
        val showTranslationCard = currentTitle.isNotEmpty() && (isLoading || translation.isNotEmpty())
        val highlightColor = MaterialTheme.colorScheme.primaryContainer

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
                    // 1. Короткий тычок по любому слову -> переводим одно слово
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
                    // 2. Долгое нажатие + ведение пальца через сколько угодно абзацев!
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
                                change.consume() // не даём книге прокручиваться от движения, пока выделяем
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                items(
                    count = paragraphs.size,
                    key = { index -> "para_$index" }
                ) { index ->
                    val paragraph = paragraphs[index]

                    // Вычисляем, какая часть этого абзаца должна быть подсвечена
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
                        startOffset = startOff,
                        endOffset = endOff,
                        highlightColor = highlightColor,
                        onTextLayoutReady = { layout -> paragraphLayouts[index] = layout }
                    )
                }
            }

            // Нижняя карточка с переводом
            if (showTranslationCard) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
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
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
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
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Переводим...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            } else {
                                Text(
                                    text = translation,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        IconButton(onClick = { clearSelection() }) {
                            Text(
                                text = "✕",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

// Упорядочивает начало и конец выделения (если тянули снизу вверх — меняет их местами)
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
                    start = startOffset,
                    end = endOffset + 1
                )
            }
        }
    }

    Text(
        text = styledText,
        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
        onTextLayout = onTextLayoutReady,
        modifier = Modifier.fillMaxWidth()
    )
}