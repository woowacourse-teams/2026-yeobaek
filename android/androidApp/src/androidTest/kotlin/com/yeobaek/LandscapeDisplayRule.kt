package com.yeobaek

import android.app.UiAutomation
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
internal annotation class LandscapeDisplay

internal class LandscapeDisplayRule : TestRule {
    override fun apply(base: Statement, description: Description): Statement {
        if (description.getAnnotation(LandscapeDisplay::class.java) == null) return base
        return object : Statement() {
            override fun evaluate() {
                val instrumentation = InstrumentationRegistry.getInstrumentation()
                val context = instrumentation.targetContext
                val displays = context.getSystemService(DisplayManager::class.java)
                val display = requireNotNull(displays.getDisplay(Display.DEFAULT_DISPLAY))
                val originalRotation = display.rotation
                val originalUserRotation = Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.USER_ROTATION,
                    originalRotation,
                )
                val autoRotate = Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.ACCELEROMETER_ROTATION,
                    0,
                ) != 0
                val size = displaySize(display)
                val landscapeRotation = if (size.x > size.y) originalRotation else (originalRotation + 1) % 4
                try {
                    assertTrue(
                        "Could not rotate the test display",
                        instrumentation.uiAutomation.setRotation(landscapeRotation),
                    )
                    base.evaluate()
                } finally {
                    assertTrue(
                        "Could not restore test display rotation",
                        instrumentation.uiAutomation.setRotation(originalUserRotation),
                    )
                    if (autoRotate) {
                        assertTrue(
                            "Could not restore automatic display rotation",
                            instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE),
                        )
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun displaySize(display: Display): Point = Point().also(display::getRealSize)
}
