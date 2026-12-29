package com.fitdev.workout.ui

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fitdev.workout.data.ProfileChange
import com.fitdev.workout.data.TrackerRepository
import kotlinx.coroutines.launch

/** Варианты периода для экрана статистики: подпись — число дней программы. */
private val RANGE_OPTIONS = listOf(
    "Неделя" to 7,
    "Месяц" to 30,
    "Полгода" to 182,
    "Год" to 365
)

/**
 * Полный экран статистики: открывается горизонтально, график крупный,
 * внизу — переключатели периода, видимость упражнений и цвета линий.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullStatsScreen(
    repository: TrackerRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    innerPadding: PaddingValues = PaddingValues(0.dp),
) {
    // Направление раскладки — для корректных левого/правого инсетов в ландшафте
    val layoutDir = LocalLayoutDirection.current
    val context = LocalContext.current
    val changes = remember { repository.profileChanges() }
    val exercises = remember { repository.exercises() }
    val maxes = remember { repository.maxes() }
    val titleMap = remember { repository.exerciseTitleMap() }

    fun titleFor(key: String): String = titleMap[key] ?: key

    // Настройки отображения: общие с маленьким графиком, хранятся в репозитории
    var rangeDays by remember { mutableIntStateOf(repository.chartRangeDays) }
    val stats = remember(rangeDays) { repository.statsFor(rangeDays) }
    var hiddenKeys by remember { mutableStateOf(repository.chartHiddenExercises()) }
    var weightVisible by remember { mutableStateOf(repository.chartWeightVisible) }
    var gridH by remember { mutableStateOf(repository.chartGridH) }
    var gridV by remember { mutableStateOf(repository.chartGridV) }
    var bgIndex by remember { mutableIntStateOf(repository.chartBackground) }
    var colorIndices by remember { mutableStateOf(repository.chartColors()) }
    // Окно выбора цвета линии: ключ упражнения или CHART_WEIGHT_KEY
    var paletteTarget by remember { mutableStateOf<String?>(null) }
    var showBgPicker by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }

    // Системный «назад» без обработчика завершает activity и выкидывает из приложения.
    // Возвращаемся в профиль; пока открыт диалог — back обрабатывает сам диалог.
    BackHandler(enabled = paletteTarget == null && !showExport && !showBgPicker) {
        onBack()
    }

    val weightSamples = remember(rangeDays, weightVisible) {
        if (weightVisible) repository.weightInRange(rangeDays) else emptyList()
    }
    val palette = CHART_PALETTE

    // Горизонтальная ориентация даёт графику больше места; при выходе всё возвращаем
    DisposableEffect(Unit) {
        val activity = context.findActivity()
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    fun defaultIndex(key: String) = if (key == CHART_WEIGHT_KEY) {
        2
    } else {
        exercises.indexOfFirst { it.key == key }.coerceAtLeast(0)
    }

    fun seriesColor(key: String): Color =
        palette[(colorIndices[key] ?: defaultIndex(key)) % palette.size]

    val chartStyle = ChartStyle(
        showGridH = gridH,
        showGridV = gridV,
        background = CHART_BACKGROUNDS[bgIndex
            .coerceIn(0, CHART_BACKGROUNDS.lastIndex)].second,
        weight = weightSamples,
        weightColor = seriesColor(CHART_WEIGHT_KEY)
    )

    Column(
        modifier = modifier
            // Горизонтальные инсеты (ландшафт с вырезом) — на уровне root, шапка и тело получают их автоматически
            .padding(
                start = innerPadding.calculateLeftPadding(layoutDir),
                end = innerPadding.calculateRightPadding(layoutDir)
            )
            .fillMaxSize()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Верхний инсет на шапке: фиксированная шапка остаётся под статус-баром
                .padding(
                    start = 8.dp,
                    end = 8.dp,
                    top = 8.dp + innerPadding.calculateTopPadding(),
                    bottom = 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Назад"
                )
            }
            Text(
                text = "Статистика",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = { showExport = true }) { Text("Экспорт") }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val chartHeight = (maxHeight * 0.5f).coerceAtLeast(180.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Ключи, которые реально есть в данных: помимо программных — кастомные из «Другого»
                val dataKeys = remember(stats) { stats.flatMap { it.values.keys }.distinct() }
                val chartKeys = remember(exercises, dataKeys) {
                    val programKeys = exercises.map { it.key }
                    programKeys + dataKeys.filter { it !in programKeys }
                }
                val visibleKeys = chartKeys.filter { it !in hiddenKeys }
                // Заглушка вместо графика, пока данных мало для линии (меньше двух точек)
                if (stats.size < 2) {
                    Text(
                        text = if (stats.isEmpty())
                            "Нет записей за выбранный период."
                        else
                            "Пока одна запись за период — нужно больше данных для графика.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else if (visibleKeys.isEmpty()) {
                    Text(
                        text = "Отметь упражнения ниже — их линии появятся на графике.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    StatsChart(
                        stats = stats,
                        keys = visibleKeys,
                        colorOf = { seriesColor(it) },
                        style = chartStyle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(chartHeight),
                        planned = repository.plannedForecast(
                            stats.last().date, repository.remainingProgramDays + 1
                        ),
                        forecastDays = repository.remainingProgramDays,
                        rangeDays = rangeDays
                    )
                    // Подпись периода: видно, что выбор масштаба реально действует
                    fun dateLabel(date: java.time.LocalDate) = DateFormats.day(date)
                    Text(
                        text = "Период: ${dateLabel(stats.first().date)} — ${dateLabel(stats.last().date)}" +
                            " · записей: ${stats.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Период графика
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RANGE_OPTIONS.forEach { (label, days) ->
                        FilterChip(
                            selected = rangeDays == days,
                            onClick = {
                                rangeDays = days
                                repository.chartRangeDays = days
                            },
                            label = { Text(label) }
                        )
                    }
                }

                // Видимость линий упражнений и их цвета
                FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    chartKeys.forEach { key ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = key !in hiddenKeys,
                                onCheckedChange = { checked ->
                                    hiddenKeys = if (checked) {
                                        hiddenKeys - key
                                    } else {
                                        hiddenKeys + key
                                    }
                                    repository.setChartHiddenExercises(hiddenKeys)
                                }
                            )
                            Text(titleFor(key), style = MaterialTheme.typography.bodyMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            ColorSwatch(
                                color = seriesColor(key),
                                onClick = { paletteTarget = key }
                            )
                        }
                    }
                    // Линия веса: отдельный переключатель и свой цвет
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = weightVisible,
                            onCheckedChange = {
                                weightVisible = it
                                repository.chartWeightVisible = it
                            }
                        )
                        Text("Вес", style = MaterialTheme.typography.bodyMedium)
                        Spacer(modifier = Modifier.width(6.dp))
                        ColorSwatch(
                            color = seriesColor(CHART_WEIGHT_KEY),
                            onClick = { paletteTarget = CHART_WEIGHT_KEY }
                        )
                    }
                }

                // Фон графика и сетка
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = { showBgPicker = true },
                        shape = RoundedCornerShape(8.dp),
                        color = CHART_BACKGROUNDS[bgIndex
                            .coerceIn(0, CHART_BACKGROUNDS.lastIndex)].second
                            ?: MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = "Фон",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    FilterChip(
                        selected = gridH,
                        onClick = {
                            gridH = !gridH
                            repository.chartGridH = gridH
                        },
                        label = { Text("Горизонтальная сетка") }
                    )
                    FilterChip(
                        selected = gridV,
                        onClick = {
                            gridV = !gridV
                            repository.chartGridV = gridV
                        },
                        label = { Text("Вертикальная сетка") }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "Максимумы",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    text = exercises
                        .mapNotNull { exercise ->
                            (maxes[exercise.key] ?: 0)
                                .takeIf { it > 0 }
                                ?.let { "${exercise.title}: ${it}" }
                        }
                        .joinToString(" · ")
                        .ifEmpty { "Максимумы пока не заданы." },
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "История изменений профиля",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp)
                )
                if (changes.isEmpty()) {
                    Text(
                        text = "Изменений пока не было.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    changes.forEach { change -> ProfileChangeRow(change) }
                }
                Spacer(modifier = Modifier.height(16.dp))

                // Прокручиваемый «хвост»: контент уходит под нижнюю панель, но последний элемент поднимается выше неё
                Spacer(Modifier.height(innerPadding.calculateBottomPadding()))
            }
        }
    }

    // Палитра: выбор цвета линии в отдельном небольшом окне
    paletteTarget?.let { target ->
        LineColorPickerDialog(
            targetLabel = if (target == CHART_WEIGHT_KEY) "вес" else titleFor(target),
            palette = palette,
            selectedIndex = colorIndices[target] ?: defaultIndex(target),
            onSelect = { idx ->
                repository.setChartColor(target, idx)
                colorIndices = colorIndices + (target to idx)
                paletteTarget = null
            },
            onDismiss = { paletteTarget = null }
        )
    }

    if (showExport) {
        StatsExportDialog(repository = repository, onDismiss = { showExport = false })
    }

    if (showBgPicker) {
        ChartBackgroundPickerDialog(
            onSelect = { idx ->
                bgIndex = idx
                repository.chartBackground = idx
                showBgPicker = false
            },
            onDismiss = { showBgPicker = false }
        )
    }
}

/** Круглый образец цвета линии с обводкой — тап открывает палитру. */
@Composable
private fun ColorSwatch(color: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = color,
        modifier = Modifier.size(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {}
}

/** Палитра: выбор цвета линии упражнения. */
@Composable
private fun LineColorPickerDialog(
    targetLabel: String,
    palette: List<Color>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Цвет линии: $targetLabel") },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                palette.forEachIndexed { idx, color ->
                    val selected = idx == selectedIndex
                    Surface(
                        onClick = { onSelect(idx) },
                        shape = CircleShape,
                        color = color,
                        modifier = Modifier.size(36.dp),
                        border = BorderStroke(
                            width = if (selected) 3.dp else 1.dp,
                            color = MaterialTheme.colorScheme.outline
                        )
                    ) {}
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}

/** Выгрузка статистики: JSON или CSV, копирование в буфер и системный шеринг. */
@Composable
private fun StatsExportDialog(
    repository: TrackerRepository,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val exportJson = remember { repository.statsExportJson() }
    val exportCsv = remember { repository.statsExportCsv() }
    var exportFormat by remember { mutableStateOf("JSON") }
    val exportText = if (exportFormat == "JSON") exportJson else exportCsv
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Выгрузка статистики") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (exportFormat == "JSON")
                        "JSON: профиль, максимумы, история веса и записи по дням " +
                            "за всю текущую программу."
                    else
                        "CSV: секции profile, maxes, weight_history, days — " +
                            "удобно открыть в таблице.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = exportFormat == "JSON",
                        onClick = { exportFormat = "JSON"; copied = false },
                        label = { Text("JSON") }
                    )
                    FilterChip(
                        selected = exportFormat == "CSV",
                        onClick = { exportFormat = "CSV"; copied = false },
                        label = { Text("CSV") }
                    )
                }
                OutlinedTextField(
                    value = exportText,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(exportFormat) },
                    minLines = 10,
                    maxLines = 14,
                    modifier = Modifier.fillMaxWidth()
                )
                if (copied) {
                    Text(
                        text = "✓ Скопировано в буфер",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Статистика тренировок")
                        putExtra(Intent.EXTRA_TEXT, exportText)
                    }
                    context.startActivity(Intent.createChooser(share, "Выгрузить статистику"))
                }) {
                    Text("Поделиться")
                }
                TextButton(onClick = {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("stats-export", exportText)))
                    }
                    copied = true
                }) {
                    Text("Копировать")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}

/** Выбор фона графика из [CHART_BACKGROUNDS]. */
@Composable
private fun ChartBackgroundPickerDialog(
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Фон графика") },
        text = {
            Column {
                CHART_BACKGROUNDS.forEachIndexed { idx, (name, _) ->
                    TextButton(onClick = { onSelect(idx) }) {
                        Text(name)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

/** Ближайшая Activity из цепочки контекстов — для принудительной ориентации экрана. */
internal fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
private fun ProfileChangeRow(change: ProfileChange) {
    val time = DateFormats.dayTime(change.timestamp)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(
                text = "${change.field}: ${change.oldValue} → ${change.newValue}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = time,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}