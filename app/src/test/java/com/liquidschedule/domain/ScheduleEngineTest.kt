package com.liquidschedule.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleEngineTest {
    private val plan = DaySchedule(listOf(
        Lesson("Математика", LocalTime.of(13, 5), 40, 10, "12"),
        Lesson("Физика", LocalTime.of(13, 55), 40, 10)
    ))

    private fun monday(hour: Int, minute: Int, zone: String = "Europe/Helsinki") =
        ZonedDateTime.of(2025, 1, 6, hour, minute, 0, 0, ZoneId.of(zone))

    @Test fun beforeFirstLessonAndStartBoundary() {
        val before = ScheduleEngine.calculate(monday(13, 4), plan)
        assertEquals(ScheduleEngine.Phase.BEFORE, before.phase)
        assertEquals(java.time.LocalDateTime.of(2025, 1, 6, 13, 5), before.countdownAt)
        val state = ScheduleEngine.calculate(monday(13, 5), plan)
        assertEquals(ScheduleEngine.Phase.LESSON, state.phase)
        assertEquals(java.time.LocalDateTime.of(2025, 1, 6, 13, 45), state.countdownAt)
        assertEquals(0, state.lessonProgress)
    }

    @Test fun lessonProgressAndEndBoundary() {
        val halfway = ScheduleEngine.calculate(monday(13, 25), plan)
        assertEquals(50, halfway.lessonProgress)
        val breakState = ScheduleEngine.calculate(monday(13, 45), plan)
        assertEquals(ScheduleEngine.Phase.BREAK, breakState.phase)
        assertEquals("Следующий: Физика", breakState.lesson)
        assertEquals(java.time.LocalDateTime.of(2025, 1, 6, 13, 55), breakState.countdownAt)
    }

    @Test fun lessonAndSchoolDayFinishCorrectly() {
        assertEquals(ScheduleEngine.Phase.LESSON, ScheduleEngine.calculate(monday(13, 55), plan).phase)
        val finished = ScheduleEngine.calculate(monday(14, 35), plan)
        assertEquals(ScheduleEngine.Phase.FINISHED, finished.phase)
        assertEquals(100, finished.dayProgress)
    }

    @Test fun emptyWeekdayAndWeekendProgressAreDefined() {
        val empty = ScheduleEngine.calculate(monday(11, 0), DaySchedule())
        assertEquals(ScheduleEngine.Phase.EMPTY, empty.phase)
        val saturday = ZonedDateTime.of(2025, 1, 11, 12, 0, 0, 0, ZoneId.of("Europe/Helsinki"))
        val weekend = ScheduleEngine.calculate(saturday, DaySchedule())
        assertEquals(ScheduleEngine.Phase.WEEKEND, weekend.phase)
        assertEquals(50, weekend.dayProgress)
        val specialWeekend = ScheduleEngine.calculate(saturday.withHour(12).withMinute(30),
            DaySchedule(listOf(Lesson("Дополнительное занятие", LocalTime.NOON, 60))))
        assertEquals(ScheduleEngine.Phase.LESSON, specialWeekend.phase)
    }

    @Test fun localDateAndTimezoneDriveDayAndProgress() {
        val instant = java.time.Instant.parse("2025-01-06T11:05:00Z")
        val helsinki = instant.atZone(ZoneId.of("Europe/Helsinki"))
        val state = ScheduleEngine.calculate(helsinki, plan)
        assertEquals(DayOfWeek.MONDAY, helsinki.dayOfWeek)
        assertEquals(ScheduleEngine.Phase.LESSON, state.phase)

        val acrossMidnight = java.time.Instant.parse("2025-01-05T22:30:00Z").atZone(ZoneId.of("Europe/Helsinki"))
        assertEquals(java.time.LocalDate.of(2025, 1, 6), acrossMidnight.toLocalDate())
        assertEquals(ScheduleEngine.Phase.BEFORE, ScheduleEngine.calculate(acrossMidnight, plan).phase)
        assertTrue(state.dayProgress in 0..100)
    }
}
