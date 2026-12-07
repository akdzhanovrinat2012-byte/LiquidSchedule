package com.liquidschedule.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/** Lesson contains an explicit start; the editor shifts following lessons when duration or break changes. */
data class Lesson(
    val subject: String,
    val start: LocalTime,
    val durationMinutes: Int = 40,
    val breakMinutes: Int = 10,
    val room: String = ""
)

data class DaySchedule(val lessons: List<Lesson> = emptyList())
data class Schedule(val days: Map<DayOfWeek, DaySchedule>) {
    operator fun get(day: DayOfWeek): DaySchedule = days[day] ?: DaySchedule()

    companion object {
        /** Bundled school timetable fallback, kept in step with assets/default_schedule.json. */
        fun defaults(): Schedule {
            fun day(start: String, vararg entries: Pair<String, String>): DaySchedule {
                var time = LocalTime.parse(start)
                return DaySchedule(entries.map { (subject, room) ->
                    Lesson(subject, time, durationMinutes = 40, breakMinutes = 10, room = room)
                        .also { time = time.plusMinutes(50) }
                })
            }
            return Schedule(mapOf(
                DayOfWeek.MONDAY to day("13:05", "Физ-ра" to "4", "Статист." to "25", "Географ." to "24", "Рус.яз" to "31", "История" to "29", "РОВ" to "29", "ИЗО" to "23"),
                DayOfWeek.TUESDAY to day("13:05", "Труд" to "2", "Труд" to "2", "Геометр" to "25", "Литер." to "30", "Музыка" to "37", "Англ.яз" to "40/39"),
                DayOfWeek.WEDNESDAY to day("13:05", "Физ-ра" to "БЗ (большой зал)", "Биолог." to "26", "Рус.яз" to "31", "Алгебра" to "25", "Алгебра" to "25", "Рус.яз" to "31", "История" to "29"),
                DayOfWeek.THURSDAY to day("12:10", "Физика" to "36", "Биолог." to "16", "Геометр." to "25", "Физ-ра" to "БЗ (большой зал)", "Англ.яз" to "40/39", "Рус.яз" to "30", "Литер." to "30", "ПМ" to ""),
                DayOfWeek.FRIDAY to day("13:05", "Информ." to "34", "Алгебра" to "25", "Англ.яз" to "40/38", "История" to "29", "Физика" to "36", "Географ." to "24"),
                DayOfWeek.SATURDAY to DaySchedule(),
                DayOfWeek.SUNDAY to DaySchedule()
            ))
        }
    }
}

data class ExtraClass(
    val id: String = UUID.randomUUID().toString(),
    val date: LocalDate,
    val lesson: Lesson
)

data class Holiday(val name: String = "Каникулы", val date: LocalDate)

data class RoutineItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val time: LocalTime,
    val isMeal: Boolean,
    val reminderEnabled: Boolean = true
)

enum class WidgetTheme { LIQUID_GLASS, MIDNIGHT, NEON, AURORA, ROSE_QUARTZ, ARCTIC }
