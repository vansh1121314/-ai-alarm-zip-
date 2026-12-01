package com.planner.aialarm.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.planner.aialarm.alarm.AlarmScheduler
import com.planner.aialarm.data.PrefsStore
import com.planner.aialarm.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var b: ActivitySettingsBinding
    private lateinit var store: PrefsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(b.root)

        store = PrefsStore(this)
        b.etWebAppUrl.setText(store.webAppUrl)

        b.btnSaveUrl.setOnClickListener {
            val url = b.etWebAppUrl.text?.toString()?.trim() ?: ""
            if (!url.startsWith("https://script.google.com/")) {
                Toast.makeText(this, "Enter a valid Apps Script URL (https://script.google.com/...)", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            store.webAppUrl = url
            Toast.makeText(this, "Saved! Syncing your schedule...", Toast.LENGTH_SHORT).show()
            finish()
        }

        b.btnDisableAll.setOnClickListener {
            val sched = store.setAllAlarmsEnabled(false)
            if (sched != null) {
                AlarmScheduler.scheduleAllForToday(this, sched.alarms)
            }
            Toast.makeText(this, "All alarms disabled.", Toast.LENGTH_SHORT).show()
            finish()
        }

        b.btnEnableAll.setOnClickListener {
            val sched = store.setAllAlarmsEnabled(true)
            if (sched != null) {
                AlarmScheduler.scheduleAllForToday(this, sched.alarms)
            }
            Toast.makeText(this, "All pending alarms enabled.", Toast.LENGTH_SHORT).show()
            finish()
        }

        b.btnBatterySettings.setOnClickListener {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }

        b.btnAppInfo.setOnClickListener {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }
    }
}
