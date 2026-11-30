package com.agriquest.domain.model

/**
 * What the player is scanning. Each type needs its own trained AI model; only the tomato leaf model
 * exists so far, so the others are shown as "Coming soon" and never sent to the server.
 * When a model is ready, set [modelReady] to true (and deploy it on the AI server).
 */
enum class ScanType(val key: String, val label: String, val species: PlantSpecies, val isFruit: Boolean, val modelReady: Boolean) {
    TOMATO_LEAF("tomato_leaf", "Tomato leaf", PlantSpecies.TOMATO, isFruit = false, modelReady = true),
    TOMATO_FRUIT("tomato_fruit", "Tomato fruit", PlantSpecies.TOMATO, isFruit = true, modelReady = false),
    EGGPLANT_LEAF("eggplant_leaf", "Eggplant leaf", PlantSpecies.EGGPLANT, isFruit = false, modelReady = false),
    EGGPLANT_FRUIT("eggplant_fruit", "Eggplant fruit", PlantSpecies.EGGPLANT, isFruit = true, modelReady = false);

    /** "leaf" or "fruit", for photo tips. */
    val part: String get() = if (isFruit) "fruit" else "leaf"

    companion object {
        fun fromKey(key: String?): ScanType = entries.firstOrNull { it.key == key } ?: TOMATO_LEAF
        /** The leaf scan for a plant's crop (the usual first choice). */
        fun leafOf(species: PlantSpecies): ScanType = if (species == PlantSpecies.EGGPLANT) EGGPLANT_LEAF else TOMATO_LEAF
    }
}
