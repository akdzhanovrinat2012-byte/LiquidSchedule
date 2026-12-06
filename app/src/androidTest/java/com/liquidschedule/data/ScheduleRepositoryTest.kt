package com.liquidschedule.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.liquidschedule.domain.Lesson
import com.liquidschedule.domain.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class ScheduleRepositoryTest {
    @Test fun scheduleAndPreferencesSurviveRepositoryRecreation() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        context.getSharedPreferences("liquid_schedule", 0).edit().clear().commit()
        val first = ScheduleRepository(context)
        val edited = first.load().days.toMutableMap()
        edited[DayOfWeek.MONDAY] = com.liquidschedule.domain.DaySchedule(
            listOf(Lesson("Алгебра", LocalTime.of(9, 15), 45, 7, "204"))
        )
        first.save(com.liquidschedule.domain.Schedule(edited))
        first.setTheme(WidgetTheme.NEON)
        first.setNotificationsEnabled(true)

        val restored = ScheduleRepository(context)
        assertEquals("Алгебра", restored.load()[DayOfWeek.MONDAY].lessons.single().subject)
        assertEquals(LocalTime.of(9, 15), restored.load()[DayOfWeek.MONDAY].lessons.single().start)
        assertEquals(WidgetTheme.NEON, restored.theme())
        assertTrue(restored.notificationsEnabled())

        val defaults = restored.restoreDefaults()
        assertEquals(6, defaults[DayOfWeek.THURSDAY].lessons.size)
        assertEquals(LocalTime.of(12, 10), defaults[DayOfWeek.THURSDAY].lessons.first().start)
        assertTrue(ScheduleRepository(context).load()[DayOfWeek.SATURDAY].lessons.isEmpty())
    }
}
