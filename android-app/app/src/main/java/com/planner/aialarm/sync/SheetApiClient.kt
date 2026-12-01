package com.planner.aialarm.sync

import com.google.gson.Gson
import com.planner.aialarm.data.ScheduleResponse
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class SheetApiClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val gson = Gson()

    fun fetchSchedule(baseUrl: String, forceRefresh: Boolean = false): ScheduleResponse {
        val sep = if (baseUrl.contains("?")) "&" else "?"
        val url = if (forceRefresh) "${baseUrl}${sep}action=schedule&refresh=1" else "${baseUrl}${sep}action=schedule"

        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string() ?: throw IllegalStateException("Empty response")
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: $body")
            return gson.fromJson(body, ScheduleResponse::class.java)
        }
    }

    fun markHabitDone(baseUrl: String, habitTitle: String, done: Boolean) {
        val payload = gson.toJson(mapOf("action" to "markDone", "habit" to habitTitle, "done" to done))
        val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url(baseUrl).post(body).build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Failed to sync completion: HTTP ${resp.code}")
            }
        }
    }
}
