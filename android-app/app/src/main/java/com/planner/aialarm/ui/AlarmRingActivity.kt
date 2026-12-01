package com.planner.aialarm.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.planner.aialarm.alarm.AlarmScheduler
import com.planner.aialarm.alarm.AlarmService
import com.planner.aialarm.data.AlarmTask
import com.planner.aialarm.data.PrefsStore
import com.planner.aialarm.databinding.ActivityAlarmRingBinding
import com.planner.aialarm.sync.SheetApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmRingActivity : AppCompatActivity() {

    private lateinit var b: ActivityAlarmRingBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        b = ActivityAlarmRingBinding.inflate(layoutInflater)
        setContentView(b.root)

        val title = intent.getStringExtra("title") ?: "Task Reminder"
        val time24 = intent.getStringExtra("time24") ?: ""
        val message = intent.getStringExtra("message") ?: ""
        val doneMeans = intent.getStringExtra("doneMeans") ?: ""

        b.tvRingTime.text = time24
        b.tvRingTitle.text = title
        b.tvRingMessage.text = message
        b.tvRingDoneMeans.text = if (doneMeans.isNotBlank()) "Done means: $doneMeans" else ""

        b.btnMarkDoneStop.setOnClickListener {
            val url = PrefsStore(this).webAppUrl
            if (url.isNotBlank()) {
                lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { SheetApiClient().markHabitDone(url, title, true) }
                }
            }
            stopAlarmAndClose()
        }

        b.btnSnooze.setOnClickListener {
            AlarmScheduler.scheduleSnooze(
                this,
                AlarmTask(title = title, time24 = time24, message = message, doneMeans = doneMeans),
                minutes = 10
            )
            stopAlarmAndClose()
        }

        b.btnDismiss.setOnClickListener {
            stopAlarmAndClose()
        }
    }

    private fun stopAlarmAndClose() {
        stopService(Intent(this, AlarmService::class.java))
        finish()
    }
}
