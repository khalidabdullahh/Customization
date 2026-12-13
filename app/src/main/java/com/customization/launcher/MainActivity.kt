package com.customization.launcher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat

sealed interface HomeItem {
    data class App(val app: AppItem) : HomeItem
    data class Fold(val folder: Folder, val apps: List<AppItem>) : HomeItem
}

enum class IconMode { HOME, DOCK, FOLDER }

class HomeActions(
    val openSettings: () -> Unit,
    val changeIcon: (AppItem) -> Unit,
    val resetIcon: (AppItem) -> Unit,
    val addToFolder: (AppItem) -> Unit,
    val renameFolder: (Folder) -> Unit
)

fun launchApp(ctx: Context, app: AppItem) {
    val i = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setClassName(app.pkg, app.activity)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    try { ctx.startActivity(i) } catch (_: Exception) {}
}

class MainActivity : ComponentActivity() {
    private lateinit var prefs: LauncherPrefs

    private val roleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = LauncherPrefs(this)
        setContent { LauncherScreen(prefs) }
        askToBeDefaultHome()
        if (prefs.lockEnabled || prefs.aodEnabled) LockService.sync(this, prefs)
    }

    override fun onResume() {
        super.onResume()
        AppRepository.reload(this, prefs)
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

@Composable
fun DarkTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(), content = content)
}

@Composable
fun LauncherScreen(prefs: LauncherPrefs) {
    val ctx = LocalContext.current
    val apps = AppRepository.apps.value
    var showSettings by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var folderPickApp by remember { mutableStateOf<AppItem?>(null) }
    var renameTarget by remember { mutableStateOf<Folder?>(null) }
    var iconTarget by remember { mutableStateOf<AppItem?>(null) }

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
        renameFolder = { renameTarget = it }
    )

    val dockKeys = prefs.dock
    val dockApps = dockKeys.mapNotNull { k -> apps.find { it.key == k } }
    val folders = prefs.folders
    val inFolder = folders.flatMap { it.keys }.toSet()
    val items = buildList<HomeItem> {
        folders.forEach { f -> add(HomeItem.Fold(f, f.keys.mapNotNull { k -> apps.find { it.key == k } })) }
        apps.filter { it.key !in dockKeys && it.key !in inFolder }.forEach { add(HomeItem.App(it)) }
    }
    val pageSize = prefs.cols * 6
    val pages = items.chunked(pageSize).ifEmpty { listOf(emptyList()) }
    val pagerState = rememberPagerState(pageCount = { pages.size + 1 })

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
            if (p >= pages.size) {
                AppLibrary(apps, prefs, actions)
            } else {
                Column(Modifier.fillMaxSize()) {
                    pages[p].chunked(prefs.cols).forEach { rowItems ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp)
                        ) {
                            rowItems.forEach { item ->
                                when (item) {
                                    is HomeItem.App -> AppIcon(
                                        item.app, prefs, actions, IconMode.HOME, Modifier.weight(1f)
                                    )
                                    is HomeItem.Fold -> FolderIcon(
                                        item.folder, item.apps, prefs, actions,
                                        { openFolderId = item.folder.id },
                                        Modifier.weight(1f)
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
            repeat(pages.size + 1) { i ->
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
                .padding(horizontal = 40.dp)
                .padding(bottom = 10.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.22f))
                .clickable { showSearch = true }
                .padding(vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Search", color = Color.White, fontSize = 14.sp)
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
                    AppIcon(app, prefs, actions, IconMode.DOCK)
                }
            }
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIcon(
    app: AppItem,
    prefs: LauncherPrefs,
    actions: HomeActions,
    mode: IconMode,
    modifier: Modifier = Modifier,
    onLaunched: () -> Unit = {}
) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }

    Column(
        modifier.combinedClickable(
            onClick = { launchApp(ctx, app); onLaunched() },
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
        if (prefs.labels && mode != IconMode.DOCK) {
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
            when (mode) {
                IconMode.DOCK -> DropdownMenuItem(
                    text = { Text("Remove from dock") },
                    onClick = { prefs.removeFromDock(app.key); menu = false }
                )
                IconMode.HOME -> {
                    if (prefs.dock.size < 4) DropdownMenuItem(
                        text = { Text("Add to dock") },
                        onClick = { prefs.addToDock(app.key); menu = false }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to folder") },
                        onClick = { menu = false; actions.addToFolder(app) }
                    )
                }
                IconMode.FOLDER -> DropdownMenuItem(
                    text = { Text("Remove from folder") },
                    onClick = { prefs.removeFromFolder(app.key); menu = false }
                )
            }
            DropdownMenuItem(
                text = { Text("Change icon") },
                onClick = { menu = false; actions.changeIcon(app) }
            )
            DropdownMenuItem(
                text = { Text("Reset icon") },
                onClick = { menu = false; actions.resetIcon(app) }
            )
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
                onClick = { menu = false; actions.openSettings() }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderIcon(
    folder: Folder,
    apps: List<AppItem>,
    prefs: LauncherPrefs,
    actions: HomeActions,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menu by remember { mutableStateOf(false) }
    val mini = (prefs.iconSize / 2.6f).dp
    Column(
        modifier.combinedClickable(onClick = onOpen, onLongClick = { menu = true }),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(prefs.iconSize.dp)
                .clip(RoundedCornerShape(percent = prefs.radius))
                .background(Color.White.copy(alpha = 0.3f))
                .padding(4.dp)
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                apps.take(4).chunked(2).forEach { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        r.forEach {
                            Image(
                                bitmap = it.icon,
                                contentDescription = null,
                                modifier = Modifier.size(mini).clip(RoundedCornerShape(6.dp))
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
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Rename") },
                onClick = { menu = false; actions.renameFolder(folder) }
            )
            DropdownMenuItem(
                text = { Text("Delete folder") },
                onClick = { menu = false; prefs.deleteFolder(folder.id) }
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
        DarkTheme {
            Surface(
                modifier = Modifier.fillMaxWidth(0.92f),
                shape = RoundedCornerShape(28.dp),
                color = Color(0xEE202020)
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
                                    AppIcon(a, prefs, actions, mode, Modifier.weight(1f), onLaunched = onDismiss)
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
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color.White.copy(alpha = 0.25f))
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
                                                    .clip(RoundedCornerShape(percent = prefs.radius))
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
        DarkTheme {
            Surface(Modifier.fillMaxSize(), color = Color(0xF2101010)) {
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
fun SliderRow(label: String, value: Int, min: Int, max: Int, steps: Int = 0, onChange: (Int) -> Unit) {
    Text("$label: $value", modifier = Modifier.padding(top = 8.dp))
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.toInt()) },
        valueRange = min.toFloat()..max.toFloat(),
        steps = steps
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

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SectionTitle("Home screen")
                SliderRow("Icon size", prefs.iconSize, 40, 80) { prefs.iconSize = it }
                SliderRow("Columns", prefs.cols, 3, 6, steps = 2) { prefs.cols = it }
                SliderRow("Icon roundness %", prefs.radius, 0, 50) { prefs.radius = it }
                SwitchRow("Show labels", prefs.labels) { prefs.labels = it }
                OutlinedButton(
                    onClick = {
                        ctx.startActivity(
                            Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper")
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    modifier = Modifier.padding(top = 8.dp)
                ) { Text("Change wallpaper") }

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
                            "Long-press any app > Change icon to set a custom image.",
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
                SliderRow("Clock size", prefs.clockSize, 60, 130) { prefs.clockSize = it }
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
