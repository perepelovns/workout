package com.fitdev.workout.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.fitdev.workout.R
import com.fitdev.workout.data.Achievement
import com.fitdev.workout.data.Gender

/** Единое скругление углов: карточки профиля и аватар — одно значение, меняется в одном месте. */
internal val CardShape = RoundedCornerShape(24.dp)

/** Строка условия уровня: выполненное — закрашивается галочкой и акцентным цветом. */
@Composable
internal fun LevelRequirementLine(done: Boolean, text: String) {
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
 * Значение характеристики персонажа: ширина по содержимому, значение и значок Editing.
 * [trend]: 1 — стрелка вверх (вес вырос), -1 — стрелка вниз (вес снизился); цвет как у текста.
 */
@Composable
internal fun CharacterStatRow(value: String, trend: Int = 0, onEdit: () -> Unit) {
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
internal fun ProfileRow(label: String, value: String, onEdit: () -> Unit) {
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
internal fun AchievementRow(achievement: Achievement) {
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
internal fun NumberEditDialog(
    title: String,
    unit: String,
    initial: Int,
    range: IntRange,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val input = rememberPrefilledInput(initial.toString())
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = input.value,
                onValueChange = { newValue ->
                    input.onChange(newValue) { s -> s.filter { ch -> ch.isDigit() }.take(4) }
                    error = null
                },
                modifier = Modifier.onFocusEvent { input.onFocus(it.isFocused) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                label = { Text(unit) },
                isError = error != null,
                supportingText = error?.let { { Text(it) } }
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val value = input.text.toIntOrNull()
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
internal fun AvatarFigure(
    heightCm: Int,
    weightKg: Double,
    gender: Gender,
    photo: ImageBitmap? = null,
    slotPhoto: ImageBitmap? = null,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val bmi = bmiOf(heightCm, weightKg)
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
            Image(
                bitmap = slotPhoto,
                contentDescription = description,
                contentScale = ContentScale.Fit,
                modifier = Modifier.aspectFitted(slotPhoto)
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
                modifier = Modifier.aspectFittedFrom(aspect)
            )
        }
    }
}

/** Картинка именованного набора с сохранением пропорций исходника и скруглением [CardShape]. */
private fun Modifier.aspectFitted(slotPhoto: ImageBitmap): Modifier =
    aspectFittedFrom(slotPhoto.width.toFloat() / slotPhoto.height).clip(CardShape)

/** Размер Image по пропорциям [aspect]: узкие — по высоте, широкие — по ширине кадра. */
private fun Modifier.aspectFittedFrom(aspect: Float): Modifier =
    if (aspect <= 1f) {
        height(115.dp).aspectRatio(aspect)
    } else {
        width(115.dp).aspectRatio(aspect)
    }

