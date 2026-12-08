package com.liquidschedule.data

import android.content.Context
import com.liquidschedule.domain.DaySchedule
import com.liquidschedule.domain.ExtraClass
import com.liquidschedule.domain.Holiday
import com.liquidschedule.domain.Lesson
import com.liquidschedule.domain.RoutineItem
import com.liquidschedule.domain.Schedule
import com.liquidschedule.domain.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
class ScheduleRepositoryTest {
    @Test fun scheduleAndPreferencesSurviveRepositoryRecreation() {
        val context: Context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("liquid_schedule", Context.MODE_PRIVATE).edit().clear().commit()
        val first = ScheduleRepository(context)
        val edited = first.load().days.toMutableMap()
        edited[DayOfWeek.MONDAY] = DaySchedule(listOf(Lesson("Алгебра", LocalTime.of(9, 15), 45, 7, "204")))
        first.save(Schedule(edited))
        first.setNotificationsEnabled(true)
        first.setTheme(WidgetTheme.AURORA)
        first.setAnimationsEnabled(false)

        val restored = ScheduleRepository(context)
        assertEquals("Алгебра", restored.load()[DayOfWeek.MONDAY].lessons.single().subject)
        assertEquals(LocalTime.of(9, 15), restored.load()[DayOfWeek.MONDAY].lessons.single().start)
        assertEquals(WidgetTheme.AURORA, restored.theme())
        assertTrue(restored.notificationsEnabled())
        assertTrue(!restored.animationsEnabled())

        val defaults = restored.restoreDefaults()
        assertEquals(7, defaults[DayOfWeek.MONDAY].lessons.size)
        assertEquals("Физ-ра", defaults[DayOfWeek.MONDAY].lessons.first().subject)
        assertEquals("4", defaults[DayOfWeek.MONDAY].lessons.first().room)
        assertEquals(6, defaults[DayOfWeek.TUESDAY].lessons.size)
        assertEquals("Труд", defaults[DayOfWeek.TUESDAY].lessons.first().subject)
        assertEquals("2", defaults[DayOfWeek.TUESDAY].lessons.first().room)
        assertEquals(7, defaults[DayOfWeek.WEDNESDAY].lessons.size)
        assertEquals("БЗ (большой зал)", defaults[DayOfWeek.WEDNESDAY].lessons.first().room)
        assertEquals(8, defaults[DayOfWeek.THURSDAY].lessons.size)
        assertEquals(LocalTime.of(12, 10), defaults[DayOfWeek.THURSDAY].lessons.first().start)
        assertEquals("ПМ", defaults[DayOfWeek.THURSDAY].lessons.last().subject)
        assertEquals(6, defaults[DayOfWeek.FRIDAY].lessons.size)
        assertEquals(8, Schedule.defaults()[DayOfWeek.THURSDAY].lessons.size)
        assertEquals("40/38", defaults[DayOfWeek.FRIDAY].lessons[2].room)
        assertTrue(ScheduleRepository(context).load()[DayOfWeek.SATURDAY].lessons.isEmpty())

        val date = LocalDate.of(2025, 1, 11)
        restored.addExtraClass(ExtraClass(date = date, lesson = Lesson("Робототехника", LocalTime.of(10, 30), 90, 0, "Lab")))
        assertEquals("Робототехника", restored.scheduleFor(date).lessons.single().subject)
        assertTrue(restored.scheduleFor(date.plusDays(1)).lessons.isEmpty())
        restored.setHoliday(Holiday(date = LocalDate.of(2025, 6, 1)))
        assertEquals(LocalDate.of(2025, 6, 1), ScheduleRepository(context).holiday()?.date)
        restored.saveRoutineItems(listOf(RoutineItem(title = "Обед", time = LocalTime.of(13, 0), isMeal = true)))
        assertTrue(ScheduleRepository(context).mealNotificationsEnabled())
        restored.setLockCardEnabled(true)
        assertTrue(ScheduleRepository(context).lockCardEnabled())
    }

    @Test fun untouchedGeneratedScheduleMigratesToNewTimetable() {
        val context: Context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("liquid_schedule", Context.MODE_PRIVATE).edit().clear().commit()
        val oldDays = DayOfWeek.values().associateWith { day ->
            if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) DaySchedule()
            else {
                val start = if (day == DayOfWeek.THURSDAY) LocalTime.of(12, 10) else LocalTime.of(13, 5)
                DaySchedule((1..6).map { number -> Lesson("Урок $number", start.plusMinutes((number - 1) * 50L), 40, 10) })
            }
        }
        val repository = ScheduleRepository(context)
        repository.save(Schedule(oldDays))

        val migrated = repository.load()
        assertEquals("Физ-ра", migrated[DayOfWeek.MONDAY].lessons.first().subject)
        assertEquals(7, migrated[DayOfWeek.MONDAY].lessons.size)
        assertEquals(8, migrated[DayOfWeek.THURSDAY].lessons.size)
    }
}
