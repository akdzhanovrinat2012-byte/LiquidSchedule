package com.liquidschedule.domain

import java.time.Duration
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure schedule state calculation. Input carries a zone; date/time transitions therefore use the active zone. */
object ScheduleEngine {
    enum class Phase { WEEKEND, EMPTY, BEFORE, LESSON, BREAK, FINISHED }

    data class State(
        val phase: Phase,
        val status: String,
        val lesson: String,
        val countdown: String,
        val lessonProgress: Int,
        val dayProgress: Int,
        val currentIndex: Int? = null,
        val countdownAt: LocalDateTime? = null
    )

    private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale("ru"))

    fun calculate(now: ZonedDateTime, plan: DaySchedule): State {
        val lessons = plan.lessons
            .filter { it.durationMinutes > 0 }
            .sortedBy { it.start }
        if (now.dayOfWeek.value > 5 && lessons.isEmpty()) {
            val seconds = now.toLocalTime().toSecondOfDay()
            return State(Phase.WEEKEND, "СЕГОДНЯ ВЫХОДНОЙ", "Отдыхай ☁️", "Учебных занятий сегодня нет", 0, seconds * 100 / 86_400)
        }
        if (lessons.isEmpty()) return State(Phase.EMPTY, "НЕТ ЗАНЯТИЙ", "Свободный день", "В расписании нет уроков", 0, 0)

        val date = now.toLocalDate()
        fun at(time: java.time.LocalTime) = LocalDateTime.of(date, time)
        val first = at(lessons.first().start)
        val finalEnd = at(lessons.last().start.plusMinutes(lessons.last().durationMinutes.toLong()))
        val totalSeconds = Duration.between(first, finalEnd).seconds.coerceAtLeast(1)
        val dayProgress = (Duration.between(first, now.toLocalDateTime()).seconds.coerceIn(0, totalSeconds) * 100 / totalSeconds).toInt()

        if (now.toLocalDateTime().isBefore(first)) {
            val minutes = Duration.between(now.toLocalDateTime(), first).toMinutes().coerceAtLeast(0)
            return State(Phase.BEFORE, "ДО НАЧАЛА ЗАНЯТИЙ", "Первый урок · ${lessons.first().subject}", "Начало через $minutes мин · ${clockFormat.format(first)}", 0, 0, countdownAt = first)
        }

        lessons.forEachIndexed { index, lesson ->
            val start = at(lesson.start)
            val end = start.plusMinutes(lesson.durationMinutes.toLong())
            val next = lessons.getOrNull(index + 1)?.let { at(it.start) }
            val current = now.toLocalDateTime()
            if (!current.isBefore(start) && current.isBefore(end)) {
                val elapsed = Duration.between(start, current).seconds.coerceIn(0, Duration.between(start, end).seconds.coerceAtLeast(1))
                val duration = Duration.between(start, end).seconds.coerceAtLeast(1)
                val remain = Duration.between(current, end).toMinutes().coerceAtLeast(0)
                val room = lesson.room.takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()
                return State(Phase.LESSON, "ИДЁТ УРОК ${index + 1}", "${lesson.subject}$room", "До звонка $remain мин · ${clockFormat.format(end)}", (elapsed * 100 / duration).toInt(), dayProgress, index, end)
            }
            if (next != null && !current.isBefore(end) && current.isBefore(next)) {
                val remain = Duration.between(current, next).toMinutes().coerceAtLeast(0)
                val nextLesson = lessons[index + 1]
                return State(Phase.BREAK, "ПЕРЕМЕНА", "Следующий: ${nextLesson.subject}", "До начала $remain мин · ${clockFormat.format(next)}", 0, dayProgress, index + 1, next)
            }
        }

        if (!now.toLocalDateTime().isBefore(finalEnd)) {
            return State(Phase.FINISHED, "ЗАНЯТИЯ ЗАВЕРШЕНЫ", "На сегодня всё!", "Уроков больше нет", 100, 100)
        }
        // Covers intentionally configured gaps and overlapping/irregular lesson schedules.
        val upcoming = lessons.firstOrNull { now.toLocalDateTime().isBefore(at(it.start)) }
        return if (upcoming != null) {
            val start = at(upcoming.start)
            val minutes = Duration.between(now.toLocalDateTime(), start).toMinutes().coerceAtLeast(0)
            State(Phase.BREAK, "ПЕРЕРЫВ", "Следующий: ${upcoming.subject}", "До начала $minutes мин · ${clockFormat.format(start)}", 0, dayProgress, countdownAt = start)
        } else State(Phase.FINISHED, "ЗАНЯТИЯ ЗАВЕРШЕНЫ", "На сегодня всё!", "Уроков больше нет", 100, 100)
    }
}
