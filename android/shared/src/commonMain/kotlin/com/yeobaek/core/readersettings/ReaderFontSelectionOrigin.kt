package com.yeobaek.core.readersettings

enum class ReaderFontSelectionOrigin(val value: String) {
    DEFAULT("default"),
    USER("user"),
    RESET("reset"),
    MIGRATION("migration"),
    FALLBACK("fallback"),
    UNKNOWN("unknown"),
}
