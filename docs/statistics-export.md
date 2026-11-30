# Statistics export (CUAIst-test)

**Plant tab → Stats → Download statistics.** Choose a period (Today, Last 7 days, Last 30 days, This month or Last 90 days), then:
- **Save file:** Android's Save dialog, e.g. to Downloads or Drive.
- **Share:** email, messaging, and so on.

The file is a CSV that opens in Excel or Google Sheets, for the selected plant.

## What's in the file

| Section | Contents |
|---|---|
| Summary | Plant, crop, period, the care ranges used (from `CropProfile`, flagged if provisional), totals, healthy-scan %, quests and XP |
| Daily sensor summary | Per day: number of readings; soil, temperature and humidity average/min/max and % of readings in range; light average/max and % bright; water level average/min |
| Actuator runs | Each Water / Fan / Light command: time, seconds, status, reason |
| Leaf and fruit scans | Time, scan type, result, confidence, healthy, low confidence |
| Quests and quiz | Completed quests and the daily quiz with XP (account-wide) |

## Deploy

Run `supabase/migrations/20261130130000_plant_daily_stats.sql` once. It adds `plant_daily_stats()`, which summarises readings per day on the server, since sending every 15-second reading would be too much data. Only the plant's owner can read it.

Until the migration runs, the daily summary uses the phone's own record (one soil value per day), and the file says so in its notes. The other sections come from existing tables.

## Notes

- Times are in the phone's time zone.
- Server scans don't store the scan type yet, so they are listed as `tomato_leaf`, the only trained model so far.
- A PDF summary with charts can be added later if the evaluation needs one.
