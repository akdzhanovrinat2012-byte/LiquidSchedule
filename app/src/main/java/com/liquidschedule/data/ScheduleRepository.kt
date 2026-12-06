package com.liquidschedule.data

import android.content.Context
import com.liquidschedule.domain.DaySchedule
import com.liquidschedule.domain.Lesson
import com.liquidschedule.domain.Schedule
import com.liquidschedule.domain.WidgetTheme
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalTime

/** Small local, versioned JSON store; malformed saved values safely fall back to bundled schedule data. */
class ScheduleRepository(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("liquid_schedule", Context.MODE_PRIVATE)

    @Synchronized fun load(): Schedule {
        return runCatching {
            val raw = prefs.getString(KEY_SCHEDULE, null)
            if (raw == null) loadBundledDefaults().also(::save) else parseSchedule(raw)
        }.getOrElse { loadBundledDefaults().also(::save) }
    }

    private fun loadBundledDefaults(): Schedule = runCatching {
        app.assets.open("default_schedule.json").bufferedReader().use { parseSchedule(it.readText()) }
    }.getOrElse { Schedule.defaults() }

    private fun parseSchedule(raw: String): Schedule {
        val root = JSONObject(raw)
        val days = DayOfWeek.values().associateWith { day ->
            val array = root.optJSONArray(day.name) ?: JSONArray()
            DaySchedule((0 until array.length()).mapNotNull { i ->
                runCatching {
                    val item = array.getJSONObject(i)
                    Lesson(
                        item.optString("subject", "Урок ${i + 1}"),
                        LocalTime.parse(item.getString("start")),
                        item.optInt("duration", 40).coerceIn(1, 240),
                        item.optInt("break", 10).coerceIn(0, 180),
                        item.optString("room", "")
                    )
                }.getOrNull()
            }.sortedBy { it.start })
        }
        return Schedule(days)
    }

    @Synchronized fun save(schedule: Schedule) {
        val root = JSONObject()
        schedule.days.forEach { (day, daySchedule) ->
            val items = JSONArray()
            daySchedule.lessons.forEach { lesson ->
                items.put(JSONObject().put("subject", lesson.subject).put("start", lesson.start.toString())
                    .put("duration", lesson.durationMinutes.coerceIn(1, 240))
                    .put("break", lesson.breakMinutes.coerceIn(0, 180)).put("room", lesson.room))
            }
            root.put(day.name, items)
        }
        prefs.edit().putString(KEY_SCHEDULE, root.toString()).apply()
    }

    fun theme(): WidgetTheme = runCatching { WidgetTheme.valueOf(prefs.getString(KEY_THEME, WidgetTheme.LIQUID_GLASS.name)!!) }.getOrDefault(WidgetTheme.LIQUID_GLASS)
    fun setTheme(theme: WidgetTheme) { prefs.edit().putString(KEY_THEME, theme.name).apply() }
    fun notificationsEnabled(): Boolean = prefs.getBoolean(KEY_NOTIFICATIONS, false)
    fun setNotificationsEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_NOTIFICATIONS, enabled).apply() }

    fun restoreDefaults(): Schedule = loadBundledDefaults().also(::save)

    companion object {
        private const val KEY_SCHEDULE = "schedule_v2"
        private const val KEY_THEME = "widget_theme"
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
    }
}
