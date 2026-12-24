package com.example.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.example.data.Gender
import com.example.example.data.TrackerRepository

/**
 * Онбординг при первом запуске: рост, вес и пол. Поля пустые — пользователь вводит с нуля.
 * Сохраняются через update* (с записью в историю/журнал). Закрытие (тап вне/назад) засчитывает
 * онбординг пройденным на значениях по умолчанию — пользователя не блокируем.
 * В подсказке — как изменить всё позже: нажать на уровень сверху на главном экране.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingDialog(
    repository: TrackerRepository,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var heightText by remember { mutableStateOf("") }
    var weightText by remember { mutableStateOf("") }
    var selectedGender by remember { mutableStateOf(repository.gender) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = {
            // Закрытие = пропустить: фиксируем значения по умолчанию и не показываем снова
            repository.profileDone = true
            onDone()
        },
        title = { Text("Расскажи о себе") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Все данные можно поменять в профиле — нажми на уровень сверху на главном экране.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = heightText,
                    onValueChange = { input ->
                        heightText = input.filter { ch -> ch.isDigit() }.take(3)
                        error = null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    label = { Text("Рост, см") },
                    placeholder = { InputPlaceholder("183") },
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = weightText,
                    onValueChange = { input ->
                        weightText = sanitizeDecimalInput(input)
                        error = null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    label = { Text("Вес, кг — можно дробно: 74.5") },
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Пол",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Gender.entries.forEach { option ->
                        FilterChip(
                            selected = selectedGender == option,
                            onClick = {
                                selectedGender = option
                                error = null
                            },
                            label = { Text("${option.symbol} ${option.title}") }
                        )
                    }
                }

                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val height = heightText.toIntOrNull()
                    val weight = weightText.toDoubleOrNull()
                    when {
                        height == null || height !in 100..300 ->
                            error = "Рост: введите число от 100 до 300"
                        weight == null || weight !in 30.0..200.0 ->
                            error = "Вес: введите число от 30 до 200"
                        else -> {
                            repository.updateHeight(height)
                            repository.updateWeight(weight)
                            repository.updateGender(selectedGender)
                            repository.profileDone = true
                            onDone()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = "Готово",
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    repository.profileDone = true
                    onDone()
                }
            ) {
                Text("Пропустить")
            }
        },
        modifier = modifier
    )
}