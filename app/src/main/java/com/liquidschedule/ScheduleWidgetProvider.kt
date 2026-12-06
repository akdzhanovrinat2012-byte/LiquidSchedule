package com.liquidschedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.liquidschedule.data.ScheduleRepository
import com.liquidschedule.domain.Schedule
import com.liquidschedule.domain.ScheduleEngine
import com.liquidschedule.domain.WidgetTheme
import com.liquidschedule.notifications.ReminderScheduler
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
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
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                updateAll(context)
                scheduleRefresh(context)
                ReminderScheduler.scheduleNext(context)
            }
            ACTION_REFRESH -> updateAll(context)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val repository = ScheduleRepository(context)
        val schedule = repository.load()
        val theme = repository.theme()
        val now = ZonedDateTime.now()
        appWidgetIds.forEach { updateWidget(context, manager, it, schedule, theme, now) }
        scheduleRefresh(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: android.os.Bundle) {
        super.onAppWidgetOptionsChanged(context, manager, appWidgetId, newOptions)
        val repository = ScheduleRepository(context)
        updateWidget(context, manager, appWidgetId, repository.load(), repository.theme(), ZonedDateTime.now())
    }

    private fun scheduleRefresh(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        if (manager.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java)).isEmpty()) return
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        // Inexact, non-wakeup repeating alarm: Android may batch it to reduce battery use.
        alarm.setInexactRepeating(AlarmManager.RTC, System.currentTimeMillis() + 60_000L, 60_000L, refreshPendingIntent(context))
    }

    private fun refreshPendingIntent(context: Context) = PendingIntent.getBroadcast(
        context, 4102, Intent(context, ScheduleWidgetProvider::class.java).setAction(ACTION_REFRESH),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, ScheduleWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val repository = ScheduleRepository(context)
        val schedule = repository.load()
        val theme = repository.theme()
        val now = ZonedDateTime.now()
        ids.forEach { updateWidget(context, manager, it, schedule, theme, now) }
    }

    private fun dp(context: Context, value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int, schedule: Schedule, theme: WidgetTheme, now: ZonedDateTime) {
        runCatching {
            val locale = Locale("ru")
            val state = ScheduleEngine.calculate(now, schedule[now.dayOfWeek])
            val views = RemoteViews(context.packageName, R.layout.widget_schedule)
            views.setTextViewText(R.id.widget_time, now.format(DateTimeFormatter.ofPattern("HH:mm", locale)))
            views.setTextViewText(R.id.widget_day, now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale))
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() })
            views.setTextViewText(R.id.widget_state, state.status)
            views.setTextViewText(R.id.widget_lesson, state.lesson)
            views.setTextViewText(R.id.widget_countdown, state.countdown)
            views.setProgressBar(R.id.widget_lesson_progress, 100, state.lessonProgress, false)
            views.setProgressBar(R.id.widget_day_progress, 100, state.dayProgress, false)
            val background = when (theme) {
                WidgetTheme.LIQUID_GLASS -> R.drawable.widget_glass_background
                WidgetTheme.MIDNIGHT -> R.drawable.widget_background_midnight
                WidgetTheme.NEON -> R.drawable.widget_background_neon
            }
            views.setInt(R.id.widget_root, "setBackgroundResource", background)
            views.setTextColor(R.id.widget_state, when (theme) {
                WidgetTheme.NEON -> 0xFFB58AFF.toInt()
                WidgetTheme.MIDNIGHT -> 0xFF9DC9F5.toInt()
                WidgetTheme.LIQUID_GLASS -> 0xFF77C8FF.toInt()
            })
            val options = manager.getAppWidgetOptions(widgetId)
            val compact = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 120) < 135
            views.setViewVisibility(R.id.widget_day, if (compact) android.view.View.GONE else android.view.View.VISIBLE)
            views.setViewVisibility(R.id.widget_day_progress_row, if (compact) android.view.View.GONE else android.view.View.VISIBLE)
            if (compact) views.setViewPadding(R.id.widget_root, dp(context, 12), dp(context, 8), dp(context, 12), dp(context, 8))
            else views.setViewPadding(R.id.widget_root, dp(context, 14), dp(context, 14), dp(context, 14), dp(context, 14))

            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (launch != null) {
                val click = PendingIntent.getActivity(context, 4103, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(R.id.widget_root, click)
            }
            manager.updateAppWidget(widgetId, views)
        }.onFailure { android.util.Log.w("LiquidSchedule", "Widget update failed", it) }
    }

    companion object { private const val ACTION_REFRESH = "com.liquidschedule.ACTION_REFRESH" }
}
