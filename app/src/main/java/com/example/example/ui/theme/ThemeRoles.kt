package com.example.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** Группа редактируемых ролей цвета в редакторе темы. */
enum class ThemeRoleGroup(val title: String) {
    BUTTONS("Кнопки и акценты"),
    BACKGROUNDS("Фоны и поверхности"),
    OUTLINES("Рамки и обводки"),
    TEXT("Текст"),
}

/**
 * Редактируемая роль цвета: [key] — ключ для хранения в TrackerRepository, [label] — подпись в UI,
 * [get] — текущий цвет из схемы, [apply] — возвращает схему с подменённым цветом этой роли.
 */
class ThemeRole(
    val key: String,
    val label: String,
    val group: ThemeRoleGroup,
    val get: (ColorScheme) -> Color,
    val apply: (ColorScheme, Color) -> ColorScheme,
)

/** Роли, доступные пользователю для изменения, сгруппированные по [ThemeRoleGroup]. */
val THEME_ROLES: List<ThemeRole> = listOf(
    ThemeRole("primary", "Кнопка — фон", ThemeRoleGroup.BUTTONS,
        { it.primary }, { s, c -> s.copy(primary = c) }),
    ThemeRole("onPrimary", "Кнопка — текст", ThemeRoleGroup.BUTTONS,
        { it.onPrimary }, { s, c -> s.copy(onPrimary = c) }),
    ThemeRole("primaryContainer", "Контейнер акцента", ThemeRoleGroup.BUTTONS,
        { it.primaryContainer }, { s, c -> s.copy(primaryContainer = c) }),
    ThemeRole("onPrimaryContainer", "Текст в контейнере", ThemeRoleGroup.BUTTONS,
        { it.onPrimaryContainer }, { s, c -> s.copy(onPrimaryContainer = c) }),
    ThemeRole("background", "Фон экрана", ThemeRoleGroup.BACKGROUNDS,
        { it.background }, { s, c -> s.copy(background = c) }),
    ThemeRole("surface", "Поверхность", ThemeRoleGroup.BACKGROUNDS,
        { it.surface }, { s, c -> s.copy(surface = c) }),
    ThemeRole("surfaceContainer", "Контейнер", ThemeRoleGroup.BACKGROUNDS,
        { it.surfaceContainer }, { s, c -> s.copy(surfaceContainer = c) }),
    ThemeRole("surfaceContainerHigh", "Контейнер повыше", ThemeRoleGroup.BACKGROUNDS,
        { it.surfaceContainerHigh }, { s, c -> s.copy(surfaceContainerHigh = c) }),
    ThemeRole("surfaceContainerHighest", "Контейнер выше всего", ThemeRoleGroup.BACKGROUNDS,
        { it.surfaceContainerHighest }, { s, c -> s.copy(surfaceContainerHighest = c) }),
    ThemeRole("outline", "Рамка", ThemeRoleGroup.OUTLINES,
        { it.outline }, { s, c -> s.copy(outline = c) }),
    ThemeRole("outlineVariant", "Рамка тусклая", ThemeRoleGroup.OUTLINES,
        { it.outlineVariant }, { s, c -> s.copy(outlineVariant = c) }),
    ThemeRole("onBackground", "Текст на фоне", ThemeRoleGroup.TEXT,
        { it.onBackground }, { s, c -> s.copy(onBackground = c) }),
    ThemeRole("onSurface", "Текст на поверхности", ThemeRoleGroup.TEXT,
        { it.onSurface }, { s, c -> s.copy(onSurface = c) }),
    ThemeRole("onSurfaceVariant", "Вторичный текст", ThemeRoleGroup.TEXT,
        { it.onSurfaceVariant }, { s, c -> s.copy(onSurfaceVariant = c) }),
)