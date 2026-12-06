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
    companion object { fun defaults(): Schedule = Schedule(DayOfWeek.values().associateWith { DaySchedule() }) }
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
