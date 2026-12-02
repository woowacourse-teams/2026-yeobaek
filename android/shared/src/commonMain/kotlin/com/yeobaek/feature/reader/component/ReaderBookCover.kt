package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.book_image_not_found
import android.shared.generated.resources.reader_cover_image
import android.shared.generated.resources.reader_cover_loading
import android.shared.generated.resources.reader_cover_loading_failed
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ReaderBookCover(
    imageUrl: String,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    var loadState by remember(imageUrl) { mutableStateOf(ReaderCoverLoadState.LOADING) }
    val coverDescription = stringResource(Res.string.reader_cover_image)
    val imageStateDescription = when (loadState) {
        ReaderCoverLoadState.LOADING -> stringResource(Res.string.reader_cover_loading)
        ReaderCoverLoadState.FAILED -> stringResource(Res.string.reader_cover_loading_failed)
        ReaderCoverLoadState.LOADED -> null
    }
    val placeholder = painterResource(Res.drawable.book_image_not_found)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                contentDescription = coverDescription
                role = Role.Image
                if (imageStateDescription != null) stateDescription = imageStateDescription
            }
            .padding(vertical = 32.dp),
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit,
            placeholder = placeholder,
            error = placeholder,
            onLoading = { loadState = ReaderCoverLoadState.LOADING },
            onSuccess = { loadState = ReaderCoverLoadState.LOADED },
            onError = { loadState = ReaderCoverLoadState.FAILED },
        )
    }
}

private enum class ReaderCoverLoadState {
    LOADING,
    LOADED,
    FAILED,
}
