package com.liquidglass.desktop.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class DockPosition(val displayName: String) {
    BOTTOM("Alt"), LEFT("Sol"), RIGHT("Sağ");

    val vertical: Boolean get() = this != BOTTOM
}

/** When the dock leaves the screen by itself. Wayland does not tell where windows are, so not when one touches it. */
@Serializable
enum class DockHide(val displayName: String) {
    NEVER("Hiçbir zaman"),
    MAXIMIZED("Pencere büyütülünce"),
    ALWAYS("Her zaman"),
}

@Serializable
enum class DockDots(val displayName: String) { DOTS("Nokta"), SQUARES("Kare"), DASHES("Tire"), LINE("Çizgi") }

/** What a click on an app's icon does. */
@Serializable
enum class DockAction(val displayName: String) {
    CYCLE_OR_MINIMIZE("Öne getir, küçült"),
    CYCLE("Pencereler arasında geç"),
    WINDOW_LIST("Pencere listesi"),
    NEW_WINDOW("Yeni pencere"),
    MINIMIZE_ALL("Hepsini küçült"),
    CLOSE_ALL("Hepsini kapat"),
    NOTHING("Hiçbir şey"),
}

@Serializable
enum class DockScroll(val displayName: String) { WINDOWS("Pencere değiştir"), DESKTOPS("Masaüstü değiştir"), NOTHING("Hiçbir şey") }

@Serializable
enum class DockAppsButton(val displayName: String) { START("Başta"), END("Sonda"), HIDDEN("Gizli") }

/** The panel of the desktop session. Saved as one group, so a broken value never costs other settings. */
@Immutable
@Serializable
data class DockSettings(
    val position: DockPosition = DockPosition.BOTTOM,
    /** As long as its content and centred, instead of edge to edge. */
    val floating: Boolean = false,
    /** The largest size; icons shrink when they do not all fit. */
    val iconSize: Int = 26,
    /** 0 = only the glass, 1 = almost solid. */
    val opacity: Float = 0.08f,
    /** Darker behind maximised windows. */
    val dynamicOpacity: Boolean = false,
    /** "#RRGGBB", or null for the theme's glass. */
    val color: String? = null,
    val margin: Int = 5,
    val corner: Int = 16,
    val hide: DockHide = DockHide.NEVER,
    val showDelayMs: Int = 150,
    val animationMs: Int = 180,
    /** Maximised windows stop at the dock; only when it never hides. */
    val reserveSpace: Boolean = true,
    val dots: DockDots = DockDots.DOTS,
    /** "#RRGGBB", or null for the accent color. */
    val dotColor: String? = null,
    val showTitles: Boolean = true,
    val click: DockAction = DockAction.CYCLE_OR_MINIMIZE,
    val middleClick: DockAction = DockAction.NEW_WINDOW,
    val shiftClick: DockAction = DockAction.NEW_WINDOW,
    val shiftMiddleClick: DockAction = DockAction.CLOSE_ALL,
    val scroll: DockScroll = DockScroll.WINDOWS,
    val showPinned: Boolean = true,
    val showRunning: Boolean = true,
    val appsButton: DockAppsButton = DockAppsButton.START,
    val showTrash: Boolean = true,
    val showDrives: Boolean = true,
    val showNetworkDrives: Boolean = true,
    val showBadges: Boolean = true,
    val showProgress: Boolean = true,
    /** Super+1..9 and Super+Q. */
    val numberKeys: Boolean = true,
) {
    /** Room for an icon with its dots, across the dock. */
    val crossSize: Int get() = (iconSize + 14).coerceAtLeast(34)

    /** How much of the screen edge the dock takes. */
    val thickness: Int get() = crossSize + 4 + 2 * margin

    val hides: Boolean get() = hide != DockHide.NEVER

    fun sanitized(): DockSettings = copy(
        iconSize = iconSize.coerceIn(MIN_ICON, MAX_ICON),
        opacity = opacity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0.08f,
        color = normalizeHexColor(color),
        dotColor = normalizeHexColor(dotColor),
        margin = margin.coerceIn(0, 20),
        corner = corner.coerceIn(0, 32),
        showDelayMs = showDelayMs.coerceIn(0, 1_000),
        animationMs = animationMs.coerceIn(0, 600),
    )

    companion object {
        const val MIN_ICON = 16
        const val MAX_ICON = 64
    }
}
