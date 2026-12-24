package com.example.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.example.example.R
import androidx.core.content.ContextCompat
import com.example.example.data.Achievement
import com.example.example.data.DayStat
import com.example.example.data.Gender
import com.example.example.data.MAX_AVATAR_FILE_MB
import com.example.example.data.MAX_PROGRAM_DAYS
import com.example.example.data.MAX_WORKOUT_REPS
import com.example.example.data.ProfileChange
import com.example.example.data.DEFAULT_ACHIEVEMENTS
import com.example.example.data.ThemeMode
import com.example.example.data.TrackerRepository
import com.example.example.data.buildAchievements
import com.example.example.data.formatWeight
import com.example.example.notify.ReminderScheduler
import com.example.example.notify.RestTimerSignal
import com.example.example.ui.theme.ExampleTheme
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Экран профиля: статистика за 7 дней, данные пользователя,
 * человечек-заглушка (зависит от роста/веса/уровня) и сброс достижений.
 */
@Composable
fun ProfileScreen(
    repository: TrackerRepository,
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    onOpenFullStats: () -> Unit,
    onOpenProgramEdit: () -> Unit,
    onOpenThemeEditor: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // tick обновляется после любого изменения данных — пересчитываем отображаемые значения
    var tick by remember { mutableIntStateOf(0) }
    // Период графика общий с полным экраном статистики: настройка сохраняется в prefs
    val stats = remember(tick) { repository.statsFor(repository.chartRangeDays) }
    val streak = remember(tick) { repository.streakDays }
    val heightCm = remember(tick) { repository.heightCm }
    val weightKg = remember(tick) { repository.weightKg }
    val weightTrend = remember(tick) { repository.weightTrend() }
    val bmi = remember(weightKg, heightCm) {
        if (heightCm <= 0 || weightKg <= 0.0) 0.0
        else weightKg / ((heightCm / 100.0) * (heightCm / 100.0))
    }
    val gender = remember(tick) { repository.gender }
    val exercises = remember(tick) { repository.exercises() }
    val maxes = remember(tick) { repository.maxes() }
    val power = remember(tick) { repository.power }
    val workoutsCount = remember(tick) { repository.workoutsCount }
    val titleMap = remember(tick) { repository.exerciseTitleMap() }
    val hiddenKeys = remember(tick) { repository.chartHiddenExercises() }
    // Ключи, которые реально встречаются в данных: помимо программных — кастомные из «Другого»
    val dataKeys = remember(stats) { stats.flatMap { it.values.keys }.distinct() }
    // Серии: упражнения программы + ключи из данных (кастомные), минус скрытые
    val seriesKeys = remember(exercises, hiddenKeys, dataKeys) {
        val programKeys = exercises.map { it.key }
        (programKeys + dataKeys.filter { it !in programKeys }).filter { it !in hiddenKeys }
    }

    fun titleFor(key: String): String = titleMap[key] ?: key
    val colorIndices = remember(tick) { repository.chartColors() }
    val seriesPalette = CHART_PALETTE

    // Настройки отображения графика — общие с полным экраном статистики
    fun colorFor(key: String): Color {
        val defaultIdx = if (key == CHART_WEIGHT_KEY) {
            2
        } else {
            exercises.indexOfFirst { it.key == key }.coerceAtLeast(0)
        }
        return seriesPalette[(colorIndices[key] ?: defaultIdx) % seriesPalette.size]
    }

    val chartStyle = ChartStyle(
        showGridH = repository.chartGridH,
        showGridV = repository.chartGridV,
        background = CHART_BACKGROUNDS[repository.chartBackground
            .coerceIn(0, CHART_BACKGROUNDS.lastIndex)].second,
        weight = if (repository.chartWeightVisible) {
            repository.weightInRange(repository.chartRangeDays)
        } else {
            emptyList()
        },
        weightColor = colorFor(CHART_WEIGHT_KEY)
    )

    var showResetDialog by remember { mutableStateOf(false) }
    // Ручной перенос дня программы: переустановка/импорт посреди процесса
    var showDayEdit by remember { mutableStateOf(false) }
    val programDay = remember(tick) { repository.currentDayNumber }
    // Импорт/экспорт списка достижений — диалоги как в редакторе программы
    var showAchImport by remember { mutableStateOf(false) }
    var achImportText by remember { mutableStateOf("") }
    var achImportError by remember { mutableStateOf<String?>(null) }
    var showAchExport by remember { mutableStateOf(false) }
    var editHeight by remember { mutableStateOf(false) }
    var editWeight by remember { mutableStateOf(false) }
    var editGender by remember { mutableStateOf(false) }
    var editMaxKey by remember { mutableStateOf<String?>(null) }
    var showLevelInfo by remember { mutableStateOf(false) }
    var showBmiScale by remember { mutableStateOf(false) }
    // Пасхалка: невидимый хотспот в правом верхнем углу открывает окно «Автор»
    var showEasterEgg by remember { mutableStateOf(false) }
    var remindersEnabled by remember { mutableStateOf(repository.remindersEnabled) }
    var reminderTimes by remember { mutableStateOf(repository.reminderTimes()) }
    var restTimerEnabled by remember { mutableStateOf(repository.restTimerEnabled) }
    var restTimerSeconds by remember { mutableStateOf(repository.restTimerSeconds) }
    var restTimerEndSignal by remember { mutableStateOf(repository.restTimerEndSignal) }
    var editRestTimer by remember { mutableStateOf(false) }
    var customAvatar by remember { mutableStateOf(repository.hasCustomAvatar) }
    var avatarVersion by remember { mutableIntStateOf(0) }
    var avatarMenu by remember { mutableStateOf(false) }
    // Сообщение в меню «Фото профиля»: Pair<это ошибка?, текст>
    var avatarImportMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val avatarScope = rememberCoroutineScope()
    // Системный выбор фотографии: разрешения не нужны, возвращает Uri выбранного фото
    val avatarPicker = rememberLauncherForActivityResult(
        PickVisualMedia()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        avatarScope.launch(Dispatchers.IO) {
            val result = runCatching { repository.setCustomAvatar(uri) }
            withContext(Dispatchers.Main) {
                customAvatar = repository.hasCustomAvatar
                avatarVersion++
                // Ошибку (слишком большой файл, битый формат) молча проглатывать нельзя
                result.onFailure { e ->
                    avatarImportMessage = true to "Не удалось загрузить фото: ${e.message}"
                    avatarMenu = true
                }
            }
        }
    }
    val avatarBitmap = remember(avatarVersion, customAvatar) {
        if (customAvatar) repository.customAvatarBitmap()?.asImageBitmap() else null
    }
    // Мультивыбор именованных наборов: имя файла — слот (man1..man5 / woman1..woman5)
    val avatarSetPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        avatarScope.launch(Dispatchers.IO) {
            val result = runCatching { repository.importAvatarSlots(uris) }
            withContext(Dispatchers.Main) {
                avatarVersion++
                avatarImportMessage = result.fold(
                    onSuccess = { r ->
                        val text = listOfNotNull(
                            r.imported.takeIf { it.isNotEmpty() }?.let { "Загружено: ${it.joinToString(", ")}" },
                            r.skipped.takeIf { it.isNotEmpty() }?.let { "Пропущено:\n${it.joinToString("\n")}" }
                        ).joinToString("\n")
                        (r.imported.isEmpty() || r.skipped.isNotEmpty()) to text
                    },
                    onFailure = { e -> true to "Не удалось импортировать: ${e.message}" }
                )
                avatarMenu = true // Показать результат
            }
        }
    }
    // Картинка именованного набора для текущей зоны телосложения (null — дефолтные drawable)
    val avatarSlotBitmap = remember(avatarVersion, customAvatar, gender, heightCm, weightKg) {
        if (customAvatar) null
        else {
            val slot = when (gender) {
                Gender.MALE -> "man${bmiIndex(bmi)}"
                Gender.FEMALE -> "woman${bmiIndex(bmi)}"
                Gender.SLIME -> null
            }
            slot?.let { repository.avatarSlotBitmap(it)?.asImageBitmap() }
        }
    }
    val context = LocalContext.current
    // Результат запроса разрешения не важен: будильники ставятся в любом случае,
    // а при отказе уведомления просто будут молчать до выдачи в настройках системы
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    // Системный «назад» без обработчика завершает activity и выкидывает из приложения.
    // Возвращаемся на главную; пока открыт диалог — back обрабатывает сам диалог.
    BackHandler(
        enabled = !showResetDialog && !editHeight && !editWeight && !editGender &&
            editMaxKey == null && !showLevelInfo && !showBmiScale && !editRestTimer &&
            !avatarMenu && !showAchImport && !showAchExport && !showDayEdit && !showEasterEgg
    ) {
        onBack()
    }

    /** Выбор времени напоминания: [index] — какое время менять, null — добавить новое. */
    fun pickReminderTime(index: Int?) {
        val initial = index?.let { LocalTime.parse(reminderTimes[it]) }
        TimePickerDialog(
            context,
            { _, hour, minute ->
                val time = "%02d:%02d".format(hour, minute)
                val updated = reminderTimes.toMutableList()
                if (index == null) updated.add(time) else updated[index] = time
                reminderTimes = updated.distinct().sorted()
                repository.setReminderTimes(reminderTimes)
                ReminderScheduler.scheduleAll(context, repository)
            },
            initial?.hour ?: 20,
            initial?.minute ?: 0,
            true
        ).show()
    }

    fun removeReminderTime(index: Int) {
        val updated = reminderTimes.toMutableList()
        updated.removeAt(index)
        reminderTimes = updated
        repository.setReminderTimes(reminderTimes)
        ReminderScheduler.scheduleAll(context, repository)
    }

    // RPG-уровень растёт от силы персонажа — суммы максимумов; шаг между уровнями постоянный
    val level = remember(tick, power) { repository.level() }
    val curPowerReq = remember(level) { repository.powerRequired(level) }
    val nextPowerReq = remember(level) { repository.powerRequired(level + 1) }
    val levelProgress = remember(power, curPowerReq, nextPowerReq) {
        ((power - curPowerReq).toFloat() / (nextPowerReq - curPowerReq)).coerceIn(0f, 1f)
    }
    // Пользовательский список достижений из JSON; null — используются встроенные
    var customAchievements by remember { mutableStateOf(repository.customAchievements()) }
    // Достижения вычисляются из текущих данных и не хранятся отдельно:
    // сброс истории и рекордов сбрасывает их автоматически
    val achievementStats = remember(tick, streak, workoutsCount, maxes, level) {
        repository.achievementStats()
    }
    val achievements = remember(achievementStats, customAchievements) {
        buildAchievements(customAchievements ?: DEFAULT_ACHIEVEMENTS, achievementStats)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Назад"
                )
            }
            Text(
                text = "Профиль",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.weight(1f))
            // Пасхалка: невидимая кнопка 48×48 в правом верхнем углу — тап открывает «Автор»
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { showEasterEgg = true }
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Персонаж: человечек + уровень + рекорды + данные профиля — в одной карточке
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Человечек по центру, характеристики по бокам: слева рост и вес, справа ИМТ и пол;
                        // каждая колонка отцентрована между краем карточки и картинкой
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CharacterStatRow(
                                    if (heightCm > 0) "$heightCm см" else "—"
                                ) { editHeight = true }
                                CharacterStatRow(
                                    value = if (weightKg > 0.0) "${formatWeight(weightKg)} кг" else "—",
                                    trend = weightTrend,
                                    onEdit = { editWeight = true }
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            AvatarFigure(
                                heightCm = heightCm,
                                weightKg = weightKg,
                                gender = gender,
                                photo = avatarBitmap,
                                slotPhoto = avatarSlotBitmap,
                                onClick = { avatarMenu = true }
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = if (bmi > 0.0) "ИМТ ${formatWeight((bmi * 10).roundToInt() / 10.0)}" else "ИМТ —",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = bmiColor(bmi),
                                    modifier = Modifier.clickable { showBmiScale = true }
                                )
                                CharacterStatRow(gender.symbol) { editGender = true }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Уровень $level",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { showLevelInfo = true }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { levelProgress },
                            modifier = Modifier
                                .fillMaxWidth(0.7f)
                                .height(8.dp)
                                .clip(CircleShape)
                                .clickable { showLevelInfo = true }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "🔥 $streak дней подряд",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    exercises.forEach { exercise ->
                        val max = maxes[exercise.key]
                        ProfileRow(
                            label = "Максимум: ${exercise.title}",
                            value = if (max != null) "$max" else "—",
                            onEdit = { editMaxKey = exercise.key }
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            // График за выбранный период (настройка общая с полным экраном статистики)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenFullStats)
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Статистика",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onOpenFullStats) {
                            Text(
                                text = "Раскрыть",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    // Заглушка вместо графика, пока данных мало для линии (меньше двух точек)
                    if (stats.size < 2) {
                        Text(
                            text = if (stats.isEmpty())
                                "Статистики пока нет…\nЗавершите первую тренировку — и здесь появится график."
                            else
                                "Пока одна запись — график появится, когда будет больше данных.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            textAlign = TextAlign.Center
                        )
                    } else {
                        StatsChart(
                            stats = stats,
                            keys = seriesKeys,
                            colorOf = { key -> colorFor(key) },
                            titleOf = { key -> titleFor(key) },
                            style = chartStyle,
                            modifier = Modifier.height(160.dp),
                            planned = repository.plannedForecast(
                                stats.last().date, repository.remainingProgramDays + 1
                            ),
                            forecastDays = repository.remainingProgramDays,
                            rangeDays = repository.chartRangeDays
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        ChartLegend(
                            entries = seriesKeys.map { key ->
                                colorFor(key) to titleFor(key)
                            }
                        )
                    }
                }
            }

            // Фактический день тренировок: после переустановки или импорта можно указать свой
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showDayEdit = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Фактический день тренировок",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "День $programDay",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Изменить",
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Тема: системная по умолчанию, либо принудительно светлая/тёмная
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Тема оформления",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = themeMode == ThemeMode.SYSTEM,
                            onClick = { onThemeModeChange(ThemeMode.SYSTEM) },
                            label = { Text("Системная") }
                        )
                        FilterChip(
                            selected = themeMode == ThemeMode.LIGHT,
                            onClick = { onThemeModeChange(ThemeMode.LIGHT) },
                            label = { Text("Светлая") }
                        )
                        FilterChip(
                            selected = themeMode == ThemeMode.DARK,
                            onClick = { onThemeModeChange(ThemeMode.DARK) },
                            label = { Text("Тёмная") }
                        )
                    }
                    TextButton(onClick = onOpenThemeEditor) {
                        Text("Настроить цвета и прозрачность")
                    }
                }
            }

            // Напоминания о тренировке: вкл/выкл и несколько времён
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Напоминания о тренировке",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = remindersEnabled,
                            onCheckedChange = { enabled ->
                                remindersEnabled = enabled
                                repository.remindersEnabled = enabled
                                ReminderScheduler.ensureChannel(context)
                                if (enabled && Build.VERSION.SDK_INT >= 33) {
                                    notificationPermissionLauncher.launch(
                                        Manifest.permission.POST_NOTIFICATIONS
                                    )
                                }
                                ReminderScheduler.scheduleAll(context, repository)
                            }
                        )
                    }
                    if (remindersEnabled) {
                        if (reminderTimes.isEmpty()) {
                            Text(
                                text = "Добавьте хотя бы одно время",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        reminderTimes.forEachIndexed { index, time ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = time,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { pickReminderTime(index) }
                                )
                                IconButton(onClick = { removeReminderTime(index) }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Удалить $time"
                                    )
                                }
                            }
                        }
                        TextButton(onClick = { pickReminderTime(null) }) {
                            Text("Добавить время")
                        }
                    }
                }
            }

            // Таймер отдыха между подходами: наличие и длительность
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Таймер отдыха",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = restTimerEnabled,
                            onCheckedChange = { enabled ->
                                restTimerEnabled = enabled
                                repository.restTimerEnabled = enabled
                            }
                        )
                    }
                    if (restTimerEnabled) {
                        CharacterStatRow(
                            value = "Пауза: $restTimerSeconds с",
                            onEdit = { editRestTimer = true }
                        )
                        Text(
                            text = "Сигнал по окончании паузы",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = restTimerEndSignal == RestTimerSignal.MODE_SOUND,
                                onClick = {
                                    restTimerEndSignal = RestTimerSignal.MODE_SOUND
                                    repository.restTimerEndSignal = restTimerEndSignal
                                },
                                label = { Text("Звук") }
                            )
                            FilterChip(
                                selected = restTimerEndSignal == RestTimerSignal.MODE_VIBRATE,
                                onClick = {
                                    restTimerEndSignal = RestTimerSignal.MODE_VIBRATE
                                    repository.restTimerEndSignal = restTimerEndSignal
                                },
                                label = { Text("Вибро") }
                            )
                            FilterChip(
                                selected = restTimerEndSignal == RestTimerSignal.MODE_SILENT,
                                onClick = {
                                    restTimerEndSignal = RestTimerSignal.MODE_SILENT
                                    repository.restTimerEndSignal = restTimerEndSignal
                                },
                                label = { Text("Тишина") }
                            )
                        }
                    }
                }
            }

            // Достижения: стрик, число тренировок, рекорды и уровень
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = CardShape,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Достижения",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${achievements.count { it.unlocked }}/${achievements.size}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    achievements.forEach { achievement ->
                        AchievementRow(achievement)
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    TextButton(
                        onClick = {
                            showAchImport = true
                            achImportError = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Загрузить достижения из JSON")
                    }
                    TextButton(
                        onClick = { showAchExport = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Выгрузить достижения (JSON-образец)")
                    }
                    if (customAchievements != null) {
                        TextButton(
                            onClick = {
                                repository.resetAchievementList()
                                customAchievements = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Вернуть встроенные достижения",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onOpenProgramEdit,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .height(44.dp)
            ) {
                Text(
                    text = "Править программу",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Button(
                onClick = { showResetDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .height(44.dp)
            ) {
                Text(
                    text = "Сбросить всё",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (avatarMenu) {
        val loadedSlots = remember(avatarVersion) { repository.avatarSlots() }
        // Правила наборов скрыты под «Подробнее», чтобы не перегружать диалог
        var slotsInfoExpanded by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {
                avatarMenu = false
                avatarImportMessage = null
            },
            title = {
                // Крестик вместо «Отмены»: закрытие всё равно дублируется кнопкой «Закрыть» внизу
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Фото профиля",
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        avatarMenu = false
                        avatarImportMessage = null
                    }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Закрыть"
                        )
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Блок одиночного фото: описание и кнопка загрузки рядом
                    Text(
                        text = "Загруженная фотография показывается вместо картинки телосложения, " +
                            "независимо от пола и ИМТ. Формат: JPG, PNG, WebP; до " +
                            "$MAX_AVATAR_FILE_MB МБ.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(
                        onClick = {
                            avatarMenu = false
                            avatarImportMessage = null
                            avatarPicker.launch(
                                PickVisualMediaRequest(PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(if (customAvatar) "Заменить фотографию" else "Загрузить фотографию")
                    }
                    HorizontalDivider()
                    // Блок именованных наборов: заголовок и правила под «Подробнее»
                    Text(
                        text = "Наборы картинок по зонам ИМТ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = { slotsInfoExpanded = !slotsInfoExpanded },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(if (slotsInfoExpanded) "Свернуть" else "Подробнее")
                    }
                    if (slotsInfoExpanded) {
                        Text(
                            text = """
                                • Имя файла — слот: man1–man5 или woman1–woman5 (например man3.jpg).
                                • Номер слота — зона ИМТ: 1 - Мало веса, 5 - Ожирение.
                                • Можно загрузить один файл или весь набор.
                                • Формат: JPG, PNG, WebP; до $MAX_AVATAR_FILE_MB МБ.
                            """.trimIndent(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (loadedSlots.isNotEmpty()) {
                        Text(
                            text = "Загруженные наборы: ${loadedSlots.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    avatarImportMessage?.let { (isError, message) ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = {
                            avatarMenu = false
                            avatarImportMessage = null
                            avatarSetPicker.launch(arrayOf("image/*"))
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Загрузить наборы")
                    }
                }
            },
            confirmButton = { },
            dismissButton = {
                // Страховка для невнимательных: сброс всего и явная кнопка закрытия
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = {
                        repository.clearCustomAvatar()
                        repository.clearAvatarSlots()
                        customAvatar = false
                        avatarVersion++
                        avatarImportMessage = false to "Возвращены заводские настройки"
                    }) {
                        Text("Вернуть к заводским настройкам")
                    }
                    TextButton(onClick = {
                        avatarMenu = false
                        avatarImportMessage = null
                    }) {
                        Text("Закрыть")
                    }
                }
            }
        )
    }

    // Пасхалка: окно «Автор» с ФИО тренера
    if (showEasterEgg) {
        AlertDialog(
            onDismissRequest = { showEasterEgg = false },
            title = { Text("Автор") },
            text = {
                Text(
                    text = "❤️ Перепелов Никита Сергеевич ❤️",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = { showEasterEgg = false }) { Text("Принято") }
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Сбросить всё?") },
            text = {
                Text("Серия дней подряд, текущий день программы, уровень, рекорды и вся история тренировок будут удалены. Профиль тоже сбросится: вес, рост и пол вернутся к значениям по умолчанию. Это действие необратимо.")
            },
            confirmButton = {
                TextButton(onClick = {
                    repository.resetAllProgress()
                    showResetDialog = false
                    tick++
                }) {
                    Text("Сбросить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }

    if (editRestTimer) {
        NumberEditDialog(
            title = "Таймер отдыха",
            unit = "с",
            initial = restTimerSeconds,
            range = 0..600,
            onConfirm = {
                repository.restTimerSeconds = it
                restTimerSeconds = it
                editRestTimer = false
            },
            onDismiss = { editRestTimer = false }
        )
    }

    if (editHeight) {
        NumberEditDialog(
            title = "Рост",
            unit = "см",
            initial = heightCm,
            range = 100..300,
            onConfirm = {
                repository.updateHeight(it)
                editHeight = false
                tick++
            },
            onDismiss = { editHeight = false }
        )
    }

    if (editWeight) {
        var weightText by remember { mutableStateOf(formatWeight(weightKg).replace(',', '.')) }
        var weightError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editWeight = false },
            title = { Text("Вес") },
            text = {
                OutlinedTextField(
                    value = weightText,
                    onValueChange = { input ->
                        weightText = sanitizeDecimalInput(input)
                        weightError = null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    label = { Text("кг, можно дробно: 74.5") },
                    isError = weightError != null,
                    supportingText = weightError?.let { { Text(it) } }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = weightText.toDoubleOrNull()
                    when {
                        value == null || value <= 0.0 -> weightError = "Введите вес, например 74.5"
                        value !in 30.0..200.0 -> weightError = "Некорректный вес"
                        else -> {
                            repository.updateWeight(value)
                            editWeight = false
                            tick++
                        }
                    }
                }) {
                    Text("ОК")
                }
            },
            dismissButton = {
                TextButton(onClick = { editWeight = false }) { Text("Отмена") }
            }
        )
    }

    if (editGender) {
        AlertDialog(
            onDismissRequest = { editGender = false },
            title = { Text("Пол") },
            text = {
                Column {
                    Gender.entries.forEach { option ->
                        TextButton(onClick = {
                            repository.updateGender(option)
                            editGender = false
                            tick++
                        }) {
                            Text("${option.symbol} ${option.title}")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { editGender = false }) { Text("Отмена") }
            }
        )
    }

    editMaxKey?.let { key ->
        val exercise = exercises.firstOrNull { it.key == key }
        if (exercise != null) {
            NumberEditDialog(
                title = "Максимум: ${exercise.title}",
                unit = "повторений за подход",
                initial = maxes[key] ?: 0,
                range = 1..MAX_WORKOUT_REPS,
                onConfirm = {
                    repository.updateMax(exercise, it)
                    editMaxKey = null
                    tick++
                },
                onDismiss = { editMaxKey = null }
            )
        }
    }

    if (showLevelInfo) {
        AlertDialog(
            onDismissRequest = { showLevelInfo = false },
            title = { Text("Уровень $level") },
            text = {
                Column {
                    Text("Чтобы достичь уровня ${level + 1}, нужна сила ≥ $nextPowerReq (сейчас $power).")
                    Spacer(modifier = Modifier.height(8.dp))
                    LevelRequirementLine(
                        done = power >= nextPowerReq,
                        text = "Сила: $power / $nextPowerReq"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Сила — сумма максимумов по всем упражнениям программы и число тренировок:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    exercises.forEach { exercise ->
                        val value = maxes[exercise.key] ?: 0
                        LevelRequirementLine(
                            done = value > 0,
                            text = "${exercise.title}: $value"
                        )
                    }
                    LevelRequirementLine(
                        done = workoutsCount > 0,
                        text = "Тренировки: $workoutsCount (по +1 к силе за каждую)"
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Каждый уровень стоит 5 силы. " +
                            "Максимумы обнови в профиле после нового рекорда, каждая тренировка даёт +1 к силе.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLevelInfo = false }) { Text("Понятно") }
            }
        )
    }

    if (showBmiScale) {
        BmiScaleDialog(
            bmi = bmi,
            onDismiss = { showBmiScale = false }
        )
    }

    if (showAchImport) {
        AlertDialog(
            onDismissRequest = { showAchImport = false },
            title = { Text("Достижения из JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Вставьте JSON: {\"achievements\":[…]} или просто […] — свой список " +
                            "достижений (от ИИ, тренера и т.п.). Описание формата — при выгрузке " +
                            "в поле \"instruction\" внутри JSON.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = achImportText,
                        onValueChange = {
                            achImportText = it
                            achImportError = null
                        },
                        label = { Text("JSON") },
                        minLines = 8,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (achImportError != null) {
                        Text(
                            text = achImportError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { repository.importAchievements(achImportText) }
                        .onSuccess {
                            customAchievements = repository.customAchievements()
                            tick++
                            showAchImport = false
                        }
                        .onFailure { e ->
                            achImportError = e.message ?: "Не удалось разобрать JSON"
                        }
                }) {
                    Text("Загрузить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAchImport = false }) { Text("Отмена") }
            }
        )
    }

    if (showAchExport) {
        CopyExportDialog(
            title = "JSON текущих достижений",
            content = remember { repository.exportAchievementsJson() },
            description = "Образец для другой ИИ: описание формата — в поле \"instruction\" внутри JSON, " +
                "текущий прогресс — в поле \"current\". Этот же файл можно загрузить " +
                "обратно через «Загрузить достижения из JSON».",
            onDismiss = { showAchExport = false }
        )
    }

    // Перенос дня тренировки: день обязателен, вес — опционально (сценарий переустановки:
    // указать фактический день и заодно свежий замер веса)
    if (showDayEdit) {
        var dayText by remember { mutableStateOf(programDay.toString()) }
        var dayError by remember { mutableStateOf<String?>(null) }
        var dayWeightText by remember { mutableStateOf("") }
        var dayWeightError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showDayEdit = false },
            title = { Text("Изменение дня тренировок") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dayText,
                        onValueChange = {
                            dayText = it.filter { ch -> ch.isDigit() }.take(4)
                            dayError = null
                        },
                        label = { Text("Актуальный день") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = dayError != null,
                        supportingText = dayError?.let { { Text(it) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dayWeightText,
                        onValueChange = { input ->
                            dayWeightText = sanitizeDecimalInput(input)
                            dayWeightError = null
                        },
                        label = { Text("Вес, кг — можно оставить пустым") },
                        placeholder = { InputPlaceholder("74.5") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = dayWeightError != null,
                        supportingText = dayWeightError?.let { { Text(it) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val dayValue = dayText.toIntOrNull()
                    when {
                        dayValue == null || dayValue !in 1..MAX_PROGRAM_DAYS ->
                            dayError = "Введите день от 1 до $MAX_PROGRAM_DAYS"
                        else -> {
                            val weightValue = dayWeightText.toDoubleOrNull()
                            if (dayWeightText.isNotBlank() &&
                                (weightValue == null || weightValue !in 30.0..200.0)
                            ) {
                                dayWeightError = "Некорректный вес, например 74.5"
                            } else {
                                repository.setProgramDay(dayValue)
                                // Пустое поле вес не трогает; заполненное — обычный замер
                                if (weightValue != null) repository.updateWeight(weightValue)
                                showDayEdit = false
                                tick++
                            }
                        }
                    }
                }) {
                    Text("ОК")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDayEdit = false }) { Text("Отмена") }
            }
        )
    }
}

/** Строка условия уровня: выполненное — закрашивается галочкой и акцентным цветом. */
@Composable
private fun LevelRequirementLine(done: Boolean, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = if (done) "✅" else "⬜")
        Text(
            text = text,
            color = if (done) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

/**
 * Категория телосложения по ИМТ (границы ВОЗ, пол на них не влияет):
 * 1 — слишком худой, 2 — худой, 3 — норма, 4 — почти жирный, 5 — жирный.
 * Те же категории выбирают картинку телосложения и цвет ИМТ.
 */
private fun bmiIndex(bmi: Double): Int = when {
    bmi < 17.0 -> 1
    bmi < 18.5 -> 2
    bmi < 25.0 -> 3
    bmi < 30.0 -> 4
    else -> 5
}

/**
 * Цвет ИМТ по тем же 5 категориям: слишком худой — фиолетовый, худой — синий,
 * норма — зелёный, почти жирный — жёлтый, жирный — красный.
 */
private fun bmiColor(bmi: Double): Color = bmiZoneColor(bmiIndex(bmi))

/** Цвет зоны по её индексу (1–5) — источник истины для [bmiColor] и легенды шкалы. */
private fun bmiZoneColor(zone: Int): Color = when (zone) {
    1 -> Color(0xFF5E35B1) // слишком худой
    2 -> Color(0xFF0288D1) // худой
    3 -> Color(0xFF43A047) // норма
    4 -> Color(0xFFF9A825) // почти жирный
    else -> Color(0xFFE53935) // жирный
}

/** Мягкие названия зон шкалы ИМТ для подсказки; индексы совпадают с [bmiIndex] (1–5). */
private val bmiZoneNames = mapOf(
    1 to "Мало веса",
    2 to "Худоба",
    3 to "Норма",
    4 to "Лишний вес",
    5 to "Ожирение"
)

private val bmiZoneRanges = mapOf(
    1 to "< 17",
    2 to "17–18.5",
    3 to "18.5–25",
    4 to "25–30",
    5 to "≥ 30"
)

/** Подсказка по тапу на ИМТ: список зон шкалы, категория пользователя подсвечена. */
@Composable
private fun BmiScaleDialog(bmi: Double, onDismiss: () -> Unit) {
    val userZone = bmiIndex(bmi)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Шкала ИМТ") },
        text = {
            Column {
                Text(
                    text = "Твой ИМТ: ${formatWeight((bmi * 10).roundToInt() / 10.0)} " +
                        "— ${bmiZoneNames.getValue(userZone)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = bmiColor(bmi),
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                (1..5).forEach { zone ->
                    val active = zone == userZone
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (active) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            Color.Transparent
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(bmiZoneColor(zone))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = bmiZoneNames.getValue(zone),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = bmiZoneRanges.getValue(zone),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Понятно") }
        }
    )
}

/**
 * Значение характеристики персонажа: ширина по содержимому, значение и значок Editing.
 * [trend]: 1 — стрелка вверх (вес вырос), -1 — стрелка вниз (вес снизился); цвет как у текста.
 */
@Composable
private fun CharacterStatRow(value: String, trend: Int = 0, onEdit: () -> Unit) {
    Row(
        modifier = Modifier.clickable(onClick = onEdit),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (trend != 0) {
            Text(
                text = if (trend > 0) "▲" else "▼",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        Icon(
            imageVector = Icons.Default.Edit,
            contentDescription = "Изменить",
            modifier = Modifier
                .padding(start = 6.dp)
                .size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProfileRow(label: String, value: String, onEdit: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold
        )
        Icon(
            imageVector = Icons.Default.Edit,
            contentDescription = "Изменить",
            modifier = Modifier
                .padding(start = 8.dp)
                .size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Строка достижения: эмодзи, название с условием, прогресс и «текущее/цель». */
@Composable
private fun AchievementRow(achievement: Achievement) {
    val textColor = if (achievement.unlocked) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = achievement.emoji,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .padding(end = 12.dp)
                .alpha(if (achievement.unlocked) 1f else 0.4f)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = achievement.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
            Text(
                text = achievement.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { achievement.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = if (achievement.unlocked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = if (achievement.unlocked) "✓" else "${achievement.current}/${achievement.target}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = if (achievement.unlocked) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@Composable
private fun NumberEditDialog(
    title: String,
    unit: String,
    initial: Int,
    range: IntRange,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { input ->
                    text = input.filter { ch -> ch.isDigit() }.take(4)
                    error = null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                label = { Text(unit) },
                isError = error != null,
                supportingText = error?.let { { Text(it) } }
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val value = text.toIntOrNull()
                when {
                    value == null -> error = "Введите число"
                    value !in range -> error = "Некорректное значение"
                    else -> onConfirm(value)
                }
            }) {
                Text("ОК")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

/**
 * Человечек в карточке профиля: картинка телосложения по полу и ИМТ (категории 1–5);
 * у слизи своя картинка. Картинка масштабируется с сохранением пропорций исходника
 * (Fit), а скругление CardShape ложится ровно на границы картинки — вертикальные
 * исходники не обрезаются и не выглядят прямоугольником в невидимом кадре.
 * Тап открывает меню: своё фото вместо любой картинки или возврат к дефолтной;
 * если фото установлено, показывается оно (Crop) независимо от пола и ИМТ.
 * [slotPhoto] — картинка именованного набора (man1–man5 / woman1–woman5) для текущей
 * зоны ИМТ; рисуется между своим фото и дефолтным drawable, с теми же пропорциями.
 */
@Composable
private fun AvatarFigure(
    heightCm: Int,
    weightKg: Double,
    gender: Gender,
    photo: ImageBitmap? = null,
    slotPhoto: ImageBitmap? = null,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val bmi = if (heightCm > 0 && weightKg > 0.0) {
        weightKg / ((heightCm / 100.0) * (heightCm / 100.0))
    } else {
        0.0
    }
    val imageId = when (gender) {
        Gender.MALE -> when (bmiIndex(bmi)) {
            1 -> R.drawable.man1
            2 -> R.drawable.man2
            3 -> R.drawable.man3
            4 -> R.drawable.man4
            else -> R.drawable.man5
        }
        Gender.FEMALE -> when (bmiIndex(bmi)) {
            1 -> R.drawable.woman1
            2 -> R.drawable.woman2
            3 -> R.drawable.woman3
            4 -> R.drawable.woman4
            else -> R.drawable.woman5
        }
        Gender.SLIME -> R.drawable.slame
    }
    val description = when (gender) {
        Gender.MALE -> "Фигура мужчины"
        Gender.FEMALE -> "Фигура женщины"
        Gender.SLIME -> "Слизь"
    }

    Box(
        modifier = modifier
            .size(120.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (photo != null) {
            Box(
                modifier = Modifier
                    .size(115.dp)
                    .clip(CardShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = photo,
                    contentDescription = "Своё фото профиля",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        } else if (slotPhoto != null) {
            // Именованный набор: те же пропорции, что у дефолтных картинок —
            // размер Image задаётся соотношением сторон загруженной картинки.
            val slotAspect = slotPhoto.width.toFloat() / slotPhoto.height
            Image(
                bitmap = slotPhoto,
                contentDescription = description,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .then(
                        if (slotAspect <= 1f) {
                            Modifier.height(115.dp).aspectRatio(slotAspect)
                        } else {
                            Modifier.width(115.dp).aspectRatio(slotAspect)
                        }
                    )
                    .clip(CardShape)
            )
        } else {
            // Вертикальные исходники (мужчины 341×512) при Fit дают узкую полосу внутри
            // кадра — clip скруглял бы невидимый кадр, а не картинку. Поэтому размер
            // Image задаётся пропорциями исходника, и скругление ложится на саму картинку.
            val context = LocalContext.current
            val aspect = remember(imageId) {
                val drawable = ContextCompat.getDrawable(context, imageId)
                if (drawable != null && drawable.intrinsicHeight > 0) {
                    drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight
                } else {
                    1f
                }
            }
            Image(
                painter = painterResource(id = imageId),
                contentDescription = description,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .then(
                        if (aspect <= 1f) {
                            Modifier.height(115.dp).aspectRatio(aspect)
                        } else {
                            Modifier.width(115.dp).aspectRatio(aspect)
                        }
                    )
                    .clip(CardShape)
            )
        }
    }
}

/** Единое скругление углов: карточки профиля и аватар — одно значение, меняется в одном месте. */
private val CardShape = RoundedCornerShape(24.dp)

/** Ключ линии веса в настройках цветов графика. */
private const val CHART_WEIGHT_KEY = "__weight"

/**
 * Палитра линий графика: цвета средней яркости, читаемые и на светлом,
 * и на тёмном фоне — фон пользователь выбирает сам, линия не должна исчезать.
 */
private val CHART_PALETTE = listOf(
    Color(0xFF1E88E5), // синий
    Color(0xFF43A047), // зелёный
    Color(0xFFFB8C00), // оранжевый
    Color(0xFF8E24AA), // фиолетовый
    Color(0xFFE53935), // красный
    Color(0xFF00ACC1), // бирюзовый
    Color(0xFFD81B60), // розовый
    Color(0xFF6D4C41), // коричневый
    Color(0xFF78909C)  // серо-голубой
)

/** Варианты фона графика: название — цвет (null — обычный, без подложки). */
private val CHART_BACKGROUNDS = listOf(
    "Обычный" to null,
    "Белый" to Color(0xFFFFFFFF),
    "Светлый" to Color(0xFFFFF3E0),
    "Мятный" to Color(0xFFE0F2F1),
    "Лаванда" to Color(0xFFEDE7F6),
    "Розовый" to Color(0xFFFCE4EC),
    "Тёмный" to Color(0xFF1C1B1F),
    "Ночной" to Color(0xFF263238)
)

/** Настройки отображения графика: сетка, фон и линия веса. */
private data class ChartStyle(
    val showGridH: Boolean = true,
    val showGridV: Boolean = false,
    val background: Color? = null,
    val weight: List<Pair<java.time.LocalDate, Double>> = emptyList(),
    val weightColor: Color = Color.Gray,
)

/**
 * Линейный график: по линии на каждое упражнение, цвет задаёт [colorOf].
 * Тап по области графика показывает дату и значения дня.
 */
@SuppressLint("UnrememberedMutableState")
@Composable
private fun StatsChart(
    stats: List<DayStat>,
    keys: List<String>,
    colorOf: (String) -> Color,
    titleOf: (String) -> String = { it },
    style: ChartStyle = ChartStyle(),
    modifier: Modifier = Modifier,
    planned: Map<java.time.LocalDate, Map<String, Int>> = emptyMap(),
    forecastDays: Int = FORECAST_DAYS,
    rangeDays: Int = 30,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    // Подписи осей рисуются через DrawScope.drawText + TextMeasurer (в Compose 1.10 это
    // androidx.compose.ui.text.drawText, а не foundation.text)
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = androidx.compose.ui.text.TextStyle(
        color = labelColor,
        fontSize = 10.sp
    )
    val density = LocalDensity.current

    val padLeftDp = 30.dp
    val padTopDp = 8.dp
    val padBottomDp = 18.dp
    val padRightDp = if (style.weight.isNotEmpty()) 44.dp else 8.dp

    // Тап по графику: ближайшая колонка дня → подсказка с датой и значениями у точки тапа
    var tapHint by remember { mutableStateOf<ChartHint?>(null) }
    var canvasSize by remember { mutableStateOf<IntSize?>(null) }
    // Ширина вьюпорта (видимой области), отдельно от canvasSize (весь холст с прогнозом)
    var viewportWidth by remember { mutableStateOf(0) }
    LaunchedEffect(tapHint) {
        if (tapHint != null) {
            delay(HINT_TIMEOUT_MS)
            tapHint = null
        }
    }

    val scrollState = rememberScrollState()

    // Прогноз строит buildForecast: из плана программы, при его отсутствии —
    // недельный цикл (логика вынесена в чистую функцию и покрыта тестами)
    val forecast: Map<String, List<Int>> = remember(stats, keys, planned, forecastDays) {
        buildForecast(stats, keys, planned, forecastDays)
    }

    // Ось X — календарные дни: одна колонка на день периода, а не на день записи.
    // Дни отдыха не сжимают шкалу времени, выбранный период занимает всю ширину:
    // выбрали год — виден год, полугодие — полугодие. Прогнозный хвост торчит
    // правее вьюпорта, график двигается горизонтальной прокруткой
    val padLeftPx = with(density) { padLeftDp.toPx() }
    val padRightPx = with(density) { padRightDp.toPx() }
    // viewportW — ширина вьюпорта (видимой области), canvasSize.width — весь холст с прогнозом
    val viewportW = (viewportWidth.takeIf { it > 0 } ?: canvasSize?.width ?: 0).toFloat()
    val dayCount = if (stats.size > 1) {
        java.time.temporal.ChronoUnit
            .DAYS.between(stats.first().date, stats.last().date).toInt()
    } else {
        0
    }
    fun dateToCol(date: java.time.LocalDate): Int =
        java.time.temporal.ChronoUnit
            .DAYS.between(stats.first().date, date).toInt()
    val totalDays = dayCount + 1 + forecastDays
    val maxCanvasPx = 200_000f
    // Шаг фактовой части: выбранный период растягивается на всю ширину вьюпорта —
    // неделя занимает экран целиком, год занимает экран целиком
    val stepStat = if (dayCount > 0 && viewportW > padLeftPx + padRightPx) {
        (viewportW - padLeftPx - padRightPx) / dayCount.toFloat()
    } else {
        0f
    }
    // У Compose предел размерности холста (~262143 px): многолетний прогноз целиком
    // в шаг_FACT не влез бы и layout упал бы с IllegalArgumentException. Fact-часть
    // держит ширину вьюпорта, остаток бюджета холста делится на узкие колонки прогноза
    val statsW = dayCount * stepStat
    val stepFc = if (stepStat > 0f && forecastDays > 0) {
        ((maxCanvasPx - padLeftPx - padRightPx - statsW) / forecastDays).coerceAtLeast(0f)
    } else {
        0f
    }
    // Колонка → X на экране: внутри каждой части шаг равномерный, стык — на последнем
    // фактовом дне; тап и шкала Y идут через те же colX/colOfX
    fun colX(col: Int): Float =
        if (col <= dayCount) padLeftPx + col * stepStat
        else padLeftPx + statsW + (col - dayCount) * stepFc
    fun colOfX(x: Float): Int {
        val statsEnd = padLeftPx + statsW
        return if (x <= statsEnd) {
            if (stepStat > 0f) ((x - padLeftPx) / stepStat).roundToInt() else 0
        } else if (stepFc > 0f) {
            dayCount + ((x - statsEnd) / stepFc).roundToInt()
        } else {
            dayCount
        }
    }
    val contentWidthDp = if (stepStat > 0f) {
        (padLeftPx + statsW + forecastDays * stepFc + padRightPx) / density.density
    } else {
        0f
    }
    // Колонка дня → запись этого дня: тап и шкала Y читают отсюда
    val statCols = remember(stats) { stats.associate { dateToCol(it.date) to it } }

    // Шкала Y — только по фактическим данным (без прогнозного хвоста): прогноз
    // не должен растягивать шкалу, иначе при «Годе» масштаб становится таким же, как при «Месяце».
    // Запас 15% с обеих сторон диапазона
    val yScale by derivedStateOf {
        val plotted = ArrayList<Int>()
        statCols.forEach { (col, stat) ->
            if (col <= dayCount) {
                keys.forEach { k -> stat.values[k]?.let { if (it > 0) plotted += it } }
            }
        }
        val dataMax = max(1, plotted.maxOrNull() ?: 0)
        val dataMin = plotted.minOrNull() ?: 0
        val spanV = (dataMax - dataMin).coerceAtLeast(1)
        val padV = (spanV * 15 / 100).coerceAtLeast(1)
        (dataMin - padV).coerceAtLeast(0) to (dataMax + padV)
    }

    val chartScope = rememberCoroutineScope()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                // viewportWidth — ширина видимой области Box (вьюпорт), не холста
                viewportWidth = coords.size.width
                canvasSize = coords.size
            }
            .horizontalScroll(scrollState)
            .pointerInput(stats, keys, style, canvasSize) {
                detectTapGestures { pos ->
                    val sizePx = canvasSize ?: return@detectTapGestures
                    val padLeft = with(density) { padLeftDp.toPx() }
                    val padRight = with(density) { padRightDp.toPx() }
                    val chartWidth = sizePx.width - padLeft - padRight
                    if (stats.isEmpty() || chartWidth <= 0f) return@detectTapGestures
                    // pointerInput сидит внутри скролла — pos уже в координатах холста;
                    // колонка считается той же colOfX, что и у отрисовки
                    val idx = if (stepStat > 0f) {
                        colOfX(pos.x).coerceIn(0, totalDays - 1)
                    } else {
                        0
                    }
                    // Колонка = календарный день от первой записи
                    val isForecast = idx > dayCount
                    val date = stats.first().date.plusDays(idx.toLong())
                    val dateLabel = java.text.SimpleDateFormat(
                        "dd.MM.yy",
                        java.util.Locale("ru")
                    ).format(
                        java.util.Date.from(
                            date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()
                        )
                    )
                    // Подсказка показывает значение той серии, точка которой в столбце тапа
                    // ближе всего по вертикали: иначе две линии на графике давали бы одно
                    // и то же число. Названия упражнений не показываем
                    val padTopTap = with(density) { padTopDp.toPx() }
                    val chartHeightTap = sizePx.height - padTopTap - with(density) { padBottomDp.toPx() }
                    val yMinTap = yScale.first.toFloat()
                    val yMaxTap = yScale.second.toFloat()
                    val spanTap = (yMaxTap - yMinTap).coerceAtLeast(1f)
                    fun tapValueY(v: Int) =
                        padTopTap + chartHeightTap * (1f - (v - yMinTap) / spanTap)
                    fun valueAt(key: String) =
                        if (isForecast) forecast[key]?.get(idx - dayCount - 1) ?: 0
                        else statCols[idx]?.values[key] ?: 0
                    val nearestKey = keys.minByOrNull { abs(tapValueY(valueAt(it)) - pos.y) }
                    val value = nearestKey?.let(::valueAt) ?: 0
                    tapHint = ChartHint(
                        anchor = pos,
                        valueText = if (isForecast) "$value · прогноз" else value.toString(),
                        dateLabel = dateLabel
                    )
                }
            }
    ) {
        // Ширина холста = весь ряд с прогнозным хвостом (скроллится вправо);
        // высота — фиксированная от вызывающей стороны
        Canvas(
            modifier = if (contentWidthDp > 0f) {
                Modifier.width(contentWidthDp.dp).fillMaxHeight()
            } else {
                Modifier.matchParentSize()
            }
        ) {
            if (stats.isEmpty() || keys.isEmpty()) return@Canvas

            style.background?.let { drawRect(it) }

            val padLeft = padLeftDp.toPx()
            val padTop = padTopDp.toPx()
            val padBottom = padBottomDp.toPx()
            val padRight = padRightDp.toPx()
            val chartWidth = size.width - padLeft - padRight
            val chartHeight = size.height - padTop - padBottom
            // Шкала Y считается в yScale — та же формула используется хит-тестом тапа
            val yMin = yScale.first.toFloat()
            val yMax = yScale.second.toFloat()
            // Колонка → X считает colX из внешнего скоупа: факт на всю ширину вьюпорта,
            // прогноз узкими колонками в рамках бюджета холста

            // Одиночная точка не прижимается к левой оси (шаг = 0 → x = padLeft) и не
            // теряется в углу у подписей: ставим её по центру холста, чтобы график из одной
            // точки выглядел осмысленно, а не пустым
            fun pointX(i: Int) =
                if (stats.size == 1) padLeft + chartWidth / 2f else colX(i)
            fun point(i: Int, value: Int) = Offset(
                x = pointX(i),
                // yMax - yMin всегда > 0: диапазон минимум 3 (запас 15% с двух сторон)
                y = padTop + chartHeight * (1f - (value - yMin).toFloat() / (yMax - yMin))
            )

            // Горизонтальная сетка + значения оси Y: от yMin до yMax, деление на 4
            val divisions = 4
            for (g in 0..divisions) {
                val y = padTop + chartHeight * g / divisions
                if (style.showGridH) {
                    drawLine(
                        gridColor,
                        Offset(padLeft, y),
                        Offset(size.width - padRight, y),
                        1.dp.toPx()
                    )
                }
                val value = yMin + (yMax - yMin) * (divisions - g) / divisions
                val layout = textMeasurer.measure(value.toString(), labelStyle)
                drawText(
                    text = value.toString(),
                    textMeasurer = textMeasurer,
                    style = labelStyle,
                    topLeft = Offset(
                        (padLeft - layout.size.width - 4.dp.toPx()).coerceAtLeast(0f),
                        (y - layout.size.height / 2f).coerceAtLeast(0f)
                    )
                )
            }

            // Вертикальная сетка — по колонкам дней, включая прогнозные
            if (style.showGridV) {
                (0 until totalDays).forEach { i ->
                    val x = pointX(i)
                    drawLine(gridColor, Offset(x, padTop), Offset(x, size.height - padBottom), 1.dp.toPx())
                }
            }

            fun drawSeries(get: (DayStat) -> Int, color: Color, key: String) {
                // Серия соединяет только дни, когда упражнение выполнялось:
                // отдых и чужие упражнения не должны тянуть линию к нулю;
                // колонка — календарный день, а не индекс записи
                val points = stats.map { dateToCol(it.date) to get(it) }
                    .filter { it.second > 0 }
                if (points.isEmpty()) return
                val path = Path()
                points.forEachIndexed { i, (idx, value) ->
                    val p = point(idx, value)
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                drawPath(path, color, style = Stroke(width = 2.5.dp.toPx()))
                points.forEach { (idx, value) ->
                    drawCircle(color = color, radius = 3.dp.toPx(), center = point(idx, value))
                }
                // Прогнозный хвост — пунктиром от последней фактической точки;
                // y притягивается к полям, чтобы заход за ось не рисовался поверх подписей
                val fc = forecast[key] ?: emptyList()
                if (fc.isNotEmpty()) {
                    val last = points.last()
                    val dpath = Path()
                    dpath.moveTo(point(last.first, last.second).x, point(last.first, last.second).y)
                    fc.forEachIndexed { k, value ->
                        val p = point(dayCount + 1 + k, value)
                        dpath.lineTo(p.x, p.y.coerceIn(padTop, padTop + chartHeight))
                    }
                    drawPath(
                        dpath,
                        color,
                        style = Stroke(
                            width = 2.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                        )
                    )
                }
            }

            keys.forEach { key ->
                drawSeries({ stat -> stat.values[key] ?: 0 }, colorOf(key), key)
            }

            // Линия веса: своя шкала (подписи min/max справа), X — по дате между колонками
            if (style.weight.isNotEmpty()) {
                val wMin = style.weight.minOf { it.second }
                val wMax = style.weight.maxOf { it.second }
                val yTop = padTop + chartHeight * 0.15f
                val yBottom = padTop + chartHeight * 0.85f

                fun weightY(kg: Double): Float = if (wMax > wMin) {
                    yBottom - ((kg - wMin) / (wMax - wMin) * (yBottom - yTop)).toFloat()
                } else {
                    (yTop + yBottom) / 2f
                }

                fun weightX(date: java.time.LocalDate): Float {
                    if (stats.size == 1) return pointX(0)
                    val first = stats.first().date
                    val last = stats.last().date
                    if (date <= first) return pointX(0)
                    if (date >= last) return pointX(dayCount)
                    var i = 0
                    while (i < stats.size - 1 && stats[i + 1].date < date) i++
                    val span = java.time.temporal.ChronoUnit
                        .DAYS.between(stats[i].date, stats[i + 1].date).toFloat()
                    if (span <= 0f) return pointX(dateToCol(stats[i].date))
                    val frac = java.time.temporal.ChronoUnit.DAYS.between(stats[i].date, date) / span
                    // интерполяция внутри fact-части: шаг там stepStat
                    return pointX(dateToCol(stats[i].date)) + frac * stepStat
                }

                val path = Path()
                style.weight.forEachIndexed { i, (date, kg) ->
                    val p = Offset(weightX(date), weightY(kg))
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                drawPath(
                    path,
                    style.weightColor,
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
                )
                style.weight.forEach { (date, kg) ->
                    drawCircle(
                        color = style.weightColor,
                        radius = 3.dp.toPx(),
                        center = Offset(weightX(date), weightY(kg))
                    )
                }
                // Подписи диапазона веса у правого края
                val maxLabel = formatWeight(wMax)
                val maxLayout = textMeasurer.measure(maxLabel, labelStyle)
                drawText(
                    text = maxLabel,
                    textMeasurer = textMeasurer,
                    style = labelStyle,
                    topLeft = Offset(
                        size.width - maxLayout.size.width,
                        (weightY(wMax) - maxLayout.size.height).coerceAtLeast(0f)
                    )
                )
                val minLabel = formatWeight(wMin)
                val minLayout = textMeasurer.measure(minLabel, labelStyle)
                drawText(
                    text = minLabel,
                    textMeasurer = textMeasurer,
                    style = labelStyle,
                    topLeft = Offset(
                        size.width - minLayout.size.width,
                        weightY(wMin).coerceAtMost(size.height - minLayout.size.height)
                    )
                )
            }

            // Подписи дат по выбранному периоду: неделя — каждый день, месяц —
            // понедельники, полугодие — начала месяцев, год — месяц и год.
            // Прогнозный хвост следует тому же правилу. Наезжающие подписи пропускаем
            val monthFmt = java.text.SimpleDateFormat("MMM", java.util.Locale("ru"))
            val monthYearFmt = java.text.SimpleDateFormat("MMM yy", java.util.Locale("ru"))
            fun dateLabelOf(d: java.time.LocalDate): String? {
                val instant = java.util.Date.from(d.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant())
                return when {
                    rangeDays <= 7 -> "%02d.%02d".format(d.dayOfMonth, d.monthValue)
                    rangeDays <= 30 ->
                        if (d.dayOfWeek == java.time.DayOfWeek.MONDAY)
                            "%02d.%02d".format(d.dayOfMonth, d.monthValue)
                        else null
                    rangeDays <= 182 ->
                        if (d.dayOfMonth == 1) monthFmt.format(instant) else null
                    else ->
                        if (d.dayOfMonth == 1) monthYearFmt.format(instant) else null
                }
            }
            var lastLabelRight = -Float.MAX_VALUE
            (0 until totalDays).forEach { i ->
                val date = stats.first().date.plusDays(i.toLong())
                val label = dateLabelOf(date) ?: return@forEach
                val layout = textMeasurer.measure(label, labelStyle)
                val x = (pointX(i) - layout.size.width / 2f)
                    .coerceIn(0f, size.width - layout.size.width)
                if (x < lastLabelRight + 4.dp.toPx()) return@forEach
                lastLabelRight = x + layout.size.width
                drawText(
                    text = label,
                    textMeasurer = textMeasurer,
                    style = labelStyle,
                    topLeft = Offset(x, size.height - 13.dp.toPx())
                )
            }
        }

        tapHint?.let { hint ->
            // Пузырёк живёт в координатах холста (внутри скролла), поэтому прижимается
            // к границам КОНТЕНТА, а не вьюпорта: иначе тап по прогнозному хвосту
            // прилипал бы к стыку факта и прогноза
            val contentSize = IntSize(
                (contentWidthDp * density.density).roundToInt(),
                canvasSize?.height ?: 0
            )
            ChartHintBubble(
                hint = hint,
                boxSize = if (contentSize.width > 0) contentSize else canvasSize,
                modifier = Modifier.align(Alignment.TopStart)
            )
        }

        // «К началу» при прокрутке вправо: начало графика (ось Y, первые дни)
        // уехало за экран. offset компенсирует прокрутку — кнопка держится в углу
        // вьюпорта и не уезжает вместе с холстом
        if (scrollState.value > viewportW * 0.25f) {
            TextButton(
                onClick = { chartScope.launch { scrollState.animateScrollTo(0) } },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset(scrollState.value.toInt(), 0) }
            ) {
                Text("← к началу")
            }
        }
    }
}

/** Данные подсказки по точке графика: место тапа, число повторений за день, дата. */
private data class ChartHint(
    val anchor: Offset,
    val valueText: String,
    val dateLabel: String,
)

/** Сколько секунд показывать подсказку по точке графика. */
private const val HINT_TIMEOUT_MS = 3500L

/** На сколько дней вперёд график строит пунктирный прогноз. */
private const val FORECAST_DAYS = 14

/**
 * Двухуровневая подсказка у точки тапа на графике: сверху число повторений
 * за день, снизу — дата. Рисуется поверх холста внутри Box'а и прижимается к границам.
 */
@Composable
private fun ChartHintBubble(
    hint: ChartHint,
    boxSize: IntSize?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val maxChars = maxOf(hint.valueText.length, hint.dateLabel.length)
    val widthPx = with(density) { (maxChars * 6.2f + 28f).dp.toPx() }
    val heightPx = with(density) { 56f.dp.toPx() }
    val edge = with(density) { 4f.dp.toPx() }
    val gap = with(density) { 10f.dp.toPx() }
    val x = (hint.anchor.x - widthPx / 2f).coerceIn(
        edge,
        ((boxSize?.width ?: 0).toFloat() - widthPx - edge).coerceAtLeast(edge)
    )
    var y = hint.anchor.y - heightPx - gap
    if (y < edge) {
        y = (hint.anchor.y + gap).coerceAtMost(
            ((boxSize?.height ?: 0).toFloat() - heightPx - edge).coerceAtLeast(edge)
        )
    }
    Surface(
        modifier = modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) },
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        tonalElevation = 2.dp,
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = hint.valueText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.inverseOnSurface
            )
            Text(
                text = hint.dateLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun ChartLegend(entries: List<Pair<Color, String>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        entries.forEach { (color, label) -> LegendItem(color = color, label = label) }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(modifier = Modifier.size(10.dp)) {
            drawCircle(color = color)
        }
        Spacer(modifier = Modifier.size(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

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
) {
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

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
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
                        titleOf = { key -> titleFor(key) },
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
                    val periodFormat = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
                    fun dateLabel(date: java.time.LocalDate) = periodFormat.format(
                        java.util.Date.from(date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant())
                    )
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
                            Surface(
                                onClick = { paletteTarget = key },
                                shape = CircleShape,
                                color = seriesColor(key),
                                modifier = Modifier.size(18.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {}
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
                        Surface(
                            onClick = { paletteTarget = CHART_WEIGHT_KEY },
                            shape = CircleShape,
                            color = seriesColor(CHART_WEIGHT_KEY),
                            modifier = Modifier.size(18.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {}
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
            }
        }
    }

    // Палитра: выбор цвета линии в отдельном небольшом окне
    paletteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { paletteTarget = null },
            title = {
                Text(
                    text = if (target == CHART_WEIGHT_KEY) {
                        "Цвет линии: вес"
                    } else {
                        "Цвет линии: ${titleMap[target] ?: target}"
                    }
                )
            },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    palette.forEachIndexed { idx, color ->
                        val selected = (colorIndices[target] ?: defaultIndex(target)) == idx
                        Surface(
                            onClick = {
                                repository.setChartColor(target, idx)
                                colorIndices = colorIndices + (target to idx)
                                paletteTarget = null
                            },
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
                TextButton(onClick = { paletteTarget = null }) { Text("Закрыть") }
            }
        )
    }

    if (showExport) {
        val exportJson = remember { repository.statsExportJson() }
        val exportCsv = remember { repository.statsExportCsv() }
        var exportFormat by remember { mutableStateOf("JSON") }
        val exportText = if (exportFormat == "JSON") exportJson else exportCsv
        val clipboard = LocalClipboard.current
        val scope = rememberCoroutineScope()
        var copied by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showExport = false },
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
                TextButton(onClick = { showExport = false }) { Text("Закрыть") }
            }
        )
    }

    if (showBgPicker) {
        AlertDialog(
            onDismissRequest = { showBgPicker = false },
            title = { Text("Фон графика") },
            text = {
                Column {
                    CHART_BACKGROUNDS.forEachIndexed { idx, (name, _) ->
                        TextButton(onClick = {
                            bgIndex = idx
                            repository.chartBackground = idx
                            showBgPicker = false
                        }) {
                            Text(name)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showBgPicker = false }) { Text("Отмена") }
            }
        )
    }
}

/** Ближайшая Activity из цепочки контекстов — для принудительной ориентации экрана. */
private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
private fun ProfileChangeRow(change: ProfileChange) {
    val time = java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault())
        .format(java.util.Date(change.timestamp))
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

@Preview(showBackground = true)
@Composable
private fun ProfileScreenPreview() {
    ExampleTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            // Preview без репозитория — только статическая раскладка графика
            val previewToday = java.time.LocalDate.now()
            val pushColor = MaterialTheme.colorScheme.primary
            val pullColor = MaterialTheme.colorScheme.onSurfaceVariant
            Column(modifier = Modifier.padding(16.dp)) {
                StatsChart(
                    stats = listOf(
                        DayStat(previewToday.minusDays(6), 1, mapOf("push_ups" to 32)),
                        DayStat(previewToday.minusDays(5), 2, mapOf("pull_ups" to 12)),
                        DayStat(previewToday.minusDays(4), 3, mapOf("push_ups" to 36)),
                        DayStat(previewToday.minusDays(3), 4, mapOf("pull_ups" to 11)),
                        DayStat(previewToday.minusDays(2), 5, mapOf("push_ups" to 32)),
                        DayStat(previewToday.minusDays(1), 6, mapOf("pull_ups" to 12)),
                        DayStat(previewToday, 7, mapOf("push_ups" to 30))
                    ),
                    keys = listOf("push_ups", "pull_ups"),
                    colorOf = { if (it == "push_ups") pushColor else pullColor },
                    modifier = Modifier.height(160.dp)
                )
            }
        }
    }
}