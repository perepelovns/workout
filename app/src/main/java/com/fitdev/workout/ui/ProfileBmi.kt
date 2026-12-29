package com.fitdev.workout.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fitdev.workout.data.formatWeight
import kotlin.math.roundToInt

/** ИМТ по росту и весу; 0 — если данные не заданы (рост или вес неположительные). */
internal fun bmiOf(heightCm: Int, weightKg: Double): Double =
    if (heightCm <= 0 || weightKg <= 0.0) 0.0
    else weightKg / ((heightCm / 100.0) * (heightCm / 100.0))

/**
 * Категория телосложения по ИМТ (границы ВОЗ, пол на них не влияет):
 * 1 — слишком худой, 2 — худой, 3 — норма, 4 — почти жирный, 5 — жирный.
 * Те же категории выбирают картинку телосложения и цвет ИМТ.
 */
internal fun bmiIndex(bmi: Double): Int = when {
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
internal fun bmiColor(bmi: Double): Color = bmiZoneColor(bmiIndex(bmi))

/** Цвет зоны по её индексу (1–5) — источник истины для [bmiColor] и легенды шкалы. */
internal fun bmiZoneColor(zone: Int): Color = when (zone) {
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
internal fun BmiScaleDialog(bmi: Double, onDismiss: () -> Unit) {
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