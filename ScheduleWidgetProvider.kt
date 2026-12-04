package com.liquidschedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Calendar
import java.util.Locale

class ScheduleWidgetProvider : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        scheduleRefresh(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.cancel(refreshPendingIntent(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> scheduleRefresh(context)
            ACTION_REFRESH -> updateAll(context)
        }
    }

    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { updateWidget(context, manager, it) }
        scheduleRefresh(context)
    }

    private fun scheduleRefresh(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Повторяющийся неточный alarm: Android может объединять обновления ради экономии батареи.
        alarm.setRepeating(
            AlarmManager.RTC,
            System.currentTimeMillis() + 60_000L,
            60_000L,
            refreshPendingIntent(context)
        )
    }

    private fun refreshPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ScheduleWidgetProvider::class.java).apply {
            action = ACTION_REFRESH
        }
        return PendingIntent.getBroadcast(
            context, 4102, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java))
        ids.forEach { updateWidget(context, manager, it) }
    }

    private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_schedule)
        val now = LocalDateTime.now()
        val timeText = now.format(DateTimeFormatter.ofPattern("HH:mm", Locale("ru")))
        val dayText = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("ru")))
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("ru")) else it.toString() }

        views.setTextViewText(R.id.widget_time, timeText)
        views.setTextViewText(R.id.widget_day, dayText)

        val state = calculateState(now)
        views.setTextViewText(R.id.widget_state, state.stateLabel)
        views.setTextViewText(R.id.widget_lesson, state.lessonLabel)
        views.setTextViewText(R.id.widget_countdown, state.countdownLabel)
        views.setProgressBar(R.id.widget_lesson_progress, 100, state.lessonProgress, false)
        views.setProgressBar(R.id.widget_day_progress, 100, state.dayProgress, false)

        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        if (launch != null) {
            val click = PendingIntent.getActivity(
                context, 4103, launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, click)
        }

        manager.updateAppWidget(widgetId, views)
    }

    private data class WidgetState(
        val stateLabel: String,
        val lessonLabel: String,
        val countdownLabel: String,
        val lessonProgress: Int,
        val dayProgress: Int
    )

    private fun calculateState(now: LocalDateTime): WidgetState {
        val day = now.dayOfWeek.value // Monday=1 ... Sunday=7
        if (day !in 1..5) {
            return WidgetState("СЕГОДНЯ ВЫХОДНОЙ", "Отдыхай ☁️", "Учебных занятий сегодня нет", 0, 0)
        }

        val start = if (day == 4) LocalTime.of(12, 10) else LocalTime.of(13, 5)
        val lessonCount = 6 // Временное значение до появления редактора расписания.
        val lessonDuration = 40L
        val breakDuration = 10L

        val starts = (0 until lessonCount).map { index ->
            start.plusMinutes(index * (lessonDuration + breakDuration))
        }
        val ends = starts.map { it.plusMinutes(lessonDuration) }

        val firstDateTime = LocalDateTime.of(now.toLocalDate(), starts.first())
        val lastDateTime = LocalDateTime.of(now.toLocalDate(), ends.last())
        val dayTotal = ChronoUnit.SECONDS.between(firstDateTime, lastDateTime).coerceAtLeast(1)
        val dayElapsed = ChronoUnit.SECONDS.between(firstDateTime, now).coerceIn(0, dayTotal)
        val dayProgress = ((dayElapsed * 100) / dayTotal).toInt()

        if (now.toLocalTime().isBefore(start)) {
            val minutes = ChronoUnit.MINUTES.between(now, firstDateTime).coerceAtLeast(0)
            return WidgetState(
                "ДО НАЧАЛА ЗАНЯТИЙ",
                "Первый урок",
                "Начало через $minutes мин · ${start.format(DateTimeFormatter.ofPattern("HH:mm"))}",
                0,
                0
            )
        }

        for (i in starts.indices) {
            val lessonStart = LocalDateTime.of(now.toLocalDate(), starts[i])
            val lessonEnd = LocalDateTime.of(now.toLocalDate(), ends[i])

            if (!now.isBefore(lessonStart) && now.isBefore(lessonEnd)) {
                val total = ChronoUnit.SECONDS.between(lessonStart, lessonEnd).coerceAtLeast(1)
                val elapsed = ChronoUnit.SECONDS.between(lessonStart, now).coerceIn(0, total)
                val progress = ((elapsed * 100) / total).toInt()
                val remaining = ChronoUnit.MINUTES.between(now, lessonEnd).coerceAtLeast(0)
                val nextBell = ends[i].format(DateTimeFormatter.ofPattern("HH:mm"))
                return WidgetState(
                    "ИДЁТ УРОК ${i + 1}",
                    "Урок ${i + 1}",
                    "До звонка $remaining мин · $nextBell",
                    progress,
                    dayProgress
                )
            }

            if (i < starts.lastIndex) {
                val nextStart = LocalDateTime.of(now.toLocalDate(), starts[i + 1])
                if (!now.isBefore(lessonEnd) && now.isBefore(nextStart)) {
                    val remaining = ChronoUnit.MINUTES.between(now, nextStart).coerceAtLeast(0)
                    return WidgetState(
                        "ПЕРЕМЕНА",
                        "Следующий: урок ${i + 2}",
                        "До начала $remaining мин · ${starts[i + 1].format(DateTimeFormatter.ofPattern("HH:mm"))}",
                        0,
                        dayProgress
                    )
                }
            }
        }

        if (!now.isBefore(lastDateTime)) {
            return WidgetState("ЗАНЯТИЯ ЗАВЕРШЕНЫ", "На сегодня всё!", "Уроков больше нет", 100, 100)
        }

        return WidgetState("РАСПИСАНИЕ", "Следующий урок", "Ожидание", 0, dayProgress)
    }

    companion object {
        private const val ACTION_REFRESH = "com.liquidschedule.ACTION_REFRESH"
    }
}
