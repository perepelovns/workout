package com.fitdev.workout.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fitdev.workout.data.MAX_AVATAR_FILE_MB
import com.fitdev.workout.data.MAX_PROGRAM_DAYS
import com.fitdev.workout.data.TrackerRepository
import com.fitdev.workout.data.formatWeight

/**
 * Меню «Фото профиля»: своё фото вместо картинки телосложения или именованные
 * наборы (man1–man5 / woman1–woman5). [onPickPhoto] и [onPickSlots] вызываются
 * уже после закрытия меню — запуск пикера на стороне владельца состояния.
 */
@Composable
internal fun AvatarMenuDialog(
    repository: TrackerRepository,
    customAvatar: Boolean,
    avatarVersion: Int,
    message: Pair<Boolean, String>?,
    onPickPhoto: () -> Unit,
    onPickSlots: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val loadedSlots = remember(avatarVersion) { repository.avatarSlots() }
    // Правила наборов скрыты под «Подробнее», чтобы не перегружать диалог
    var slotsInfoExpanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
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
                IconButton(onClick = onDismiss) {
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
                    onClick = onPickPhoto,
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
                message?.let { (isError, text) ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onPickSlots,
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
                TextButton(onClick = onReset) {
                    Text("Вернуть к заводским настройкам")
                }
                TextButton(onClick = onDismiss) {
                    Text("Закрыть")
                }
            }
        }
    )
}

/** Диалог ввода веса: дробное значение, диапазон 30–200 кг. */
@Composable
internal fun WeightEditDialog(
    initialKg: Double,
    onConfirm: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val weightInput = rememberPrefilledInput(formatWeight(initialKg).replace(',', '.'))
    var weightError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Вес") },
        text = {
            OutlinedTextField(
                value = weightInput.value,
                onValueChange = { newValue ->
                    weightInput.onChange(newValue, ::sanitizeDecimalInput)
                    weightError = null
                },
                modifier = Modifier.onFocusEvent { weightInput.onFocus(it.isFocused) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                label = { Text("кг, можно дробно: 74.5") },
                isError = weightError != null,
                supportingText = weightError?.let { { Text(it) } }
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val value = weightInput.text.toDoubleOrNull()
                when {
                    value == null || value <= 0.0 -> weightError = "Введите вес, например 74.5"
                    value !in 30.0..200.0 -> weightError = "Некорректный вес"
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

/** Пояснение RPG-уровня: порог силы, максимумы упражнений и число тренировок. */
@Composable
internal fun LevelInfoDialog(
    level: Int,
    power: Int,
    nextPowerReq: Int,
    workoutsCount: Int,
    exerciseMaxes: List<Pair<String, Int>>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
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
                exerciseMaxes.forEach { (title, value) ->
                    LevelRequirementLine(
                        done = value > 0,
                        text = "$title: $value"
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
            TextButton(onClick = onDismiss) { Text("Понятно") }
        }
    )
}

/**
 * Импорт списка достижений из JSON. [onImport] возвращает текст ошибки или null
 * при успехе; диалог закрывается только при успехе (закрытие — на стороне вызывающего).
 */
@Composable
internal fun AchievementImportDialog(
    onImport: (String) -> String?,
    onDismiss: () -> Unit,
) {
    JsonImportDialog(
        title = "Достижения из JSON",
        description = "Вставьте JSON: {\"achievements\":[…]} или просто […] — свой список " +
            "достижений (от ИИ, тренера и т.п.). Описание формата — при выгрузке " +
            "в поле \"instruction\" внутри JSON.",
        onImport = onImport,
        onDismiss = onDismiss
    )
}

/**
 * Перенос дня тренировки: день обязателен, вес — опционально (сценарий переустановки:
 * указать фактический день и заодно свежий замер веса). [onConfirm] вызывается
 * только после валидации; weightKg == null — поле веса осталось пустым.
 */
@Composable
internal fun DayEditDialog(
    programDay: Int,
    onConfirm: (day: Int, weightKg: Double?) -> Unit,
    onDismiss: () -> Unit,
) {
    val dayInput = rememberPrefilledInput(programDay.toString())
    var dayError by remember { mutableStateOf<String?>(null) }
    var dayWeightText by remember { mutableStateOf("") }
    var dayWeightError by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Изменение дня тренировок") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = dayInput.value,
                    onValueChange = { newValue ->
                        dayInput.onChange(newValue) { s -> s.filter { ch -> ch.isDigit() }.take(4) }
                        dayError = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusEvent { dayInput.onFocus(it.isFocused) },
                    label = { Text("Актуальный день") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = dayError != null,
                    supportingText = dayError?.let { { Text(it) } }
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
                val dayValue = dayInput.text.toIntOrNull()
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
                            onConfirm(dayValue, weightValue)
                        }
                    }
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

