package com.yeobaek.core.readersettings

enum class ReaderTheme(val value: String) {
    WHITE("white"),
    DEFAULT("default"),
    DARK("dark"),
}

enum class ReaderSetting(val key: String, val options: List<Int>, val defaultValue: Int) {
    FONT_SIZE("readerFontSize", (14..26 step 2).toList(), 18),
    LINE_SPACING("readerLineSpacingPercent", (120..240 step 20).toList(), 200),
    PARAGRAPH_SPACING("readerParagraphSpacing", (0..64 step 4).toList(), 32),
    VERTICAL_MARGIN("readerVerticalMargin", (0..64 step 4).toList(), 0),
    HORIZONTAL_MARGIN("readerHorizontalMargin", (12..64 step 4).toList(), 36),
}

data class ReaderSettings(
    val fontSize: Int = ReaderSetting.FONT_SIZE.defaultValue,
    val lineSpacingPercent: Int = ReaderSetting.LINE_SPACING.defaultValue,
    val paragraphSpacing: Int = ReaderSetting.PARAGRAPH_SPACING.defaultValue,
    val verticalMargin: Int = ReaderSetting.VERTICAL_MARGIN.defaultValue,
    val horizontalMargin: Int = ReaderSetting.HORIZONTAL_MARGIN.defaultValue,
    val theme: ReaderTheme = ReaderTheme.DEFAULT,
) {
    operator fun get(setting: ReaderSetting): Int = when (setting) {
        ReaderSetting.FONT_SIZE -> fontSize
        ReaderSetting.LINE_SPACING -> lineSpacingPercent
        ReaderSetting.PARAGRAPH_SPACING -> paragraphSpacing
        ReaderSetting.VERTICAL_MARGIN -> verticalMargin
        ReaderSetting.HORIZONTAL_MARGIN -> horizontalMargin
    }

    fun with(setting: ReaderSetting, value: Int): ReaderSettings {
        if (value !in setting.options) return this
        return when (setting) {
            ReaderSetting.FONT_SIZE -> copy(fontSize = value)
            ReaderSetting.LINE_SPACING -> copy(lineSpacingPercent = value)
            ReaderSetting.PARAGRAPH_SPACING -> copy(paragraphSpacing = value)
            ReaderSetting.VERTICAL_MARGIN -> copy(verticalMargin = value)
            ReaderSetting.HORIZONTAL_MARGIN -> copy(horizontalMargin = value)
        }
    }
}
