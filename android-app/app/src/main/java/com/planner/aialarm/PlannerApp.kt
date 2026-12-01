package com.planner.aialarm

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.planner.aialarm.sync.SyncWorker
import java.util.concurrent.TimeUnit

class PlannerApp : Application() {
    companion object {
        const val CHANNEL_ALARM = "ai_planner_alarm_channel"
        const val CHANNEL_INFO = "ai_planner_info_channel"
    }

    override fun onCreate() {
        super.onCreate()
        createChannels()
        scheduleBackgroundSync()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val audioAttr = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val alarmChannel = NotificationChannel(
            CHANNEL_ALARM,
            "AI Planner Alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Exact lock-screen task alarms synced from your Google Sheet"
            setSound(alarmSound, audioAttr)
            enableVibration(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val infoChannel = NotificationChannel(
            CHANNEL_INFO,
            "Sync Status",
            NotificationManager.IMPORTANCE_LOW
        )

        nm.createNotificationChannel(alarmChannel)
        nm.createNotificationChannel(infoChannel)
    }

    private fun scheduleBackgroundSync() {
        val work = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "sheet_ai_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            work
        )
    }
}
