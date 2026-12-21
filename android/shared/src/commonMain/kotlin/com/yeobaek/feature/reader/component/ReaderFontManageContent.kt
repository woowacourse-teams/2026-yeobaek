package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.reader_font_cancel
import android.shared.generated.resources.reader_font_delete
import android.shared.generated.resources.reader_font_delete_confirm
import android.shared.generated.resources.reader_font_delete_description
import android.shared.generated.resources.reader_font_delete_failed
import android.shared.generated.resources.reader_font_delete_selected
import android.shared.generated.resources.reader_font_delete_title
import android.shared.generated.resources.reader_font_done
import android.shared.generated.resources.reader_font_manage_title
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.designsystem.theme.readerFontFamily
import com.yeobaek.core.readerfonts.AddedReaderFontInfo
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReaderFontManageContent(
    fonts: List<AddedReaderFontInfo>,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onDelete: (AddedReaderFontInfo) -> Unit,
) {
    ReaderFontDialogHeader(stringResource(Res.string.reader_font_manage_title), onBack, onClose)
    Spacer(Modifier.height(12.dp))
    fonts.forEachIndexed { index, font ->
        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                font.name,
                Modifier.weight(1f),
                fontFamily = readerFontFamily(font.choice),
                fontSize = 14.sp,
                lineHeight = 22.sp,
            )
            val description = stringResource(Res.string.reader_font_delete_description, font.name)
            TextButton(
                onClick = { onDelete(font) },
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription =
                        description
                },
            ) {
                Text(
                    stringResource(Res.string.reader_font_delete),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    ReaderFontPrimaryButton(stringResource(Res.string.reader_font_done), onBack)
}

@Composable
internal fun ReaderFontDeleteContent(
    font: AddedReaderFontInfo,
    selected: Boolean,
    busy: Boolean,
    failed: Boolean,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    Text(
        stringResource(Res.string.reader_font_delete_title),
        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
    )
    Spacer(Modifier.height(12.dp))
    Text(font.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (selected) {
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(Res.string.reader_font_delete_selected),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (failed) {
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(Res.string.reader_font_delete_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    Spacer(Modifier.height(12.dp))
    ReaderFontPrimaryButton(stringResource(Res.string.reader_font_delete_confirm), onDelete, !busy)
    TextButton(onClick = onCancel, enabled = !busy, modifier = Modifier.fillMaxWidth().height(44.dp)) {
        Text(
            stringResource(Res.string.reader_font_cancel),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
