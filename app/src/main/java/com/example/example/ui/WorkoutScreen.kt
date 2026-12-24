package com.example.example.ui

import android.app.Activity
import android.content.ClipData
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.example.data.ExerciseDef
import com.example.example.data.ProgramDay
import com.example.example.notify.RestTimerSignal
import com.example.example.ui.theme.ExampleTheme
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SetStatus { DONE, CURRENT, UPCOMING }

/** Цвет экрана завершения тренировки: тёмно-зелёный, в контраст оранжевой теме. */
private val DoneGreen = Color(0xFF2E7D32)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WorkoutScreen(
    day: ProgramDay.Workout,
    /** Таймер отдыха между подходами: наличие и длительность из настроек профиля. */
    restTimerEnabled: Boolean = true,
    restTimerSeconds: Int = 90,
    /** Сигнал по окончании паузы: звук / вибрация / тишина. */
    restTimerEndSignal: String = RestTimerSignal.MODE_VIBRATE,
    onBack: () -> Unit,
    /** Завершение тренировки: количество фактически сделанных повторений. */
    onComplete: (completedReps: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sets = day.sets
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var finished by rememberSaveable { mutableStateOf(false) }
    var showCountDialog by remember { mutableStateOf(false) }
    // Максимально дойденный подход: всё, что левее текущего — выполнено
    var maxReached by rememberSaveable { mutableIntStateOf(0) }
    // Секунды отдыха: пока больше нуля, кнопка «Готово» заблокирована и показывает их
    var restSecondsLeft by rememberSaveable { mutableIntStateOf(0) }
    var lastCentered by rememberSaveable { mutableIntStateOf(0) }
    // Фактические повторения в каждом подходе (по умолчанию — план)
    val actuals = remember { mutableStateListOf(*sets.toTypedArray()) }

    // Индекс карточки в центре вьюпорта
    val centeredIndex by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            if (info.visibleItemsInfo.isEmpty()) return@derivedStateOf 0
            val viewportMid = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { item ->
                abs(item.offset + item.size / 2 - viewportMid)
            }?.index ?: 0
        }
    }

    LaunchedEffect(centeredIndex) {
        val advanced = centeredIndex > lastCentered
        lastCentered = centeredIndex
        if (centeredIndex > maxReached) maxReached = centeredIndex
        // Пауза между подходами: только при переходе вперёд и не на последнем подходе
        if (advanced && restSecondsLeft == 0 && restTimerEnabled && restTimerSeconds > 0 &&
            centeredIndex < sets.lastIndex
        ) {
            restSecondsLeft = restTimerSeconds
        }
    }

    LaunchedEffect(restSecondsLeft) {
        if (restSecondsLeft == 0) return@LaunchedEffect
        while (restSecondsLeft > 0) {
            delay(1000)
            restSecondsLeft -= 1
        }
        // Пауза закончилась: сигнал из настроек профиля
        RestTimerSignal.play(context, restTimerEndSignal)
    }

    // Экран не гаснет, пока открыта тренировка: карточки и таймер всегда на виду
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // Системный «назад» повторяет кнопку «Закрыть»; пока открыт диалог подсчёта — back его закрывает
    BackHandler(enabled = !showCountDialog) {
        if (maxReached > 0) onComplete(actuals.take(maxReached).sum()) else onBack()
    }

    if (finished) {
        FinishedContent(onComplete = { onComplete(actuals.sum()) })
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "День ${day.dayNumber} · ${day.exercise.title}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 8.dp)
            )
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = {
                // Закрыли на середине: если хотя бы один подход сделан — тренировка засчитывается
                if (maxReached > 0) onComplete(actuals.take(maxReached).sum()) else onBack()
            }) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Закрыть"
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            // Размер карточки — доля от ширины экрана, но не выше доступной высоты:
            // учитывает и разные плотности/разрешения (dp сам нормирует), и ландшафт/короткие экраны
            val cardWidth = maxWidth * 0.41f
            val cardHeight = (cardWidth * 1.02f).coerceAtMost(maxHeight * 0.72f)
            val horizontalPadding = ((maxWidth - cardWidth) / 2).coerceAtLeast(0.dp)

            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = horizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                flingBehavior = rememberSnapFlingBehavior(
                    lazyListState = listState,
                    snapPosition = SnapPosition.Center
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                items(sets.size) { index ->
                    val status = when {
                        index < centeredIndex -> SetStatus.DONE
                        index == centeredIndex -> SetStatus.CURRENT
                        else -> SetStatus.UPCOMING
                    }
                    // LazyRow прижимает элементы к верху — центрируем карточку по высоте вручную
                    Box(
                        modifier = Modifier.fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        SetCard(
                            // Факт, а не план: если подход изменён через «другое количество» —
                            // карточка показывает новое число именно этого прогона
                            reps = actuals[index],
                            status = status,
                            cardWidth = cardWidth,
                            cardHeight = cardHeight,
                            onClick = {
                                scope.launch { listState.animateScrollToItem(index) }
                            }
                        )
                    }
                }
            }

            // Кружки прогресса — прямо под карточкой подхода: залиты все до текущего включительно,
            // при свайпе назад лишние снова становится пустыми.
            // Отступ считается с учётом зума 1.08, иначе карточка налезает на кружки
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (cardHeight.value * 1.08f / 2 + 16).dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                sets.forEachIndexed { index, _ ->
                    val dotColor = if (index <= centeredIndex) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }
        }

        Button(
            onClick = {
                if (centeredIndex == sets.lastIndex) {
                    finished = true
                } else {
                    scope.launch {
                        listState.animateScrollToItem(centeredIndex + 1)
                    }
                }
            },
            enabled = restSecondsLeft == 0,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .height(56.dp)
        ) {
            Text(
                text = if (restSecondsLeft > 0) "$restSecondsLeft" else "Готово",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        TextButton(
            onClick = { showCountDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            Text(
                text = "Получилось другое количество",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showCountDialog) {
        var countText by remember {
            // Текущее значение подхода (факт или план), а не исходный план
            mutableStateOf(actuals[centeredIndex].toString())
        }
        AlertDialog(
            onDismissRequest = { showCountDialog = false },
            title = { Text("Сколько получилось?") },
            text = {
                OutlinedTextField(
                    value = countText,
                    onValueChange = { input ->
                        countText = input.filter { ch -> ch.isDigit() }.take(3)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    label = { Text("Повторов") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val value = countText.toIntOrNull()
                    if (value != null && value > 0) {
                        actuals[centeredIndex] = value
                        showCountDialog = false
                        if (centeredIndex == sets.lastIndex) {
                            finished = true
                        } else {
                            scope.launch {
                                listState.animateScrollToItem(centeredIndex + 1)
                            }
                        }
                    }
                }) {
                    Text("ОК")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCountDialog = false }) {
                    Text("Отмена")
                }
            }
        )
    }
}

@Composable
private fun SetCard(
    reps: Int,
    status: SetStatus,
    cardWidth: Dp,
    cardHeight: Dp,
    onClick: () -> Unit,
) {
    val alpha by animateFloatAsState(
        targetValue = if (status == SetStatus.CURRENT) 1f else 0.6f,
        label = "setCardAlpha"
    )
    val scale by animateFloatAsState(
        targetValue = if (status == SetStatus.CURRENT) 1.08f else 0.78f,
        label = "setCardScale"
    )

    Card(
        onClick = onClick,
        modifier = Modifier
            .size(width = cardWidth, height = cardHeight)
            .scale(scale)
            .alpha(alpha),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (status == SetStatus.CURRENT) 8.dp else 0.dp
        ),
        border = if (status == SetStatus.CURRENT) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        }
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = reps.toString(),
                // Шрифт растёт с карточкой, но не выше её высоты (ландшафт/узкие карточки)
                fontSize = minOf(cardWidth.value * 0.17f, cardHeight.value * 0.38f).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = pluralReps(reps),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FinishedContent(onComplete: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = "Тренировка закончена",
            modifier = Modifier.size(120.dp),
            tint = DoneGreen
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Тренировка закончена!",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = DoneGreen
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Хорошая работа 🔥",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    LaunchedEffect(Unit) {
        delay(1500)
        onComplete()
    }
}

internal fun pluralReps(n: Int): String {
    val mod100 = n % 100
    val mod10 = n % 10
    return when {
        mod100 in 11..14 -> "повторов"
        mod10 == 1 -> "повтор"
        mod10 in 2..4 -> "повтора"
        else -> "повторов"
    }
}

/** Подсказка внутри поля ввода: тонкий полупрозрачно-серый текст-пример, общий для всех инпутбоксов. */
@Composable
internal fun InputPlaceholder(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Light,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    )
}

/**
 * Фильтр дробного ввода (вес и т.п.): только цифры и один разделитель —
 * запятая или точка (запятая становится точкой), максимум 6 символов.
 */
internal fun sanitizeDecimalInput(raw: String): String = raw
    .filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }
    .replace(',', '.')
    .let { s ->
        val dot = s.indexOf('.')
        if (dot < 0) s else s.substring(0, dot + 1) + s.substring(dot + 1).replace(".", "")
    }
    .take(6)

/**
 * Универсальный диалог «выгрузка в буфер»: пояснение, read-only поле,
 * кнопка «Копировать» и отметка «✓ Скопировано в буфер».
 */
@Composable
internal fun CopyExportDialog(
    title: String,
    content: String,
    description: String,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("JSON") },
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
            TextButton(onClick = {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("export", content)))
                }
                copied = true
            }) {
                Text("Копировать")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        }
    )
}

@Preview(showBackground = true)
@Composable
private fun WorkoutScreenPreview() {
    ExampleTheme {
        WorkoutScreen(
            day = ProgramDay.Workout(
                dayNumber = 1,
                exercise = ExerciseDef("push_ups", "Отжимания"),
                sets = listOf(7, 8, 6, 6, 5)
            ),
            onBack = {},
            onComplete = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun WorkoutScreenFinishedPreview() {
    ExampleTheme {
        FinishedContent(onComplete = {})
    }
}