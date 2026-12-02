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
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.designsystem.theme.YeobaekMaruBuri
import com.yeobaek.core.designsystem.theme.colorScheme
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

data class ReaderSettingsDialogActions(
    val onSettingChange: (ReaderSetting, Int) -> Unit,
    val onThemeChange: (ReaderTheme) -> Unit,
    val onReset: () -> Unit,
    val onDismiss: () -> Unit,
    val onAdjustmentFinished: () -> Unit,
    val onFontChange: (ReaderFont) -> Unit = {},
)

@Composable
fun ReaderSettingsDialog(settings: ReaderSettings, actions: ReaderSettingsDialogActions) {
    var showFonts by rememberSaveable { mutableStateOf(false) }
    ReaderDialogLayout(
        theme = settings.theme,
        onDismiss = { if (showFonts) showFonts = false else actions.onDismiss() },
        pageKey = showFonts,
    ) {
        if (showFonts) {
            ReaderFontChoices(settings.font, actions.onFontChange, { showFonts = false }, actions.onDismiss)
        } else {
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
                IconButton(onClick = actions.onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(
                        painterResource(Res.drawable.ic_close),
                        contentDescription = stringResource(Res.string.reader_settings_close),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            ReaderThemeChoices(settings.theme, actions.onThemeChange)
            ReaderFontEntry(settings.font) { showFonts = true }
            ReaderSetting.entries.forEach { setting ->
                ReaderSettingSlider(
                    setting = setting,
                    value = settings[setting],
                    onValueChange = { actions.onSettingChange(setting, it) },
                    onFinished = actions.onAdjustmentFinished,
                )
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
                            fontFamily = YeobaekMaruBuri,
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
