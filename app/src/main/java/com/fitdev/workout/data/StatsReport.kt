package com.fitdev.workout.data

/**
 * Запросы статистики для графиков (факт и прогноз) и выгрузка всей статистики
 * (JSON/CSV). Состояние только читается из репозитория; репозиторий делегирует
 * сюда свои публичные методы.
 */
internal class StatsReport(private val repo: TrackerRepository) {

    /**
     * Дни с записями за последние [days] дней программы: сюда попадают и дни
     * отдыха с внеплановой тренировкой. Дни без записей в график не идут,
     * чтобы он не проваливался в нули.
     */
    fun statsFor(days: Int): List<DayStat> {
        val end = repo.currentDayNumber
        val from = maxOf(1, end - days + 1)
        val today = java.time.LocalDate.now()
        val result = mutableListOf<DayStat>()
        var n = end
        while (n >= from) {
            val values = repo.repsForDay(n)
            if (values.isNotEmpty()) {
                result += DayStat(
                    date = today.minusDays((end - n).toLong()),
                    dayNumber = n,
                    values = values
                )
            }
            n--
        }
        return result.reversed()
    }

    /**
     * План программы на ближайшие календарные дни: дата — плановые повторения
     * по ключу упражнения. Текущий день программы соответствует сегодня, каждый
     * следующий календарный день — следующий день программы со своим объёмом
     * подходов; дни отдыха в карту не попадают.
     */
    fun plannedForecast(from: java.time.LocalDate, count: Int): Map<java.time.LocalDate, Map<String, Int>> {
        val today = java.time.LocalDate.now()
        val out = LinkedHashMap<java.time.LocalDate, Map<String, Int>>()
        for (i in 0 until count) {
            val date = from.plusDays(i.toLong())
            val dayNumber = repo.currentDayNumber +
                java.time.temporal.ChronoUnit.DAYS.between(today, date).toInt()
            if (dayNumber < 1 || dayNumber > repo.days.size) continue
            val day = repo.dayFor(dayNumber)
            if (day is ProgramDay.Workout) {
                out[date] = mapOf(day.exercise.key to day.totalReps)
            }
        }
        return out
    }

    /**
     * Выгрузка всей статистики одним JSON: профиль, максимумы, история веса
     * и записи по дням за всю текущую программу. Даты в ISO-формате.
     */
    fun exportJson(): String {
        val root = org.json.JSONObject()
        root.put("exportedAt", java.time.LocalDate.now().toString())

        val profile = org.json.JSONObject()
        profile.put("heightCm", repo.heightCm)
        profile.put("weightKg", repo.weightKg)
        profile.put("gender", repo.gender.name)
        profile.put("level", repo.level())
        profile.put("power", repo.power)
        profile.put("streakDays", repo.streakDays)
        root.put("profile", profile)

        root.put("exerciseTitles", org.json.JSONObject(repo.exercises().associate { it.key to it.title }))
        root.put("maxes", org.json.JSONObject(repo.maxes()))

        val weightArr = org.json.JSONArray()
        repo.weightHistory().forEach { (epochMillis, kg) ->
            weightArr.put(
                org.json.JSONObject()
                    .put("date", epochDate(epochMillis))
                    .put("kg", kg)
            )
        }
        root.put("weightHistory", weightArr)

        val daysArr = org.json.JSONArray()
        statsFor(repo.currentDayNumber).forEach { day ->
            daysArr.put(
                org.json.JSONObject()
                    .put("date", day.date.toString())
                    .put("dayNumber", day.dayNumber)
                    .put("exercises", org.json.JSONObject(day.values))
            )
        }
        root.put("days", daysArr)
        return root.toString(2)
    }

    /**
     * Выгрузка всей статистики в CSV: секции «profile», «maxes», «weight_history», «days»,
     * разделённые пустой строкой. Значения с запятыми или кавычками заключаются в кавычки.
     */
    fun exportCsv(): String {
        val sb = StringBuilder()
        fun row(vararg cells: String) {
            sb.appendLine(cells.joinToString(",") { csvCell(it) })
        }

        row("profile")
        row("height_cm", "weight_kg", "gender", "level", "power", "streak_days")
        row("${repo.heightCm}", "${repo.weightKg}", repo.gender.name, "${repo.level()}", "${repo.power}", "${repo.streakDays}")
        sb.appendLine()

        val exDefs = repo.exercises()
        row("maxes")
        row("exercise", "title", "max_reps")
        exDefs.forEach { row(it.key, it.title, "${repo.maxes()[it.key] ?: 0}") }
        sb.appendLine()

        row("weight_history")
        row("date", "kg")
        repo.weightHistory().forEach { (epochMillis, kg) ->
            row(epochDate(epochMillis), "$kg")
        }
        sb.appendLine()

        row("days")
        row("date", "day_number", *exDefs.map { it.key }.toTypedArray())
        statsFor(repo.currentDayNumber).forEach { day ->
            row(
                day.date.toString(),
                "${day.dayNumber}",
                *exDefs.map { "${day.values[it.key] ?: 0}" }.toTypedArray()
            )
        }
        return sb.toString()
    }

    /**
     * История веса хранит момент времени в миллисекундах (System.currentTimeMillis());
     * LocalDate.ofEpochDay ждёт дни и на миллисекундах упал бы с DateTimeException.
     * Мусорное значение не роняет выгрузку — возвращается пометка «неизвестно».
     */
    private fun epochDate(epochMillis: Long): String = runCatching {
        java.time.Instant.ofEpochMilli(epochMillis)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
            .toString()
    }.getOrDefault("неизвестно")

    private fun csvCell(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' })
            "\"" + value.replace("\"", "\"\"") + "\""
        else value
}