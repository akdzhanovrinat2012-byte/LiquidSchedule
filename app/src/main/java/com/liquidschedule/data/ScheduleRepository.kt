package com.liquidschedule.data

import android.content.Context
import com.liquidschedule.domain.DaySchedule
import com.liquidschedule.domain.ExtraClass
import com.liquidschedule.domain.Holiday
import com.liquidschedule.domain.Lesson
import com.liquidschedule.domain.RoutineItem
import com.liquidschedule.domain.Schedule
import com.liquidschedule.domain.WidgetTheme
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Device-local schedule, agenda, holiday and routine storage. */
class ScheduleRepository(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("liquid_schedule", Context.MODE_PRIVATE)

    @Synchronized fun load(): Schedule {
        val version = prefs.getInt(KEY_DEFAULT_SCHEDULE_VERSION, 0)
        val raw = prefs.getString(KEY_SCHEDULE, null) ?: return seedAndStoreDefaults()
        val stored = runCatching { parseSchedule(raw) }.getOrNull() ?: return seedAndStoreDefaults()

        // Replace only the untouched generic six-lesson timetable from the previous app version.
        // A customized local schedule is preserved during upgrade.
        if (version < 1 && stored == legacyGeneratedSchedule()) return seedAndStoreDefaults()
        if (version < 1) prefs.edit().putInt(KEY_DEFAULT_SCHEDULE_VERSION, 1).apply()
        return stored
    }

    private fun seedAndStoreDefaults(): Schedule {
        val defaults = loadBundledDefaults()
        save(defaults)
        prefs.edit().putInt(KEY_DEFAULT_SCHEDULE_VERSION, 1).apply()
        return defaults
    }

    fun scheduleFor(date: LocalDate): DaySchedule {
        val weekly = load()[date.dayOfWeek].lessons
        val specials = extraClasses().filter { it.date == date }.map { it.lesson }
        return DaySchedule((weekly + specials).sortedBy { it.start })
    }

    private fun loadBundledDefaults(): Schedule = runCatching {
        app.assets.open("default_schedule.json").bufferedReader().use { parseSchedule(it.readText()) }
    }.getOrElse { Schedule.defaults() }

    private fun parseSchedule(raw: String): Schedule {
        val root = JSONObject(raw)
        val days = DayOfWeek.values().associateWith { day ->
            val array = root.optJSONArray(day.name) ?: JSONArray()
            DaySchedule((0 until array.length()).mapNotNull { i -> parseLesson(array.optJSONObject(i)) }.sortedBy { it.start })
        }
        return Schedule(days)
    }

    private fun legacyGeneratedSchedule(): Schedule = Schedule(DayOfWeek.values().associateWith { day ->
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) DaySchedule()
        else {
            val start = if (day == DayOfWeek.THURSDAY) LocalTime.of(12, 10) else LocalTime.of(13, 5)
            DaySchedule((1..6).map { number ->
                Lesson("Урок $number", start.plusMinutes((number - 1) * 50L), 40, 10)
            })
        }
    })

    private fun parseLesson(item: JSONObject?): Lesson? = runCatching {
        val value = requireNotNull(item)
        Lesson(value.optString("subject", "Урок"), LocalTime.parse(value.getString("start")),
            value.optInt("duration", 40).coerceIn(1, 240), value.optInt("break", 10).coerceIn(0, 180), value.optString("room", ""))
    }.getOrNull()

    private fun lessonJson(lesson: Lesson) = JSONObject()
        .put("subject", lesson.subject).put("start", lesson.start.toString())
        .put("duration", lesson.durationMinutes.coerceIn(1, 240))
        .put("break", lesson.breakMinutes.coerceIn(0, 180)).put("room", lesson.room)

    @Synchronized fun save(schedule: Schedule) {
        val root = JSONObject()
        schedule.days.forEach { (day, daySchedule) ->
            val items = JSONArray()
            daySchedule.lessons.forEach { items.put(lessonJson(it)) }
            root.put(day.name, items)
        }
        prefs.edit().putString(KEY_SCHEDULE, root.toString()).apply()
    }

    fun extraClasses(): List<ExtraClass> = runCatching {
        val array = JSONArray(prefs.getString(KEY_EXTRAS, "[]"))
        (0 until array.length()).mapNotNull { i -> runCatching {
            val item = array.getJSONObject(i)
            ExtraClass(item.optString("id"), LocalDate.parse(item.getString("date")), requireNotNull(parseLesson(item.optJSONObject("lesson"))))
        }.getOrNull() }.sortedWith(compareBy<ExtraClass> { it.date }.thenBy { it.lesson.start })
    }.getOrDefault(emptyList())

    @Synchronized fun addExtraClass(extra: ExtraClass) = saveExtraClasses(extraClasses().filterNot { it.id == extra.id } + extra)
    @Synchronized fun removeExtraClass(id: String) = saveExtraClasses(extraClasses().filterNot { it.id == id })

    private fun saveExtraClasses(items: List<ExtraClass>) {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("id", it.id).put("date", it.date.toString()).put("lesson", lessonJson(it.lesson))) }
        prefs.edit().putString(KEY_EXTRAS, array.toString()).apply()
    }

    fun holiday(): Holiday? {
        val raw = prefs.getString(KEY_HOLIDAY, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            Holiday(json.optString("name", "Каникулы"), LocalDate.parse(json.getString("date")))
        }.getOrNull()
    }

    fun setHoliday(holiday: Holiday?) {
        val edit = prefs.edit()
        if (holiday == null) edit.remove(KEY_HOLIDAY)
        else edit.putString(KEY_HOLIDAY, JSONObject().put("name", holiday.name).put("date", holiday.date.toString()).toString())
        edit.apply()
    }

    fun routineItems(): List<RoutineItem> = runCatching {
        val array = JSONArray(prefs.getString(KEY_ROUTINE, "[]"))
        (0 until array.length()).mapNotNull { i -> runCatching {
            val item = array.getJSONObject(i)
            RoutineItem(item.optString("id"), item.getString("title"), LocalTime.parse(item.getString("time")),
                item.optBoolean("meal", false), item.optBoolean("remind", true))
        }.getOrNull() }.sortedBy { it.time }
    }.getOrDefault(emptyList())

    fun saveRoutineItems(items: List<RoutineItem>) {
        val array = JSONArray()
        items.forEach { array.put(JSONObject().put("id", it.id).put("title", it.title).put("time", it.time.toString())
            .put("meal", it.isMeal).put("remind", it.reminderEnabled)) }
        prefs.edit().putString(KEY_ROUTINE, array.toString()).apply()
    }

    fun theme(): WidgetTheme = runCatching { WidgetTheme.valueOf(prefs.getString(KEY_THEME, WidgetTheme.LIQUID_GLASS.name)!!) }.getOrDefault(WidgetTheme.LIQUID_GLASS)
    fun setTheme(theme: WidgetTheme) { prefs.edit().putString(KEY_THEME, theme.name).apply() }
    fun notificationsEnabled(): Boolean = prefs.getBoolean(KEY_NOTIFICATIONS, false)
    fun setNotificationsEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_NOTIFICATIONS, enabled).apply() }
    fun lockCardEnabled(): Boolean = prefs.getBoolean(KEY_LOCK_CARD, false)
    fun setLockCardEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_LOCK_CARD, enabled).apply() }
    fun animationsEnabled(): Boolean = prefs.getBoolean(KEY_ANIMATIONS, true)
    fun setAnimationsEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_ANIMATIONS, enabled).apply() }
    fun mealNotificationsEnabled(): Boolean = routineItems().any { it.isMeal && it.reminderEnabled }

    fun restoreDefaults(): Schedule = loadBundledDefaults().also {
        save(it)
        prefs.edit().putInt(KEY_DEFAULT_SCHEDULE_VERSION, 1).apply()
    }

    companion object {
        private const val KEY_SCHEDULE = "schedule_v2"
        private const val KEY_DEFAULT_SCHEDULE_VERSION = "default_schedule_version"
        private const val KEY_EXTRAS = "extra_classes_v1"
        private const val KEY_HOLIDAY = "holiday_v1"
        private const val KEY_ROUTINE = "routine_v1"
        private const val KEY_THEME = "widget_theme"
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_LOCK_CARD = "lock_card_enabled"
        private const val KEY_ANIMATIONS = "ui_animations_enabled"
    }
}
