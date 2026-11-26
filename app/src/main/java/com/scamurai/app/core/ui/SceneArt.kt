package com.scamurai.app.core.ui

import com.scamurai.app.R
import java.util.Locale

/** Picks one of the bundled illustrations for a destination, product or piece of text. */
object SceneArt {
    data class Destination(val name: String, val area: String, val scene: Int)

    val destinations = listOf(
        Destination("Jaipur", "Rajasthan", R.drawable.scene_jaipur),
        Destination("Goa", "Coast", R.drawable.scene_goa),
        Destination("Varanasi", "Uttar Pradesh", R.drawable.scene_varanasi),
        Destination("Agra", "Uttar Pradesh", R.drawable.scene_agra),
        Destination("Kochi", "Kerala", R.drawable.scene_kerala),
        Destination("Delhi", "National Capital", R.drawable.scene_delhi),
    )

    fun forDestination(name: String?): Int {
        val q = name.orEmpty().lowercase(Locale.ROOT)
        return when {
            listOf("goa", "panaji").any { it in q } -> R.drawable.scene_goa
            listOf("varanasi", "banaras", "kashi").any { it in q } -> R.drawable.scene_varanasi
            listOf("agra", "taj").any { it in q } -> R.drawable.scene_agra
            listOf("kochi", "cochin", "kerala", "alleppey", "munnar").any { it in q } -> R.drawable.scene_kerala
            listOf("delhi", "noida", "gurgaon").any { it in q } -> R.drawable.scene_delhi
            else -> R.drawable.scene_jaipur
        }
    }

    /** Product illustration, or null when nothing fits (callers show an icon tile instead). */
    fun forProduct(text: String?): Int? {
        val q = text.orEmpty().lowercase(Locale.ROOT)
        return when {
            listOf("saree", "sari", "silk", "fabric", "print", "textile").any { it in q } -> R.drawable.scene_saree
            listOf("pashmina", "shawl", "cashmere", "wool", "stole").any { it in q } -> R.drawable.scene_shawl
            listOf("gold", "silver", "ring", "jewel", "gem", "stone", "hallmark", "pearl").any { it in q } -> R.drawable.scene_jewellery
            listOf("phone", "electronic", "charger", "earphone", "headphone", "laptop", "watch", "camera").any { it in q } -> R.drawable.scene_electronics
            else -> null
        }
    }
}
