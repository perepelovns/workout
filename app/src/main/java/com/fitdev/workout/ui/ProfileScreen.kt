package com.fitdev.workout.ui

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fitdev.workout.data.DEFAULT_ACHIEVEMENTS
import com.fitdev.workout.data.DayStat
import com.fitdev.workout.data.Gender
import com.fitdev.workout.data.MAX_WORKOUT_REPS
import com.fitdev.workout.data.ThemeMode
import com.fitdev.workout.data.TrackerRepository
import com.fitdev.workout.data.buildAchievements
import com.fitdev.workout.data.formatWeight
import com.fitdev.workout.notify.ReminderScheduler
import com.fitdev.workout.notify.RestTimerSignal
import com.fitdev.workout.ui.theme.ExampleTheme
import java.time.LocalTime
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    innerPadding: PaddingValues = PaddingValues(0.dp),
) {
    // Направление раскладки — для корректных левого/правого инсетов в ландшафте
    val layoutDir = LocalLayoutDirection.current
    // tick обновляется после любого изменения данных — пересчитываем отображаемые значения
    var tick by remember { mutableIntStateOf(0) }
    // Период графика общий с полным экраном статистики: настройка сохраняется в prefs
    val stats = remember(tick) { repository.statsFor(repository.chartRangeDays) }
    val streak = remember(tick) { repository.streakDays }
    val heightCm = remember(tick) { repository.heightCm }
    val weightKg = remember(tick) { repository.weightKg }
    val weightTrend = remember(tick) { repository.weightTrend() }
    val bmi = remember(weightKg, heightCm) { bmiOf(heightCm, weightKg) }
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
    var levelUpNotifsEnabled by remember { mutableStateOf(repository.levelUpNotificationsEnabled) }
    var achievementNotifsEnabled by remember { mutableStateOf(repository.achievementNotificationsEnabled) }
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

    /** Запрос разрешения на уведомления при включении (Android 13+). */
    fun requestNotificationPermission(enabled: Boolean) {
        if (enabled && Build.VERSION.SDK_INT >= 33) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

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

            // Системные уведомления: напоминания, повышения уровня и достижения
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
                        text = "Уведомления",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    NotificationSwitchRow(
                        title = "Напоминания о тренировке",
                        subtitle = "Уведомить в выбранное время тренировки",
                        checked = remindersEnabled,
                        onCheckedChange = { enabled ->
                            remindersEnabled = enabled
                            repository.remindersEnabled = enabled
                            ReminderScheduler.ensureChannel(context)
                            requestNotificationPermission(enabled)
                            ReminderScheduler.scheduleAll(context, repository)
                        }
                    )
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
                    NotificationSwitchRow(
                        title = "Повышение уровня",
                        subtitle = "Уведомить о повышении уровня",
                        checked = levelUpNotifsEnabled,
                        onCheckedChange = { enabled ->
                            levelUpNotifsEnabled = enabled
                            repository.levelUpNotificationsEnabled = enabled
                            requestNotificationPermission(enabled)
                        }
                    )
                    NotificationSwitchRow(
                        title = "Достижения",
                        subtitle = "Уведомить о новом достижении",
                        checked = achievementNotifsEnabled,
                        onCheckedChange = { enabled ->
                            achievementNotifsEnabled = enabled
                            repository.achievementNotificationsEnabled = enabled
                            requestNotificationPermission(enabled)
                        }
                    )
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
                        onClick = { showAchImport = true },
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

            // Прокручиваемый «хвост»: контент уходит под нижнюю панель, но последний элемент поднимается выше неё
            Spacer(Modifier.height(innerPadding.calculateBottomPadding()))
        }
    }

    if (avatarMenu) {
        AvatarMenuDialog(
            repository = repository,
            customAvatar = customAvatar,
            avatarVersion = avatarVersion,
            message = avatarImportMessage,
            onPickPhoto = {
                avatarMenu = false
                avatarImportMessage = null
                avatarPicker.launch(
                    PickVisualMediaRequest(PickVisualMedia.ImageOnly)
                )
            },
            onPickSlots = {
                avatarMenu = false
                avatarImportMessage = null
                avatarSetPicker.launch(arrayOf("image/*"))
            },
            onReset = {
                repository.clearCustomAvatar()
                repository.clearAvatarSlots()
                customAvatar = false
                avatarVersion++
                avatarImportMessage = false to "Возвращены заводские настройки"
            },
            onDismiss = {
                avatarMenu = false
                avatarImportMessage = null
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
        ConfirmDialog(
            title = "Сбросить всё?",
            text = "Серия дней подряд, текущий день программы, уровень, рекорды и вся история тренировок будут удалены. Профиль тоже сбросится: вес, рост и пол вернутся к значениям по умолчанию. Это действие необратимо.",
            confirmLabel = "Сбросить",
            onConfirm = {
                repository.resetAllProgress()
                showResetDialog = false
                tick++
            },
            onDismiss = { showResetDialog = false },
            confirmError = true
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
        WeightEditDialog(
            initialKg = weightKg,
            onConfirm = { value ->
                repository.updateWeight(value)
                editWeight = false
                tick++
            },
            onDismiss = { editWeight = false }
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
        LevelInfoDialog(
            level = level,
            power = power,
            nextPowerReq = nextPowerReq,
            workoutsCount = workoutsCount,
            exerciseMaxes = exercises.map { it.title to (maxes[it.key] ?: 0) },
            onDismiss = { showLevelInfo = false }
        )
    }

    if (showBmiScale) {
        BmiScaleDialog(
            bmi = bmi,
            onDismiss = { showBmiScale = false }
        )
    }

    if (showAchImport) {
        AchievementImportDialog(
            onImport = { json ->
                runCatching { repository.importAchievements(json) }
                    .fold(
                        onSuccess = {
                            customAchievements = repository.customAchievements()
                            tick++
                            showAchImport = false
                            null
                        },
                        onFailure = { e -> e.message ?: "Не удалось разобрать JSON" }
                    )
            },
            onDismiss = { showAchImport = false }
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
        DayEditDialog(
            programDay = programDay,
            onConfirm = { dayValue, weightValue ->
                repository.setProgramDay(dayValue)
                // Пустое поле вес не трогает; заполненное — обычный замер
                if (weightValue != null) repository.updateWeight(weightValue)
                showDayEdit = false
                tick++
            },
            onDismiss = { showDayEdit = false }
        )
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

/** Строка настройки уведомления: заголовок, пояснение и переключатель. */
@Composable
private fun NotificationSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}