package com.fitdev.workout.ui

import android.annotation.SuppressLint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fitdev.workout.data.DayStat
import com.fitdev.workout.data.formatWeight
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Ключ линии веса в настройках цветов графика. */
internal const val CHART_WEIGHT_KEY = "__weight"

/**
 * Палитра линий графика: цвета средней яркости, читаемые и на светлом,
 * и на тёмном фоне — фон пользователь выбирает сам, линия не должна исчезать.
 */
internal val CHART_PALETTE = listOf(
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
internal val CHART_BACKGROUNDS = listOf(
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
internal data class ChartStyle(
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
internal fun StatsChart(
    stats: List<DayStat>,
    keys: List<String>,
    colorOf: (String) -> Color,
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
                    val dateLabel = DateFormats.DAY_SHORT.format(date)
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
            fun dateLabelOf(d: java.time.LocalDate): String? = when {
                rangeDays <= 7 -> "%02d.%02d".format(d.dayOfMonth, d.monthValue)
                rangeDays <= 30 ->
                    if (d.dayOfWeek == java.time.DayOfWeek.MONDAY)
                        "%02d.%02d".format(d.dayOfMonth, d.monthValue)
                    else null
                rangeDays <= 182 ->
                    if (d.dayOfMonth == 1) DateFormats.MONTH.format(d) else null
                else ->
                    if (d.dayOfMonth == 1) DateFormats.MONTH_YEAR.format(d) else null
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
internal fun ChartLegend(entries: List<Pair<Color, String>>) {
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