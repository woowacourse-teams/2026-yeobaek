package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_back_arrow
import android.shared.generated.resources.ic_comment
import android.shared.generated.resources.ic_settings
import android.shared.generated.resources.ic_table_of_contents
import android.shared.generated.resources.reader_new_comment_count_status
import android.shared.generated.resources.reader_text_settings_open
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.designsystem.theme.readerFontFamily
import com.yeobaek.core.readersettings.ReaderFont
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun ReaderTopBar(
    title: String,
    author: String,
    newCommentCount: Int,
    onBackClick: () -> Unit,
    onTableOfContentsClick: () -> Unit,
    onTextSettingClick: () -> Unit,
    onCommentCollectionsClick: () -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
    font: ReaderFont = ReaderFont.Default,
) {
    val fontFamily = readerFontFamily(font)
    val newCommentStatus = stringResource(Res.string.reader_new_comment_count_status, newCommentCount)
    CenterAlignedTopAppBar(
        modifier = modifier,
        windowInsets = windowInsets,
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = author,
                    fontFamily = fontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            IconButton(
                onClick = onBackClick,
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_back_arrow),
                    contentDescription = "뒤로가기 아이콘",
                    modifier = Modifier.size(16.dp),
                )
            }
        },
        actions = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 8.dp),
            ) {
                IconButton(
                    onClick = onTableOfContentsClick,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_table_of_contents),
                        contentDescription = "목차 열기",
                        modifier = Modifier.size(24.dp),
                    )
                }

                IconButton(
                    onClick = onCommentCollectionsClick,
                    modifier = Modifier.size(40.dp).semantics {
                        if (newCommentCount > 0) stateDescription = newCommentStatus
                    },
                ) {
                    Box(modifier = Modifier.size(24.dp)) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_comment),
                            contentDescription = "댓글 모아보기 열기",
                            modifier = Modifier.size(24.dp),
                        )
                        if (newCommentCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-1).dp, y = 0.dp)
                                    .size(8.dp)
                                    .background(MaterialTheme.colorScheme.error, CircleShape),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onTextSettingClick,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_settings),
                        contentDescription = stringResource(Res.string.reader_text_settings_open),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),
    )
}

@Preview(showBackground = true, name = "리더 상단바")
@Composable
private fun ReaderTopBarPreview() {
    YeobaekTheme {
        ReaderTopBar(
            title = "데미안",
            author = "헤르만 헤세",
            newCommentCount = 2,
            onBackClick = {},
            onTableOfContentsClick = {},
            onTextSettingClick = {},
            onCommentCollectionsClick = {},
        )
    }
}
