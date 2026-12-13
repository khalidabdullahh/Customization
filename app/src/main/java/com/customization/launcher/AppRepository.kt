package com.customization.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream

data class AppItem(
    val label: String,
    val pkg: String,
    val activity: String,
    val icon: ImageBitmap,
    val category: Int
) {
    val key: String get() = "$pkg/$activity"
}

data class IconPack(val pkg: String, val label: String)

private class PackData(val pkg: String, val res: Resources, val map: Map<String, String>)

object AppRepository {
    val apps = mutableStateOf<List<AppItem>>(emptyList())

    private val packActions = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.gau.go.launcherex.theme",
        "com.anddoes.launcher.THEME"
    )

    fun iconPacks(ctx: Context): List<IconPack> {
        val pm = ctx.packageManager
        val found = LinkedHashMap<String, IconPack>()
        for (action in packActions) {
            pm.queryIntentActivities(Intent(action), 0).forEach { ri ->
                val p = ri.activityInfo.packageName
                if (!found.containsKey(p)) found[p] = IconPack(p, ri.loadLabel(pm).toString())
            }
        }
        return found.values.toList()
    }

    fun reload(ctx: Context, prefs: LauncherPrefs) {
        val app = ctx.applicationContext
        val pack = prefs.iconPack
        Thread {
            val list = try { load(app, pack) } catch (e: Exception) { emptyList() }
            Handler(Looper.getMainLooper()).post { if (list.isNotEmpty()) apps.value = list }
        }.start()
    }

    private fun load(ctx: Context, pack: String): List<AppItem> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val packData = if (pack.isNotEmpty()) readPack(ctx, pack) else null
        return pm.queryIntentActivities(intent, 0).map { ri ->
            val key = "${ri.activityInfo.packageName}/${ri.activityInfo.name}"
            val bmp = customIcon(ctx, key)
                ?: packIcon(packData, key)
                ?: ri.loadIcon(pm).toBitmap(160, 160)
            AppItem(
                label = ri.loadLabel(pm).toString(),
                pkg = ri.activityInfo.packageName,
                activity = ri.activityInfo.name,
                icon = bmp.asImageBitmap(),
                category = ri.activityInfo.applicationInfo.category
            )
        }.sortedBy { it.label.lowercase() }
    }

    // ---------- Icon packs ----------

    private fun readPack(ctx: Context, pack: String): PackData? = try {
        val res = ctx.packageManager.getResourcesForApplication(pack)
        val id = res.getIdentifier("appfilter", "xml", pack)
        val parser: XmlPullParser = if (id != 0) {
            res.getXml(id)
        } else {
            val p = android.util.Xml.newPullParser()
            p.setInput(res.assets.open("appfilter.xml"), null)
            p
        }
        val map = HashMap<String, String>()
        val regex = Regex("ComponentInfo\\{([^/]+)/([^}]+)\\}")
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && parser.name == "item") {
                val comp = parser.getAttributeValue(null, "component")
                val drawable = parser.getAttributeValue(null, "drawable")
                if (comp != null && drawable != null) {
                    val m = regex.find(comp)
                    if (m != null) {
                        val p = m.groupValues[1]
                        var a = m.groupValues[2]
                        if (a.startsWith(".")) a = p + a
                        map["$p/$a"] = drawable
                    }
                }
            }
            ev = parser.next()
        }
        PackData(pack, res, map)
    } catch (e: Exception) {
        null
    }

    private fun packIcon(data: PackData?, key: String): Bitmap? {
        if (data == null) return null
        val name = data.map[key] ?: return null
        val id = data.res.getIdentifier(name, "drawable", data.pkg)
        if (id == 0) return null
        return try {
            data.res.getDrawable(id, null).toBitmap(160, 160)
        } catch (e: Exception) {
            null
        }
    }

    // ---------- Custom per-app icons ----------

    private fun iconFile(ctx: Context, key: String): File =
        File(File(ctx.filesDir, "icons"), key.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".png")

    private fun customIcon(ctx: Context, key: String): Bitmap? {
        val f = iconFile(ctx, key)
        return if (f.exists()) BitmapFactory.decodeFile(f.path) else null
    }

    fun saveCustomIcon(ctx: Context, key: String, uri: Uri) {
        try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bm = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return
            val s = minOf(bm.width, bm.height)
            val crop = Bitmap.createBitmap(bm, (bm.width - s) / 2, (bm.height - s) / 2, s, s)
            val out = Bitmap.createScaledBitmap(crop, 192, 192, true)
            val f = iconFile(ctx, key)
            f.parentFile?.mkdirs()
            FileOutputStream(f).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: Exception) {
        }
    }

    fun resetCustomIcon(ctx: Context, key: String) {
        iconFile(ctx, key).delete()
    }

    // ---------- App Library categories ----------

    fun categoryName(c: Int): String = when (c) {
        ApplicationInfo.CATEGORY_GAME -> "Games"
        ApplicationInfo.CATEGORY_AUDIO -> "Music"
        ApplicationInfo.CATEGORY_VIDEO -> "Entertainment"
        ApplicationInfo.CATEGORY_IMAGE -> "Photo & Video"
        ApplicationInfo.CATEGORY_SOCIAL -> "Social"
        ApplicationInfo.CATEGORY_NEWS -> "News"
        ApplicationInfo.CATEGORY_MAPS -> "Travel & Maps"
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> "Utilities"
        else -> "Other"
    }
}
