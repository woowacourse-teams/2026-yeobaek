package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_close
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yeobaek.core.designsystem.theme.readerFontFamily
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.feature.reader.model.ChapterUiModel
import org.jetbrains.compose.resources.painterResource

@Composable
fun ReaderTableOfContents(
    chapters: List<ChapterUiModel>,
    readingPassageSequence: Int,
    onDismissRequest: () -> Unit,
    onChapterClick: (ChapterUiModel) -> Unit,
    modifier: Modifier = Modifier,
    font: ReaderFont = ReaderFont.BuiltIn.RIDIBATANG,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    IconButton(
                        onClick = onDismissRequest,
                        modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_close),
                            contentDescription = "목차 닫기",
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Text(
                        text = "목차",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                if (chapters.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "목차가 없습니다.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            horizontal = 24.dp,
                            vertical = 12.dp,
                        ),
                    ) {
                        items(
                            items = chapters,
                            key = ChapterUiModel::chapterId,
                        ) { chapter ->
                            val isReadingChapter = readingPassageSequence in
                                chapter.startPassageSequence..chapter.endPassageSequence

                            Text(
                                text = chapter.title,
                                color = if (isReadingChapter) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                },
                                fontWeight = if (isReadingChapter) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                fontFamily = readerFontFamily(font),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onChapterClick(chapter) }
                                    .padding(horizontal = 8.dp, vertical = 24.dp),
                            )

                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
