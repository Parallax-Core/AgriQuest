package com.agriquest.domain.model

/**
 * Care ranges and growth timeline for one crop. This is the one place to change them:
 * alerts, the Water button, quests, growth stages, the plant art and the statistics all read from here.
 *
 * Values marked [provisional] are placeholders until the study's Table 2.1 is ready.
 *
 * @param soilMoisture optimal soil moisture, % VWC (the calibrated sensor tops out at 30%)
 * @param wateringBelow the Water button and dry-soil alert turn on below this soil moisture
 * @param airTemperature optimal air temperature, °C
 * @param humidity optimal relative humidity, %
 * @param minLightLux bright-light threshold, lux
 * @param stageStartDays first day of each [PlantGrowthStage], in order (germination first, always 0)
 * @param seedOnlyUntilDay the art shows only a seed in the soil up to this day
 * @param expectedHarvestDay typical first harvest, days after sowing
 */
data class CropProfile(
    val species: PlantSpecies,
    val soilMoisture: ClosedFloatingPointRange<Float>,
    val wateringBelow: Float,
    val airTemperature: ClosedFloatingPointRange<Float>,
    val humidity: ClosedFloatingPointRange<Float>,
    val minLightLux: Float,
    val stageStartDays: List<Int>,
    val seedOnlyUntilDay: Int,
    val expectedHarvestDay: Int,
    val provisional: Boolean,
    val source: String
) {
    init {
        require(stageStartDays.size == PlantGrowthStage.entries.size && stageStartDays.first() == 0 &&
            stageStartDays.zipWithNext().all { (a, b) -> a < b }) { "stageStartDays must start at 0 and increase" }
    }

    fun startDay(stage: PlantGrowthStage): Int = stageStartDays[stage.stageLevel]

    /** "Days 10-27" for each stage; the last one ends at the expected harvest. */
    fun timelineText(stage: PlantGrowthStage): String {
        val start = startDay(stage)
        val next = stageStartDays.getOrNull(stage.stageLevel + 1)
        return if (next != null) "Days $start-${next - 1}" else "Days $start-$expectedHarvestDay+"
    }

    fun stageForDay(days: Int): PlantGrowthStage =
        PlantGrowthStage.entries.lastOrNull { days >= startDay(it) } ?: PlantGrowthStage.GERMINATION

    companion object {
        val TOMATO = CropProfile(
            species = PlantSpecies.TOMATO,
            soilMoisture = 22f..30f, wateringBelow = 22f,       // paper 3.8.2: lower limit 22% VWC
            airTemperature = 21f..28f, humidity = 50f..70f, minLightLux = 10_000f,
            stageStartDays = listOf(0, 10, 28, 56, 70, 105), seedOnlyUntilDay = 4, expectedHarvestDay = 120,
            provisional = false, source = "Current app values (paper thresholds)"
        )

        /** PROVISIONAL: typical eggplant values until Table 2.1 is ready. Eggplant grows slower than tomato. */
        val EGGPLANT = CropProfile(
            species = PlantSpecies.EGGPLANT,
            soilMoisture = 22f..30f, wateringBelow = 22f,       // same calibrated soil sensor as tomato
            airTemperature = 21f..30f, humidity = 50f..65f, minLightLux = 10_000f,
            stageStartDays = listOf(0, 14, 42, 70, 85, 115), seedOnlyUntilDay = 6, expectedHarvestDay = 130,
            provisional = true, source = "Provisional; replace with Table 2.1"
        )

        fun of(species: PlantSpecies): CropProfile = when (species) {
            PlantSpecies.TOMATO -> TOMATO
            PlantSpecies.EGGPLANT -> EGGPLANT
        }
    }
}
