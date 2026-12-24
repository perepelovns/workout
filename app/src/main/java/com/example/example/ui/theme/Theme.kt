package com.example.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.example.data.ThemeCustomization

private val DarkColorScheme = darkColorScheme(
    primary = OrangePrimary,
    onPrimary = OrangeOnPrimary,
    primaryContainer = OrangePrimaryContainer,
    onPrimaryContainer = OrangeOnPrimaryContainer,
    secondary = OrangeSecondary,
    secondaryContainer = OrangeSecondaryContainer,
    onSecondaryContainer = OrangeOnPrimaryContainer,
    tertiary = White,
    onTertiary = Black,
    tertiaryContainer = DarkSurfaceVariant,
    onTertiaryContainer = White,
    background = Black,
    onBackground = White,
    surface = Black,
    onSurface = White,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainer = Color(0xFF0D0D0D),
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
)

private val LightColorScheme = lightColorScheme(
    primary = OrangePrimary,
    onPrimary = OrangeOnPrimary,
    primaryContainer = WarmPrimaryContainer,
    onPrimaryContainer = WarmOnPrimaryContainer,
    secondaryContainer = WarmSecondaryContainer,
    onSecondaryContainer = WarmOnSecondaryContainer,
    tertiaryContainer = WarmTertiaryContainer,
    onTertiaryContainer = WarmOnTertiaryContainer,
    background = WarmBackground,
    onBackground = WarmOnBackground,
    surface = WarmBackground,
    onSurface = WarmOnBackground,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = WarmOnSurfaceVariant,
    surfaceContainer = WarmSurfaceContainer,
    surfaceContainerHigh = WarmSurfaceContainerHigh,
    surfaceContainerHighest = WarmSurfaceContainerHighest,
    outline = WarmOutline,
    outlineVariant = WarmOutlineVariant,
)

/** Базовая схема темы без пользовательских правок — используется редактором как источник дефолтов. */
fun baseColorScheme(dark: Boolean): ColorScheme = if (dark) DarkColorScheme else LightColorScheme

/**
 * Собрать итоговую схему: базовая палитра + переопределения ролей из [customization]
 * + глобальные прозрачность и затемнение фонов/контейнеров.
 */
fun buildScheme(darkTheme: Boolean, customization: ThemeCustomization): ColorScheme {
    val overrides = if (darkTheme) customization.darkOverrides else customization.lightOverrides
    var scheme = baseColorScheme(darkTheme)
    overrides.forEach { (key, argb) ->
        val role = THEME_ROLES.firstOrNull { it.key == key } ?: return@forEach
        scheme = role.apply(scheme, Color(argb))
    }
    return scheme.withSurfaceEffects(customization.transparency, customization.dimming)
}

/**
 * Глобальные эффекты поверх фонов/контейнеров: [transparency] умножает альфу (1f — плотно, 0f —
 * прозрачно), [dimming] затемняет цвет к чёрному (0f — без изменений, 1f — в чёрный).
 */
private fun ColorScheme.withSurfaceEffects(transparency: Float, dimming: Float): ColorScheme {
    fun Color.applyEffects(): Color {
        val t = transparency.coerceIn(0f, 1f)
        val f = 1f - dimming.coerceIn(0f, 1f)
        return Color(red * f, green * f, blue * f, alpha * t)
    }
    return copy(
        background = background.applyEffects(),
        surface = surface.applyEffects(),
        surfaceContainer = surfaceContainer.applyEffects(),
        surfaceContainerHigh = surfaceContainerHigh.applyEffects(),
        surfaceContainerHighest = surfaceContainerHighest.applyEffects(),
    )
}

@Composable
fun ExampleTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    customization: ThemeCustomization = ThemeCustomization(),
    content: @Composable () -> Unit
) {
    // Динамические цвета не используются: палитра фиксированная (оранжевый/белый/чёрный)
    MaterialTheme(
        colorScheme = buildScheme(darkTheme, customization),
        typography = Typography,
        content = content
    )
}