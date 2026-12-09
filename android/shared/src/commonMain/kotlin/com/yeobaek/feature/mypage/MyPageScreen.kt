package com.yeobaek.feature.mypage

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_back_arrow
import android.shared.generated.resources.ic_comment
import android.shared.generated.resources.ic_guide
import android.shared.generated.resources.ic_notification
import android.shared.generated.resources.ic_user_delete
import android.shared.generated.resources.mypage_back
import android.shared.generated.resources.mypage_support_description
import android.shared.generated.resources.mypage_support_open_failed
import android.shared.generated.resources.mypage_support_title
import android.shared.generated.resources.nickname_change_profile_button
import android.shared.generated.resources.nickname_change_success
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yeobaek.core.common.ExternalLinkOpener
import com.yeobaek.core.common.rememberExternalLinkOpener
import com.yeobaek.core.config.SupportConfig
import com.yeobaek.core.designsystem.theme.SettingsTokens
import com.yeobaek.core.designsystem.theme.YeobaekTextStrong
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.feature.mypage.component.MyPageDeleteDialog
import com.yeobaek.feature.mypage.component.MyPageFeatureCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun MyPageScreen(
    uiState: MyPageUiState,
    appVersion: String,
    onDeleteAccountClick: () -> Unit,
    deleteAccount: () -> Unit,
    navigateToNickname: () -> Unit,
    navigateToGuide: () -> Unit,
    navigateToNotificationSettings: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    navigateToNicknameChange: () -> Unit = {},
    nicknameChanged: Boolean = false,
    onNicknameChangeMessageShown: () -> Unit = {},
    linkOpener: ExternalLinkOpener = rememberExternalLinkOpener(),
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    var openingSupport by remember { mutableStateOf(false) }
    var supportRequestJob by remember { mutableStateOf<Job?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val nicknameChangedMessage = stringResource(Res.string.nickname_change_success)
    val supportOpenFailedMessage = stringResource(Res.string.mypage_support_open_failed)

    LaunchedEffect(nicknameChanged) {
        if (nicknameChanged) {
            snackbarHostState.showSnackbar(nicknameChangedMessage, duration = SnackbarDuration.Short)
            onNicknameChangeMessageShown()
        }
    }

    LaunchedEffect(uiState.deleteState) {
        when (val deleteState = uiState.deleteState) {
            is DeleteState.Success -> {
                navigateToNickname()
            }

            is DeleteState.Failure -> {
                snackbarHostState.showSnackbar(
                    message = deleteState.message,
                    duration = SnackbarDuration.Short,
                )
            }

            is DeleteState.Idle, DeleteState.Loading -> {}
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "마이페이지",
                        modifier = Modifier.padding(start = SettingsTokens.ToolbarTitleInset),
                        style = MaterialTheme.typography.titleLarge,
                        color = YeobaekTextStrong,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_back_arrow),
                            contentDescription = stringResource(Res.string.mypage_back),
                            modifier = Modifier.size(SettingsTokens.MenuIconSize),
                        )
                    }
                },
                expandedHeight = SettingsTokens.ToolbarHeight,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = if (nicknameChanged) Modifier.padding(horizontal = 12.dp, vertical = 52.dp) else Modifier,
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(10.dp),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.padding(innerPadding).fillMaxSize().verticalScroll(rememberScrollState()),
        ) {
            Card(
                modifier = Modifier.padding(
                    horizontal = SettingsTokens.ContentPadding,
                ).padding(top = SettingsTokens.SectionSpacing, bottom = SettingsTokens.SectionSpacing),
                colors = CardDefaults.cardColors(MaterialTheme.colorScheme.onPrimary),
                shape = SettingsTokens.CardShape,
                border = BorderStroke(SettingsTokens.BorderWidth, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(
                        SettingsTokens.ProfileHeight,
                    ).padding(horizontal = SettingsTokens.ProfilePadding),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.clip(shape = CircleShape).size(SettingsTokens.AvatarSize)
                            .border(
                                width = SettingsTokens.BorderWidth,
                                color = MaterialTheme.colorScheme.onSurface,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(uiState.name.take(1), style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(modifier = Modifier.width(SettingsTokens.CardPadding))
                    Text(
                        uiState.name,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(
                        onClick = navigateToNicknameChange,
                        enabled = uiState.name.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                    ) {
                        Text(
                            stringResource(Res.string.nickname_change_profile_button),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                textDecoration = TextDecoration.Underline,
                            ),
                        )
                    }
                }
            }
            MyPageFeatureCard(
                text = "알림 설정",
                icon = Res.drawable.ic_notification,
                onClick = navigateToNotificationSettings,
            )
            Spacer(modifier = Modifier.height(SettingsTokens.InfoSpacing))
            MyPageFeatureCard(
                text = "가이드",
                icon = Res.drawable.ic_guide,
                onClick = {
                    navigateToGuide()
                },
            )
            Spacer(modifier = Modifier.height(SettingsTokens.InfoSpacing))
            MyPageFeatureCard(
                text = stringResource(Res.string.mypage_support_title),
                description = stringResource(Res.string.mypage_support_description),
                icon = Res.drawable.ic_comment,
                enabled = !openingSupport,
                onClick = {
                    if (!openingSupport) {
                        supportRequestJob?.cancel()
                        openingSupport = true
                        supportRequestJob = coroutineScope.launch {
                            val opened = try {
                                linkOpener.open(SupportConfig.CHAT_URL)
                            } catch (exception: CancellationException) {
                                throw exception
                            } catch (_: Exception) {
                                false
                            } finally {
                                openingSupport = false
                            }
                            if (!opened) {
                                snackbarHostState.showSnackbar(
                                    message = supportOpenFailedMessage,
                                    duration = SnackbarDuration.Short,
                                )
                            }
                        }
                    }
                },
            )
            HorizontalDivider(
                modifier = Modifier.padding(
                    horizontal = SettingsTokens.ContentPadding,
                    vertical = SettingsTokens.CardPadding,
                ),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            MyPageFeatureCard(
                text = "회원 탈퇴",
                contentColor = MaterialTheme.colorScheme.error,
                icon = Res.drawable.ic_user_delete,
                onClick = {
                    onDeleteAccountClick()
                    showDeleteDialog = true
                },
            )
            Spacer(modifier = Modifier.height(SettingsTokens.SectionSpacing))
            Text(
                "v$appVersion",
                modifier = Modifier.padding(horizontal = SettingsTokens.ContentPadding).fillMaxWidth(),
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showDeleteDialog) {
        MyPageDeleteDialog(
            onDismissRequest = { showDeleteDialog = false },
            onConfirm = {
                showDeleteDialog = false
                deleteAccount()
            },
        )
    }
}

@Preview(showBackground = true, name = "마이페이지")
@Composable
private fun MyPageScreenPreview() {
    YeobaekTheme {
        MyPageScreen(
            uiState = MyPageUiState(
                id = 0,
                name = "하로",
            ),
            appVersion = "1.0.0",
            onDeleteAccountClick = {},
            deleteAccount = {},
            navigateToNickname = {},
            navigateToGuide = {},
            navigateToNotificationSettings = {},
            onBackClick = {},
        )
    }
}
