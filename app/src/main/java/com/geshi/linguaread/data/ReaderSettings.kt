package com.geshi.linguaread.data

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign

enum class ReaderThemeMode(
    val title: String,
    val isDark: Boolean,
    val isSystem: Boolean = false,
    val background: Color = Color.Unspecified,
    val textColor: Color = Color.Unspecified,
    val highlightColor: Color = Color.Unspecified,
    val cardColor: Color = Color.Unspecified
) {
    SYSTEM(
        title = "Авто (как в телефоне)",
        isDark = false,
        isSystem = true
    ),
    LIGHT(
        title = "День (белый)",
        isDark = false,
        background = Color(0xFFFFFFFF),
        textColor = Color(0xFF1A1A1A),
        highlightColor = Color(0xFFBBDEFB),
        cardColor = Color(0xFFE3F2FD)
    ),
    SEPIA(
        title = "Сепия (кремовый)",
        isDark = false,
        background = Color(0xFFF4ECD8),
        textColor = Color(0xFF3B2F2F),
        highlightColor = Color(0xFFFFD54F),
        cardColor = Color(0xFFE6DAC0)
    ),
    LIGHT_YELLOW(
        title = "Светло-жёлтый",
        isDark = false,
        background = Color(0xFFFFF9DB),
        textColor = Color(0xFF2C2A20),
        highlightColor = Color(0xFFFFE082),
        cardColor = Color(0xFFF5EBC0)
    ),
    LIGHT_GREEN(
        title = "Светло-зелёный",
        isDark = false,
        background = Color(0xFFE8F5E9),
        textColor = Color(0xFF1B3320),
        highlightColor = Color(0xFFA5D6A7),
        cardColor = Color(0xFFD0EBD2)
    ),
    LIGHT_BLUE(
        title = "Нежно-голубой",
        isDark = false,
        background = Color(0xFFE8F1F8),
        textColor = Color(0xFF1A2B3C),
        highlightColor = Color(0xFF90CAF9),
        cardColor = Color(0xFFD2E4F3)
    ),
    DARK(
        title = "Ночь (чёрный)",
        isDark = true,
        background = Color(0xFF121212),
        textColor = Color(0xFFE0E0E0),
        highlightColor = Color(0xFF2C4A6E),
        cardColor = Color(0xFF242424)
    ),
    DARK_BLUE(
        title = "Тёмно-синий",
        isDark = true,
        background = Color(0xFF16202C),
        textColor = Color(0xFFD4E2F0),
        highlightColor = Color(0xFF2D4D6E),
        cardColor = Color(0xFF213042)
    ),
    GRAPHITE(
        title = "Графит (тёплый тёмный)",
        isDark = true,
        background = Color(0xFF1F1B18),
        textColor = Color(0xFFDDD3C7),
        highlightColor = Color(0xFF524336),
        cardColor = Color(0xFF2E2823)
    )
}

enum class ReaderFontStyle(
    val title: String,
    val fontFamily: FontFamily
) {
    SERIF("Книжный", FontFamily.Serif),
    SANS("Обычный", FontFamily.SansSerif),
    LIGHT("Тонкий", FontFamily(Typeface.create("sans-serif-light", Typeface.NORMAL))),
    MEDIUM("Плотный", FontFamily(Typeface.create("sans-serif-medium", Typeface.NORMAL))),
    CONDENSED("Узкий", FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))),
    SERIF_BOLD("Книжный жирный", FontFamily(Typeface.create("serif", Typeface.BOLD))),
    SERIF_ITALIC("Книжный курсив", FontFamily(Typeface.create("serif", Typeface.ITALIC))),
    SERIF_MONO("Книжный моно", FontFamily(Typeface.create("serif-monospace", Typeface.NORMAL))),
    MONO("Моно", FontFamily.Monospace),
    CURSIVE("Рукописный", FontFamily.Cursive)
}

// Выравнивание текста в читалке
enum class ReaderTextAlign(
    val title: String,
    val compose: TextAlign
) {
    LEFT("Слева", TextAlign.Start),
    CENTER("Центр", TextAlign.Center),
    JUSTIFY("Ширина", TextAlign.Justify),
    RIGHT("Справа", TextAlign.End)
}

data class ReaderSettingsState(
    val fontSizeSp: Float = 18f,
    val fontStyle: ReaderFontStyle = ReaderFontStyle.SERIF,
    val themeMode: ReaderThemeMode = ReaderThemeMode.SYSTEM,
    // По умолчанию — по ширине, как в бумажной книге
    val textAlign: ReaderTextAlign = ReaderTextAlign.JUSTIFY
)

class ReaderSettings(context: Context) {
    private val prefs = context.getSharedPreferences("reader_settings", Context.MODE_PRIVATE)

    fun load(): ReaderSettingsState {
        val size = prefs.getFloat("font_size", 18f).coerceIn(14f, 28f)
        val font = ReaderFontStyle.entries.firstOrNull {
            it.name == prefs.getString("font_style", ReaderFontStyle.SERIF.name)
        } ?: ReaderFontStyle.SERIF
        val theme = ReaderThemeMode.entries.firstOrNull {
            it.name == prefs.getString("theme_mode", ReaderThemeMode.SYSTEM.name)
        } ?: ReaderThemeMode.SYSTEM
        val align = ReaderTextAlign.entries.firstOrNull {
            it.name == prefs.getString("text_align", ReaderTextAlign.JUSTIFY.name)
        } ?: ReaderTextAlign.JUSTIFY

        return ReaderSettingsState(
            fontSizeSp = size,
            fontStyle = font,
            themeMode = theme,
            textAlign = align
        )
    }

    fun save(state: ReaderSettingsState) {
        prefs.edit()
            .putFloat("font_size", state.fontSizeSp)
            .putString("font_style", state.fontStyle.name)
            .putString("theme_mode", state.themeMode.name)
            .putString("text_align", state.textAlign.name)
            .apply()
    }
}