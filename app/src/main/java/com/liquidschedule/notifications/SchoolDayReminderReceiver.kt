package com.liquidschedule.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.liquidschedule.MainActivity
import com.liquidschedule.data.ScheduleRepository
import java.time.ZonedDateTime

/** Optional start-of-school-day reminder. Android may defer it under Doze/battery restrictions. */
class SchoolDayReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val repo = ScheduleRepository(context)
        if (!repo.notificationsEnabled()) return
        val now = ZonedDateTime.now()
        val today = repo.load()[now.dayOfWeek].lessons.minByOrNull { it.start }
        val start = today?.start?.let { now.toLocalDate().atTime(it).atZone(now.zone) }
        val canNotify = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (canNotify && start != null && !now.isBefore(start.minusMinutes(5)) && now.isBefore(start.plusMinutes(20))) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Начало учебного дня", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val launch = Intent(context, MainActivity::class.java)
            val pending = PendingIntent.getActivity(context, 7101, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = if (Build.VERSION.SDK_INT >= 26) {
                android.app.Notification.Builder(context, CHANNEL)
            } else {
                android.app.Notification.Builder(context)
            }.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Liquid Schedule")
                .setContentText("Занятия скоро начнутся")
                .setContentIntent(pending).setAutoCancel(true).build()
            manager.notify(7101, notification)
        }
        ReminderScheduler.scheduleNext(context)
    }

    companion object { const val CHANNEL = "school_day_reminder" }
}

object ReminderScheduler {
    fun scheduleNext(context: Context) {
        val repo = ScheduleRepository(context)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(context, 7102,
            Intent(context, SchoolDayReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarm.cancel(pending)
        if (!repo.notificationsEnabled()) return
        val now = ZonedDateTime.now()
        val schedule = repo.load()
        val next = (0..14).asSequence().mapNotNull { offset ->
            val date = now.toLocalDate().plusDays(offset.toLong())
            val first = schedule[date.dayOfWeek].lessons.minByOrNull { it.start } ?: return@mapNotNull null
            date.atTime(first.start).atZone(now.zone).minusMinutes(5)
        }.firstOrNull { it.isAfter(now.plusSeconds(15)) } ?: return
        alarm.set(AlarmManager.RTC, next.toInstant().toEpochMilli(), pending)
    }
}
