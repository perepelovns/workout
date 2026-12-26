package com.example.example.data

/**
 * Пользовательское оформление темы. Хранится в TrackerRepository и применяется в ExampleTheme.
 *
 * [lightOverrides] / [darkOverrides] — ключ роли (см. ThemeRole.key) → ARGB-цвет, переопределённый
 * поверх базовой палитры. Пустая карта — роль остаётся дефолтной.
 * [transparency] — глобальная прозрачность фонов/контейнеров: 1f — плотные, 0f — полностью прозрачные.
 * [dimming] — глобальное затемнение фонов/контейнеров: 0f — без изменений, 1f — в чёрный.
 */
data class ThemeCustomization(
    val lightOverrides: Map<String, Int> = emptyMap(),
    val darkOverrides: Map<String, Int> = emptyMap(),
    val transparency: Float = 1f,
    val dimming: Float = 0f,
)
