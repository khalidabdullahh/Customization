package com.customization.launcher

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private fun letterOf(label: String): Char =
    label.firstOrNull()?.uppercaseChar()?.takeIf { it in 'A'..'Z' } ?: '#'

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MinimalHome(prefs: LauncherPrefs) {
    val ctx = LocalContext.current
    val apps = AppRepository.apps.value.sortedBy { it.label.lowercase() }
    var all by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val letters = apps.map { letterOf(it.label) }.distinct().sorted()
    val saved = prefs.favourites.split(";").filter { it.isNotEmpty() }
    val favs = saved.mapNotNull { k -> apps.find { it.key == k } }.ifEmpty { apps.take(6) }
    val now by rememberNow()

    BackHandler(all) { all = false }

    fun toggle(app: AppItem) {
        val keys = favs.map { it.key }
        val next = if (app.key in keys) keys - app.key else (keys + app.key).takeLast(8)
        prefs.favourites = next.joinToString(";")
    }

    val theme = MinimalThemes.getOrElse(prefs.theme) { MinimalThemes[0] }
    val photo = if (prefs.photoWallpaper) GlassBackdrop.wallpaper.value else null
    val textColor = if (photo != null) Color.White else theme.text
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let {
            val bars = WindowCompat.getInsetsController(it, view)
            bars.isAppearanceLightStatusBars = theme.light && photo == null
            bars.isAppearanceLightNavigationBars = theme.light && photo == null
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (photo != null) {
            Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        } else ThemeWallpaper(theme)
        Column(
            Modifier.fillMaxSize().systemBarsPadding()
                .pointerInput(Unit) { detectTapGestures(onLongPress = { settings = true }) }
                .padding(start = 32.dp, end = 48.dp, top = 40.dp, bottom = 16.dp)
        ) {
            if (!all) {
                Text(SimpleDateFormat("h:mm", Locale.getDefault()).format(now), color = textColor, fontSize = 64.sp, fontWeight = FontWeight.Light)
                Text(SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now), color = if (photo != null) Color.White else theme.accent, fontSize = 16.sp)
                if (photo == null && theme.scene > 0) Spacer(Modifier.height(24.dp)) else Spacer(Modifier.weight(1f))
            }
            LazyColumn(state = list, modifier = if (all) Modifier.weight(1f) else Modifier) {
                items(if (all) apps else favs, key = { it.key }) { app ->
                    Row(
                        Modifier.fillMaxWidth()
                            .combinedClickable(onClick = { all = false; launchApp(ctx, app) }, onLongClick = { toggle(app) })
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(app.icon, null, Modifier.size(40.dp))
                        Spacer(Modifier.width(20.dp))
                        Text(app.label, color = textColor, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (all && favs.any { it.key == app.key }) Text("  ★", color = textColor)
                    }
                }
            }
            if (!all) Spacer(Modifier.height(64.dp))
        }
        Column(
            Modifier.align(Alignment.CenterEnd).systemBarsPadding().width(36.dp).fillMaxHeight(0.7f)
                .pointerInput(apps) {
                    awaitEachGesture {
                        var change = awaitFirstDown()
                        while (change.pressed) {
                            if (letters.isNotEmpty()) {
                                val i = (change.position.y / size.height * letters.size).toInt().coerceIn(0, letters.lastIndex)
                                all = true
                                val target = apps.indexOfFirst { letterOf(it.label) == letters[i] }
                                scope.launch { list.scrollToItem(target.coerceAtLeast(0)) }
                            }
                            change.consume()
                            change = awaitPointerEvent().changes.first()
                        }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            letters.forEach {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(it.toString(), color = textColor, fontSize = 11.sp)
                }
            }
        }
        if (settings) SettingsDialog(prefs) { settings = false }
    }
}
