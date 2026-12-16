package com.wojtek.jagiellonskie.domain.model

enum class ShoppingCategory(
    val key: String,
    val labelPl: String,
) {
    PRODUCE("produce", "Warzywa i owoce"),
    DAIRY("dairy", "Nabiał"),
    BAKERY("bakery", "Pieczywo"),
    MEAT("meat", "Mięso i ryby"),
    PANTRY("pantry", "Spiżarnia"),
    HOUSEHOLD("household", "Chemia i dom"),
    OTHER("other", "Inne");

    companion object {
        fun fromKey(key: String?): ShoppingCategory? {
            if (key.isNullOrBlank()) return null
            val normalized = key.trim().lowercase()
            return entries.firstOrNull {
                it.key == normalized || it.labelPl.lowercase() == normalized
            }
        }
    }
}
