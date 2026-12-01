package com.planner.aialarm.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.planner.aialarm.alarm.AlarmScheduler
import com.planner.aialarm.data.AlarmTask
import com.planner.aialarm.data.PrefsStore
import com.planner.aialarm.data.ScheduleResponse
import com.planner.aialarm.databinding.ActivityMainBinding
import com.planner.aialarm.sync.SheetApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var store: PrefsStore
    private lateinit var adapter: AlarmAdapter
    private val api = SheetApiClient()
    private var currentSchedule: ScheduleResponse? = null

    private val notifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { checkPermissionsBanner() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        store = PrefsStore(this)
        adapter = AlarmAdapter(
            onToggleAlarm = { task, enabled -> handleQuickToggle(task, enabled) },
            onTapMarkDone = { task -> handleToggleDone(task) }
        )

        b.rvAlarms.layoutManager = LinearLayoutManager(this)
        b.rvAlarms.adapter = adapter

        b.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        b.btnSync.setOnClickListener { syncNow(forceRefresh = true) }
        b.swipeRefresh.setOnRefreshListener { syncNow(forceRefresh = false) }
        b.btnTestAlarm.setOnClickListener {
            AlarmScheduler.scheduleTestAlarm(this)
            Toast.makeText(this, "Test alarm in 5 seconds — lock your phone to test!", Toast.LENGTH_LONG).show()
        }
        b.btnFixPermissions.setOnClickListener { requestMissingPermissions() }

        store.loadSchedule()?.let { renderSchedule(it) }
    }

    override fun onResume() {
        super.onResume()
        checkPermissionsBanner()
        store.loadSchedule()?.let { renderSchedule(it) }
        if (store.webAppUrl.isNotBlank()) {
            syncNow(forceRefresh = false)
        }
    }

    private fun checkPermissionsBanner() {
        val missingNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        val missingExact = !AlarmScheduler.canScheduleExactAlarms(this)
        b.cardPermissionWarning.visibility = if (missingNotif || missingExact) View.VISIBLE else View.GONE
    }

    private fun requestMissingPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !AlarmScheduler.canScheduleExactAlarms(this)) {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
        }
    }

    private fun syncNow(forceRefresh: Boolean) {
        val url = store.webAppUrl
        if (url.isBlank()) {
            b.swipeRefresh.isRefreshing = false
            Toast.makeText(this, "Tap the gear icon and paste your Apps Script URL.", Toast.LENGTH_SHORT).show()
            return
        }
        b.tvSyncStatus.text = if (forceRefresh) "AI is updating your schedule..." else "Syncing with Google Sheet..."
        b.btnSync.isEnabled = false

        lifecycleScope.launch {
            try {
                val res = withContext(Dispatchers.IO) { api.fetchSchedule(url, forceRefresh) }
                if (res.ok) {
                    store.saveSchedule(res)
                    AlarmScheduler.scheduleAllForToday(this@MainActivity, res.alarms)
                    renderSchedule(res)
                } else {
                    b.tvSyncStatus.text = "Sync error: ${res.error}"
                }
            } catch (e: Exception) {
                b.tvSyncStatus.text = "Sync failed: ${e.message}"
            } finally {
                b.btnSync.isEnabled = true
                b.swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun renderSchedule(res: ScheduleResponse) {
        currentSchedule = res
        b.tvTitle.text = "${res.day.uppercase()} • ${res.date}"
        updateStatusLine(res)

        b.tvPriorities.text = if (res.priorities.isNotEmpty()) {
            "PRIORITIES: " + res.priorities.joinToString(" • ")
        } else {
            res.summary.ifBlank { "Synced with Weekly_Planner" }
        }

        adapter.submitList(res.alarms)
    }

    private fun updateStatusLine(res: ScheduleResponse) {
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
        val active = res.alarms.count { it.enabled && !it.completed }
        b.tvSyncStatus.text = "Synced $timeFmt • $active alarms ON"
    }

    private fun handleQuickToggle(task: AlarmTask, enabled: Boolean) {
        val sched = currentSchedule ?: return
        store.setTaskEnabled(sched.date, task.key(), enabled)
        store.saveSchedule(sched)
        AlarmScheduler.scheduleAllForToday(this, sched.alarms)
        updateStatusLine(sched)
    }

    private fun handleToggleDone(task: AlarmTask) {
        val sched = currentSchedule ?: return
        task.completed = !task.completed
        task.enabled = !task.completed
        store.setTaskEnabled(sched.date, task.key(), task.enabled)
        store.saveSchedule(sched)
        AlarmScheduler.scheduleAllForToday(this, sched.alarms)
        updateStatusLine(sched)

        val url = store.webAppUrl
        if (url.isNotBlank()) {
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { api.markHabitDone(url, task.title, task.completed) }
            }
        }
    }
}
