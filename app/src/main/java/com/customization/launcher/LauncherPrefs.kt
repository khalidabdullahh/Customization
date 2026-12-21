package com.customization.launcher

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.reflect.KProperty

class PrefInt(private val sp: SharedPreferences, private val key: String, def: Int) {
    private var state by mutableIntStateOf(sp.getInt(key, def))
    operator fun getValue(thisRef: Any?, p: KProperty<*>): Int = state
    operator fun setValue(thisRef: Any?, p: KProperty<*>, v: Int) {
        state = v
        sp.edit().putInt(key, v).apply()
    }
}

class PrefBool(private val sp: SharedPreferences, private val key: String, def: Boolean) {
    private var state by mutableStateOf(sp.getBoolean(key, def))
    operator fun getValue(thisRef: Any?, p: KProperty<*>): Boolean = state
    operator fun setValue(thisRef: Any?, p: KProperty<*>, v: Boolean) {
        state = v
        sp.edit().putBoolean(key, v).apply()
    }
}

class PrefStr(private val sp: SharedPreferences, private val key: String, def: String) {
    private var state by mutableStateOf(sp.getString(key, def) ?: def)
    operator fun getValue(thisRef: Any?, p: KProperty<*>): String = state
    operator fun setValue(thisRef: Any?, p: KProperty<*>, v: String) {
        state = v
        sp.edit().putString(key, v).apply()
    }
}

data class Folder(val id: String, val name: String, val keys: List<String>)

class LauncherPrefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    // Home screen
    var minimalHome by PrefBool(sp, "minimalHome", true)
    var theme by PrefInt(sp, "theme", 0)
    var photoWallpaper by PrefBool(sp, "photoWallpaper", false)
    var favourites by PrefStr(sp, "favourites", "")
    var iconSize by PrefInt(sp, "iconSize", 58)
    var cols by PrefInt(sp, "cols", 4)
    var radius by PrefInt(sp, "radius", 24)
    var labels by PrefBool(sp, "labels", true)
    var iconPack by PrefStr(sp, "iconPack", "")
    var askedDefault by PrefBool(sp, "askedDefault", false)
    var askedStorage by PrefBool(sp, "askedStorage", false)
    var glass by PrefBool(sp, "glass_v2", false)
    var squircle by PrefBool(sp, "squircle", true)
    var glassBlur by PrefInt(sp, "glassBlur", 6)

    // Home item order (ids like "a:pkg/activity" or "f:folderId")
    private var orderRaw by PrefStr(sp, "order", "")
    val order: List<String> get() = orderRaw.split(";").filter { it.isNotBlank() }
    fun setOrder(list: List<String>) { orderRaw = list.joinToString(";") }

    // Widgets page
    private var widgetsRaw by PrefStr(sp, "widgets", "")
    val widgetIds: List<Int> get() = widgetsRaw.split(";").mapNotNull { it.toIntOrNull() }
    fun addWidget(id: Int) { widgetsRaw = (widgetIds + id).joinToString(";") }
    fun removeWidget(id: Int) { widgetsRaw = (widgetIds - id).joinToString(";") }

    // Lock screen + AOD
    var lockEnabled by PrefBool(sp, "lockEnabled", false)
    var aodEnabled by PrefBool(sp, "aodEnabled", false)
    var aodSeconds by PrefInt(sp, "aodSeconds", 15)
    var clockSize by PrefInt(sp, "clockSize", 120)
    var clockBold by PrefBool(sp, "clockBold", true)
    var clock24h by PrefBool(sp, "clock24h", false)
    var clockColor by PrefInt(sp, "clockColor", -1)

    // Dock
    private var dockRaw by PrefStr(sp, "dock", "")
    val dock: List<String> get() = dockRaw.split(";").filter { it.isNotBlank() }

    fun addToDock(key: String) {
        if (dock.size >= 4 || key in dock) return
        removeFromFolder(key)
        dockRaw = (dock + key).joinToString(";")
    }

    fun removeFromDock(key: String) {
        dockRaw = (dock - key).joinToString(";")
    }

    fun moveInDock(from: String, to: String) {
        val d = dock.toMutableList()
        val i = d.indexOf(from)
        val j = d.indexOf(to)
        if (i < 0 || j < 0) return
        d[i] = to
        d[j] = from
        dockRaw = d.joinToString(";")
    }

    // Folders
    private var foldersRaw by PrefStr(sp, "folders", "[]")
    val folders: List<Folder> get() = parseFolders(foldersRaw)

    private fun saveFolders(list: List<Folder>) {
        foldersRaw = foldersToJson(list.filter { it.keys.isNotEmpty() })
    }

    fun createFolder(name: String, key: String): String {
        removeFromFolder(key)
        val id = UUID.randomUUID().toString()
        saveFolders(folders + Folder(id, name, listOf(key)))
        return id
    }

    fun addToFolder(id: String, key: String) {
        removeFromFolder(key)
        saveFolders(folders.map { if (it.id == id) it.copy(keys = it.keys + key) else it })
    }

    fun removeFromFolder(key: String) {
        if (folders.none { key in it.keys }) return
        saveFolders(folders.map { it.copy(keys = it.keys - key) })
    }

    fun renameFolder(id: String, name: String) {
        saveFolders(folders.map { if (it.id == id) it.copy(name = name) else it })
    }

    fun deleteFolder(id: String) {
        saveFolders(folders.filter { it.id != id })
    }

    private fun parseFolders(s: String): List<Folder> = try {
        val a = JSONArray(s)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val k = o.getJSONArray("keys")
            Folder(o.getString("id"), o.getString("name"), (0 until k.length()).map { k.getString(it) })
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun foldersToJson(list: List<Folder>): String {
        val arr = JSONArray()
        list.forEach { f ->
            val keys = JSONArray()
            f.keys.forEach { keys.put(it) }
            arr.put(JSONObject().put("id", f.id).put("name", f.name).put("keys", keys))
        }
        return arr.toString()
    }
}
