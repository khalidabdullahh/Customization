package com.customization.launcher

import android.Manifest
import android.app.Activity
import android.app.ActivityOptions
import android.app.role.RoleManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

sealed interface HomeItem {
    val id: String

    data class App(val app: AppItem) : HomeItem {
        override val id: String get() = "a:${app.key}"
    }

    data class Fold(val folder: Folder, val apps: List<AppItem>) : HomeItem {
        override val id: String get() = "f:${folder.id}"
    }
}

enum class IconMode { HOME, DOCK, FOLDER }

class HomeActions(
    val openSettings: () -> Unit,
    val changeIcon: (AppItem) -> Unit,
    val resetIcon: (AppItem) -> Unit,
    val addToFolder: (AppItem) -> Unit,
    val renameFolder: (Folder) -> Unit,
    val showMenu: (AppItem, IconMode) -> Unit,
    val showFolderMenu: (Folder) -> Unit
)

class DragController {
    val bounds = HashMap<String, Rect>()
    var dockRect: Rect? = null
    var dragId by mutableStateOf<String?>(null)
    var pos by mutableStateOf(Offset.Zero)
    var moved = 0f
}

fun launchApp(ctx: Context, app: AppItem, from: Rect? = null) {
    val i = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setClassName(app.pkg, app.activity)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    val opts = try {
        val act = ctx as? Activity
        if (from != null && act != null) {
            ActivityOptions.makeScaleUpAnimation(
                act.window.decorView,
                from.left.toInt(), from.top.toInt(),
                from.width.toInt().coerceAtLeast(1), from.height.toInt().coerceAtLeast(1)
            ).toBundle()
        } else null
    } catch (e: Exception) {
        null
    }
    try { ctx.startActivity(i, opts) } catch (_: Exception) {}
}

class MainActivity : ComponentActivity() {
    lateinit var prefs: LauncherPrefs
    lateinit var widgetHost: AppWidgetHost
    lateinit var widgetMgr: AppWidgetManager
    private var pendingId = -1
    private var pendingInfo: AppWidgetProviderInfo? = null

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { askStorage() }

    private val storageLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            GlassBackdrop.load(this, prefs)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = LauncherPrefs(this)
        widgetHost = AppWidgetHost(applicationContext, HOST_ID)
        widgetMgr = AppWidgetManager.getInstance(this)
        GlassBackdrop.load(this, prefs)
        setContent { AppTheme { if (prefs.minimalHome) MinimalHome(prefs) else LauncherScreen(prefs) } }
        if (!askToBeDefaultHome()) askStorage()
        if (prefs.lockEnabled || prefs.aodEnabled) LockService.sync(this, prefs)
    }

    override fun onStart() {
        super.onStart()
        try { widgetHost.startListening() } catch (_: Exception) {}
    }

    override fun onStop() {
        super.onStop()
        try { widgetHost.stopListening() } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        AppRepository.reload(this, prefs)
    }

    private fun askToBeDefaultHome(): Boolean {
        if (prefs.askedDefault) return false
        val rm = getSystemService(Context.ROLE_SERVICE) as RoleManager
        if (rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
            prefs.askedDefault = true
            roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
            return true
        }
        return false
    }

    private fun askStorage() {
        if (Build.VERSION.SDK_INT >= 33 || prefs.askedStorage) return
        if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            prefs.askedStorage = true
            storageLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    // ---------- widgets ----------

    fun beginAddWidget(info: AppWidgetProviderInfo) {
        val id = widgetHost.allocateAppWidgetId()
        pendingId = id
        pendingInfo = info
        if (widgetMgr.bindAppWidgetIdIfAllowed(id, info.provider)) {
            configureOrFinish(id, info)
        } else {
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ_BIND)
        }
    }

    private fun configureOrFinish(id: Int, info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIG, null)
        } else {
            prefs.addWidget(id)
        }
    }

    fun removeWidget(id: Int) {
        try { widgetHost.deleteAppWidgetId(id) } catch (_: Exception) {}
        prefs.removeWidget(id)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val id = pendingId
        val info = pendingInfo
        when (requestCode) {
            REQ_BIND -> {
                if (resultCode == Activity.RESULT_OK && info != null) configureOrFinish(id, info)
                else if (id != -1) widgetHost.deleteAppWidgetId(id)
            }
            REQ_CONFIG -> {
                if (resultCode == Activity.RESULT_OK && id != -1) prefs.addWidget(id)
                else if (id != -1) widgetHost.deleteAppWidgetId(id)
            }
        }
    }

    companion object {
        const val HOST_ID = 1024
        const val REQ_BIND = 100
        const val REQ_CONFIG = 101
    }
}

@Composable
fun DarkTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(), typography = InterTypography, content = content)
}

@Composable
fun DialogBlur(radius: Int = 40) {
    val view = LocalView.current
    SideEffect {
        if (Build.VERSION.SDK_INT >= 31) {
            val w = (view.parent as? DialogWindowProvider)?.window
            if (w != null) {
                w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val a = w.attributes
                a.blurBehindRadius = radius
                w.attributes = a
            }
        }
    }
}

/** Long-press + drag to move, tap to open, long-press without moving to open the menu. */
@Composable
fun Modifier.dragCell(
    id: String,
    drag: DragController,
    onTap: () -> Unit,
    onMenu: () -> Unit,
    onDrop: (String, Offset) -> Unit
): Modifier {
    val tap by rememberUpdatedState(onTap)
    val menu by rememberUpdatedState(onMenu)
    val dropCb by rememberUpdatedState(onDrop)
    DisposableEffect(id) { onDispose { drag.bounds.remove(id) } }
    return this
        .alpha(if (drag.dragId == id) 0.25f else 1f)
        .onGloballyPositioned { drag.bounds[id] = it.boundsInRoot() }
        .pointerInput(id) {
            detectTapGestures(onLongPress = { }, onTap = { tap() })
        }
        .pointerInput(id) {
            detectDragGesturesAfterLongPress(
                onDragStart = { off ->
                    val r = drag.bounds[id]
                    drag.moved = 0f
                    drag.pos = (r?.topLeft ?: Offset.Zero) + off
                    drag.dragId = id
                },
                onDrag = { change, amount ->
                    change.consume()
                    drag.pos += amount
                    drag.moved += amount.getDistance()
                },
                onDragEnd = {
                    val moved = drag.moved
                    val p = drag.pos
                    drag.dragId = null
                    if (moved < 24f) menu() else dropCb(id, p)
                },
                onDragCancel = { drag.dragId = null }
            )
        }
}

@Composable
fun LauncherScreen(prefs: LauncherPrefs) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val apps = AppRepository.apps.value
    val wallpaper = GlassBackdrop.wallpaper.value
    var showSettings by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var folderPickApp by remember { mutableStateOf<AppItem?>(null) }
    var renameTarget by remember { mutableStateOf<Folder?>(null) }
    var iconTarget by remember { mutableStateOf<AppItem?>(null) }
    var menuApp by remember { mutableStateOf<Pair<AppItem, IconMode>?>(null) }
    var menuFolder by remember { mutableStateOf<Folder?>(null) }
    var rootW by remember { mutableFloatStateOf(1080f) }
    val drag = remember { DragController() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val t = iconTarget
        if (uri != null && t != null) {
            AppRepository.saveCustomIcon(ctx, t.key, uri)
            AppRepository.reload(ctx, prefs)
        }
        iconTarget = null
    }

    val actions = HomeActions(
        openSettings = { showSettings = true },
        changeIcon = { iconTarget = it; picker.launch("image/*") },
        resetIcon = { AppRepository.resetCustomIcon(ctx, it.key); AppRepository.reload(ctx, prefs) },
        addToFolder = { folderPickApp = it },
        renameFolder = { renameTarget = it },
        showMenu = { a, m -> menuApp = a to m },
        showFolderMenu = { menuFolder = it }
    )

    val dockKeys = prefs.dock
    val dockApps = dockKeys.mapNotNull { k -> apps.find { it.key == k } }
    val folders = prefs.folders
    val inFolder = folders.flatMap { it.keys }.toSet()
    val order = prefs.order
    val rank = order.withIndex().associate { it.value to it.index }
    val items = buildList<HomeItem> {
        folders.forEach { f -> add(HomeItem.Fold(f, f.keys.mapNotNull { k -> apps.find { it.key == k } })) }
        apps.filter { it.key !in dockKeys && it.key !in inFolder }.forEach { add(HomeItem.App(it)) }
    }.sortedBy { rank[it.id] ?: Int.MAX_VALUE }

    val screenH = LocalConfiguration.current.screenHeightDp
    val rows = ((screenH - 300) / (prefs.iconSize + 28)).coerceIn(4, 7)
    val pageSize = prefs.cols * rows
    val pages = items.chunked(pageSize).ifEmpty { listOf(emptyList()) }
    val pagerState = rememberPagerState(initialPage = 1, pageCount = { pages.size + 2 })

    val handleDrop: (String, Offset) -> Unit = drop@{ id, p ->
        val isDock = id.startsWith("d:")
        val key = id.substring(2)
        val dockR = drag.dockRect
        val inDockRect = dockR?.contains(p) == true
        val target = drag.bounds.entries.firstOrNull { it.key != id && it.value.contains(p) }

        if (isDock) {
            if (target != null && target.key.startsWith("d:")) prefs.moveInDock(key, target.key.substring(2))
            else if (!inDockRect) prefs.removeFromDock(key)
            return@drop
        }
        if (inDockRect || target?.key?.startsWith("d:") == true) {
            if (id.startsWith("a:")) prefs.addToDock(key)
            return@drop
        }
        if (target == null) return@drop
        val tid = target.key
        val rect = target.value
        val near = (p - rect.center).getDistance() < rect.width * 0.28f
        val list = items.map { it.id }.toMutableList()
        if (id.startsWith("a:") && near) {
            if (tid.startsWith("a:")) {
                val fid = prefs.createFolder("Folder", tid.substring(2))
                prefs.addToFolder(fid, key)
                list.remove(id)
                val ti = list.indexOf(tid)
                if (ti >= 0) list[ti] = "f:$fid"
                prefs.setOrder(list)
                return@drop
            }
            if (tid.startsWith("f:")) {
                prefs.addToFolder(tid.substring(2), key)
                return@drop
            }
        }
        if (list.indexOf(id) >= 0 && list.indexOf(tid) >= 0) {
            list.remove(id)
            list.add(list.indexOf(tid) + (if (p.x > rect.center.x) 1 else 0), id)
            prefs.setOrder(list)
        }
    }

    // edge auto-scroll while dragging
    val edge by remember {
        derivedStateOf {
            if (drag.dragId == null) 0
            else if (drag.pos.x < 60f) -1
            else if (drag.pos.x > rootW - 60f) 1
            else 0
        }
    }
    LaunchedEffect(edge) {
        if (edge != 0) {
            while (true) {
                delay(700)
                val t = pagerState.currentPage + edge
                if (t in 1..pages.size) pagerState.animateScrollToPage(t)
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged {
                rootW = it.width.toFloat()
                GlassBackdrop.rootW = it.width.toFloat()
                GlassBackdrop.rootH = it.height.toFloat()
            }
    ) {
        if (wallpaper != null) {
            Image(
                bitmap = wallpaper,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp)
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = pages.size + 2,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(onLongPress = { showSettings = true })
                    }
            ) { p ->
                when {
                    p == 0 -> WidgetsPage(prefs)
                    p > pages.size -> AppLibrary(apps, prefs, actions)
                    else -> Column(
                        Modifier
                            .fillMaxSize()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.SpaceEvenly
                    ) {
                        repeat(rows) { r ->
                            val rowItems = pages[p - 1].drop(r * prefs.cols).take(prefs.cols)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height((prefs.iconSize + 28).dp)
                            ) {
                                rowItems.forEach { item ->
                                    when (item) {
                                        is HomeItem.App -> AppIcon(
                                            item.app, prefs, actions, IconMode.HOME,
                                            Modifier.weight(1f), drag, handleDrop
                                        )
                                        is HomeItem.Fold -> FolderIcon(
                                            item.folder, item.apps, prefs, actions,
                                            { openFolderId = item.folder.id },
                                            Modifier.weight(1f), drag, handleDrop
                                        )
                                    }
                                }
                                repeat(prefs.cols - rowItems.size) { Box(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }

            // page dots
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(pages.size + 2) { i ->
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

            // search pill
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 80.dp)
                    .padding(bottom = 10.dp)
                    .glass(RoundedCornerShape(50), prefs.glass, 0.12f)
                    .clickable { showSearch = true }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Search", color = Color.White, fontSize = 14.sp, style = LabelShadow)
            }

            // dock (always visible so apps can be dropped into it)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .onGloballyPositioned { drag.dockRect = it.boundsInRoot() }
                    .glass(RoundedCornerShape(30.dp), prefs.glass, 0.14f)
                    .padding(14.dp)
                    .heightIn(min = prefs.iconSize.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (dockApps.isEmpty()) {
                    Text("Drag apps here", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                }
                dockApps.forEach { app ->
                    AppIcon(app, prefs, actions, IconMode.DOCK, Modifier, drag, handleDrop)
                }
            }
        }

        // floating icon while dragging
        val did = drag.dragId
        if (did != null) {
            val appForDrag = items.filterIsInstance<HomeItem.App>().find { it.id == did }?.app
                ?: dockApps.find { "d:${it.key}" == did }
            val sizePx = with(density) { prefs.iconSize.dp.toPx() }
            val dragIcon = appForDrag?.icon
            if (dragIcon != null) {
                Image(
                    bitmap = dragIcon,
                    contentDescription = null,
                    modifier = Modifier
                        .offset { IntOffset((drag.pos.x - sizePx / 2).toInt(), (drag.pos.y - sizePx / 2).toInt()) }
                        .size((prefs.iconSize * 1.1f).dp)
                        .clip(iconShape(prefs))
                        .alpha(0.92f)
                )
            }
        }

        if (showSettings) SettingsDialog(prefs) { showSettings = false }
        if (showSearch) SearchDialog(apps) { showSearch = false }

        openFolderId?.let { id ->
            folders.find { it.id == id }?.let { f ->
                AppsDialog(
                    f.name,
                    f.keys.mapNotNull { k -> apps.find { it.key == k } },
                    prefs, actions, IconMode.FOLDER
                ) { openFolderId = null }
            }
        }
        folderPickApp?.let { app -> FolderPickerDialog(app, prefs) { folderPickApp = null } }
        renameTarget?.let { f ->
            TextInputDialog(
                "Rename folder", f.name, "Save",
                onConfirm = { prefs.renameFolder(f.id, it); renameTarget = null },
                onDismiss = { renameTarget = null }
            )
        }
        menuApp?.let { (app, mode) ->
            AppMenuDialog(app, mode, prefs, actions) { menuApp = null }
        }
        menuFolder?.let { f ->
            AlertDialog(
                onDismissRequest = { menuFolder = null },
                confirmButton = {},
                title = { Text(f.name) },
                text = {
                    Column {
                        MenuItem("Rename") { menuFolder = null; renameTarget = f }
                        MenuItem("Delete folder") { menuFolder = null; prefs.deleteFolder(f.id) }
                    }
                }
            )
        }
    }
}

@Composable
fun MenuItem(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun AppMenuDialog(
    app: AppItem,
    mode: IconMode,
    prefs: LauncherPrefs,
    actions: HomeActions,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        title = { Text(app.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when (mode) {
                    IconMode.DOCK -> MenuItem("Remove from dock") { prefs.removeFromDock(app.key); onDismiss() }
                    IconMode.HOME -> {
                        if (prefs.dock.size < 4) MenuItem("Add to dock") { prefs.addToDock(app.key); onDismiss() }
                        MenuItem("Add to folder") { onDismiss(); actions.addToFolder(app) }
                    }
                    IconMode.FOLDER -> MenuItem("Remove from folder") { prefs.removeFromFolder(app.key); onDismiss() }
                }
                MenuItem("Change icon") { onDismiss(); actions.changeIcon(app) }
                MenuItem("Reset icon") { onDismiss(); actions.resetIcon(app) }
                MenuItem("App info") {
                    onDismiss()
                    ctx.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${app.pkg}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                MenuItem("Uninstall") {
                    onDismiss()
                    ctx.startActivity(
                        Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.pkg}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                MenuItem("Launcher settings") { onDismiss(); actions.openSettings() }
            }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIcon(
    app: AppItem,
    prefs: LauncherPrefs,
    actions: HomeActions,
    mode: IconMode,
    modifier: Modifier = Modifier,
    drag: DragController? = null,
    onDrop: (String, Offset) -> Unit = { _, _ -> },
    onLaunched: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val id = (if (mode == IconMode.DOCK) "d:" else "a:") + app.key
    var iconRect by remember { mutableStateOf<Rect?>(null) }
    val badge = Notifs.counts.value[app.pkg] ?: 0
    val cellMod = if (drag != null) {
        modifier.dragCell(id, drag, { launchApp(ctx, app, iconRect); onLaunched() }, { actions.showMenu(app, mode) }, onDrop)
    } else {
        modifier.combinedClickable(
            onClick = { launchApp(ctx, app, iconRect); onLaunched() },
            onLongClick = { actions.showMenu(app, mode) }
        )
    }
    Column(cellMod, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(prefs.iconSize.dp)
                .onGloballyPositioned { iconRect = it.boundsInRoot() }
        ) {
            Image(
                bitmap = app.icon,
                contentDescription = app.label,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(iconShape(prefs))
            )
            if (badge > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 6.dp, y = (-6).dp)
                        .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF3B30))
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (badge > 99) "99+" else badge.toString(),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        if (prefs.labels && mode != IconMode.DOCK) {
            Text(
                app.label,
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = LabelShadow,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
fun FolderIcon(
    folder: Folder,
    apps: List<AppItem>,
    prefs: LauncherPrefs,
    actions: HomeActions,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    drag: DragController,
    onDrop: (String, Offset) -> Unit
) {
    val mini = (prefs.iconSize / 2.6f).dp
    Column(
        modifier.dragCell("f:${folder.id}", drag, onOpen, { actions.showFolderMenu(folder) }, onDrop),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(prefs.iconSize.dp)
                .glass(iconShape(prefs), prefs.glass, 0.22f)
                .padding(4.dp)
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                apps.take(4).chunked(2).forEach { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        r.forEach {
                            Image(
                                bitmap = it.icon,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(mini)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                        }
                    }
                }
            }
        }
        if (prefs.labels) {
            Text(
                folder.name,
                color = Color.White,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = LabelShadow,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
fun AppsDialog(
    title: String,
    apps: List<AppItem>,
    prefs: LauncherPrefs,
    actions: HomeActions,
    mode: IconMode,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogBlur()
        DarkTheme {
            Surface(
                modifier = Modifier.fillMaxWidth(0.92f),
                shape = RoundedCornerShape(28.dp),
                color = Color(0xCC202020)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    Column(
                        Modifier
                            .heightIn(max = 460.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        apps.chunked(4).forEach { row ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                            ) {
                                row.forEach { a ->
                                    AppIcon(
                                        a, prefs, actions, mode, Modifier.weight(1f),
                                        onLaunched = onDismiss
                                    )
                                }
                                repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppLibrary(apps: List<AppItem>, prefs: LauncherPrefs, actions: HomeActions) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf<String?>(null) }
    val groups = apps.groupBy { AppRepository.categoryName(it.category) }
        .toList()
        .sortedBy { if (it.first == "Other") "~" else it.first }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            "App Library",
            color = Color.White,
            style = LabelShadow,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)
        )
        groups.chunked(2).forEach { pair ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                pair.forEach { (name, list) ->
                    Column(Modifier.weight(1f)) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .glass(RoundedCornerShape(26.dp), prefs.glass, 0.18f)
                                .padding(10.dp)
                        ) {
                            Column(
                                Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.SpaceEvenly
                            ) {
                                list.take(4).chunked(2).forEach { r ->
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly
                                    ) {
                                        r.forEach { a ->
                                            Image(
                                                bitmap = a.icon,
                                                contentDescription = a.label,
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .clip(iconShape(prefs))
                                                    .clickable { launchApp(ctx, a) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            "$name (${list.size})",
                            color = Color.White,
                            style = LabelShadow,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .padding(top = 6.dp, start = 4.dp)
                                .clickable { open = name }
                        )
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }

    open?.let { n ->
        groups.find { it.first == n }?.let { g ->
            AppsDialog(n, g.second, prefs, actions, IconMode.HOME) { open = null }
        }
    }
}

@Composable
fun SearchDialog(apps: List<AppItem>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val results = if (q.isBlank()) emptyList()
    else apps.filter { it.label.contains(q, ignoreCase = true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogBlur(60)
        DarkTheme {
            Surface(Modifier.fillMaxSize(), color = Color(0xCC101010)) {
                Column(
                    Modifier
                        .padding(16.dp)
                        .padding(top = 28.dp)
                ) {
                    OutlinedTextField(
                        value = q,
                        onValueChange = { q = it },
                        placeholder = { Text("Search apps") },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            results.firstOrNull()?.let { launchApp(ctx, it); onDismiss() }
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focus)
                    )
                    LazyColumn(Modifier.padding(top = 12.dp)) {
                        items(results, key = { it.key }) { app ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { launchApp(ctx, app); onDismiss() }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Image(
                                    bitmap = app.icon,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(Modifier.width(14.dp))
                                Text(app.label, color = Color.White, fontSize = 16.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FolderPickerDialog(app: AppItem, prefs: LauncherPrefs, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Add to folder") },
        text = {
            Column {
                prefs.folders.forEach { f ->
                    TextButton(onClick = { prefs.addToFolder(f.id, app.key); onDismiss() }) {
                        Text(f.name)
                    }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New folder") },
                    singleLine = true
                )
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = { prefs.createFolder(newName.trim(), app.key); onDismiss() }
                ) { Text("Create") }
            }
        }
    )
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun SliderRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    steps: Int = 0,
    onFinished: (() -> Unit)? = null,
    onChange: (Int) -> Unit
) {
    Text("$label: $value", modifier = Modifier.padding(top = 8.dp))
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.toInt()) },
        valueRange = min.toFloat()..max.toFloat(),
        steps = steps,
        onValueChangeFinished = onFinished
    )
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        modifier = Modifier.padding(top = 18.dp, bottom = 4.dp)
    )
}

@Composable
fun SettingsDialog(prefs: LauncherPrefs, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val packs = remember { AppRepository.iconPacks(ctx) }
    var packMenu by remember { mutableStateOf(false) }
    val currentPack = packs.find { it.pkg == prefs.iconPack }?.label ?: "System default"
    val wallPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            GlassBackdrop.saveWallpaper(ctx, uri)
            GlassBackdrop.load(ctx, prefs)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SwitchRow("Minimal home", prefs.minimalHome) { prefs.minimalHome = it }
                SectionTitle("Theme")
                MinimalThemes.forEachIndexed { i, t ->
                    SwitchRow(t.name, prefs.theme == i && !prefs.photoWallpaper) {
                        prefs.theme = i
                        prefs.photoWallpaper = false
                    }
                }
                SwitchRow("My photo wallpaper", prefs.photoWallpaper) { prefs.photoWallpaper = it }
                SectionTitle("Home screen")
                SliderRow("Icon size", prefs.iconSize, 40, 80) { prefs.iconSize = it }
                SliderRow("Columns", prefs.cols, 3, 6, steps = 2) { prefs.cols = it }
                SliderRow("Icon roundness %", prefs.radius, 0, 50) { prefs.radius = it }
                SwitchRow("iOS squircle icons", prefs.squircle) { prefs.squircle = it }
                SwitchRow("Show labels", prefs.labels) { prefs.labels = it }

                SectionTitle("Wallpaper & glass")
                SwitchRow("Blur effect (optional)", prefs.glass) { prefs.glass = it }
                SliderRow(
                    "Blur strength", prefs.glassBlur, 2, 16,
                    onFinished = { GlassBackdrop.load(ctx, prefs) }
                ) { prefs.glassBlur = it }
                OutlinedButton(onClick = { wallPicker.launch("image/*") }) {
                    Text("Pick wallpaper (best blur)")
                }
                OutlinedButton(onClick = {
                    GlassBackdrop.clearWallpaper(ctx)
                    GlassBackdrop.load(ctx, prefs)
                }) { Text("Use system wallpaper") }
                OutlinedButton(onClick = {
                    ctx.startActivity(
                        Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }) { Text("Open system wallpaper picker") }

                SectionTitle("Icons")
                Box {
                    OutlinedButton(onClick = { packMenu = true }) { Text("Icon pack: $currentPack") }
                    DropdownMenu(expanded = packMenu, onDismissRequest = { packMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("System default") },
                            onClick = {
                                prefs.iconPack = ""; packMenu = false
                                AppRepository.reload(ctx, prefs)
                            }
                        )
                        packs.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.label) },
                                onClick = {
                                    prefs.iconPack = p.pkg; packMenu = false
                                    AppRepository.reload(ctx, prefs)
                                }
                            )
                        }
                    }
                }
                if (packs.isEmpty()) {
                    Text(
                        "No icon pack installed. Install one from Play Store, then pick it here. " +
                            "Long-press an app, then Change icon, to use your own image.",
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                SectionTitle("Lock screen (iOS style)")
                SwitchRow("Enable custom lock screen", prefs.lockEnabled) { on ->
                    prefs.lockEnabled = on
                    if (on && !Settings.canDrawOverlays(ctx)) {
                        ctx.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${ctx.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    LockService.sync(ctx, prefs)
                }
                SwitchRow("Always-on display (dim clock)", prefs.aodEnabled) { on ->
                    prefs.aodEnabled = on
                    if (on && !Settings.canDrawOverlays(ctx)) {
                        ctx.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${ctx.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    LockService.sync(ctx, prefs)
                }
                SliderRow("AOD stays on (seconds)", prefs.aodSeconds, 5, 60) { prefs.aodSeconds = it }
                SliderRow("Clock size", prefs.clockSize, 60, 180) { prefs.clockSize = it }
                SwitchRow("Bold clock", prefs.clockBold) { prefs.clockBold = it }
                SwitchRow("24-hour clock", prefs.clock24h) { prefs.clock24h = it }
                Text("Clock color", modifier = Modifier.padding(top = 8.dp))
                Row {
                    listOf(0xFFFFFFFF, 0xFFFFD60A, 0xFFFF6482, 0xFF64D2FF, 0xFFBF5AF2).forEach { c ->
                        Box(
                            Modifier
                                .padding(4.dp)
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .border(
                                    if (prefs.clockColor == c.toInt()) 3.dp else 1.dp,
                                    Color.Gray,
                                    CircleShape
                                )
                                .clickable { prefs.clockColor = c.toInt() }
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        ctx.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text("Notification access (lock screen + badges)") }
                Row(Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = {
                        ctx.startActivity(
                            Intent(ctx, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }) { Text("Preview lock") }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = {
                        ctx.startActivity(
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }) { Text("Battery") }
                }
                Text(
                    "Tip: set Battery to 'Don't optimize' for this app so the lock screen keeps working.",
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
    )
}
