package com.yeobaek.feature.home.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_search
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.analytics.PublicRoomEntryPoint
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.common.getGridCount
import com.yeobaek.core.designsystem.component.ApiErrorContent
import com.yeobaek.core.designsystem.component.BookItem
import com.yeobaek.core.designsystem.component.YeobaekTextField
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.feature.home.PublicRoomTabUiState
import com.yeobaek.feature.home.RecentPublicRoomListVisit
import com.yeobaek.feature.home.model.PublicRoomBookUiModel
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items as rowItems

@Composable
fun PublicGroupSection(
    uiState: PublicRoomTabUiState,
    updateSearchTextValue: (String) -> Unit,
    onPublicRoomClick: (PublicRoomBookUiModel, PublicRoomEntryPoint) -> Unit,
    onListObserved: (Int, Int?) -> Unit,
    onListUserScrolled: () -> Unit,
    observationEpoch: Int,
    modifier: Modifier = Modifier,
    recentListVisit: RecentPublicRoomListVisit? = null,
    onRetry: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        YeobaekTextField(
            value = uiState.searchTextValue,
            onValueChange = updateSearchTextValue,
            placeholder = "책 제목을 검색해 주세요",
            enabled = uiState.screenState is ScreenState.Success,
            leadingIcon = {
                Icon(
                    painter = painterResource(Res.drawable.ic_search),
                    contentDescription = "검색 아이콘",
                )
            },
            modifier = Modifier.padding(bottom = 16.dp),
        )
        if (uiState.screenState is ScreenState.Success) {
            uiState.refreshError?.let {
                ApiErrorContent(it, onRetry = onRetry)
            }
        }
        when (uiState.screenState) {
            is ScreenState.Loading -> PublicRoomStatusMessage(
                message = uiState.screenState.message,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )

            is ScreenState.Error -> ApiErrorContent(
                ApiErrorUi(uiState.screenState.message, uiState.screenState.recovery),
                onRetry = onRetry,
            )

            ScreenState.Success -> PublicRoomGrid(
                visitedPublicRooms = uiState.visibleVisitedPublicRooms,
                publicRooms = uiState.visiblePublicRooms,
                searchTextValue = uiState.searchTextValue,
                onPublicRoomClick = onPublicRoomClick,
                onListObserved = onListObserved,
                onListUserScrolled = onListUserScrolled,
                observationEpoch = observationEpoch,
                recentListVisit = recentListVisit,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PublicRoomGrid(
    visitedPublicRooms: List<PublicRoomBookUiModel>,
    publicRooms: List<PublicRoomBookUiModel>,
    searchTextValue: String,
    onPublicRoomClick: (PublicRoomBookUiModel, PublicRoomEntryPoint) -> Unit,
    onListObserved: (Int, Int?) -> Unit,
    onListUserScrolled: () -> Unit,
    observationEpoch: Int,
    recentListVisit: RecentPublicRoomListVisit?,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    LaunchedEffect(searchTextValue) {
        gridState.requestScrollToItem(0)
    }
    val roomPositions = publicRooms.mapIndexed { index, room -> room.publicRoomId to index + 1 }.toMap()
    LaunchedEffect(gridState, roomPositions, observationEpoch) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.map { it.key } }.collect { visibleKeys ->
            val lastVisiblePosition = visibleKeys.mapNotNull { key -> roomPositions[key] }.maxOrNull()
            if (lastVisiblePosition != null || (publicRooms.isEmpty() && "public_room_empty" in visibleKeys)) {
                onListObserved(publicRooms.size, lastVisiblePosition)
            }
        }
    }
    LaunchedEffect(gridState, observationEpoch) {
        snapshotFlow { gridState.isScrollInProgress }.collect { isScrolling ->
            if (isScrolling) onListUserScrolled()
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(getGridCount()),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(PUBLIC_ROOM_ITEM_SPACING),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            PublicRoomSectionTitle(title = "참여한 공개방")
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            if (visitedPublicRooms.isEmpty()) {
                PublicRoomStatusMessage(
                    message = if (searchTextValue.isBlank()) "아직 방문한 공개방이 없어요." else "검색 결과가 없어요.",
                    modifier = Modifier.fillMaxWidth().height(96.dp),
                )
            } else {
                VisitedPublicRoomRow(
                    publicRooms = visitedPublicRooms,
                    onPublicRoomClick = onPublicRoomClick,
                    recentListVisit = recentListVisit,
                    observationEpoch = observationEpoch,
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            PublicRoomSectionTitle(
                title = "공개방 목록",
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        if (publicRooms.isEmpty()) {
            item(key = "public_room_empty", span = { GridItemSpan(maxLineSpan) }) {
                PublicRoomStatusMessage(
                    message = if (searchTextValue.isBlank()) "현재 방문할 수 있는 공개방이 없어요." else "검색 결과가 없어요.",
                    modifier = Modifier.fillMaxWidth().height(96.dp),
                )
            }
        } else {
            gridItems(
                items = publicRooms,
                key = PublicRoomBookUiModel::publicRoomId,
            ) { publicRoom ->
                BookItem(
                    title = publicRoom.title,
                    authors = publicRoom.authors,
                    coverUrl = publicRoom.coverImageUrl,
                    onClick = { onPublicRoomClick(publicRoom, PublicRoomEntryPoint.ROOM_LIST) },
                    genres = publicRoom.genres,
                    hashtags = publicRoom.hashtags,
                )
            }
        }
    }
}

@Composable
private fun VisitedPublicRoomRow(
    publicRooms: List<PublicRoomBookUiModel>,
    onPublicRoomClick: (PublicRoomBookUiModel, PublicRoomEntryPoint) -> Unit,
    recentListVisit: RecentPublicRoomListVisit?,
    observationEpoch: Int,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val isDragged = listState.interactionSource.collectIsDraggedAsState()
    var isVisible by remember { mutableStateOf(false) }
    val firstPublicRoomId = publicRooms.firstOrNull()?.publicRoomId

    LaunchedEffect(firstPublicRoomId) {
        if (firstPublicRoomId != null) {
            listState.scrollToItem(0)
        }
    }
    LaunchedEffect(listState, recentListVisit) {
        var previous = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }.collect { position ->
            if (isDragged.value && position != previous) recentListVisit?.onUserScrolled()
            previous = position
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val visibleCardCount = getGridCount()
        val hasNextCardPeek = publicRooms.size > visibleCardCount
        val nextCoverSpace = PUBLIC_ROOM_ITEM_SPACING + NEXT_VISITED_ROOM_COVER_PEEK
        val cardSpacing = PUBLIC_ROOM_ITEM_SPACING * (visibleCardCount - 1)
        val itemWidth = (maxWidth - cardSpacing - nextCoverSpace) / visibleCardCount
        LaunchedEffect(isVisible, publicRooms.size, hasNextCardPeek, observationEpoch) {
            if (isVisible) recentListVisit?.observe(publicRooms.size, hasNextCardPeek)
        }

        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                isVisible = !it.boundsInWindow().isEmpty
            },
            horizontalArrangement = Arrangement.spacedBy(PUBLIC_ROOM_ITEM_SPACING),
        ) {
            rowItems(
                items = publicRooms,
                key = PublicRoomBookUiModel::publicRoomId,
            ) { publicRoom ->
                BookItem(
                    title = publicRoom.title,
                    authors = publicRoom.authors,
                    coverUrl = publicRoom.coverImageUrl,
                    onClick = {
                        recentListVisit?.observe(publicRooms.size, hasNextCardPeek)
                        onPublicRoomClick(publicRoom, PublicRoomEntryPoint.RECENT_ROOMS)
                    },
                    modifier = Modifier.width(itemWidth),
                )
            }
        }
    }
}

@Composable
private fun PublicRoomSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        modifier = modifier.fillMaxWidth(),
        style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
        ),
    )
}

@Composable
private fun PublicRoomStatusMessage(
    message: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true, name = "공개방 목록")
@Composable
private fun PublicGroupSectionPreview() {
    YeobaekTheme {
        PublicGroupSection(
            uiState = PublicRoomTabUiState(
                visitedPublicRooms = previewPublicRooms,
                publicRooms = previewPublicRooms,
                screenState = ScreenState.Success,
            ),
            updateSearchTextValue = {},
            onPublicRoomClick = { _, _ -> },
            onListObserved = { _, _ -> },
            onListUserScrolled = {},
            observationEpoch = 0,
        )
    }
}

private val previewPublicRooms = listOf(
    PublicRoomBookUiModel(
        publicRoomId = 1L,
        bookId = 101L,
        title = "데미안",
        authors = "헤르만 헤세",
        coverImageUrl = null,
    ),
    PublicRoomBookUiModel(
        publicRoomId = 2L,
        bookId = 102L,
        title = "동물농장",
        authors = "조지 오웰",
        coverImageUrl = null,
    ),
    PublicRoomBookUiModel(
        publicRoomId = 3L,
        bookId = 103L,
        title = "1984",
        authors = "조지 오웰",
        coverImageUrl = null,
    ),
    PublicRoomBookUiModel(
        publicRoomId = 4L,
        bookId = 104L,
        title = "오만과 편견",
        authors = "제인 오스틴",
        coverImageUrl = null,
    ),
)

private val PUBLIC_ROOM_ITEM_SPACING = 12.dp
private val NEXT_VISITED_ROOM_COVER_PEEK = 24.dp
