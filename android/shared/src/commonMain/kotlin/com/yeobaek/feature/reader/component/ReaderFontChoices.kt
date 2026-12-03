package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_back_arrow
import android.shared.generated.resources.reader_font_add_file
import android.shared.generated.resources.reader_font_added
import android.shared.generated.resources.reader_font_gowun_batang
import android.shared.generated.resources.reader_font_gowun_dodum
import android.shared.generated.resources.reader_font_iropke
import android.shared.generated.resources.reader_font_manage
import android.shared.generated.resources.reader_font_open
import android.shared.generated.resources.reader_font_provided
import android.shared.generated.resources.reader_font_ridibatang
import android.shared.generated.resources.reader_font_system
import android.shared.generated.resources.reader_font_title
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.designsystem.theme.readerFontFamily
import com.yeobaek.core.readerfonts.ReaderFontLibrary
import com.yeobaek.core.readersettings.ReaderFont
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun readerFontName(font: ReaderFont): String = when (font) {
    ReaderFont.BuiltIn.SYSTEM -> stringResource(Res.string.reader_font_system)
    ReaderFont.BuiltIn.RIDIBATANG -> stringResource(Res.string.reader_font_ridibatang)
    ReaderFont.BuiltIn.IROPKE_BATANG -> stringResource(Res.string.reader_font_iropke)
    ReaderFont.BuiltIn.GOWUN_BATANG -> stringResource(Res.string.reader_font_gowun_batang)
    ReaderFont.BuiltIn.GOWUN_DODUM -> stringResource(Res.string.reader_font_gowun_dodum)
    is ReaderFont.Added -> stringResource(Res.string.reader_font_title)
}

@Composable
internal fun ReaderFontEntry(font: ReaderFont, name: String = readerFontName(font), onClick: () -> Unit) {
    val description = stringResource(Res.string.reader_font_open)
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(Res.string.reader_font_title),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            )
            Text(
                name,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(8.dp))
            Icon(painterResource(Res.drawable.ic_back_arrow), null, Modifier.size(12.dp).rotate(180f))
        }
    }
}

@Composable
internal fun ReaderFontChoices(
    selected: ReaderFont,
    onSelect: (ReaderFont) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    library: ReaderFontLibrary,
    busy: Boolean,
    onAdd: () -> Unit,
    onManage: () -> Unit,
) {
    val state by library.state.collectAsState()
    ReaderFontDialogHeader(stringResource(Res.string.reader_font_title), onBack, onClose)
    Spacer(Modifier.height(12.dp))
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ReaderFontOption(
            readerFontName(ReaderFont.BuiltIn.SYSTEM),
            readerFontFamily(ReaderFont.BuiltIn.SYSTEM),
            selected == ReaderFont.BuiltIn.SYSTEM,
        ) {
            onSelect(ReaderFont.BuiltIn.SYSTEM)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(Res.string.reader_font_provided),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ReaderFont.BuiltIn.entries.filter { it != ReaderFont.BuiltIn.SYSTEM }.forEach { font ->
            ReaderFontOption(readerFontName(font), readerFontFamily(font), selected == font) { onSelect(font) }
        }
    }
    Spacer(Modifier.height(12.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(Res.string.reader_font_added),
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.fonts.isNotEmpty()) {
            TextButton(onClick = onManage, enabled = !busy) {
                Text(
                    stringResource(Res.string.reader_font_manage),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    state.fonts.forEach { info ->
        LaunchedEffect(library, info.id) { library.familyOrNull(info.choice) }
        ReaderFontOption(info.name, readerFontFamily(info.choice), selected == info.choice) { onSelect(info.choice) }
        Spacer(Modifier.height(4.dp))
    }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = onAdd,
        enabled = state.loaded && !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Icon(Icons.Filled.Add, null, Modifier.size(24.dp))
        Spacer(Modifier.size(8.dp))
        Text(
            stringResource(Res.string.reader_font_add_file),
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
internal fun ReaderFontOption(name: String, family: FontFamily, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, MaterialTheme.colorScheme.secondary, shape) else Modifier)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), fontFamily = family, fontSize = 14.sp, lineHeight = 22.sp)
        if (selected) Icon(Icons.Default.Check, null, Modifier.size(24.dp)) else Spacer(Modifier.size(24.dp))
    }
}
