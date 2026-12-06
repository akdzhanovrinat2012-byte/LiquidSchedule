package com.liquidschedule.domain

import java.time.DayOfWeek
import java.time.LocalTime

/** A lesson owns the break immediately after it. Starts are explicit so unusual school days are supported. */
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
        /** Empty safe fallback; bundled timetable data lives in assets/default_schedule.json. */
        fun defaults(): Schedule = Schedule(DayOfWeek.values().associateWith { DaySchedule() })
    }
}

enum class WidgetTheme { LIQUID_GLASS, MIDNIGHT, NEON }
