package com.liquidglass.launcher.data.search

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import com.liquidglass.launcher.model.WebEngine

object WebSearch {
    /** What to try, in this order: not every phone has an app for the first. */
    fun intents(engine: WebEngine, query: String): List<Intent> {
        fun page(url: String) = Intent(Intent.ACTION_VIEW, url.replace("%s", Uri.encode(query)).toUri())
        val url = engine.url ?: return listOf(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query), page(checkNotNull(WebEngine.GOOGLE.url)))
        return listOf(page(url))
    }
}
