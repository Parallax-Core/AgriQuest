package com.agriquest.domain.model

/** The kinds of plant a player can grow. Both follow the same stages and care. Stored in plants.cultivar. */
enum class PlantSpecies(val key: String, val label: String) {
    TOMATO("tomato", "Tomato"),
    EGGPLANT("eggplant", "Eggplant");

    companion object {
        fun fromKey(key: String?) = entries.firstOrNull { it.key == key } ?: TOMATO
    }
}

/**
 * Default plants per account, used until the server's setting is read (or if the server is older).
 * The real limit is the server setting app_settings.max_plants_per_account, so it can be raised
 * without an app update (see supabase/migrations/20261130120000_adjustable_plant_limit.sql).
 */
const val MAX_PLANTS_PER_ACCOUNT = 2
