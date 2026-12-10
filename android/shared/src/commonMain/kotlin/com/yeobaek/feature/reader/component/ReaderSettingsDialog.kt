package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_close
import android.shared.generated.resources.reader_settings_close
import android.shared.generated.resources.reader_settings_reset
import android.shared.generated.resources.reader_settings_title
import android.shared.generated.resources.reader_theme_dark
import android.shared.generated.resources.reader_theme_default
import android.shared.generated.resources.reader_theme_white
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.analytics.ReaderDetailAction
import com.yeobaek.core.designsystem.theme.colorScheme
import com.yeobaek.core.designsystem.theme.readerFontFamily
import com.yeobaek.core.readerfonts.AddedReaderFontInfo
import com.yeobaek.core.readerfonts.ReaderFontCandidate
import com.yeobaek.core.readerfonts.ReaderFontException
import com.yeobaek.core.readerfonts.ReaderFontLibrary
import com.yeobaek.core.readerfonts.ReaderFontPickResult
import com.yeobaek.core.readerfonts.ReaderFontProblem
import com.yeobaek.core.readerfonts.rememberReaderFontLibrary
import com.yeobaek.core.readerfonts.rememberReaderFontPicker
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import com.yeobaek.feature.reader.ReaderTelemetry
import com.yeobaek.feature.reader.ReaderTelemetryOperation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

data class ReaderSettingsDialogActions(
    val onSettingChange: (ReaderSetting, Int) -> Unit,
    val onThemeChange: (ReaderTheme) -> Unit,
    val onReset: () -> Unit,
    val onDismiss: () -> Unit,
    val onAdjustmentFinished: () -> Unit,
    val onFontChange: (ReaderFont) -> Unit = {},
    val onSelectedFontRemoved: () -> Unit = {},
)

internal enum class ReaderSettingsPage(val analyticsName: String) {
    SETTINGS("settings"),
    FONTS("font_list"),
    PREVIEW("font_preview"),
    ERROR("font_error"),
    MANAGE("font_manage"),
    DELETE("font_delete_confirm"),
}

class ReaderSettingsDialogState(internal val scope: CoroutineScope? = null) {
    internal var page by mutableStateOf(ReaderSettingsPage.SETTINGS)
    internal var candidate by mutableStateOf<ReaderFontCandidate?>(null)
    internal var problem by mutableStateOf(ReaderFontProblem.INVALID_FILE)
    internal var busy by mutableStateOf(false)
    internal var deleting by mutableStateOf<AddedReaderFontInfo?>(null)
    internal var deleteFailed by mutableStateOf(false)
    internal var pickerOperation: ReaderTelemetryOperation? = null
    internal var deleteOperation: ReaderTelemetryOperation? = null
    internal var deleteRequestId: String? = null
    internal var transitionReason = "open"
    internal var validationOperationId: String? = null
}

@Composable
fun ReaderSettingsDialog(
    settings: ReaderSettings,
    actions: ReaderSettingsDialogActions,
    fontLibrary: ReaderFontLibrary = rememberReaderFontLibrary(),
    telemetry: ReaderTelemetry? = null,
    dialogState: ReaderSettingsDialogState? = null,
) {
    val flow = dialogState ?: remember { ReaderSettingsDialogState() }
    var page by flow::page
    var candidate by flow::candidate
    var problem by flow::problem
    var busy by flow::busy
    var deleting by flow::deleting
    var deleteFailed by flow::deleteFailed
    val fonts by fontLibrary.state.collectAsState()
    val compositionScope = rememberCoroutineScope()
    val scope = flow.scope ?: compositionScope
    var pickerOperation by flow::pickerOperation
    var deleteOperation by flow::deleteOperation
    var transitionReason by flow::transitionReason
    LaunchedEffect(page) {
        withFrameNanos { }
        telemetry?.settings?.pageShown(
            page.analyticsName,
            transitionReason,
        )
    }
    fun previewAction(action: String) {
        if (page == ReaderSettingsPage.PREVIEW) {
            telemetry?.record(
                ReaderDetailAction.FONT_PREVIEW_ACTION,
                mapOf("action" to action) +
                    flow.validationOperationId?.let { mapOf("validation_operation_id" to it) }.orEmpty(),
            )
        }
    }
    fun cancelDelete(reason: String) {
        if (page == ReaderSettingsPage.DELETE) {
            val operation = deleteOperation ?: telemetry?.operation()
            operation?.finish(
                ReaderDetailAction.FONT_DELETE_CANCELLED,
                "cancelled",
                mapOf(
                    "reason" to reason,
                    "delete_request_id" to (flow.deleteRequestId ?: "unknown"),
                ),
            )
            deleteOperation = null
        }
    }
    val pick = rememberReaderFontPicker(operationScope = scope) { result ->
        telemetry?.externalUi(false)
        transitionReason = "picker_result"
        when (result) {
            ReaderFontPickResult.Cancelled -> {
                pickerOperation?.finish(ReaderDetailAction.FILE_PICKER_CLOSED, "cancelled")
                busy = false
            }

            is ReaderFontPickResult.Failed -> {
                pickerOperation?.finish(
                    ReaderDetailAction.FILE_PICKER_CLOSED,
                    "failed",
                    mapOf("error_code" to result.problem.name.lowercase()),
                )
                val operation = telemetry?.operation()
                telemetry?.record(
                    ReaderDetailAction.FONT_VALIDATION_RESULT,
                    mapOf(
                        "operation_id" to requireNotNull(operation).id,
                        "parent_operation_id" to (pickerOperation?.id ?: "unknown"),
                        "result" to "failed",
                        "phase" to "native_read",
                        "error_code" to result.problem.name.lowercase(),
                        "file_type" to "unknown",
                        "file_size_bucket" to
                            if (result.problem == ReaderFontProblem.TOO_LARGE) {
                                "over_20mb"
                            } else {
                                "unknown"
                            },
                    ),
                )
                busy = false
                candidate = null
                problem = result.problem
                page = ReaderSettingsPage.ERROR
            }

            is ReaderFontPickResult.Picked -> scope.launch {
                val fileDetails = result.file.analyticsMetadata()
                pickerOperation?.finish(ReaderDetailAction.FILE_PICKER_CLOSED, "selected", fileDetails)
                val validation = telemetry?.operation()
                flow.validationOperationId = validation?.id
                val validationContext = fileDetails + mapOf("parent_operation_id" to (pickerOperation?.id ?: "unknown"))
                try {
                    candidate = fontLibrary.prepare(result.file)
                    validation?.finish(
                        ReaderDetailAction.FONT_VALIDATION_RESULT,
                        "success",
                        validationContext +
                            mapOf(
                                "is_duplicate" to fonts.fonts.any { it.id == candidate?.info?.id },
                            ),
                    )
                    transitionReason = "validation_succeeded"
                    page = ReaderSettingsPage.PREVIEW
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    candidate = null
                    problem = (failure as? ReaderFontException)?.problem ?: ReaderFontProblem.READ_FAILED
                    validation?.finish(
                        ReaderDetailAction.FONT_VALIDATION_RESULT,
                        "failed",
                        validationContext + mapOf("error_code" to problem.name.lowercase()),
                    )
                    page = ReaderSettingsPage.ERROR
                } finally {
                    busy = false
                }
            }
        }
    }
    fun selectFile() {
        if (busy) return
        previewAction("choose_another_file")
        pickerOperation = telemetry?.operation()
        pickerOperation?.started(ReaderDetailAction.FILE_PICKER_OPENED, mapOf("entry_point" to page.analyticsName))
        telemetry?.externalUi(true)
        busy = true
        try {
            pick()
        } catch (_: Exception) {
            telemetry?.externalUi(false)
            pickerOperation?.finish(
                ReaderDetailAction.FILE_PICKER_CLOSED,
                "failed",
                mapOf("error_code" to "picker_unavailable"),
            )
            busy = false
            problem = ReaderFontProblem.READ_FAILED
            page = ReaderSettingsPage.ERROR
        }
    }
    fun back(reason: String = "back_button") {
        if (busy) return
        previewAction(if (reason == "system_dismiss") "system_dismiss" else "back")
        cancelDelete(reason)
        transitionReason = reason
        candidate = null
        if (page == ReaderSettingsPage.SETTINGS) {
            telemetry?.settingsCloseReason = reason
            actions.onDismiss()
        } else {
            page = when (page) {
                ReaderSettingsPage.FONTS -> ReaderSettingsPage.SETTINGS
                ReaderSettingsPage.DELETE -> ReaderSettingsPage.MANAGE
                else -> ReaderSettingsPage.FONTS
            }
        }
    }
    fun close() {
        if (!busy) {
            previewAction("close")
            cancelDelete("close")
            telemetry?.settingsCloseReason = "close_button"
            actions.onDismiss()
        }
    }
    ReaderDialogLayout(
        theme = settings.theme,
        onDismiss = { back("system_dismiss") },
        pageKey = page,
    ) {
        when (page) {
            ReaderSettingsPage.FONTS -> ReaderFontChoices(
                settings.font,
                { font ->
                    telemetry?.record(
                        ReaderDetailAction.FONT_OPTION_CLICKED,
                        telemetry.fontProperties(settings.font, "previous") +
                            telemetry.fontProperties(font, "selected") +
                            mapOf("is_same_selection" to (font == settings.font)),
                    )
                    actions.onFontChange(font)
                },
                { back() },
                ::close,
                fontLibrary,
                busy,
                ::selectFile,
                onManage = {
                    transitionReason = "navigation"
                    page = ReaderSettingsPage.MANAGE
                },
            )

            ReaderSettingsPage.MANAGE -> ReaderFontManageContent(fonts.fonts, { back() }, ::close) {
                deleting = it
                deleteOperation = telemetry?.operation()
                flow.deleteRequestId = deleteOperation?.id
                deleteOperation?.started(
                    ReaderDetailAction.FONT_DELETE_REQUESTED,
                    telemetry?.fontProperties(it.choice, "deleted").orEmpty() +
                        mapOf("is_current_font" to (settings.font == it.choice)),
                )
                deleteFailed = false
                transitionReason = "delete_requested"
                page = ReaderSettingsPage.DELETE
            }

            ReaderSettingsPage.DELETE -> deleting?.let { pending ->
                ReaderFontDeleteContent(
                    pending,
                    settings.font == pending.choice,
                    busy,
                    deleteFailed,
                    onDelete = {
                        val operation = deleteOperation ?: telemetry?.operation()
                        val wasCurrent = settings.font == pending.choice
                        val details =
                            mapOf("delete_request_id" to (flow.deleteRequestId ?: "unknown")) +
                                telemetry?.fontProperties(pending.choice, "deleted").orEmpty() +
                                mapOf("is_current_font" to wasCurrent)
                        busy = true
                        scope.launch {
                            try {
                                fontLibrary.remove(pending.choice)
                                if (wasCurrent) actions.onSelectedFontRemoved()
                                operation?.finish(
                                    ReaderDetailAction.FONT_DELETE_RESULT,
                                    "success",
                                    details +
                                        mapOf(
                                            "fallback_applied" to wasCurrent,
                                            "remaining_font_count" to fontLibrary.state.value.fonts.size,
                                        ),
                                )
                                deleteOperation = null
                                deleting = null
                                transitionReason = "deleted"
                                page = if (fontLibrary.state.value.fonts.isEmpty()) {
                                    ReaderSettingsPage.FONTS
                                } else {
                                    ReaderSettingsPage.MANAGE
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                operation?.finish(
                                    ReaderDetailAction.FONT_DELETE_RESULT,
                                    "failed",
                                    details + mapOf("error_code" to "delete_failed", "fallback_applied" to false),
                                )
                                deleteOperation = null
                                deleteFailed = true
                            } finally {
                                busy = false
                            }
                        }
                    },
                    onCancel = { back() },
                )
            }

            ReaderSettingsPage.PREVIEW -> candidate?.let { pending ->
                ReaderFontImportContent(
                    pending,
                    fonts.fonts.any { it.id == pending.info.id },
                    busy,
                    { back() },
                    ::close,
                    onAdd = {
                        val duplicate = fonts.fonts.any { it.id == pending.info.id }
                        previewAction(if (duplicate) "use_existing" else "add_and_use")
                        val operation = telemetry?.operation()
                        busy = true
                        scope.launch {
                            try {
                                val added = fontLibrary.add(pending)
                                actions.onFontChange(added.choice)
                                operation?.finish(
                                    ReaderDetailAction.FONT_IMPORT_RESULT,
                                    "success",
                                    telemetry.fontProperties(added.choice, "selected") +
                                        flow.validationOperationId?.let {
                                            mapOf("validation_operation_id" to it)
                                        }.orEmpty() +
                                        mapOf(
                                            "created_new_entry" to !duplicate,
                                            "selected_after_import" to true,
                                        ),
                                )
                                candidate = null
                                transitionReason = "font_imported"
                                page = ReaderSettingsPage.FONTS
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                operation?.finish(
                                    ReaderDetailAction.FONT_IMPORT_RESULT,
                                    "failed",
                                    mapOf(
                                        "error_code" to "save_failed",
                                        "created_new_entry" to false,
                                        "selected_after_import" to false,
                                    ),
                                )
                                problem = ReaderFontProblem.SAVE_FAILED
                                page = ReaderSettingsPage.ERROR
                            } finally {
                                busy = false
                            }
                        }
                    },
                    onPick = ::selectFile,
                )
            }

            ReaderSettingsPage.ERROR -> ReaderFontErrorContent(problem, ::selectFile)

            ReaderSettingsPage.SETTINGS -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(Res.string.reader_settings_title),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 24.sp),
                    )
                    TextButton(onClick = actions.onReset) {
                        Text(
                            stringResource(Res.string.reader_settings_reset),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = ::close, modifier = Modifier.size(40.dp)) {
                        Icon(
                            painterResource(Res.drawable.ic_close),
                            contentDescription = stringResource(Res.string.reader_settings_close),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                ReaderThemeChoices(settings.theme, actions.onThemeChange)
                val customName = fonts.fonts.firstOrNull { it.choice == settings.font }?.name
                val name = customName ?: readerFontName(settings.font)
                ReaderFontEntry(settings.font, name) {
                    transitionReason = "navigation"
                    page = ReaderSettingsPage.FONTS
                }
                Spacer(Modifier.height(12.dp))
                ReaderSetting.entries.forEach { setting ->
                    ReaderSettingSlider(
                        setting = setting,
                        value = settings[setting],
                        onStarted = { telemetry?.settings?.adjustmentStarted(setting, "slider") },
                        onValueChange = {
                            telemetry?.settings?.adjustmentPreviewed(setting, it)
                            actions.onSettingChange(setting, it)
                        },
                        onFinished = {
                            actions.onAdjustmentFinished()
                            telemetry?.settings?.adjustmentFinished(setting)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderThemeChoices(selected: ReaderTheme, onSelect: (ReaderTheme) -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectableGroup().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
    ) {
        ReaderTheme.entries.forEach { theme ->
            val label = stringResource(
                when (theme) {
                    ReaderTheme.WHITE -> Res.string.reader_theme_white
                    ReaderTheme.DEFAULT -> Res.string.reader_theme_default
                    ReaderTheme.DARK -> Res.string.reader_theme_dark
                },
            )
            val scheme = theme.colorScheme()
            val active = theme == selected
            Box(
                Modifier.size(48.dp)
                    .selectable(
                        selected = active,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.RadioButton,
                        onClick = { onSelect(theme) },
                    )
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(38.dp).background(scheme.background, CircleShape).border(
                        width = if (active) 2.dp else 1.dp,
                        color = if (active) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        shape = CircleShape,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "가",
                        color = scheme.onBackground,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = readerFontFamily(ReaderFont.Default),
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                        ),
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
            }
        }
    }
}

private fun com.yeobaek.core.readerfonts.PickedReaderFont.analyticsMetadata(): Map<String, Any> = mapOf(
    "file_type" to
        fileName.substringAfterLast('.', "").lowercase().let { if (it in setOf("ttf", "otf")) it else "other" },
    "file_size_bucket" to when {
        bytes.size < 1024 * 1024 -> "under_1mb"
        bytes.size < 5 * 1024 * 1024 -> "1_to_5mb"
        bytes.size <= 20 * 1024 * 1024 -> "5_to_20mb"
        else -> "over_20mb"
    },
)
