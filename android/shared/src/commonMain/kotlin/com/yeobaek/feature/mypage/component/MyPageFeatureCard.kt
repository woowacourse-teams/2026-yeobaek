package com.yeobaek.feature.mypage.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_guide
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.designsystem.theme.SettingsTokens
import com.yeobaek.core.designsystem.theme.YeobaekTextSecondary
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Composable
fun MyPageFeatureCard(
    text: String,
    icon: DrawableResource,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onBackground,
    description: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .padding(horizontal = SettingsTokens.ContentPadding)
            .fillMaxWidth()
            .heightIn(min = if (description == null) SettingsTokens.MenuRowHeight else SettingsTokens.ItemRowHeight)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = SettingsTokens.InfoSpacing),
        verticalAlignment = if (description == null) Alignment.CenterVertically else Alignment.Top,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(SettingsTokens.MenuIconSize),
        )
        Spacer(modifier = Modifier.width(SettingsTokens.MenuIconSpacing))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                color = contentColor,
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
            )
            if (description != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = description,
                    color = YeobaekTextSecondary,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
                )
            }
        }
    }
}

@Preview(showBackground = true, name = "마이페이지 기능 카드")
@Composable
private fun MyPageFeatureCardPreview() {
    YeobaekTheme {
        MyPageFeatureCard(
            text = "가이드",
            icon = Res.drawable.ic_guide,
            onClick = {},
        )
    }
}
