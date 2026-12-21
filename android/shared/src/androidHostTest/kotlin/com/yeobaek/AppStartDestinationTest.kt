package com.yeobaek

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.RecomposeScope
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.currentRecomposeScope
import com.yeobaek.data.local.GuideOnboardingPreferences
import com.yeobaek.data.local.UserPreferences
import com.yeobaek.feature.guide.navigation.Guide
import com.yeobaek.feature.home.navigation.Home
import com.yeobaek.feature.nickname.navigation.Nickname
import com.yeobaek.feature.onboarding.selectbook.navigation.Onboarding
import com.yeobaek.reader.ReaderTestSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
@OptIn(ExperimentalCoroutinesApi::class)
class AppStartDestinationTest {
    @Test
    fun signupAndOnboardingCompletionDoNotChangeTheInitialDestinationOnRecomposition() = runTest {
        for (initial in listOf(Nickname, Guide(fromMyPage = false), Onboarding, Home)) {
            val settings = ReaderTestSettings()
            val user = UserPreferences(settings)
            val guide = GuideOnboardingPreferences(settings)
            if (initial != Nickname) user.saveUser(7, "Reader")
            guide.saveGuideState(initial == Onboarding || initial == Home)
            guide.saveOnboardingState(initial == Home)
            val clock = BroadcastFrameClock()
            val recomposer = Recomposer(coroutineContext + clock)
            val runner = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
            val composition = Composition(NoOpApplier(), recomposer)
            var destination: Any? = null
            lateinit var scope: RecomposeScope
            try {
                composition.setContent {
                    destination = rememberAppStartDestination(user, guide)
                    scope = currentRecomposeScope
                }
                assertEquals(initial, destination)

                user.saveUser(7, "Reader")
                guide.saveGuideState(true)
                guide.saveOnboardingState(true)
                scope.invalidate()
                runCurrent()
                clock.sendFrame(16_000_000)
                runCurrent()
                assertEquals(initial, destination, "Completing signup must not replace the active navigation graph")
            } finally {
                composition.dispose()
                recomposer.close()
                runner.cancel()
            }

            val reopenedRecomposer = Recomposer(coroutineContext)
            val reopened = Composition(NoOpApplier(), reopenedRecomposer)
            try {
                reopened.setContent { destination = rememberAppStartDestination(user, guide) }
                assertEquals(Home, destination, "A new app composition must use the saved onboarding state")
            } finally {
                reopened.dispose()
                reopenedRecomposer.close()
            }
        }
    }

    private class NoOpApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
