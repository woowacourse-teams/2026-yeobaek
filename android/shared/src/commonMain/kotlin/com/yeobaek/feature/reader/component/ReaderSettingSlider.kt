package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.reader_setting_font_size
import android.shared.generated.resources.reader_setting_horizontal_margin
import android.shared.generated.resources.reader_setting_line_spacing
import android.shared.generated.resources.reader_setting_paragraph_spacing
import android.shared.generated.resources.reader_setting_vertical_margin
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.yeobaek.core.readersettings.ReaderSetting
import kotlin.math.abs
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReaderSettingSlider(
    setting: ReaderSetting,
    value: Int,
    onValueChange: (Int) -> Unit,
    onFinished: () -> Unit,
) {
    val label = stringResource(
        when (setting) {
            ReaderSetting.FONT_SIZE -> Res.string.reader_setting_font_size
            ReaderSetting.LINE_SPACING -> Res.string.reader_setting_line_spacing
            ReaderSetting.PARAGRAPH_SPACING -> Res.string.reader_setting_paragraph_spacing
            ReaderSetting.VERTICAL_MARGIN -> Res.string.reader_setting_vertical_margin
            ReaderSetting.HORIZONTAL_MARGIN -> Res.string.reader_setting_horizontal_margin
        },
    )
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Slider(
            value = value.toFloat(),
            onValueChange = { raw -> onValueChange(setting.options.minBy { abs(it - raw) }) },
            onValueChangeFinished = onFinished,
            valueRange = setting.options.first().toFloat()..setting.options.last().toFloat(),
            steps = setting.options.size - 2,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = label
                stateDescription = if (setting == ReaderSetting.LINE_SPACING) "${value / 100f}배" else value.toString()
            },
            thumb = {
                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            },
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    modifier = Modifier.height(4.dp),
                    drawStopIndicator = null,
                    drawTick = { _, _ -> },
                    thumbTrackGapSize = 0.dp,
                    trackInsideCornerSize = 2.dp,
                )
            },
        )
    }
}
