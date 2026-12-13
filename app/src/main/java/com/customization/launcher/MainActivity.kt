package com.customization.launcher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat

data class AppItem(
    val label: String,
    val pkg: String,
    val activity: String,
    val icon: ImageBitmap
) {
    val key: String get() = "$pkg/$activity"
}

fun loadApps(ctx: Context): List<AppItem> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map { ri ->
            AppItem(
                label = ri.loadLabel(pm).toString(),
                pkg = ri.activityInfo.packageName,
                activity = ri.activityInfo.name,
                icon = ri.loadIcon(pm).toBitmap(160, 160).asImageBitmap()
            )
        }
        .sortedBy { it.label.lowercase() }
}

fun launchApp(ctx: Context, app: AppItem) {
    val i = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setClassName(app.pkg, app.activity)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    try { ctx.startActivity(i) } catch (_: Exception) {}
}

class MainActivity : ComponentActivity() {
    private val apps = mutableStateOf<List<AppItem>>(emptyList())
    private lateinit var prefs: LauncherPrefs

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = LauncherPrefs(this)
        setContent { LauncherScreen(apps.value, prefs) }
        askToBeDefaultHome()
    }

    override fun onResume() {
        super.onResume()
        Thread {
            val list = loadApps(this)
            runOnUiThread { apps.value = list }
        }.start()
    }

    private fun askToBeDefaultHome() {
        if (prefs.askedDefault) return
        val rm = getSystemService(Context.ROLE_SERVICE) as RoleManager
        if (rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
            prefs.askedDefault = true
            roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LauncherScreen(apps: List<AppItem>, prefs: LauncherPrefs) {
    var showSettings by remember { mutableStateOf(false) }
    val dockKeys = prefs.dock
    val dockApps = dockKeys.mapNotNull { k -> apps.find { it.key == k } }
    val rows = 6
    val pageSize = prefs.cols * rows
    val pages = apps.filter { it.key !in dockKeys }
        .chunked(pageSize)
        .ifEmpty { listOf(emptyList()) }
    val pagerState = rememberPagerState(pageCount = { pages.size })

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(onLongPress = { showSettings = true })
                }
        ) { p ->
            Column(Modifier.fillMaxSize()) {
                pages[p].chunked(prefs.cols).forEach { rowApps ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                    ) {
                        rowApps.forEach { app ->
                            AppIcon(
                                app, prefs, inDock = false,
                                onSettings = { showSettings = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(prefs.cols - rowApps.size) {
                            Box(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // page indicator
        if (pages.size > 1) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(pages.size) { i ->
                    Box(
                        Modifier
                            .padding(3.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (i == pagerState.currentPage) Color.White
                                else Color.White.copy(alpha = 0.4f)
                            )
                    )
                }
            }
        }

        // dock
        if (dockApps.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(Color.White.copy(alpha = 0.25f))
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                dockApps.forEach { app ->
                    AppIcon(app, prefs, inDock = true, onSettings = { showSettings = true })
                }
            }
        }
    }

    if (showSettings) SettingsDialog(prefs) { showSettings = false }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIcon(
    app: AppItem,
    prefs: LauncherPrefs,
    inDock: Boolean,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }

    Column(
        modifier.combinedClickable(
            onClick = { launchApp(ctx, app) },
            onLongClick = { menu = true }
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            bitmap = app.icon,
            contentDescription = app.label,
            modifier = Modifier
                .size(prefs.iconSize.dp)
                .clip(RoundedCornerShape(percent = prefs.radius))
        )
        if (prefs.labels && !inDock) {
            Text(
                app.label,
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (inDock) {
                DropdownMenuItem(
                    text = { Text("Remove from dock") },
                    onClick = { prefs.dock = prefs.dock - app.key; menu = false }
                )
            } else if (prefs.dock.size < 4) {
                DropdownMenuItem(
                    text = { Text("Add to dock") },
                    onClick = { prefs.dock = prefs.dock + app.key; menu = false }
                )
            }
            DropdownMenuItem(
                text = { Text("App info") },
                onClick = {
                    menu = false
                    ctx.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${app.pkg}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            )
            DropdownMenuItem(
                text = { Text("Uninstall") },
                onClick = {
                    menu = false
                    ctx.startActivity(
                        Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            )
            DropdownMenuItem(
                text = { Text("Launcher settings") },
                onClick = { menu = false; onSettings() }
            )
        }
    }
}

@Composable
fun SettingsDialog(prefs: LauncherPrefs, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Launcher settings") },
        text = {
            Column {
                Text("Icon size: ${prefs.iconSize}dp")
                Slider(
                    value = prefs.iconSize.toFloat(),
                    onValueChange = { prefs.iconSize = it.toInt() },
                    valueRange = 40f..80f
                )
                Text("Columns: ${prefs.cols}")
                Slider(
                    value = prefs.cols.toFloat(),
                    onValueChange = { prefs.cols = it.toInt() },
                    valueRange = 3f..6f,
                    steps = 2
                )
                Text("Icon roundness: ${prefs.radius}%")
                Slider(
                    value = prefs.radius.toFloat(),
                    onValueChange = { prefs.radius = it.toInt() },
                    valueRange = 0f..50f
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Show labels", modifier = Modifier.weight(1f))
                    Switch(checked = prefs.labels, onCheckedChange = { prefs.labels = it })
                }
            }
        }
    )
}
