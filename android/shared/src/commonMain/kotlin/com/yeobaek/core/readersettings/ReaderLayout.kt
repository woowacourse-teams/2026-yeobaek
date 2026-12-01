package com.yeobaek.core.readersettings

data class ReaderLayout(
    val fontSize: Int = ReaderSetting.FONT_SIZE.defaultValue,
    val lineSpacingPercent: Int = ReaderSetting.LINE_SPACING.defaultValue,
    val paragraphSpacing: Int = ReaderSetting.PARAGRAPH_SPACING.defaultValue,
    val verticalMargin: Int = ReaderSetting.VERTICAL_MARGIN.defaultValue,
    val horizontalMargin: Int = ReaderSetting.HORIZONTAL_MARGIN.defaultValue,
) {
    internal fun hasSameTextMetrics(other: ReaderLayout): Boolean =
        fontSize == other.fontSize &&
            lineSpacingPercent == other.lineSpacingPercent &&
            horizontalMargin == other.horizontalMargin
}

val ReaderSettings.layout: ReaderLayout
    get() = ReaderLayout(
        fontSize = fontSize,
        lineSpacingPercent = lineSpacingPercent,
        paragraphSpacing = paragraphSpacing,
        verticalMargin = verticalMargin,
        horizontalMargin = horizontalMargin,
    )
