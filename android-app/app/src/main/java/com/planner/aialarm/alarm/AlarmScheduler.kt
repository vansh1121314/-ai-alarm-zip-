package com.planner.aialarm.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.planner.aialarm.data.AlarmTask
import com.planner.aialarm.ui.MainActivity
import java.util.Calendar

object AlarmScheduler {

    fun canScheduleExactAlarms(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else true
    }

    fun scheduleAllForToday(context: Context, tasks: List<AlarmTask>) {
        val am = context.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()

        for (reqCode in 1000..1099) {
            val intent = Intent(context, AlarmReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context, reqCode, intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }

        tasks.forEachIndexed { index, task ->
            if (task.completed || !task.enabled) return@forEachIndexed
            val triggerAt = parseTodayMillis(task.time24) ?: return@forEachIndexed
            if (triggerAt <= now + 5_000L) return@forEachIndexed

            scheduleExactAlarm(context, 1000 + index, triggerAt, task)
        }
    }

    fun scheduleSnooze(context: Context, task: AlarmTask, minutes: Int = 10) {
        val triggerAt = System.currentTimeMillis() + minutes * 60_000L
        scheduleExactAlarm(context, 2001, triggerAt, task)
    }

    fun scheduleTestAlarm(context: Context) {
        val testTask = AlarmTask(
            id = "test_alarm",
            title = "Test AI Alarm",
            time24 = "NOW",
            message = "Playing your phone's default alarm ringtone over the lock screen.",
            doneMeans = "Tap MARK DONE & STOP to dismiss"
        )
        scheduleExactAlarm(context, 2999, System.currentTimeMillis() + 5_000L, testTask)
    }

    private fun scheduleExactAlarm(context: Context, requestCode: Int, triggerAtMillis: Long, task: AlarmTask) {
        val am = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("title", task.title)
            putExtra("time24", task.time24)
            putExtra("message", task.message)
            putExtra("doneMeans", task.doneMeans)
        }
        val pi = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = Intent(context, MainActivity::class.java)
        val showPi = PendingIntent.getActivity(
            context, 0, showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (canScheduleExactAlarms(context)) {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showPi), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    private fun parseTodayMillis(time24: String): Long? {
        val parts = time24.trim().split(":")
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val min = parts[1].toIntOrNull() ?: return null
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, min)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
