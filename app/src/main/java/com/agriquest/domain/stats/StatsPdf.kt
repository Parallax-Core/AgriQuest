package com.agriquest.domain.stats

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Draws a [StatsReport] as an A4 PDF with charts and tables, using Android's built-in PdfDocument.
 *
 * Chart rules (dataviz skill): one y-axis per chart, thin 2 pt lines, recessive grid, a legend
 * whenever there are 2+ series, labels in text colour (never the series colour), and every chart
 * backed by a table later in the report.
 */
object StatsPdfRenderer {
    fun render(report: StatsReport, out: OutputStream) {
        // Pass 1 lays everything out without drawing, to count pages for "Page n of N".
        val totalPages = PdfLayout(report, null, 0).run()
        val document = PdfDocument()
        try {
            PdfLayout(report, document, totalPages).run()
            document.writeTo(out)
        } finally {
            document.close()
        }
    }
}

private object Ink {
    const val TEXT = 0xFF191919.toInt()
    const val TEXT_2 = 0xFF666666.toInt()
    const val GRID = 0xFFE3E3E3.toInt()
    const val AXIS = 0xFFBDBDBD.toInt()
    const val BRAND = 0xFF32651D.toInt()        // CUAIst green (headings, rules)
    const val TILE = 0xFFF4F7EC.toInt()
    const val OPTIMAL = 0xFFE6F2DC.toInt()      // optimal-range shading
    const val ZEBRA = 0xFFF6F6F6.toInt()
    // Validated reference palette (dataviz references/palette.md), light mode, fixed order.
    const val SERIES_1 = 0xFF257DE0.toInt()     // blue
    const val SERIES_2 = 0xFFF47230.toInt()     // orange
    const val SERIES_3 = 0xFF00B894.toInt()     // aqua
    const val GOOD = 0xFF008A17.toInt()         // green, used only with the "Healthy" label
}

private class PdfLayout(val report: StatsReport, val doc: PdfDocument?, val totalPages: Int) {
    companion object {
        const val W = 595f
        const val H = 842f
        const val MARGIN = 40f
        const val HEADER = 28f
        const val FOOTER = 24f
    }

    private var page: PdfDocument.Page? = null
    private var c: Canvas? = null
    private var pageNumber = 0
    private var y = 0f
    private val contentWidth = W - 2 * MARGIN
    private val bottom get() = H - MARGIN - FOOTER

    private fun paint(size: Float, color: Int = Ink.TEXT, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color; textAlign = align
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
    private fun stroke(color: Int, width: Float, dash: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; style = Paint.Style.STROKE; strokeWidth = width
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        if (dash) pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
    }

    fun run(): Int {
        newPage()
        cover()
        sensorCharts()
        careAndScans()
        tables()
        finishPage()
        return pageNumber
    }

    // ------------------------------------------------------------------ pages

    private fun newPage() {
        finishPage()
        pageNumber++
        doc?.let {
            val p = it.startPage(PdfDocument.PageInfo.Builder(W.toInt(), H.toInt(), pageNumber).create())
            page = p
            c = p.canvas
        }
        y = MARGIN
        c?.drawText("CUAIst · ${report.plantName} (${report.crop.species.label}) · ${report.period.label}",
            MARGIN, y + 10f, paint(8f, Ink.TEXT_2))
        c?.drawLine(MARGIN, y + 16f, W - MARGIN, y + 16f, stroke(Ink.GRID, 0.8f))
        y += HEADER
    }

    private fun finishPage() {
        val p = page ?: return
        val footerY = H - MARGIN + 6f
        c?.drawText("Generated ${dateTime(report.generatedMillis)} by CUAIst", MARGIN, footerY, paint(7.5f, Ink.TEXT_2))
        c?.drawText("Page $pageNumber of ${max(totalPages, pageNumber)}", W - MARGIN, footerY,
            paint(7.5f, Ink.TEXT_2, align = Paint.Align.RIGHT))
        doc?.finishPage(p)
        page = null
        c = null
    }

    /** Starts a new page if [space] points don't fit on this one. */
    private fun ensure(space: Float) {
        if (y + space > bottom) newPage()
    }

    // ------------------------------------------------------------------ text helpers

    private fun dateTime(millis: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))
    private fun date(millis: Long) = SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(millis))

    private fun fmt(value: Float?, decimals: Int = 1): String =
        if (value == null || !value.isFinite()) "—" else String.format(Locale.US, "%.${decimals}f", value)

    private fun wrap(text: String, p: Paint, width: Float): List<String> {
        val lines = mutableListOf<String>()
        var line = ""
        text.split(" ").forEach { word ->
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (p.measureText(candidate) <= width || line.isEmpty()) line = candidate
            else { lines += line; line = word }
        }
        if (line.isNotEmpty()) lines += line
        return lines
    }

    private fun paragraph(text: String, size: Float = 9f, color: Int = Ink.TEXT, bold: Boolean = false, gap: Float = 4f) {
        val p = paint(size, color, bold)
        wrap(text, p, contentWidth).forEach { line ->
            ensure(size + 3f)
            c?.drawText(line, MARGIN, y + size, p)
            y += size + 3f
        }
        y += gap
    }

    private fun heading(text: String) {
        ensure(40f)
        y += 6f
        c?.drawText(text, MARGIN, y + 13f, paint(13f, Ink.BRAND, bold = true))
        y += 20f
    }

    // ------------------------------------------------------------------ page 1: cover and summary

    private fun cover() {
        c?.drawText("CUAIst", MARGIN, y + 30f, paint(32f, Ink.BRAND, bold = true))
        c?.drawText("Plant statistics report", MARGIN, y + 50f, paint(13f, Ink.TEXT_2))
        y += 66f
        paragraph("${report.plantName} · ${report.crop.species.label} · ${report.period.label} " +
            "(${date(report.fromMillis)} to ${date(report.toMillis)})", 11f, bold = true)

        // Summary tiles (hero numbers): 3 x 2.
        val pumpRuns = report.actuatorRuns.count { it.actuator == "pump" && it.status == "done" }
        val tiles = listOf(
            "Days with readings" to report.daily.size.toString(),
            "Sensor readings" to report.daily.sumOf { it.readings }.toString(),
            "Confirmed waterings" to pumpRuns.toString(),
            "Leaf / fruit scans" to report.scans.size.toString(),
            "Healthy scans" to (report.healthyScanPct?.let { "$it%" } ?: "—"),
            "Quests · XP" to "${report.quests.size} · ${report.quests.sumOf { it.xp }}"
        )
        val gap = 8f
        val tileW = (contentWidth - 2 * gap) / 3
        val tileH = 52f
        tiles.chunked(3).forEach { row ->
            ensure(tileH + gap)
            row.forEachIndexed { i, (label, value) ->
                val x = MARGIN + i * (tileW + gap)
                c?.drawRoundRect(RectF(x, y, x + tileW, y + tileH), 6f, 6f, fill(Ink.TILE))
                c?.drawText(value, x + 10f, y + 28f, paint(18f, Ink.TEXT, bold = true))
                c?.drawText(label, x + 10f, y + 43f, paint(8.5f, Ink.TEXT_2))
            }
            y += tileH + gap
        }

        heading("Care ranges used")
        val crop = report.crop
        paragraph("Source: ${crop.source}${if (crop.provisional) " — provisional, to be replaced by Table 2.1" else ""}.", 9f, Ink.TEXT_2)
        listOf(
            "Soil moisture" to "${fmt(crop.soilMoisture.start, 0)}–${fmt(crop.soilMoisture.endInclusive, 0)}% VWC (water below ${fmt(crop.wateringBelow, 0)}%)",
            "Air temperature" to "${fmt(crop.airTemperature.start, 0)}–${fmt(crop.airTemperature.endInclusive, 0)} °C",
            "Humidity" to "${fmt(crop.humidity.start, 0)}–${fmt(crop.humidity.endInclusive, 0)}%",
            "Bright light" to "at least ${fmt(crop.minLightLux, 0)} lux"
        ).forEach { (name, value) ->
            ensure(14f)
            c?.drawText(name, MARGIN, y + 9f, paint(9f, Ink.TEXT_2))
            c?.drawText(value, MARGIN + 110f, y + 9f, paint(9f))
            y += 14f
        }
        if (report.notes.isNotEmpty()) {
            heading("Notes")
            report.notes.forEach { paragraph("• $it", 9f, Ink.TEXT_2, gap = 1f) }
        }
    }

    // ------------------------------------------------------------------ sensor charts

    private fun sensorCharts() {
        val d = report.daily
        val crop = report.crop
        newPage()
        heading("Soil moisture")
        if (d.none { it.soilAvg != null }) paragraph("No soil moisture readings in this period.", 9f, Ink.TEXT_2)
        else {
            lineChart(d.map { it.day }, d.map { it.soilAvg }, d.map { it.soilMin }, d.map { it.soilMax },
                "% VWC", crop.soilMoisture, crop.wateringBelow, "Water below ${fmt(crop.wateringBelow, 0)}%")
            percentBars("Readings in the optimal range (%)", d.map { it.day }, d.map { it.soilInRangePct })
        }
        heading("Air temperature")
        if (d.none { it.tempAvg != null }) paragraph("No temperature sensor data in this period.", 9f, Ink.TEXT_2)
        else lineChart(d.map { it.day }, d.map { it.tempAvg }, d.map { it.tempMin }, d.map { it.tempMax },
            "°C", crop.airTemperature, null, null)
        heading("Humidity")
        if (d.none { it.humidityAvg != null }) paragraph("No humidity sensor data in this period.", 9f, Ink.TEXT_2)
        else lineChart(d.map { it.day }, d.map { it.humidityAvg }, d.map { it.humidityMin }, d.map { it.humidityMax },
            "%", crop.humidity, null, null)
        heading("Light")
        if (d.none { it.lightAvg != null }) paragraph("No light sensor data in this period.", 9f, Ink.TEXT_2)
        else lineChart(d.map { it.day }, d.map { it.lightAvg }, List(d.size) { null }, d.map { it.lightMax },
            "lux", null, crop.minLightLux, "Bright light ${fmt(crop.minLightLux, 0)} lux")
    }

    /** "Nice" axis bounds and step for the range [lo, hi]. */
    private fun niceScale(lo: Float, hi: Float, ticks: Int = 4): Triple<Float, Float, Float> {
        val span = if (hi - lo < 1e-3f) max(1f, kotlin.math.abs(hi) * 0.2f) else hi - lo
        val raw = span / ticks
        val magnitude = 10f.pow(floor(log10(raw)))
        val step = listOf(1f, 2f, 2.5f, 5f, 10f).first { it * magnitude >= raw } * magnitude
        var bottom = floor(lo / step) * step
        var top = ceil(hi / step) * step
        if (top - bottom < step) { bottom -= step; top += step }   // flat data still gets a visible axis
        return Triple(bottom, top, step)
    }

    private fun axisLabel(value: Float, step: Float) =
        if (step >= 1f) String.format(Locale.US, "%,.0f", value) else String.format(Locale.US, "%.1f", value)

    private fun dayLabel(day: String) = day.takeLast(5) // "11-30"

    /**
     * Daily average line with a min–max band, the optimal range shaded, and an optional dashed
     * threshold. One series, so no legend box; a one-line key explains the band and shading.
     */
    private fun lineChart(days: List<String>, avg: List<Float?>, low: List<Float?>, high: List<Float?>,
                          unit: String, optimal: ClosedFloatingPointRange<Float>?, threshold: Float?, thresholdLabel: String?) {
        val chartH = 150f
        ensure(chartH + 46f)
        val values = (avg + low + high).filterNotNull().filter { it.isFinite() } +
            listOfNotNull(optimal?.start, optimal?.endInclusive, threshold)
        val (yMin, yMax, step) = niceScale(values.min(), values.max())
        val left = MARGIN + 44f
        val right = W - MARGIN - 8f
        val top = y + 4f
        val base = top + chartH
        fun yOf(v: Float) = base - (v - yMin) / (yMax - yMin) * chartH
        fun xOf(i: Int) = if (days.size == 1) (left + right) / 2 else left + i * (right - left) / (days.size - 1)

        // Grid and y labels (recessive)
        var tick = yMin
        while (tick <= yMax + step / 2) {
            val ty = yOf(tick)
            c?.drawLine(left, ty, right, ty, stroke(Ink.GRID, 0.6f))
            c?.drawText(axisLabel(tick, step), left - 6f, ty + 3f, paint(7.5f, Ink.TEXT_2, align = Paint.Align.RIGHT))
            tick += step
        }
        c?.drawText(unit, MARGIN, top - 2f, paint(7.5f, Ink.TEXT_2))
        // Optimal range shading
        optimal?.let {
            val r = RectF(left, yOf(min(it.endInclusive, yMax)), right, yOf(max(it.start, yMin)))
            c?.drawRect(r, fill(Ink.OPTIMAL))
            c?.drawText("Optimal", right - 2f, r.top + 9f, paint(7.5f, Ink.BRAND, align = Paint.Align.RIGHT))
        }
        // Min–max band, drawn across each run of days that have both values
        val bandPaint = fill(Ink.SERIES_1).apply { alpha = 46 }
        var i = 0
        while (i < days.size) {
            if (low[i] == null || high[i] == null) { i++; continue }
            var j = i
            while (j + 1 < days.size && low[j + 1] != null && high[j + 1] != null) j++
            val path = Path().apply {
                moveTo(xOf(i), yOf(high[i]!!))
                for (k in i + 1..j) lineTo(xOf(k), yOf(high[k]!!))
                for (k in j downTo i) lineTo(xOf(k), yOf(low[k]!!))
                close()
            }
            if (i == j) c?.drawRect(xOf(i) - 3f, yOf(high[i]!!), xOf(i) + 3f, yOf(low[i]!!), bandPaint)
            else c?.drawPath(path, bandPaint)
            i = j + 1
        }
        // Threshold
        if (threshold != null && threshold in yMin..yMax) {
            val ty = yOf(threshold)
            c?.drawLine(left, ty, right, ty, stroke(Ink.TEXT_2, 1f, dash = true))
            thresholdLabel?.let { c?.drawText(it, left + 4f, ty - 3f, paint(7.5f, Ink.TEXT_2)) }
        }
        // Average line (2 pt) with markers; a single day draws just a point.
        val line = Path()
        var started = false
        avg.forEachIndexed { k, v ->
            if (v == null) { started = false; return@forEachIndexed }
            if (!started) line.moveTo(xOf(k), yOf(v)) else line.lineTo(xOf(k), yOf(v))
            started = true
        }
        c?.drawPath(line, stroke(Ink.SERIES_1, 2f))
        val markers = avg.count { it != null } <= 31
        avg.forEachIndexed { k, v ->
            if (v != null && markers) {
                c?.drawCircle(xOf(k), yOf(v), 3.2f, fill(0xFFFFFFFF.toInt()))
                c?.drawCircle(xOf(k), yOf(v), 2.4f, fill(Ink.SERIES_1))
            }
        }
        // Axis and x labels (at most ~10)
        c?.drawLine(left, base, right, base, stroke(Ink.AXIS, 0.8f))
        val every = max(1, ceil(days.size / 10f).toInt())
        days.forEachIndexed { k, day ->
            if (k % every == 0 || k == days.lastIndex)
                c?.drawText(dayLabel(day), xOf(k), base + 11f, paint(7.5f, Ink.TEXT_2, align = Paint.Align.CENTER))
        }
        y = base + 18f
        val key = buildString {
            append("Line: daily average.")
            if (low.any { it != null }) append(" Band: daily minimum to maximum.")
            if (optimal != null) append(" Shaded: optimal range.")
        }
        c?.drawText(key, left, y + 8f, paint(7.5f, Ink.TEXT_2))
        y += 18f
    }

    /** Single-hue bars of a 0–100% value per day. */
    private fun percentBars(title: String, days: List<String>, values: List<Float?>) {
        val chartH = 70f
        ensure(chartH + 40f)
        c?.drawText(title, MARGIN, y + 9f, paint(9f, bold = true))
        y += 14f
        val left = MARGIN + 44f
        val right = W - MARGIN - 8f
        val top = y + 2f
        val base = top + chartH
        listOf(0f, 50f, 100f).forEach { v ->
            val ty = base - v / 100f * chartH
            c?.drawLine(left, ty, right, ty, stroke(Ink.GRID, 0.6f))
            c?.drawText("${v.toInt()}%", left - 6f, ty + 3f, paint(7.5f, Ink.TEXT_2, align = Paint.Align.RIGHT))
        }
        val slot = (right - left) / max(1, days.size)
        val barW = min(22f, slot - 2f).coerceAtLeast(1.5f)
        values.forEachIndexed { k, v ->
            if (v == null) return@forEachIndexed
            val cx = left + slot * (k + 0.5f)
            val h = v.coerceIn(0f, 100f) / 100f * chartH
            c?.drawRoundRect(RectF(cx - barW / 2, base - h, cx + barW / 2, base), 2f, 2f, fill(Ink.SERIES_1))
            if (days.size <= 10) c?.drawText("${v.toInt()}%", cx, base - h - 3f, paint(7f, Ink.TEXT, align = Paint.Align.CENTER))
        }
        c?.drawLine(left, base, right, base, stroke(Ink.AXIS, 0.8f))
        val every = max(1, ceil(days.size / 10f).toInt())
        days.forEachIndexed { k, day ->
            if (k % every == 0 || k == days.lastIndex)
                c?.drawText(dayLabel(day), left + slot * (k + 0.5f), base + 11f, paint(7.5f, Ink.TEXT_2, align = Paint.Align.CENTER))
        }
        y = base + 22f
    }

    // ------------------------------------------------------------------ care actions and scans

    private fun careAndScans() {
        newPage()
        heading("Water, Fan and Light runs")
        val done = report.actuatorRuns.filter { it.status == "done" }
        if (done.isEmpty()) paragraph("No confirmed Water, Fan or Light runs in this period.", 9f, Ink.TEXT_2)
        else stackedActuatorBars(done)

        heading("Leaf and fruit scan results")
        if (report.scans.isEmpty()) paragraph("No leaf or fruit scans in this period.", 9f, Ink.TEXT_2)
        else scanBars()
    }

    private fun stackedActuatorBars(runs: List<ActuatorRun>) {
        val series = listOf(Triple("pump", "Water", Ink.SERIES_1), Triple("fan", "Fan", Ink.SERIES_2), Triple("light", "Light", Ink.SERIES_3))
        val days = runs.map { it.time.take(10) }.distinct().sorted()
        val counts = days.map { day -> series.map { (key, _, _) -> runs.count { it.time.startsWith(day) && it.actuator == key } } }
        val chartH = 120f
        ensure(chartH + 50f)
        // Legend (3 series): swatch + label, in text colour.
        var lx = MARGIN
        series.forEach { (_, label, color) ->
            c?.drawRoundRect(RectF(lx, y + 2f, lx + 9f, y + 11f), 2f, 2f, fill(color))
            c?.drawText(label, lx + 13f, y + 10f, paint(8.5f))
            lx += 13f + paint(8.5f).measureText(label) + 16f
        }
        c?.drawText("Runs per day", W - MARGIN, y + 10f, paint(7.5f, Ink.TEXT_2, align = Paint.Align.RIGHT))
        y += 18f
        val left = MARGIN + 44f
        val right = W - MARGIN - 8f
        val top = y
        val base = top + chartH
        val maxTotal = counts.maxOf { it.sum() }.coerceAtLeast(1)
        val (_, yMax, step) = niceScale(0f, maxTotal.toFloat())
        var tick = 0f
        while (tick <= yMax + step / 2) {
            val ty = base - tick / yMax * chartH
            c?.drawLine(left, ty, right, ty, stroke(Ink.GRID, 0.6f))
            c?.drawText(tick.toInt().toString(), left - 6f, ty + 3f, paint(7.5f, Ink.TEXT_2, align = Paint.Align.RIGHT))
            tick += max(1f, step)
        }
        val slot = (right - left) / days.size
        val barW = min(24f, slot - 2f).coerceAtLeast(2f)
        counts.forEachIndexed { k, perSeries ->
            val cx = left + slot * (k + 0.5f)
            var stackTop = base
            perSeries.forEachIndexed { s, n ->
                if (n == 0) return@forEachIndexed
                val h = n / yMax * chartH
                // 2 pt surface gap between stacked segments.
                c?.drawRect(cx - barW / 2, stackTop - h + 1f, cx + barW / 2, stackTop - 1f, fill(series[s].third))
                stackTop -= h
            }
            if (days.size <= 12) c?.drawText(perSeries.sum().toString(), cx, stackTop - 3f, paint(7f, align = Paint.Align.CENTER))
        }
        c?.drawLine(left, base, right, base, stroke(Ink.AXIS, 0.8f))
        val every = max(1, ceil(days.size / 10f).toInt())
        days.forEachIndexed { k, day ->
            if (k % every == 0 || k == days.lastIndex)
                c?.drawText(dayLabel(day), left + slot * (k + 0.5f), base + 11f, paint(7.5f, Ink.TEXT_2, align = Paint.Align.CENTER))
        }
        y = base + 24f
    }

    private fun scanBars() {
        val total = report.scans.size
        val groups = report.scans.groupBy { it.label }
            .map { (label, list) -> Triple(label, list.size, list.first().healthy) }
            .sortedWith(compareByDescending<Triple<String, Int, Boolean>> { it.third }.thenByDescending { it.second })
        paragraph("$total scans · ${report.healthyScanPct ?: 0}% healthy", 9f, Ink.TEXT_2)
        val labelW = 130f
        val valueW = 92f
        val barLeft = MARGIN + labelW
        val barMax = contentWidth - labelW - valueW
        groups.forEach { (label, count, healthy) ->
            ensure(18f)
            val pct = count * 100 / total
            c?.drawText(if (label.length > 26) label.take(25) + "…" else label, MARGIN, y + 10f, paint(9f))
            val w = max(3f, barMax * count / total)
            c?.drawRoundRect(RectF(barLeft, y + 2f, barLeft + w, y + 12f), 2f, 2f, fill(if (healthy) Ink.GOOD else Ink.SERIES_1))
            c?.drawText("$pct% ($count photo${if (count == 1) "" else "s"})", barLeft + w + 6f, y + 10f, paint(8.5f, Ink.TEXT_2))
            y += 18f
        }
        y += 6f
    }

    // ------------------------------------------------------------------ tables

    private fun tables() {
        newPage()
        heading("Daily sensor summary")
        if (report.daily.isEmpty()) paragraph("No readings in this period.", 9f, Ink.TEXT_2)
        else table(
            listOf("Date", "Readings", "Soil avg", "Soil min", "Soil max", "Soil in range", "Temp avg", "Humidity avg", "Light avg", "Water lvl"),
            listOf(1.2f, 0.9f, 0.8f, 0.8f, 0.8f, 1f, 0.9f, 1f, 1f, 0.9f),
            report.daily.map { d ->
                listOf(d.day, d.readings.toString(), fmt(d.soilAvg), fmt(d.soilMin), fmt(d.soilMax),
                    d.soilInRangePct?.let { "${fmt(it, 0)}%" } ?: "—", fmt(d.tempAvg), fmt(d.humidityAvg), fmt(d.lightAvg, 0), fmt(d.waterLevelAvg))
            })
        heading("Water, Fan and Light commands")
        if (report.actuatorRuns.isEmpty()) paragraph("No commands in this period.", 9f, Ink.TEXT_2)
        else table(listOf("Time", "Actuator", "Seconds", "Status", "Reason"), listOf(1.3f, 0.8f, 0.7f, 0.8f, 2.4f),
            report.actuatorRuns.map { listOf(it.time, when (it.actuator) { "pump" -> "Water"; "fan" -> "Fan"; "light" -> "Light"; else -> it.actuator },
                it.seconds.toString(), it.status, it.reason ?: "") })
        heading("Leaf and fruit scans")
        if (report.scans.isEmpty()) paragraph("No scans in this period.", 9f, Ink.TEXT_2)
        else table(listOf("Time", "Type", "Result", "Confidence", "Healthy"), listOf(1.3f, 1.1f, 2f, 0.9f, 0.7f),
            report.scans.map { listOf(it.time, it.type.replace('_', ' '), it.label,
                it.confidencePct?.let { p -> "${fmt(p, 0)}%" + if (it.lowConfidence) " (low)" else "" } ?: "—",
                if (it.healthy) "Yes" else "No") })
        heading("Quests and quiz completed (account)")
        if (report.quests.isEmpty()) paragraph("No quests completed in this period.", 9f, Ink.TEXT_2)
        else table(listOf("Date", "Quest", "XP"), listOf(1f, 3f, 0.6f),
            report.quests.map { listOf(it.date, it.questId.removePrefix("quest_").replace('_', ' '), it.xp.toString()) })
    }

    /** Table with zebra rows; the header repeats on each new page. */
    private fun table(headers: List<String>, weights: List<Float>, rows: List<List<String>>) {
        val total = weights.sum()
        val widths = weights.map { it / total * contentWidth }
        val rowH = 14f
        val headPaint = paint(7.5f, Ink.TEXT, bold = true)
        val cellPaint = paint(7.5f)
        fun header() {
            var x = MARGIN
            c?.drawRect(MARGIN, y, W - MARGIN, y + rowH, fill(Ink.TILE))
            headers.forEachIndexed { i, h ->
                c?.drawText(ellipsize(h, headPaint, widths[i] - 6f), x + 3f, y + 10f, headPaint)
                x += widths[i]
            }
            y += rowH
        }
        ensure(rowH * 3)
        header()
        rows.forEachIndexed { r, row ->
            if (y + rowH > bottom) { newPage(); header() }
            if (r % 2 == 1) c?.drawRect(MARGIN, y, W - MARGIN, y + rowH, fill(Ink.ZEBRA))
            var x = MARGIN
            row.forEachIndexed { i, cell ->
                c?.drawText(ellipsize(cell, cellPaint, widths[i] - 6f), x + 3f, y + 10f, cellPaint)
                x += widths[i]
            }
            y += rowH
        }
        y += 8f
    }

    private fun ellipsize(text: String, p: Paint, width: Float): String {
        if (p.measureText(text) <= width) return text
        var end = text.length
        while (end > 1 && p.measureText(text.take(end) + "…") > width) end--
        return text.take(end) + "…"
    }
}
