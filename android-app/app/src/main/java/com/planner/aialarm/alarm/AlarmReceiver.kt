package com.planner.aialarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val serviceIntent = Intent(context, AlarmService::class.java).apply {
            putExtra("title", intent.getStringExtra("title") ?: "Task Reminder")
            putExtra("time24", intent.getStringExtra("time24") ?: "")
            putExtra("message", intent.getStringExtra("message") ?: "")
            putExtra("doneMeans", intent.getStringExtra("doneMeans") ?: "")
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }
}
