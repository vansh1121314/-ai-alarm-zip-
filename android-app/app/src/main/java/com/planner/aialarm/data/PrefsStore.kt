package com.planner.aialarm.data

import android.content.Context
import com.google.gson.Gson

class PrefsStore(context: Context) {
    private val prefs = context.getSharedPreferences("ai_planner_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()

    var webAppUrl: String
        get() = prefs.getString("web_app_url", "") ?: ""
        set(value) = prefs.edit().putString("web_app_url", value.trim()).apply()

    fun saveSchedule(schedule: ScheduleResponse) {
        val disabledSet = getDisabledKeys(schedule.date)
        schedule.alarms.forEach { task ->
            task.enabled = !task.completed && !disabledSet.contains(task.key())
        }
        prefs.edit()
            .putString("cached_schedule", gson.toJson(schedule))
            .putLong("last_sync_ms", System.currentTimeMillis())
            .apply()
    }

    fun loadSchedule(): ScheduleResponse? {
        val json = prefs.getString("cached_schedule", null) ?: return null
        return runCatching { gson.fromJson(json, ScheduleResponse::class.java) }.getOrNull()
    }

    fun setTaskEnabled(date: String, taskKey: String, enabled: Boolean) {
        val key = "disabled_alarms_$date"
        val current = (prefs.getStringSet(key, emptySet()) ?: emptySet()).toMutableSet()
        if (enabled) current.remove(taskKey) else current.add(taskKey)
        prefs.edit().putStringSet(key, current).apply()
    }

    fun setAllAlarmsEnabled(enabled: Boolean): ScheduleResponse? {
        val sched = loadSchedule() ?: return null
        val key = "disabled_alarms_${sched.date}"
        if (enabled) {
            prefs.edit().remove(key).apply()
        } else {
            val allKeys = sched.alarms.map { it.key() }.toSet()
            prefs.edit().putStringSet(key, allKeys).apply()
        }
        sched.alarms.forEach { it.enabled = enabled && !it.completed }
        saveSchedule(sched)
        return sched
    }

    fun getDisabledKeys(date: String): Set<String> {
        return prefs.getStringSet("disabled_alarms_$date", emptySet()) ?: emptySet()
    }
}
