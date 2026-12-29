package com.fitdev.workout.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.fitdev.workout.data.ProgramDay

/** Выбор действия для сегодняшнего отдыха: «Отдохнул» засчитывает день, «Тренил» — доп. тренировка. */
@Composable
internal fun RestDayChoiceDialog(
    onRested: () -> Unit,
    onAdhocWorkout: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сегодня отдых") },
        text = { Text("Как отметить этот день?") },
        confirmButton = {
            TextButton(onClick = onRested) {
                Text("Отдохнул")
            }
        },
        dismissButton = {
            TextButton(onClick = onAdhocWorkout) {
                Text("Тренил")
            }
        }
    )
}

/** Выбор действия для сегодняшнего тренировочного дня: Старт / Выполнил / Пропустить. */
@Composable
internal fun DayActionDialog(
    day: ProgramDay.Workout,
    onStart: () -> Unit,
    onDone: () -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("День ${day.dayNumber} · ${day.exercise.title}") },
        text = {
            Column(
                modifier = Modifier.padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Только план дня, без обвязки: размер меньше заголовка диалога
                Text(
                    text = "${day.sets.size} ${pluralSets(day.sets.size)} · " +
                        "${day.totalReps} ${pluralReps(day.totalReps)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Старт")
                }
                Button(
                    onClick = onDone,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Выполнил")
                }
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Пропустить день (✗)",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {}
    )
}

/** «Выполнил»: подтвердить план карточки или ввести своё число повторений. */
@Composable
internal fun WorkoutDoneConfirmDialog(
    day: ProgramDay.Workout,
    onAsPlanned: () -> Unit,
    onCustom: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Тренировка выполнена") },
        text = {
            Text(
                text = "Сколько повторений получилось? " +
                    "По карточке — ${day.totalReps} ${pluralReps(day.totalReps)}.",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(onClick = onAsPlanned) {
                Text("Как в карточке")
            }
        },
        dismissButton = {
            TextButton(onClick = onCustom) {
                Text("Другое число")
            }
        }
    )
}

/** Ввод своего числа повторений: предзаполнен планом карточки. */
@Composable
internal fun RepsInputDialog(
    plannedReps: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val input = rememberPrefilledInput(plannedReps.toString())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сколько получилось?") },
        text = {
            OutlinedTextField(
                value = input.value,
                onValueChange = { newValue ->
                    input.onChange(newValue) { s -> s.filter { ch -> ch.isDigit() }.take(3) }
                },
                modifier = Modifier.onFocusEvent { input.onFocus(it.isFocused) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                label = { Text("Повторов (план: $plannedReps)") }
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val value = input.text.toIntOrNull()
                if (value != null && value > 0) onConfirm(value)
            }) {
                Text("Засчитать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

/** Диалог «Тренил?» по неотмеченным прошедшим тренировкам; один день — вопрос, много — список. */
@Composable
internal fun PendingWorkoutDialog(
    pendingDays: List<Int>,
    days: List<ProgramDay>,
    dateForDay: (Int) -> java.time.LocalDate,
    onResolve: (Int, Boolean) -> Unit,
) {
    val single = pendingDays.size == 1
    AlertDialog(
        onDismissRequest = { /* закрыть нельзя — нужно ответить */ },
        title = {
            Text(if (single) "Тренил?" else "Тренировал?")
        },
        text = {
            Column(
                modifier = if (single) Modifier else Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (single) {
                    val dayNumber = pendingDays.first()
                    Text(
                        text = "Прошёл день $dayNumber (${dateForDay(dayNumber)}) без отметки. " +
                            "Ты выполнял тренировку?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Если нет — серия дней прервётся…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Эти дни прошли без отметок. Отметь каждый:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    pendingDays.forEach { dayNumber ->
                        val day = days.getOrNull(dayNumber - 1)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dateForDay(dayNumber).toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (day is ProgramDay.Workout) {
                                        "День $dayNumber · ${day.exercise.title}"
                                    } else {
                                        "День $dayNumber"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            TextButton(onClick = { onResolve(dayNumber, true) }) {
                                Text("Тренил")
                            }
                            TextButton(onClick = { onResolve(dayNumber, false) }) {
                                Text("Нет")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (single) {
                TextButton(onClick = { onResolve(pendingDays.first(), true) }) {
                    Text("Тренил")
                }
            }
        },
        dismissButton = {
            if (single) {
                TextButton(onClick = { onResolve(pendingDays.first(), false) }) {
                    Text("Нет")
                }
            }
        }
    )
}