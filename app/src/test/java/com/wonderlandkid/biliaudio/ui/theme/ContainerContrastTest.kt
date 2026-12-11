package com.wonderlandkid.biliaudio.ui.theme

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContainerContrastTest {
    @Test
    fun containersStayReadableWhenLightAndDarkRolesCrossDuringATransition() {
        val dark = Color(0xff583633)
        val light = Color(0xffffdccc)
        for (frame in 0..20) {
            val progress = frame / 20f
            val background = lerp(dark, light, progress)
            val foreground = lerp(Color.White, Color.Black, progress)
            val scheme = lightColorScheme(
                primaryContainer = background,
                onPrimaryContainer = foreground,
                secondaryContainer = background,
                onSecondaryContainer = foreground,
                tertiaryContainer = background,
                onTertiaryContainer = foreground,
                errorContainer = background,
                onErrorContainer = foreground,
            ).withReadableContainers()

            assertEquals(background, scheme.primaryContainer)
            val bg = background.luminance() + 0.05f
            for (color in listOf(
                scheme.onPrimaryContainer, scheme.onSecondaryContainer,
                scheme.onTertiaryContainer, scheme.onErrorContainer,
            )) {
                val fg = color.luminance() + 0.05f
                assertTrue(maxOf(bg, fg) / minOf(bg, fg) >= 4.5f)
            }
        }
    }
}
