package com.liquidglass.launcher.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class GridPreset(val columns: Int, val rows: Int, val label: String) {
    GRID_4X5(4, 5, "4 × 5"),
    GRID_4X6(4, 6, "4 × 6"),
    GRID_5X6(5, 6, "5 × 6"),
    GRID_5X7(5, 7, "5 × 7"),
    GRID_6X7(6, 7, "6 × 7"),
}

@Immutable
data class GridConfig(val columns: Int, val rows: Int) {
    /** The dock holds as many apps as a page row, like iOS. */
    val dockCapacity: Int get() = columns

    companion object {
        fun from(preset: GridPreset): GridConfig = GridConfig(preset.columns, preset.rows)
    }
}

fun GridPreset.toConfig(): GridConfig = GridConfig.from(this)
