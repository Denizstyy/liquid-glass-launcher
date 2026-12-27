package com.liquidglass.launcher.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration

/** Smallest side, in dp, from which a screen has room for the home screen both ways up. */
private const val TABLET_WIDTH = 600

/** A phone stays upright unless the user lets it turn: held sideways, a home page has no room for its rows. */
fun orientationFor(config: Configuration, autoRotate: Boolean): Int =
    if (autoRotate || config.smallestScreenWidthDp >= TABLET_WIDTH) {
        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    } else {
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

fun Activity.applyOrientation(autoRotate: Boolean) {
    val wanted = orientationFor(resources.configuration, autoRotate)
    if (requestedOrientation != wanted) requestedOrientation = wanted
}
