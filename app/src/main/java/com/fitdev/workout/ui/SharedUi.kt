package com.fitdev.workout.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import android.content.ClipData
import kotlinx.coroutines.launch

/** Склонение слова «повтор» для числа [n]: 1 повтор, 2 повтора, 5 повторов. */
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

/** Склонение слова «подход» для числа [n]: 1 подход, 2 подхода, 5 подходов. */
internal fun pluralSets(n: Int): String {
    val mod100 = n % 100
    val mod10 = n % 10
    return when {
        mod100 in 11..14 -> "подходов"
        mod10 == 1 -> "подход"
        mod10 in 2..4 -> "подхода"
        else -> "подходов"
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
 * Состояние поля с предзаполненным значением: при первом фокусе весь текст выделяется,
 * поэтому ввод пользователя замещает предзаполнение целиком — стирать его вручную
 * не нужно. Использовать с перегрузкой OutlinedTextField(value = [value], ...):
 * [onFocus] передавать в onFocusEvent, [onChange] с фильтром — в onValueChange.
 */
internal class PrefilledInput(private val state: MutableState<TextFieldValue>) {
    /** Текущее значение поля для OutlinedTextField(value = ...). */
    val value: TextFieldValue get() = state.value

    /** Введённый текст без выделения. */
    val text: String get() = state.value.text

    private var firstFocusDone by mutableStateOf(false)

    /** Вызывать из onFocusEvent: при первом фокусе выделяет весь текст. */
    fun onFocus(isFocused: Boolean) {
        if (!isFocused || firstFocusDone) return
        firstFocusDone = true
        val current = state.value
        state.value = current.copy(selection = TextRange(0, current.text.length))
    }

    /**
     * Вызывать из onValueChange: [filter] нормализует текст (например, только цифры).
     * Если фильтр изменил текст, курсор ставится в конец; иначе значение проходит как есть.
     */
    fun onChange(newValue: TextFieldValue, filter: (String) -> String) {
        val cleaned = filter(newValue.text)
        state.value = if (cleaned == newValue.text) {
            newValue
        } else {
            TextFieldValue(cleaned, selection = TextRange(cleaned.length))
        }
    }
}

/** [PrefilledInput] с начальным текстом [initial]. */
@Composable
internal fun rememberPrefilledInput(initial: String): PrefilledInput =
    remember { PrefilledInput(mutableStateOf(TextFieldValue(initial))) }

/**
 * Универсальный диалог импорта JSON: пояснение формата, поле ввода и ошибка.
 * [onImport] — suspend: тяжёлый разбор JSON вызывающий уводит на IO-поток
 * (withContext(Dispatchers.IO)); возвращает текст ошибки или null при успехе,
 * закрытие диалога — на стороне вызывающего (в онSuccess-ветке [onImport]).
 * Пока [onImport] выполняется, кнопка блокируется с меткой «Загрузка…».
 */
@Composable
internal fun JsonImportDialog(
    title: String,
    description: String,
    onImport: suspend (String) -> String?,
    onDismiss: () -> Unit,
) {
    var importText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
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
                    value = importText,
                    onValueChange = {
                        importText = it
                        importError = null
                    },
                    label = { Text("JSON") },
                    minLines = 8,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
                if (importError != null) {
                    Text(
                        text = importError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!importing) {
                        importing = true
                        scope.launch {
                            val error = onImport(importText)
                            importing = false
                            error?.let { importError = it }
                        }
                    }
                },
                enabled = !importing
            ) {
                Text(if (importing) "Загрузка…" else "Загрузить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

/**
 * Диалог подтверждения действия: основной и вспомогательный тексты,
 * [confirmError]/[dismissError] — красная подсветка опасного варианта.
 */
@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onRequestDismiss: () -> Unit = onDismiss,
    confirmError: Boolean = false,
    dismissLabel: String = "Отмена",
    dismissError: Boolean = false,
    showDismiss: Boolean = true,
) {
    AlertDialog(
        onDismissRequest = onRequestDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = if (confirmError) {
                    ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                } else {
                    ButtonDefaults.textButtonColors()
                }
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = if (showDismiss) {
            {
                TextButton(
                    onClick = onDismiss,
                    colors = if (dismissError) {
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    } else {
                        ButtonDefaults.textButtonColors()
                    }
                ) {
                    Text(dismissLabel)
                }
            }
        } else null
    )
}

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