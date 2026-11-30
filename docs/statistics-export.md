# Statistics export: PDF report with graphs (CUAIst-test)

**Plant tab → Stats → Download statistics.** Choose a period (Today, Last 7 days, Last 30 days, This month or Last 90 days), then:
- **Save file:** Android's Save dialog, e.g. to Downloads or Drive.
- **Share:** email, messaging, and so on.

The report is an A4 PDF for the selected plant. It's made on the phone with Android's built-in `PdfDocument`, so no extra library is needed (`domain/stats/StatsPdf.kt`).

## Pages

1. **Summary:**
   - Plant, crop and period.
   - Tiles: days with readings, readings, confirmed waterings, scans, healthy %, quests and XP.
   - The care ranges used (from `CropProfile`, flagged if provisional), and notes.
2. **Sensor graphs:**
   - Soil moisture: daily average line, min–max band, shaded optimal range, dashed "water below" line, and a bar chart of the % of readings in range per day.
   - Temperature, humidity and light graphs in the same style, or "No sensor data" when a sensor isn't fitted.
3. **Care and scans:**
   - Confirmed Water / Fan / Light runs per day (stacked bars with a legend).
   - Scan results per diagnosis, e.g. "Healthy 78% (7 photos)".
4. **Tables:** daily sensor summary, all commands, scans, and quests. They continue onto further pages, with the header repeated.

Every page has the plant and period at the top, and "Page n of N" at the bottom. Charts follow the dataviz rules: one axis per chart, thin lines, a light grid, a legend for multiple series, and the validated palette.

## Deploy

Run `supabase/migrations/20261130130000_plant_daily_stats.sql` once. It adds `plant_daily_stats()`, which summarises readings per day on the server, since sending every 15-second reading would be too much data. Only the plant's owner can read it.

Until the migration runs, the daily graphs use the phone's own record (one soil value per day), and the report says so in its notes.

## Notes

- Times are in the phone's time zone.
- Server scans don't store the scan type yet, so they are listed as tomato leaf, the only trained model so far.
