package com.agriquest.domain.model

/**
 * Cultural management: practical care tasks for each crop and growth stage
 * (support, pruning, feeding, pest and disease prevention).
 *
 * TENTATIVE: general good practice, to be reviewed against the study's sources before evaluation.
 * No chemical products or doses. These tasks can't be checked by sensors, so they give no XP.
 */
object CareGuide {
    enum class Category(val label: String) { WATERING("Watering"), SUPPORT("Support"), PRUNING("Pruning"),
        FEEDING("Feeding"), PROTECTION("Pests & disease"), HARVEST("Harvest") }

    data class Tip(val category: Category, val text: String)

    const val PROVISIONAL = true

    fun tipsFor(species: PlantSpecies, stage: PlantGrowthStage): List<Tip> {
        val common = commonTips(stage)
        val specific = if (species == PlantSpecies.EGGPLANT) eggplantTips(stage) else tomatoTips(stage)
        return specific + common
    }

    private fun commonTips(stage: PlantGrowthStage): List<Tip> = when (stage) {
        PlantGrowthStage.GERMINATION -> listOf(
            Tip(Category.WATERING, "Keep the soil evenly moist but not soggy until the seed sprouts."),
            Tip(Category.PROTECTION, "Use clean pots and fresh potting mix to avoid damping-off."))
        PlantGrowthStage.SEEDLING_SPROUT -> listOf(
            Tip(Category.WATERING, "Water at the base, not over the leaves."),
            Tip(Category.PROTECTION, "Give bright light so seedlings don't stretch, and keep air moving gently."))
        else -> listOf(
            Tip(Category.WATERING, "Water deeply when the soil is dry; avoid wetting the leaves late in the day."),
            Tip(Category.PROTECTION, "Check the undersides of leaves for pests each week; remove badly spotted leaves."))
    }

    private fun tomatoTips(stage: PlantGrowthStage): List<Tip> = when (stage) {
        PlantGrowthStage.GERMINATION -> emptyList()
        PlantGrowthStage.SEEDLING_SPROUT -> listOf(
            Tip(Category.SUPPORT, "Put a stake in now, before the roots spread, so you don't damage them later."))
        PlantGrowthStage.VEGETATIVE_LEAFY -> listOf(
            Tip(Category.SUPPORT, "Tie the main stem loosely to the stake as it grows."),
            Tip(Category.PRUNING, "Pinch off small side shoots (suckers) between the stem and branches."),
            Tip(Category.PRUNING, "Remove the lowest leaves that touch the soil."))
        PlantGrowthStage.FLOWERING -> listOf(
            Tip(Category.FEEDING, "Feed lightly with compost or a balanced organic fertilizer."),
            Tip(Category.SUPPORT, "Gently shake the stem on sunny mornings to help pollination."))
        PlantGrowthStage.FRUITING_HARVEST -> listOf(
            Tip(Category.WATERING, "Keep watering steady; big swings can crack fruit or cause blossom-end rot."),
            Tip(Category.SUPPORT, "Support heavy fruit clusters so branches don't snap."))
        PlantGrowthStage.RIPENING -> listOf(
            Tip(Category.HARVEST, "Pick tomatoes when fully colored and slightly soft to the touch."),
            Tip(Category.PRUNING, "Remove yellowing lower leaves to improve airflow."))
    }

    private fun eggplantTips(stage: PlantGrowthStage): List<Tip> = when (stage) {
        PlantGrowthStage.GERMINATION -> listOf(
            Tip(Category.WATERING, "Eggplant seeds sprout slowly and like warmth; be patient (up to 2 weeks)."))
        PlantGrowthStage.SEEDLING_SPROUT -> listOf(
            Tip(Category.PROTECTION, "Keep seedlings warm and out of cold drafts."))
        PlantGrowthStage.VEGETATIVE_LEAFY -> listOf(
            Tip(Category.SUPPORT, "Add a stake; eggplant stems get heavy once fruit forms."),
            Tip(Category.PRUNING, "Remove leaves touching the soil to reduce disease."))
        PlantGrowthStage.FLOWERING -> listOf(
            Tip(Category.FEEDING, "Feed lightly with compost or a balanced organic fertilizer."),
            Tip(Category.PROTECTION, "Watch for flea beetles (tiny holes in leaves) and remove affected leaves."))
        PlantGrowthStage.FRUITING_HARVEST -> listOf(
            Tip(Category.PRUNING, "Leave a few fruits per plant so each grows to full size."),
            Tip(Category.SUPPORT, "Tie the stem as fruits get heavy."))
        PlantGrowthStage.RIPENING -> listOf(
            Tip(Category.HARVEST, "Harvest while the skin is glossy; dull skin means it's over-ripe."),
            Tip(Category.HARVEST, "Cut the fruit with a little stem rather than pulling it."))
    }
}
