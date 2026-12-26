package com.example.example.data

import org.json.JSONObject

/**
 * Тренировочное упражнение: стабильный ключ + отображаемое название.
 * Упражнения задаются программой, known-ключи получают понятные названия.
 */
data class ExerciseDef(val key: String, val title: String) {
    companion object {
        private val knownTitles = mapOf(
            "push_ups" to "Отжимания",
            "pull_ups" to "Подтягивания",
        )

        fun fromJsonKey(key: String, title: String?): ExerciseDef = ExerciseDef(
            key = key,
            title = title?.takeIf { it.isNotBlank() }
                ?: knownTitles[key]
                ?: key.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
        )
    }
}

enum class Gender(val title: String, val symbol: String) {
    MALE("Мужской", "♂️"),
    FEMALE("Женский", "♀️"),
    SLIME("Слизь", "💧")
}

/** Отображение веса: 74.5 → "74,5", 75.0 → "75". */
fun formatWeight(kg: Double): String =
    if (kg % 1.0 == 0.0) kg.toLong().toString()
    else kg.toString().replace('.', ',')

/** Повторения за один день: ключ упражнения — количество. */
data class DayStat(
    val date: java.time.LocalDate,
    val dayNumber: Int,
    val values: Map<String, Int>,
)

/** Изменение данных профиля: что, когда и с какого значения на какое. */
data class ProfileChange(
    val timestamp: Long,
    val field: String,
    val oldValue: String,
    val newValue: String,
)

sealed interface ProgramDay {
    /** Абсолютный номер дня тренировок, 1-based. */
    val dayNumber: Int

    data class Workout(
        override val dayNumber: Int,
        val exercise: ExerciseDef,
        val sets: List<Int>,
    ) : ProgramDay {
        val totalReps: Int get() = sets.sum()
    }

    data class Rest(override val dayNumber: Int) : ProgramDay
}

/**
 * Активная программа тренировок:
 * - TEMPLATE — недельный шаблон (7 дней) + два усложнения:
 *   объём недели k умножается на [progression] в степени (k - 1), а к сумме
 *   подходов дня к неделе k прибавляется [weeklyAdd] * (k - 1) повторов,
 *   разложенных поровну по подходам по кругу;
 * - DAYS — готовый список на n дней (импорт), без усложнения.
 */
data class TrainingProgram(
    val mode: Mode,
    val week: List<ProgramDay>,
    val progression: Double,
    val weeklyAdd: Int,
    val days: List<ProgramDay>,
) {
    enum class Mode { TEMPLATE, DAYS }

    fun toJson(): String {
        val obj = org.json.JSONObject().put("mode", mode.name.lowercase())
        return when (mode) {
            Mode.TEMPLATE -> obj
                .put("progression", progression)
                .put("weeklyAdd", weeklyAdd)
                .put("week", programDaysToJson(week))
                .toString()
            Mode.DAYS -> obj
                .put("days", programDaysToJson(days))
                .toString()
        }
    }
}

/** Список дней в JSON-формат записей program.json. */
internal fun programDaysToJson(days: List<ProgramDay>): org.json.JSONArray {
    val arr = org.json.JSONArray()
    days.forEach { day ->
        val obj = org.json.JSONObject()
        when (day) {
            is ProgramDay.Rest -> obj.put("type", "rest")
            is ProgramDay.Workout -> {
                obj.put("type", "workout")
                obj.put("exercise", day.exercise.key)
                obj.put("title", day.exercise.title)
                val sets = org.json.JSONArray()
                day.sets.forEach { sets.put(it) }
                obj.put("sets", sets)
            }
        }
        arr.put(obj)
    }
    return arr
}

/** Ограничения ввода программ: редактор и импорт JSON не должны их превышать. */
const val MAX_WORKOUT_REPS = 1000
const val MAX_SETS_PER_DAY = 20
const val MAX_EXERCISE_TITLE = 60
const val MAX_PROGRAM_DAYS = 1000

/** Ключ упражнения: буквы (латиница/кириллица), цифры, точка, дефис и подчёркивание. */
private val EXERCISE_KEY_REGEX = Regex("[\\p{L}\\p{N}_.\\-]{1,40}")

/**
 * Парсит недельный цикл из program.json:
 * { "week": [ {type, exercise, title?, sets} | {type: "rest"} ] }.
 * День недели = позиция в массиве; отдых — каждый [week.size]-й день.
 * Бросает IllegalArgumentException с понятным сообщением при невалидных данных.
 */
fun parseProgram(json: String): List<ProgramDay> {
    val week = JSONObject(json).getJSONArray("week")
    require(week.length() > 0) { "Список дней пуст" }
    require(week.length() <= MAX_PROGRAM_DAYS) {
        "Слишком много дней: максимум $MAX_PROGRAM_DAYS"
    }
    return (0 until week.length()).map { index ->
        val obj = week.getJSONObject(index)
        val day = index + 1
        when (obj.optString("type", "workout")) {
            "rest" -> ProgramDay.Rest(cyclePositionToDay(index))
            else -> {
                val key = obj.optString("exercise").trim()
                require(key.matches(EXERCISE_KEY_REGEX)) {
                    "День $day: ключ упражнения «$key» некорректен — " +
                        "буквы, цифры, _ и -, до 40 символов"
                }
                val title = obj.optString("title")
                require(title.length <= MAX_EXERCISE_TITLE) {
                    "День $day: название упражнения длиннее $MAX_EXERCISE_TITLE символов"
                }
                val setsArr = obj.optJSONArray("sets")
                require(setsArr != null && setsArr.length() >= 1) {
                    "День $day: подходов должно быть хотя бы 1"
                }
                require(setsArr.length() <= MAX_SETS_PER_DAY) {
                    "День $day: Постой, Машина, суставы молят о пощаде — " +
                        "максимум $MAX_SETS_PER_DAY подходов"
                }
                val sets = (0 until setsArr.length()).map { i ->
                    val reps = setsArr.optInt(i, 0)
                    require(reps in 1..MAX_WORKOUT_REPS) {
                        "День $day: повторения в подходе — от 1 до $MAX_WORKOUT_REPS"
                    }
                    reps
                }
                ProgramDay.Workout(
                    dayNumber = cyclePositionToDay(index),
                    exercise = ExerciseDef.fromJsonKey(key = key, title = title.ifEmpty { null }),
                    sets = sets,
                )
            }
        }
    }
}

private fun cyclePositionToDay(index: Int) = index + 1
