package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_back_arrow
import android.shared.generated.resources.ic_close
import android.shared.generated.resources.reader_font_back
import android.shared.generated.resources.reader_settings_close
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yeobaek.core.readersettings.ReaderTheme
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReaderDialogLayout(
    theme: ReaderTheme,
    onDismiss: () -> Unit,
    pageKey: Any = Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Surface(
                modifier = Modifier.width(minOf(maxWidth, 400.dp)).heightIn(max = maxHeight),
                shape = RoundedCornerShape(15.dp),
                color = if (theme ==
                    ReaderTheme.DARK
                ) {
                    MaterialTheme.colorScheme.surface
                } else {
                    MaterialTheme.colorScheme.background
                },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shadowElevation = 8.dp,
            ) {
                key(pageKey) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 20.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ReaderFontDialogHeader(title: String, onBack: () -> Unit, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
            Icon(
                painterResource(Res.drawable.ic_back_arrow),
                stringResource(Res.string.reader_font_back),
                Modifier.size(24.dp),
            )
        }
        Text(
            title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 25.sp),
        )
        IconButton(onClick = onClose, modifier = Modifier.size(40.dp)) {
            Icon(
                painterResource(Res.drawable.ic_close),
                stringResource(Res.string.reader_settings_close),
                Modifier.size(24.dp),
            )
        }
    }
}
