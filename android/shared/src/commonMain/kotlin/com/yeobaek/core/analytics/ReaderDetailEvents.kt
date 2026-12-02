package com.yeobaek.core.analytics

enum class ReaderDetailAction(val eventName: String) {
    CONTENTS_SHOWN("reader_contents_shown"),
    LOADING_DELAYED("reader_loading_delayed"),
    LOAD_FAILED("reader_load_failed"),
    ENGAGEMENT_CHECKPOINT("reader_engagement_checkpoint"),
    SETTINGS_PAGE_VIEWED("reader_settings_page_viewed"),
    SETTINGS_PAGE_LEFT("reader_settings_page_left"),
    ADJUSTMENT_STARTED("reader_setting_adjustment_started"),
    ADJUSTMENT_FINISHED("reader_setting_adjustment_finished"),
    RESET_CLICKED("reader_settings_reset_clicked"),
    SETTINGS_APPLY_RESULT("reader_settings_apply_result"),
    FONT_OPTION_CLICKED("reader_font_option_clicked"),
    FILE_PICKER_OPENED("reader_font_file_picker_opened"),
    FILE_PICKER_CLOSED("reader_font_file_picker_closed"),
    FONT_VALIDATION_RESULT("reader_font_validation_result"),
    FONT_PREVIEW_ACTION("reader_font_preview_action"),
    FONT_IMPORT_RESULT("reader_font_import_result"),
    FONT_DELETE_REQUESTED("reader_font_delete_requested"),
    FONT_DELETE_CANCELLED("reader_font_delete_cancelled"),
    FONT_DELETE_RESULT("reader_font_delete_result"),
    BARS_TOGGLED("reader_bars_toggled"),
    BARS_HIDDEN_PERIOD_ENDED("reader_bars_hidden_period_ended"),
    CHAPTER_NAVIGATION_RESULT("reader_chapter_navigation_result"),
    CHAPTER_TITLE_SHOWN("reader_chapter_title_shown"),
}

class ReaderDetailEvent(
    val action: ReaderDetailAction,
    properties: Map<String, Any> = emptyMap(),
) : AnalyticsEvent {
    override val name: String = action.eventName
    override val properties: Map<String, Any> = mapOf("event_schema_version" to 1) + properties
}
