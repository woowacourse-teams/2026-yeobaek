package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.reader_font_add
import android.shared.generated.resources.reader_font_add_use
import android.shared.generated.resources.reader_font_another_file
import android.shared.generated.resources.reader_font_error_title
import android.shared.generated.resources.reader_font_file_invalid
import android.shared.generated.resources.reader_font_file_large
import android.shared.generated.resources.reader_font_file_read_failed
import android.shared.generated.resources.reader_font_file_save_failed
import android.shared.generated.resources.reader_font_preview
import android.shared.generated.resources.reader_font_use
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.designsystem.component.YeobaekButton
import com.yeobaek.core.readerfonts.ReaderFontCandidate
import com.yeobaek.core.readerfonts.ReaderFontProblem
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReaderFontImportContent(
    candidate: ReaderFontCandidate,
    alreadyAdded: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onAdd: () -> Unit,
    onPick: () -> Unit,
) {
    ReaderFontDialogHeader(stringResource(Res.string.reader_font_add), onBack, onClose)
    Spacer(Modifier.height(12.dp))
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                candidate.info.name,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                candidate.info.fileName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            stringResource(Res.string.reader_font_preview),
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            fontFamily = candidate.family,
            fontSize = 15.sp,
            lineHeight = 27.sp,
        )
    }
    Spacer(Modifier.height(12.dp))
    ReaderFontPrimaryButton(
        stringResource(if (alreadyAdded) Res.string.reader_font_use else Res.string.reader_font_add_use),
        onAdd,
        !busy,
    )
    TextButton(onClick = onPick, enabled = !busy, modifier = Modifier.fillMaxWidth().height(44.dp)) {
        Text(
            stringResource(Res.string.reader_font_another_file),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun ReaderFontPrimaryButton(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    YeobaekButton(
        text = label,
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        textVerticalPadding = 0.dp,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onBackground,
            contentColor = MaterialTheme.colorScheme.background,
        ),
    )
}

@Composable
internal fun ReaderFontErrorContent(problem: ReaderFontProblem, onRetry: () -> Unit) {
    Text(
        stringResource(Res.string.reader_font_error_title),
        style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
    )
    Spacer(Modifier.height(12.dp))
    val message = when (problem) {
        ReaderFontProblem.INVALID_FILE -> Res.string.reader_font_file_invalid
        ReaderFontProblem.TOO_LARGE -> Res.string.reader_font_file_large
        ReaderFontProblem.READ_FAILED -> Res.string.reader_font_file_read_failed
        ReaderFontProblem.SAVE_FAILED, ReaderFontProblem.DELETE_FAILED -> Res.string.reader_font_file_save_failed
    }
    Text(
        stringResource(message),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))
    ReaderFontPrimaryButton(stringResource(Res.string.reader_font_another_file), onRetry)
}
