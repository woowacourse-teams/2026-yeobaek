package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.reader_font_retry
import android.shared.generated.resources.reader_font_temporary_fallback
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
                if (retrying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.inversePrimary,
                    )
                } else {
                    Text(stringResource(Res.string.reader_font_retry))
                }
            }
        },
    ) {
        Text(stringResource(Res.string.reader_font_temporary_fallback))
    }
}
