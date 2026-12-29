package com.fitdev.workout.ui

import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fitdev.workout.data.ThemeCustomization
import com.fitdev.workout.data.TrackerRepository
import com.fitdev.workout.ui.theme.ExampleTheme
import com.fitdev.workout.ui.theme.THEME_ROLES
import com.fitdev.workout.ui.theme.ThemeRole
import com.fitdev.workout.ui.theme.ThemeRoleGroup
import com.fitdev.workout.ui.theme.baseColorScheme

/**
 * Экран «Оформление темы»: редактирование цветов светлой и тёмной темы, глобальной прозрачности
 * и затемнения. В любой момент можно откатить цвета конкретной темы или всё оформление сразу.
 *
 * Правки пишутся в [TrackerRepository] и тут же применяются ко всему приложению через [onChanged].
 */
@Composable
fun ThemeEditorScreen(
    repository: TrackerRepository,
    initialDark: Boolean,
    onBack: () -> Unit,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier,
    innerPadding: PaddingValues = PaddingValues(0.dp),
) {
    // Направление раскладки — для корректных левого/правого инсетов в ландшафте
    val layoutDir = LocalLayoutDirection.current
    var editingDark by remember { mutableStateOf(initialDark) }
    var pickerRole by remember { mutableStateOf<ThemeRole?>(null) }

    // Системный «назад» возвращает в профиль, а не закрывает приложение.
    // Пока открыт пикер цвета — back обрабатывает сам диалог.
    BackHandler(enabled = pickerRole == null) {
        onBack()
    }

    val customization = repository.themeCustomization()
    val overrides = if (editingDark) customization.darkOverrides else customization.lightOverrides
    val baseScheme = baseColorScheme(editingDark)

    Column(
        modifier = modifier
            // Горизонтальные инсеты (ландшафт с вырезом) — на уровне root
            .padding(
                start = innerPadding.calculateLeftPadding(layoutDir),
                end = innerPadding.calculateRightPadding(layoutDir)
            )
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Верхний инсет первым ребёнком: при покое шапка под статус-баром, при скролле уезжает под него
        Spacer(Modifier.height(innerPadding.calculateTopPadding()))

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
            }
            Text(
                text = "Оформление темы",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        }

        Text(
            text = "Правки применяются сразу ко всему приложению — кнопка «Применить» не нужна.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Какую тему редактируем: цвета хранятся отдельно для светлой и тёмной
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !editingDark,
                onClick = { editingDark = false },
                label = { Text("Светлая") }
            )
            FilterChip(
                selected = editingDark,
                onClick = { editingDark = true },
                label = { Text("Тёмная") }
            )
        }

        Text(
            text = "Превью — так выглядит выбранная тема с текущими правками",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        ThemePreviewCard(customization = customization, dark = editingDark)

        // Цвета по ролям, сгруппированные: кнопки, фоны, рамки, текст
        ThemeRoleGroup.values().forEach { group ->
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp)
            )
            THEME_ROLES.filter { it.group == group }.forEach { role ->
                val current = overrides[role.key]?.let { Color(it) } ?: role.get(baseScheme)
                RoleRow(label = role.label, color = current, onClick = { pickerRole = role })
            }
        }

        HorizontalSpacerLine()

        Text(
            text = "Прозрачность фонов",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "1 — плотные фоны, 0 — полностью прозрачные",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = customization.transparency,
            onValueChange = { repository.themeTransparency = it; onChanged() },
            valueRange = 0f..1f
        )

        Text(
            text = "Затемнение",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "0 — без изменений, 1 — фоны уходят в чёрный",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = customization.dimming,
            onValueChange = { repository.themeDimming = it; onChanged() },
            valueRange = 0f..1f
        )

        HorizontalSpacerLine()

        // Откат: цвета конкретной темы или всё оформление сразу
        Text(
            text = "Сброс",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = "Первая кнопка возвращает цвета только выбранной выше темы к стандартным. " +
                "Вторая сбрасывает всё оформление сразу: обе темы, прозрачность и затемнение.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { repository.clearThemeColors(editingDark); onChanged() }) {
                Text("Сбросить цвета «${if (editingDark) "Тёмной" else "Светлой"}» темы")
            }
            OutlinedButton(onClick = { repository.resetThemeAppearance(); onChanged() }) {
                Text("Сбросить всё оформление")
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        // Прокручиваемый «хвост»: контент уходит под нижнюю панель, но последний элемент поднимается выше неё
        Spacer(Modifier.height(innerPadding.calculateBottomPadding()))
    }

    pickerRole?.let { role ->
        val current = overrides[role.key]?.let { Color(it) } ?: role.get(baseScheme)
        // Пикер в нейтральной схеме: контролы диалога не сливаются с редактируемым цветом
        MaterialTheme(colorScheme = neutralPickerScheme(initialDark)) {
            ColorPickerDialog(
                initial = current,
                onDismiss = { pickerRole = null },
                onConfirm = { color ->
                    repository.setThemeColorOverride(editingDark, role.key, color.toArgb())
                    onChanged()
                    pickerRole = null
                }
            )
        }
    }
}

/** Строка роли: свотч текущего цвета, подпись и тап для открытия пикера. */
@Composable
private fun RoleRow(label: String, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(color, CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Default.Edit,
            contentDescription = "Изменить цвет",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Карточка-превью: рендерит выбранный уровень с текущим оформлением, независимо от активной темы. */
@Composable
private fun ThemePreviewCard(customization: ThemeCustomization, dark: Boolean) {
    ExampleTheme(darkTheme = dark, customization = customization) {
        val scheme = MaterialTheme.colorScheme
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(scheme.background, RoundedCornerShape(16.dp))
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {}) { Text("Кнопка") }
                    OutlinedButton(onClick = {}) { Text("Контур") }
                }
                Text("Основной текст", color = scheme.onBackground, style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Вторичный текст",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, scheme.outline)
                ) {
                    Text(
                        text = "Контейнер",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        color = scheme.onSurface
                    )
                }
            }
        }
    }
}

/** Диалог выбора цвета: слайдеры оттенка, насыщенности, яркости и прозрачности (HSV + альфа). */
@Composable
private fun ColorPickerDialog(
    initial: Color,
    onDismiss: () -> Unit,
    onConfirm: (Color) -> Unit,
) {
    val hsv = remember {
        FloatArray(3).also { AndroidColor.colorToHSV(initial.toArgb(), it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var brightness by remember { mutableFloatStateOf(hsv[2]) }
    var alpha by remember { mutableFloatStateOf(AndroidColor.alpha(initial.toArgb()) / 255f) }

    val argb = AndroidColor.HSVToColor(
        (alpha * 255).toInt().coerceIn(0, 255),
        floatArrayOf(hue, saturation, brightness)
    )
    val color = Color(argb)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Выбор цвета") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                // Крупное окно на шахматке: цвет и его прозрачность видны отдельно от контролов
                ColorPreviewSwatch(
                    color = color,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Оттенок",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HueSlider(hue = hue, onHueChange = { hue = it })
                PickerSlider("Насыщенность", saturation) { saturation = it }
                PickerSlider("Яркость", brightness) { brightness = it }
                PickerSlider("Прозрачность", alpha) { alpha = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(color) }) { Text("ОК") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

@Composable
private fun PickerSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onChange: (Float) -> Unit,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(value = value, onValueChange = onChange, valueRange = valueRange)
    }
}

/**
 * Ползунок оттенка с rainbow-треком: под белым бегунком — спектр оттенков 0–360°.
 * Собственный трек Slider сделан прозрачным, чтобы проявлялся градиент позади.
 */
@Composable
private fun HueSlider(hue: Float, onHueChange: (Float) -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(8.dp))
        ) {
            drawRect(brush = Brush.horizontalGradient(HUE_RAINBOW))
        }
        Slider(
            value = hue,
            onValueChange = onHueChange,
            valueRange = 0f..360f,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Цвета спектра для rainbow-трека оттенка: 0°→360°, красный→жёлтый→зелёный→…→красный. */
private val HUE_RAINBOW = listOf(
    Color(0xFFFF0000), // 0° красный
    Color(0xFFFFFF00), // 60° жёлтый
    Color(0xFF00FF00), // 120° зелёный
    Color(0xFF00FFFF), // 180° голубой
    Color(0xFF0000FF), // 240° синий
    Color(0xFFFF00FF), // 300° пурпурный
    Color(0xFFFF0000), // 360° красный
)

@Composable
private fun HorizontalSpacerLine() {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

/**
 * Нейтральная серо-синяя схема для диалога выбора цвета. Контролы пикера (ползунки, кнопки, фон)
 * не берут цвет из редактируемой темы, поэтому не сливаются с тем цветом, который меняешь.
 */
private fun neutralPickerScheme(dark: Boolean): ColorScheme = if (dark) {
    darkColorScheme(
        primary = Color(0xFF90A4AE),
        onPrimary = Color(0xFF101417),
        background = Color(0xFF121212),
        onBackground = Color(0xFFE4E4E4),
        surface = Color(0xFF1C1C1C),
        onSurface = Color(0xFFE4E4E4),
        surfaceContainerHigh = Color(0xFF2A2A2A),
        outline = Color(0xFF5F5F5F),
    )
} else {
    lightColorScheme(
        primary = Color(0xFF455A64),
        onPrimary = Color.White,
        background = Color(0xFFFAFAFA),
        onBackground = Color(0xFF1B1B1B),
        surface = Color(0xFFFAFAFA),
        onSurface = Color(0xFF1B1B1B),
        surfaceContainerHigh = Color(0xFFECECEC),
        outline = Color(0xFF9A9A9A),
    )
}

/** Окно предпросмотра цвета на серо-белой шахматке: сквозь полупрозрачный цвет видна клетка. */
@Composable
private fun ColorPreviewSwatch(color: Color, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .border(1.dp, Color.Gray, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
    ) {
        val cell = 14.dp.toPx()
        val rows = (size.height / cell).toInt() + 1
        val cols = (size.width / cell).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) Color(0xFFBDBDBD) else Color.White,
                    topLeft = Offset(c * cell, r * cell),
                    size = Size(cell, cell)
                )
            }
        }
        drawRect(color)
    }
}