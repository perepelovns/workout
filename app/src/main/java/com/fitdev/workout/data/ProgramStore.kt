package com.fitdev.workout.data

import android.content.Context
import kotlin.math.pow

/**
 * Хранилище программы тренировок: загрузка сохранённой программы из prefs
 * (с миграцией старого формата) и откат к assets/program.json.
 * Оркестрация применения (сброс прогресса, календарь) остаётся в репозитории.
 */
internal class ProgramStore(context: Context) {

    private val appContext = context
    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Исходная программа из assets: битые значения усложнений заменяются нейтральными. */
    fun defaultProgram(): TrainingProgram {
        val json = readProgramJson(appContext)
        val week = parseProgram(json)
        // Усложнения базовой программы живут в assets/program.json; битые значения
        // заменяются нейтральными, чтобы кривой ассет не ронял запуск
        val root = org.json.JSONObject(json)
        val progression = root.optDouble("progression", 1.0)
            .takeIf { it.isFinite() && it in 0.1..10.0 } ?: 1.0
        val weeklyAdd = root.optInt("weeklyAdd", 1)
            .takeIf { it in 0..MAX_WORKOUT_REPS } ?: 1
        return TrainingProgram(TrainingProgram.Mode.TEMPLATE, week, progression, weeklyAdd, week)
    }

    /** Сохранённая программа; KEY_CUSTOM_WEEK — старый формат, мигрирует в шаблонный режим. */
    fun load(): TrainingProgram = try {
        val stored = prefs.getString(KEY_PROGRAM, null) ?: prefs.getString(KEY_CUSTOM_WEEK, null)
        if (stored != null) parseStoredProgram(stored) else defaultProgram()
    } catch (e: Exception) {
        defaultProgram()
    }

    /** Записать программу общим редактором applyProgram (без editor.apply()). */
    fun save(editor: android.content.SharedPreferences.Editor, json: String) {
        editor.putString(KEY_PROGRAM, json)
    }

    private fun readProgramJson(context: Context): String = try {
        context.assets.open(ASSET_PROGRAM).bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        throw IllegalStateException("Не удалось прочитать $ASSET_PROGRAM из assets", e)
    }

    private companion object {
        const val KEY_CUSTOM_WEEK = "custom_program_week"
        const val KEY_PROGRAM = "custom_program"
        const val ASSET_PROGRAM = "program.json"
    }
}

/** Разбирает сохранённую или импортированную программу; кидает при невалидном JSON. */
internal fun parseStoredProgram(json: String): TrainingProgram {
    val trimmed = json.trim()
    require(trimmed.isNotEmpty()) { "Пустой JSON" }
    require(trimmed.length <= MAX_IMPORT_JSON_LENGTH) { "JSON слишком большой" }
    val root = if (trimmed.startsWith("[")) {
        org.json.JSONObject().put("mode", "days").put("days", org.json.JSONArray(trimmed))
    } else {
        org.json.JSONObject(trimmed)
    }
    val mode = root.optString("mode", "")
    return when {
        mode == "days" || (mode.isEmpty() && root.has("days")) -> {
            val daysList = parseProgram("""{"week":${root.getJSONArray("days")}}""")
            TrainingProgram(TrainingProgram.Mode.DAYS, daysList.take(7), 1.0, 0, daysList)
        }
        else -> {
            val week = parseProgram(root.toString())
            val progression = root.optDouble("progression", 1.0)
            require(progression.isFinite() && progression in 0.1..10.0) {
                "progression: число от 0.1 до 10"
            }
            val weeklyAdd = root.optInt("weeklyAdd", 1)
            require(weeklyAdd in 0..MAX_WORKOUT_REPS) {
                "weeklyAdd: число от 0 до $MAX_WORKOUT_REPS"
            }
            TrainingProgram(TrainingProgram.Mode.TEMPLATE, week, progression, weeklyAdd, week)
        }
    }
}

/**
 * Валидирует необязательное поле "maxes" импорта: неизвестные упражнения
 * пропускаются, а нечисловые или вне диапазона 1..MAX_WORKOUT_REPS значения
 * бросают IllegalArgumentException — импорт не применяется целиком.
 */
internal fun parseImportedMaxes(json: String, program: TrainingProgram): Map<String, Int> {
    val root = try {
        org.json.JSONObject(json.trim())
    } catch (e: Exception) {
        return emptyMap()
    }
    val imported = root.optJSONObject("maxes") ?: return emptyMap()
    val kept = exerciseKeysOf(program)
    val result = mutableMapOf<String, Int>()
    val names = imported.names() ?: org.json.JSONArray()
    for (i in 0 until names.length()) {
        val key = names.getString(i)
        if (key !in kept) continue
        val value = imported.optInt(key, 0)
        require(value in 1..MAX_WORKOUT_REPS) {
            "maxes.$key: значение $value — должно быть от 1 до $MAX_WORKOUT_REPS"
        }
        result[key] = value
    }
    return result
}

/** Ключи упражнений, встречающиеся в программе (независимо от режима). */
internal fun exerciseKeysOf(program: TrainingProgram): Set<String> {
    val source = when (program.mode) {
        TrainingProgram.Mode.TEMPLATE -> program.week
        TrainingProgram.Mode.DAYS -> program.days
    }
    return source.filterIsInstance<ProgramDay.Workout>().map { it.exercise.key }.toSet()
}

/** Инструкция по форматам программ — прилагается к экспорту для другой ИИ. */
internal val PROGRAM_INSTRUCTION = """
    Инструкция по форматам программ тренировок:
    1. Недельный шаблон: {"mode":"template","progression":1.05,"weeklyAdd":1,"week":[7 записей, начиная с понедельника]}.
       progression — необязательный множитель: объём недели k = базовый × progression^(k-1); по умолчанию 1.0 (без роста).
       weeklyAdd — необязательное целое: сколько повторов прибавляется к сумме подходов тренировочного дня
       каждую неделю (неделя k получает +weeklyAdd × (k-1)); прибавка раскладывается по подходам поровну по кругу.
       По умолчанию 1; 0 — без аддитивного роста.
    2. Готовая программа: {"mode":"days","days":[n записей]}. После n-го дня программа повторяется по кругу.
    3. Запись тренировочного дня: {"type":"workout","exercise":"ключ","title":"Название","sets":[повторения по подходам]}.
       exercise — уникальный ключ (латиница, подчёркивания), title — понятное название (можно на русском), sets — список целых чисел.
    4. Запись дня отдыха: {"type":"rest"}.
    5. Поле "maxes" — необязательное: {"ключ_упражнения": максимум_повторений}.
       Применяется при загрузке только к упражнениям, присутствующим в программе; можно менять под новые программы.
    6. Поля "instruction" и отсутствующий "maxes" при загрузке игнорируются — их можно менять и удалять.
    Пример: {"mode":"template","progression":1.1,"week":[{"type":"workout","exercise":"push_ups","title":"Отжимания","sets":[8,8,6]},{"type":"rest"}],"maxes":{"push_ups":15}}
""".trimIndent()

/**
 * JSON программы с инструкцией формата в поле "instruction" и максимальными
 * повторениями в "maxes" — образец для другой ИИ; такой же JSON можно загрузить
 * обратно через импорт программ.
 */
internal fun programExportJson(program: TrainingProgram, maxes: Map<String, Int>): String {
    val obj = org.json.JSONObject(program.toJson())
    val maxesObj = org.json.JSONObject()
    maxes.forEach { (key, value) ->
        if (value > 0) maxesObj.put(key, value)
    }
    obj.put("maxes", maxesObj)
    obj.put("instruction", PROGRAM_INSTRUCTION)
    return obj.toString(2)
}

/** День программы [dayNumber] (1-based) с недельным усложнением шаблона. */
internal fun computeDayFor(program: TrainingProgram, dayNumber: Int): ProgramDay = when (program.mode) {
    TrainingProgram.Mode.TEMPLATE -> {
        val week = program.week
        val weekIndex = (dayNumber - 1) / week.size
        val scale = program.progression.pow(weekIndex.toDouble())
        // Аддитивное усложнение накапливается со второй недели: неделя 1 — базовая
        val extra = program.weeklyAdd * weekIndex
        scaleDay(week[(dayNumber - 1) % week.size], dayNumber, scale, extra)
    }
    TrainingProgram.Mode.DAYS ->
        scaleDay(program.days[(dayNumber - 1) % program.days.size], dayNumber, 1.0, 0)
}

/** Копия дня с абсолютным номером; подходы масштабируются (минимум 1), затем к сумме прибавляется extra. */
private fun scaleDay(
    day: ProgramDay,
    dayNumber: Int,
    scale: Double,
    extra: Int,
): ProgramDay = when (day) {
    is ProgramDay.Rest -> ProgramDay.Rest(dayNumber)
    is ProgramDay.Workout -> {
        val scaled = if (scale == 1.0) day.sets
        else day.sets.map { maxOf(1, kotlin.math.round(it * scale).toInt()) }
        day.copy(dayNumber = dayNumber, sets = spreadReps(scaled, extra))
    }
}

/**
 * Прибавка к сумме дня раскладывается по подходам по одному по кругу, начиная
 * с первого: пирамида постепенно выравнивается, подходы сходятся друг к другу.
 */
private fun spreadReps(sets: List<Int>, extra: Int): List<Int> {
    if (extra <= 0 || sets.isEmpty()) return sets
    val base = extra / sets.size
    val remainder = extra % sets.size
    return sets.mapIndexed { i, reps -> reps + base + if (i < remainder) 1 else 0 }
}