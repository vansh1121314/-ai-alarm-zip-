package com.planner.aialarm.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.planner.aialarm.alarm.AlarmScheduler
import com.planner.aialarm.data.PrefsStore

class SyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val store = PrefsStore(applicationContext)
        val url = store.webAppUrl
        if (url.isBlank()) return Result.success()

        return try {
            val schedule = SheetApiClient().fetchSchedule(url, forceRefresh = false)
            if (schedule.ok) {
                store.saveSchedule(schedule)
                AlarmScheduler.scheduleAllForToday(applicationContext, schedule.alarms)
                Result.success()
            } else {
                Result.retry()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
