package com.liquidglass.launcher.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/** Folder contents. Order of [appKeys] is the order shown in the folder. */
@Immutable
@Serializable
data class FolderItem(
    val id: String,
    val name: String,
    val appKeys: List<String>,
    /** Null for plain glass. */
    val color: AccentColor? = null,
)
