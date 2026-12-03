package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.reader_font_retry
import android.shared.generated.resources.reader_font_retrying
import android.shared.generated.resources.reader_font_temporary_fallback
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReaderFontReadErrorNotice(retrying: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Snackbar(
        modifier = modifier,
        action = {
            TextButton(
                onClick = onRetry,
                enabled = !retrying,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary),
            ) {
                Text(stringResource(if (retrying) Res.string.reader_font_retrying else Res.string.reader_font_retry))
            }
        },
    ) {
        Text(stringResource(Res.string.reader_font_temporary_fallback))
    }
}
