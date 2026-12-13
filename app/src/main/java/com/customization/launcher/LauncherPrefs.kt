package com.customization.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class LauncherPrefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    private var _iconSize by mutableIntStateOf(sp.getInt("iconSize", 58))
    private var _cols by mutableIntStateOf(sp.getInt("cols", 4))
    private var _radius by mutableIntStateOf(sp.getInt("radius", 24))
    private var _labels by mutableStateOf(sp.getBoolean("labels", true))
    private var _dock by mutableStateOf(
        (sp.getString("dock", "") ?: "").split(";").filter { it.isNotBlank() }
    )

    var iconSize: Int
        get() = _iconSize
        set(v) { _iconSize = v; sp.edit().putInt("iconSize", v).apply() }

    var cols: Int
        get() = _cols
        set(v) { _cols = v; sp.edit().putInt("cols", v).apply() }

    /** Corner radius in percent (0 = square, 50 = circle). ~22-24 = iOS look */
    var radius: Int
        get() = _radius
        set(v) { _radius = v; sp.edit().putInt("radius", v).apply() }

    var labels: Boolean
        get() = _labels
        set(v) { _labels = v; sp.edit().putBoolean("labels", v).apply() }

    var dock: List<String>
        get() = _dock
        set(v) { _dock = v; sp.edit().putString("dock", v.joinToString(";")).apply() }

    var askedDefault: Boolean
        get() = sp.getBoolean("askedDefault", false)
        set(v) { sp.edit().putBoolean("askedDefault", v).apply() }
}
