package com.liquidglass.launcher.data.apps

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream

@Immutable
data class IconPackInfo(val packageName: String, val label: String)

/**
 * Discovers and parses third-party icon packs (ADW / GO / Nova conventions, appfilter.xml).
 */
class IconPackManager(context: Context) {

    private val appContext = context.applicationContext
    private val pm = appContext.packageManager
    private val lock = Mutex()
    private val loaded = HashMap<String, LoadedIconPack>()
    private val failed = HashSet<String>()

    suspend fun discoverPacks(): List<IconPackInfo> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, IconPackInfo>()
        for (action in PACK_ACTIONS) {
            val intent = Intent(action)
            val list = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(intent, PackageManager.GET_META_DATA)
                }
            } catch (e: RuntimeException) {
                emptyList()
            }
            for (info in list) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg in found) continue
                val label = try {
                    info.activityInfo.applicationInfo.loadLabel(pm).toString()
                } catch (e: RuntimeException) {
                    pkg
                }
                found[pkg] = IconPackInfo(pkg, label)
            }
        }
        found.values.sortedBy { it.label.lowercase() }
    }

    /** Returns the parsed pack, or null if it is missing or unreadable. Cached per package. */
    suspend fun load(packageName: String): LoadedIconPack? {
        lock.withLock {
            loaded[packageName]?.let { return it }
            if (packageName in failed) return null
        }
        val parsed = withContext(Dispatchers.IO) { parse(packageName) }
        lock.withLock {
            if (parsed != null) loaded[packageName] = parsed else failed += packageName
        }
        return parsed
    }

    /** Pack updated / removed: drop cached parse results. */
    suspend fun onPackageChanged(packageName: String) {
        lock.withLock {
            loaded.remove(packageName)
            failed.remove(packageName)
        }
    }

    private fun parse(packageName: String): LoadedIconPack? {
        val res = try {
            pm.getResourcesForApplication(packageName)
        } catch (e: PackageManager.NameNotFoundException) {
            return null
        }
        val mapping = HashMap<String, String>()
        val packageFallback = HashMap<String, String>()
        val backs = ArrayList<String>()
        var upon: String? = null
        var mask: String? = null
        var scale = 1f

        fun handle(parser: XmlPullParser) {
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "item" -> {
                            val component = parser.getAttributeValue(null, "component")
                            val drawable = parser.getAttributeValue(null, "drawable")
                            val cn = component?.let(::parseComponent)
                            if (cn != null && !drawable.isNullOrBlank()) {
                                mapping.putIfAbsent(cn.flattenToString(), drawable)
                                packageFallback.putIfAbsent(cn.packageName, drawable)
                            }
                        }
                        "iconback" -> for (i in 0 until parser.attributeCount) {
                            parser.getAttributeValue(i)?.takeIf { it.isNotBlank() }?.let(backs::add)
                        }
                        "iconupon" -> upon = parser.getAttributeValue(null, "img1") ?: upon
                        "iconmask" -> mask = parser.getAttributeValue(null, "img1") ?: mask
                        "scale" -> scale = parser.getAttributeValue(null, "factor")?.toFloatOrNull() ?: scale
                    }
                }
                event = parser.next()
            }
        }

        try {
            @SuppressLint("DiscouragedApi")
            val xmlId = res.getIdentifier("appfilter", "xml", packageName)
            if (xmlId != 0) {
                res.getXml(xmlId).use { handle(it) }
            } else {
                openAsset(res, "appfilter.xml")?.use { stream ->
                    val parser = XmlPullParserFactory.newInstance().newPullParser()
                    parser.setInput(stream, "UTF-8")
                    handle(parser)
                } ?: return null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Cannot parse icon pack $packageName", e)
            return null
        }
        return LoadedIconPack(
            packageName = packageName,
            resources = res,
            componentMap = mapping,
            packageMap = packageFallback,
            iconBacks = backs,
            iconUpon = upon,
            iconMask = mask,
            scale = scale.coerceIn(0.3f, 1.2f),
        )
    }

    private fun openAsset(res: Resources, name: String): InputStream? = try {
        res.assets.open(name)
    } catch (e: java.io.IOException) {
        null
    }

    private fun parseComponent(raw: String): ComponentName? {
        val inner = raw.removePrefix("ComponentInfo{").removeSuffix("}").trim()
        val slash = inner.indexOf('/')
        if (slash <= 0 || slash == inner.lastIndex) return null
        val pkg = inner.substring(0, slash)
        val cls = inner.substring(slash + 1).let { if (it.startsWith(".")) pkg + it else it }
        return ComponentName(pkg, cls)
    }

    companion object {
        private const val TAG = "IconPackManager"
        val PACK_ACTIONS = listOf(
            "org.adw.launcher.THEMES",
            "com.gau.go.launcherex.theme",
            "com.novalauncher.THEME",
            "com.teslacoilsw.launcher.THEME",
        )
    }
}

class LoadedIconPack(
    val packageName: String,
    private val resources: Resources,
    private val componentMap: Map<String, String>,
    private val packageMap: Map<String, String>,
    private val iconBacks: List<String>,
    private val iconUpon: String?,
    @Suppress("unused") private val iconMask: String?,
    val scale: Float,
) {
    val hasBackgrounds: Boolean get() = iconBacks.isNotEmpty()

    fun drawableFor(component: ComponentName): Drawable? {
        val name = componentMap[component.flattenToString()] ?: packageMap[component.packageName] ?: return null
        return drawable(name)
    }

    fun backFor(seed: Int): Drawable? {
        if (iconBacks.isEmpty()) return null
        return drawable(iconBacks[Math.floorMod(seed, iconBacks.size)])
    }

    fun upon(): Drawable? = iconUpon?.let(::drawable)

    @SuppressLint("DiscouragedApi")
    private fun drawable(name: String): Drawable? {
        return try {
            var id = resources.getIdentifier(name, "drawable", packageName)
            if (id == 0) id = resources.getIdentifier(name, "mipmap", packageName)
            if (id == 0) null else resources.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null)
        } catch (e: Resources.NotFoundException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }
    }
}
