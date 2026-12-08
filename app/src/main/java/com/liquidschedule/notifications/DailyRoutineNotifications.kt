package com.liquidschedule.notifications

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.liquidschedule.MainActivity
import com.liquidschedule.data.ScheduleRepository
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class RoutineReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val id = intent?.getStringExtra(EXTRA_ID) ?: return
        val repo = ScheduleRepository(context)
        val item = repo.routineItems().firstOrNull { it.id == id && it.reminderEnabled }
        if (item != null && canPost(context)) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Распорядок и приёмы пищи", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val launch = PendingIntent.getActivity(context, 8120, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL) else Notification.Builder(context)
            val notification = builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(if (item.isMeal) "Время поесть · ${item.title}" else "По распорядку · ${item.title}")
                .setContentText("${item.time} · Liquid Schedule")
                .setContentIntent(launch).setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER).build()
            manager.notify(item.id.hashCode(), notification)
        }
        DailyRoutineScheduler.scheduleNext(context)
    }

    companion object {
        const val EXTRA_ID = "routine_item_id"
        const val CHANNEL = "daily_routine_reminders"
    }
}

object DailyRoutineScheduler {
    private const val REQUEST_CODE = 8121

    fun scheduleNext(context: Context) {
        val repository = ScheduleRepository(context)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntent(context)
        alarm.cancel(pending)
        if (repository.routineItems().none { it.reminderEnabled }) return

        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val zone = ZoneId.systemDefault()
        val items = repository.routineItems().filter { it.reminderEnabled }
        val upcoming = (0L..2L).asSequence().flatMap { offset ->
            val date = today.plusDays(offset)
            items.asSequence().map { date.atTime(it.time) to it }
        }.firstOrNull { (dateTime, _) -> dateTime.isAfter(now.plusSeconds(20)) } ?: return
        val (dateTime, item) = upcoming
        val alarmIntent = Intent(context, RoutineReminderReceiver::class.java)
            .putExtra(RoutineReminderReceiver.EXTRA_ID, item.id)
        val delivery = PendingIntent.getBroadcast(context, REQUEST_CODE, alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        alarm.set(AlarmManager.RTC_WAKEUP, dateTime.atZone(zone).toInstant().toEpochMilli(), delivery)
    }

    private fun pendingIntent(context: Context) = PendingIntent.getBroadcast(context, REQUEST_CODE,
        Intent(context, RoutineReminderReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            ?: PendingIntent.getBroadcast(context, REQUEST_CODE, Intent(context, RoutineReminderReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

object LockScreenCard {
    private const val NOTIFICATION_ID = 4202
    private const val REQUEST_CODE = 4203
    private const val CHANNEL = "lock_screen_schedule_card"

    fun setEnabled(context: Context, enabled: Boolean) {
        val repository = ScheduleRepository(context)
        repository.setLockCardEnabled(enabled)
        if (enabled) {
            show(context)
            schedule(context)
        } else {
            val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarm.cancel(cardPendingIntent(context))
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID)
        }
    }

    fun show(context: Context) {
        val repository = ScheduleRepository(context)
        if (!repository.lockCardEnabled() || !canPost(context)) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Карточка расписания на экране блокировки", NotificationManager.IMPORTANCE_LOW)
        )
        val now = java.time.ZonedDateTime.now()
        val state = com.liquidschedule.domain.ScheduleEngine.calculate(now, repository.scheduleFor(now.toLocalDate()))
        val launch = PendingIntent.getActivity(context, REQUEST_CODE + 1, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(context, CHANNEL) else Notification.Builder(context)
        val notification = builder.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Liquid Schedule · ${state.status}")
            .setContentText("${state.lesson} · ${state.countdown}")
            .setSubText("Обновлено ${now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))}")
            .setContentIntent(launch).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_STATUS)
            .setShowWhen(false).build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun schedule(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = cardPendingIntent(context)
        if (!ScheduleRepository(context).lockCardEnabled() || !canPost(context)) {
            alarm.cancel(pending)
            return
        }
        alarm.setInexactRepeating(AlarmManager.RTC, System.currentTimeMillis() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES, pending)
    }

    fun updateFromAlarm(context: Context) = show(context)

    private fun cardPendingIntent(context: Context) = PendingIntent.getBroadcast(context, REQUEST_CODE,
        Intent(context, LockScreenCardReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun canPost(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
}

class LockScreenCardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) = LockScreenCard.updateFromAlarm(context)
}

private fun canPost(context: Context) = Build.VERSION.SDK_INT < 33 ||
    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
