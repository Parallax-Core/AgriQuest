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

    /** File name like "CUAIst_Flora_last-7-days_2026-11-30.csv". */
    fun fileName(): String {
        val safeName = plantName.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifEmpty { "plant" }
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(generatedMillis))
        return "${appName}_${safeName}_${period.label.lowercase().replace(' ', '-')}_$date.csv"
    }

    /**
     * One CSV file (opens in Excel or Google Sheets) with sections: summary, daily sensor summary,
     * actuator runs, leaf/fruit scans and quests. Each section has its own header row.
     */
    fun toCsv(): String {
        val dateTime = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val sb = StringBuilder()
        fun row(vararg cells: Any?) {
            sb.append(cells.joinToString(",") { csvCell(it) }).append("\r\n")
        }
        fun blank() = sb.append("\r\n")

        row("$appName statistics")
        row("Plant", plantName)
        row("Crop", crop.species.label)
        row("Period", period.label)
        row("From", dateTime.format(Date(fromMillis)))
        row("To", dateTime.format(Date(toMillis)))
        row("Generated", dateTime.format(Date(generatedMillis)))
        row("Care ranges", crop.source + if (crop.provisional) " (provisional)" else "")
        row("Soil moisture optimal (% VWC)", "${crop.soilMoisture.start}-${crop.soilMoisture.endInclusive}")
        row("Water below (% VWC)", crop.wateringBelow)
        row("Air temperature optimal (°C)", "${crop.airTemperature.start}-${crop.airTemperature.endInclusive}")
        row("Humidity optimal (%)", "${crop.humidity.start}-${crop.humidity.endInclusive}")
        row("Bright light (lux, at least)", crop.minLightLux)
        row("Days with readings", daily.size)
        row("Total readings", daily.sumOf { it.readings })
        row("Pump runs confirmed", actuatorRuns.count { it.actuator == "pump" && it.status == "done" })
        row("Scans", scans.size)
        row("Healthy scans (%)", healthyScanPct)
        row("Quests completed", quests.size)
        row("XP from quests and quiz", quests.sumOf { it.xp })
        notes.forEach { row("Note", it) }
        blank()

        row("DAILY SENSOR SUMMARY")
        row("Date", "Readings",
            "Soil avg (%)", "Soil min (%)", "Soil max (%)", "Soil in range (%)",
            "Temp avg (°C)", "Temp min (°C)", "Temp max (°C)", "Temp in range (%)",
            "Humidity avg (%)", "Humidity min (%)", "Humidity max (%)", "Humidity in range (%)",
            "Light avg (lux)", "Light max (lux)", "Bright light (% of readings)",
            "Water level avg (cm)", "Water level min (cm)")
        daily.forEach { d ->
            row(d.day, d.readings, d.soilAvg, d.soilMin, d.soilMax, d.soilInRangePct,
                d.tempAvg, d.tempMin, d.tempMax, d.tempInRangePct,
                d.humidityAvg, d.humidityMin, d.humidityMax, d.humidityInRangePct,
                d.lightAvg, d.lightMax, d.brightLightPct, d.waterLevelAvg, d.waterLevelMin)
        }
        blank()

        row("ACTUATOR RUNS (Water / Fan / Light)")
        row("Time", "Actuator", "Seconds", "Status", "Reason")
        actuatorRuns.forEach { row(it.time, it.actuator, it.seconds, it.status, it.reason) }
        blank()

        row("LEAF AND FRUIT SCANS")
        row("Time", "Type", "Result", "Confidence (%)", "Healthy", "Low confidence")
        scans.forEach { row(it.time, it.type, it.label, it.confidencePct, if (it.healthy) "yes" else "no", if (it.lowConfidence) "yes" else "no") }
        blank()

        row("QUESTS AND QUIZ COMPLETED (account)")
        row("Date", "Quest", "XP")
        quests.forEach { row(it.date, it.questId, it.xp) }
        return sb.toString()
    }

    private fun csvCell(value: Any?): String {
        val text = when (value) {
            null -> ""
            is Float -> if (value.isFinite()) String.format(Locale.US, "%.1f", value) else ""
            is Double -> if (value.isFinite()) String.format(Locale.US, "%.1f", value) else ""
            else -> value.toString()
        }
        // Quote cells with commas, quotes or line breaks; stop spreadsheet formula injection.
        val safe = if (text.isNotEmpty() && text[0] in "=+-@" && text.toDoubleOrNull() == null) "'$text" else text
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}
