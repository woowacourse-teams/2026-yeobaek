package com.yeobaek

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.yeobaek.data.local.GuideOnboardingPreferences
import com.yeobaek.data.local.UserPreferences
import com.yeobaek.feature.guide.navigation.Guide
import com.yeobaek.feature.home.navigation.Home
import com.yeobaek.feature.nickname.navigation.Nickname
import com.yeobaek.feature.onboarding.selectbook.navigation.Onboarding

@Composable
internal fun rememberAppStartDestination(
    userPreferences: UserPreferences,
    guideOnboardingPreferences: GuideOnboardingPreferences,
): Any = remember(userPreferences, guideOnboardingPreferences) {
    if (userPreferences.getUserId() == null) return@remember Nickname
    when {
        !guideOnboardingPreferences.getGuideState() -> Guide(fromMyPage = false)
        !guideOnboardingPreferences.getOnboardingState() -> Onboarding
        else -> Home
    }
}
