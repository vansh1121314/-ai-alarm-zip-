package com.planner.aialarm.data

data class AlarmTask(
    val id: String = "",
    val title: String = "",
    val time24: String = "09:00",
    val endTime24: String = "",
    val category: String = "habit",
    val message: String = "",
    val doneMeans: String = "",
    var completed: Boolean = false,
    val isFixed: Boolean = false,
    var enabled: Boolean = true
) {
    fun key(): String = id.ifBlank { "${time24}_${title}" }
}

data class ScheduleResponse(
    val ok: Boolean = false,
    val error: String? = null,
    val date: String = "",
    val day: String = "",
    val generatedAt: String = "",
    val priorities: List<String> = emptyList(),
    val investNote: String = "",
    val summary: String = "",
    val alarms: List<AlarmTask> = emptyList()
)
