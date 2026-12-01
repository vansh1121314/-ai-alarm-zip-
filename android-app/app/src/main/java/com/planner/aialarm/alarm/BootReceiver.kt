package com.planner.aialarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.planner.aialarm.data.PrefsStore

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val schedule = PrefsStore(context).loadSchedule() ?: return
        AlarmScheduler.scheduleAllForToday(context, schedule.alarms)
    }
}
