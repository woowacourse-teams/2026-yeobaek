package com.yeobaek.core.readersettings

data class ReaderLayout(
    val fontSize: Int = ReaderSetting.FONT_SIZE.defaultValue,
    val lineSpacingPercent: Int = ReaderSetting.LINE_SPACING.defaultValue,
    val paragraphSpacing: Int = ReaderSetting.PARAGRAPH_SPACING.defaultValue,
    val horizontalMargin: Int = ReaderSetting.HORIZONTAL_MARGIN.defaultValue,
    val font: ReaderFont = ReaderFont.BuiltIn.RIDIBATANG,
) {
    internal fun hasSameTextMetrics(other: ReaderLayout): Boolean =
        fontSize == other.fontSize &&
            lineSpacingPercent == other.lineSpacingPercent &&
            horizontalMargin == other.horizontalMargin &&
            font == other.font
}

val ReaderSettings.layout: ReaderLayout
    get() = ReaderLayout(
        fontSize = fontSize,
        lineSpacingPercent = lineSpacingPercent,
        paragraphSpacing = paragraphSpacing,
        horizontalMargin = horizontalMargin,
        font = font,
    )
