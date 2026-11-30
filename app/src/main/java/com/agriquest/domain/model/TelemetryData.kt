package com.agriquest.domain.model

/**
 * Domain model representing IoT Telemetry Data collected from plant sensors.
 *
 * @param soilMoisture Soil moisture percentage (0.0% to 100.0%)
 * @param airTemperature Air temperature in degrees Celsius (°C)
 * @param relativeHumidity Relative humidity percentage (0.0% to 100.0%)
 * @param lightIntensity Light intensity in Lux
 *
 * A value is Float.NaN when the device has no sensor for it (the current ESP32 only measures soil
 * moisture); the UI shows "—" for those.
 */
data class TelemetryData(
    val soilMoisture: Float = 26.0f,
    val airTemperature: Float = 24.5f,
    val relativeHumidity: Float = 62.0f,
    val lightIntensity: Float = 14200.0f,
    /** Which crop these readings belong to; its [CropProfile] decides what counts as optimal or dry. */
    val crop: PlantSpecies = PlantSpecies.TOMATO
) {
    /** Care ranges for this plant's crop (see CropProfile). */
    val profile: CropProfile get() = CropProfile.of(crop)

    companion object {
        // Tomato defaults, kept for older code paths. Per-plant checks use [profile].
        // Soil moisture is estimated VWC (%) from the Nov 2026 calibration; the sensor tops out at 30%.
        const val MIN_OPTIMAL_SOIL_MOISTURE = 22.0f
        const val MAX_OPTIMAL_SOIL_MOISTURE = 30.0f

        const val MIN_OPTIMAL_AIR_TEMP = 21.0f
        const val MAX_OPTIMAL_AIR_TEMP = 28.0f

        const val MIN_OPTIMAL_HUMIDITY = 50.0f
        const val MAX_OPTIMAL_HUMIDITY = 70.0f

        const val MIN_OPTIMAL_LIGHT_LUX = 10000.0f
        const val MAX_OPTIMAL_LIGHT_LUX = 50000.0f

        /** Below this soil moisture (%) the app alerts the user and enables the Water Plant button. */
        const val WATERING_THRESHOLD = 22.0f   // paper 3.8.2: lower limit of 22% VWC
    }

    /** True when the soil is dry enough to water (below [WATERING_THRESHOLD]). False if there is no reading. */
    val needsWatering: Boolean
        get() = soilMoisture.isFinite() && soilMoisture < profile.wateringBelow

    /** Same readings with any missing (NaN) value replaced by the default, e.g. before the simulator continues from them. */
    fun withMissingFilled(): TelemetryData {
        val defaults = TelemetryData()
        fun Float.orDefault(default: Float) = if (isFinite()) this else default
        return TelemetryData(soilMoisture.orDefault(defaults.soilMoisture), airTemperature.orDefault(defaults.airTemperature),
            relativeHumidity.orDefault(defaults.relativeHumidity), lightIntensity.orDefault(defaults.lightIntensity), crop)
    }

    /** Returns whether soil moisture is within optimal range (22-30% VWC). */
    val isSoilMoistureOptimal: Boolean
        get() = soilMoisture in profile.soilMoisture

    /** Returns whether air temperature is within optimal range (21°C - 28°C). */
    val isAirTemperatureOptimal: Boolean
        get() = airTemperature in profile.airTemperature

    /** Returns whether relative humidity is within optimal range (50% - 70%). */
    val isHumidityOptimal: Boolean
        get() = relativeHumidity in profile.humidity

    /** Returns whether light intensity is within optimal range (>10000 Lux). */
    val isLightIntensityOptimal: Boolean
        get() = lightIntensity >= profile.minLightLux

    /** Overall optimal status across all parameters. */
    val isOverallOptimal: Boolean
        get() = isSoilMoistureOptimal && isAirTemperatureOptimal && isHumidityOptimal && isLightIntensityOptimal

    /** Status summary text helper. */
    val statusSummary: String
        get() = when {
            isOverallOptimal -> "All sensor parameters are in optimal range."
            !isSoilMoistureOptimal && soilMoisture < profile.soilMoisture.start -> "Soil moisture low ($soilMoisture%)."
            !isSoilMoistureOptimal && soilMoisture > profile.soilMoisture.endInclusive -> "Soil is over-saturated ($soilMoisture%)."
            !isAirTemperatureOptimal -> "Temperature out of optimal bounds ($airTemperature°C)."
            !isHumidityOptimal -> "Humidity out of optimal bounds ($relativeHumidity%)."
            !isLightIntensityOptimal -> "Light intensity out of optimal bounds ($lightIntensity Lux)."
            else -> "Sub-optimal telemetry values detected."
        }
}
