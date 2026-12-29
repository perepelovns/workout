package com.fitdev.workout.data

import android.content.Context

/**
 * Рекорды (максимумы повторений) по упражнениям: ключ maxes хранит
 * карту ключ упражнения → максимум. Владеет кэшем разобранного JSON.
 */
internal class MaxesStore(context: Context) {

    private val prefs = context.getSharedPreferences(TrackerKeys.PREFS_NAME, Context.MODE_PRIVATE)

    /** Кэш разобранного JSON; инвалидируется каждой точкой записи. */
    private var cache: Map<String, Int>? = null

    /** Максимумы по всем упражнениям: ключ — значение. */
    fun all(): Map<String, Int> = cache ?: parse().also { cache = it }

    fun get(exerciseKey: String): Int = all()[exerciseKey] ?: 0

    /** Записать максимум одного упражнения, сохранив остальные записи. */
    fun set(key: String, value: Int) {
        val obj = org.json.JSONObject(prefs.getString(TrackerKeys.KEY_MAXES, "{}") ?: "{}")
        obj.put(key, value)
        prefs.edit().putString(TrackerKeys.KEY_MAXES, obj.toString()).apply()
        cache = null
    }

    /** Полная замена максимумов — применяется при импорте программы. */
    fun replace(map: Map<String, Int>) {
        val obj = org.json.JSONObject()
        map.forEach { (key, value) -> obj.put(key, value) }
        prefs.edit().putString(TrackerKeys.KEY_MAXES, obj.toString()).apply()
        cache = null
    }

    /** Удалить максимумы упражнений, отсутствующих в [keptKeys]. */
    fun prune(keptKeys: Set<String>) {
        val json = prefs.getString(TrackerKeys.KEY_MAXES, null) ?: return
        val obj = try {
            org.json.JSONObject(json)
        } catch (e: Exception) {
            return
        }
        val names = obj.names() ?: org.json.JSONArray()
        val stale = (0 until names.length())
            .map { i -> names.getString(i) }
            .filter { it !in keptKeys }
        if (stale.isEmpty()) return
        stale.forEach { obj.remove(it) }
        prefs.edit().putString(TrackerKeys.KEY_MAXES, obj.toString()).apply()
        cache = null
    }

    /** Сбросить кэш после внешнего удаления ключей общим редактором. */
    fun invalidate() {
        cache = null
    }

    private fun parse(): Map<String, Int> {
        val json = prefs.getString(TrackerKeys.KEY_MAXES, null)
        if (json != null) {
            return try {
                val obj = org.json.JSONObject(json)
                val names = obj.names() ?: org.json.JSONArray()
                (0 until names.length()).associate { i ->
                    val key = names.getString(i)
                    key to obj.getInt(key)
                }
            } catch (e: Exception) {
                emptyMap()
            }
        }
        // Миграция старых отдельных ключей рекордов (если были)
        val migrated = mutableMapOf<String, Int>()
        prefs.getInt(TrackerKeys.KEY_MAX_PUSH, 0).let { if (it > 0) migrated[TrackerKeys.KEY_PUSH_UPS] = it }
        prefs.getInt(TrackerKeys.KEY_MAX_PULL, 0).let { if (it > 0) migrated[TrackerKeys.KEY_PULL_UPS] = it }
        return migrated
    }
}