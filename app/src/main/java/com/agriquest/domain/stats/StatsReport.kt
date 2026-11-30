package com.agriquest.domain.stats

import com.agriquest.domain.model.CropProfile
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Time periods offered in the statistics export. */
enum class StatsPeriod(val label: String) {
    TODAY("Today"),
    LAST_7_DAYS("Last 7 days"),
    LAST_30_DAYS("Last 30 days"),
    THIS_MONTH("This month"),
    LAST_90_DAYS("Last 90 days");

    /** Start (inclusive) and end (exclusive) of the period, in phone time. */
    fun range(now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val startOfToday = Calendar.getInstance(zone).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val start = (startOfToday.clone() as Calendar).apply {
            when (this@StatsPeriod) {
                TODAY -> Unit
                LAST_7_DAYS -> add(Calendar.DAY_OF_MONTH, -6)
                LAST_30_DAYS -> add(Calendar.DAY_OF_MONTH, -29)
                THIS_MONTH -> set(Calendar.DAY_OF_MONTH, 1)
                LAST_90_DAYS -> add(Calendar.DAY_OF_MONTH, -89)
            }
        }
        return start.timeInMillis to now
    }
}

/** One day of sensor readings. Values are null when that sensor sent nothing that day. */
data class DailySensorStats(
    val day: String,
    val readings: Long,
    val soilAvg: Float?, val soilMin: Float?, val soilMax: Float?, val soilInRangePct: Float?,
    val tempAvg: Float?, val tempMin: Float?, val tempMax: Float?, val tempInRangePct: Float?,
    val humidityAvg: Float?, val humidityMin: Float?, val humidityMax: Float?, val humidityInRangePct: Float?,
    val lightAvg: Float?, val lightMax: Float?, val brightLightPct: Float?,
    val waterLevelAvg: Float?, val waterLevelMin: Float?
)

data class ActuatorRun(val time: String, val actuator: String, val seconds: Int, val status: String, val reason: String?)
data class ScanRecord(val time: String, val type: String, val label: String, val confidencePct: Float?, val healthy: Boolean, val lowConfidence: Boolean)
data class QuestRecord(val date: String, val questId: String, val xp: Int)

/**
 * Everything in one export: who/what/when, the care ranges used, and the history tables.
 * [notes] explains anything missing (e.g. "sensor history isn't on the server yet").
 */
data class StatsReport(
    val appName: String,
    val plantName: String,
    val crop: CropProfile,
    val period: StatsPeriod,
    val fromMillis: Long,
    val toMillis: Long,
    val generatedMillis: Long,
    val daily: List<DailySensorStats>,
    val actuatorRuns: List<ActuatorRun>,
    val scans: List<ScanRecord>,
    val quests: List<QuestRecord>,
    val notes: List<String>
) {
    val healthyScanPct: Int? get() = if (scans.isEmpty()) null else scans.count { it.healthy } * 100 / scans.size

    /** File name like "CUAIst_Flora_last-7-days_2026-11-30.pdf". */
    fun fileName(): String {
        val safeName = plantName.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifEmpty { "plant" }
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(generatedMillis))
        return "${appName}_${safeName}_${period.label.lowercase().replace(' ', '-')}_$date.pdf"
    }
}
