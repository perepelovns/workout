package com.fitdev.workout.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitdev.workout.data.ProgramDay

internal val CardItemHeight = 190.dp

/** Кружков подходов в одном ряду карточки; при переполнении ряды делятся поровну. */
private const val CHIPS_PER_ROW = 5

/** Высота одного дополнительного ряда кружков: сам кружок 40.dp + зазор 6.dp. */
private val ChipRowHeight = 46.dp

/**
 * Разбивка подходов на ряды: до [CHIPS_PER_ROW] в ряду, ряды поровну
 * (6 → 3+3, 7 → 4+3, 9 → 5+4, 20 → 4 ряда по 5). До лимита — один ряд.
 */
private fun chunkSets(sets: List<Int>): List<List<Int>> {
    if (sets.size <= CHIPS_PER_ROW) return listOf(sets)
    val rows = (sets.size + CHIPS_PER_ROW - 1) / CHIPS_PER_ROW
    val base = sets.size / rows
    val extra = sets.size % rows
    var start = 0
    return (0 until rows).map { row ->
        val size = base + if (row < extra) 1 else 0
        sets.subList(start, start + size).also { start += size }
    }
}

@Composable
internal fun LevelBadge(level: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Уровень $level",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

/** Кликабельная иконка текущего режима темы. */
@Composable
internal fun ThemeIcon(
    icon: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(text = icon, fontSize = 18.sp)
        }
    }
}

@Composable
internal fun DayCardItem(
    day: ProgramDay,
    isToday: Boolean,
    isDone: Boolean,
    isCentered: Boolean,
    date: java.time.LocalDate,
    actualReps: Map<String, Int>,
    restAcked: Boolean,
    skipped: Boolean = false,
    /** Карточка кликабельна: сегодня — да, прошедшая тренировка — да, будущее и отдых — нет. */
    enabled: Boolean = true,
    titleFor: (String) -> String = { it },
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale by animateFloatAsState(
        targetValue = if (isCentered) 1f else 0.82f,
        label = "cardScale"
    )
    // Заблокированные дни (не сегодня) — более прозрачные
    val alpha by animateFloatAsState(
        targetValue = when {
            !isToday -> 0.6f
            isCentered -> 1f
            else -> 0.55f
        },
        label = "cardAlpha"
    )
    // Ряды кружков: много подходов переносятся, карточка становится выше на каждый доп. ряд.
    // Высота — минимум: длинная строка «Выполнено» с несколькими добавками растягивает карточку
    val chipRows = if (day is ProgramDay.Workout) chunkSets(day.sets) else emptyList()
    val cardHeight =
        CardItemHeight + ChipRowHeight * (chipRows.size - 1).coerceAtLeast(0)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = cardHeight),
        contentAlignment = Alignment.Center
    ) {
        Card(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .scale(scale)
                .alpha(alpha),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (day is ProgramDay.Rest) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ),
            elevation = CardDefaults.cardElevation(
                defaultElevation = if (isCentered) 6.dp else 0.dp
            ),
            border = if (isToday) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
            } else {
                null
            }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Дата дня
                    Text(
                        text = DateFormats.day(date),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    when (day) {
                        is ProgramDay.Workout ->
                            WorkoutCardContent(
                                day, isDone, actualReps, skipped, titleFor, chipRows
                            )
                        is ProgramDay.Rest -> RestCardContent(day, restAcked)
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkoutCardContent(
    day: ProgramDay.Workout,
    isDone: Boolean,
    actualReps: Map<String, Int>,
    skipped: Boolean = false,
    titleFor: (String) -> String = { it },
    chipRows: List<List<Int>> = listOf(day.sets),
) {
    // Плановое упражнение отдельно от добавок: суммировать их в одно число некорректно —
    // «30 отжиманий + 10 подтягиваний» это не «40 повторов», а две разные вещи
    val plannedActual = actualReps[day.exercise.key] ?: 0
    val extras = actualReps.filter { it.key != day.exercise.key && it.value > 0 }
    val hasExtraWorkout = extras.isNotEmpty() || plannedActual > day.totalReps

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "День ${day.dayNumber}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = day.exercise.title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary,
            // Без центровки перенесённые строки названия липнут к левому краю карточки
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = "${day.sets.size} ${pluralSets(day.sets.size)} · ${day.totalReps} ${pluralReps(day.totalReps)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Факт с перечислением добавок: плановое упражнение и каждое дополнительное — отдельно
        if (hasExtraWorkout) {
            val parts = buildList {
                if (plannedActual > 0) add("$plannedActual ${pluralReps(plannedActual)}")
                extras.forEach { (key, reps) -> add("${titleFor(key)} $reps") }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Выполнено: " + parts.joinToString(" + "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
        }

        // День отмечен пропущенным: крестик вместо «выполнено»
        if (skipped) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "✗ Пропущено",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(modifier = Modifier.height(if (hasExtraWorkout || skipped) 12.dp else 18.dp))
        // Кружки — только план дня: добавки показаны строкой «Выполнено:», здесь их нет.
        // Больше CHIPS_PER_ROW подходов — перенос на несколько поровну заполненных рядов
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            chipRows.forEach { rowSets ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rowSets.forEach { reps ->
                        SetChip(reps = reps, done = isDone)
                    }
                }
            }
        }
    }
}

@Composable
private fun RestCardContent(day: ProgramDay.Rest, acked: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "День ${day.dayNumber}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = if (acked) "✅" else "😴", fontSize = 32.sp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Отдых",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = if (acked) "День засчитан" else "Мышцы восстанавливаются",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SetChip(reps: Int, done: Boolean, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(40.dp),
        shape = CircleShape,
        color = if (done) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = reps.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (done) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                }
            )
        }
    }
}