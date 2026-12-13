package com.customization.launcher

import android.appwidget.AppWidgetProviderInfo
import android.os.Bundle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap

@Composable
fun WidgetsPage(prefs: LauncherPrefs) {
    val ctx = LocalContext.current
    val act = ctx as? MainActivity ?: return
    val density = LocalDensity.current
    val widthDp = LocalConfiguration.current.screenWidthDp - 24
    var editing by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    val ids = prefs.widgetIds

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Today",
                color = Color.White,
                style = LabelShadow,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { editing = !editing }) {
                Text(if (editing) "Done" else "Edit", color = Color.White)
            }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(onClick = { picker = true }) { Text("+ Widget", color = Color.White) }
        }

        // built-in clock card
        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .glass(RoundedCornerShape(24.dp), prefs.glass, 0.16f)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            ClockBlock(prefs, 56, Color.White, true)
        }

        ids.forEach { id ->
            val info = act.widgetMgr.getAppWidgetInfo(id)
            if (info == null) {
                LaunchedEffect(id) { prefs.removeWidget(id) }
            } else {
                val hDp = with(density) { info.minHeight.toDp() }.coerceAtLeast(90.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                ) {
                    AndroidView(
                        factory = { c ->
                            act.widgetHost.createView(c, id, info).also {
                                it.updateAppWidgetSize(
                                    Bundle(), widthDp, hDp.value.toInt(), widthDp, hDp.value.toInt()
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(hDp)
                            .clip(RoundedCornerShape(22.dp))
                    )
                    if (editing) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE53935))
                                .clickable { act.removeWidget(id) },
                            contentAlignment = Alignment.Center
                        ) { Text("X", color = Color.White, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
        if (ids.isEmpty()) {
            Text(
                "Tap + Widget to add widgets from your installed apps.",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 13.sp,
                modifier = Modifier.padding(8.dp)
            )
        }
    }

    if (picker) WidgetPickerDialog { picker = false }
}

@Composable
fun WidgetPickerDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val act = ctx as? MainActivity ?: return
    val pm = ctx.packageManager
    val providers = remember {
        act.widgetMgr.installedProviders
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
            .sortedBy { it.loadLabel(pm).lowercase() }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DarkTheme {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 560.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color(0xF0202020)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "Add widget",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    LazyColumn {
                        items(providers, key = { it.provider.flattenToString() }) { info ->
                            val preview = remember(info) {
                                try {
                                    info.loadPreviewImage(ctx, 0)?.let { d ->
                                        val iw = d.intrinsicWidth.coerceAtLeast(1)
                                        val ih = d.intrinsicHeight.coerceAtLeast(1)
                                        d.toBitmap(200, (200f * ih / iw).toInt().coerceIn(60, 200))
                                            .asImageBitmap()
                                    }
                                } catch (e: Exception) {
                                    null
                                }
                            }
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        act.beginAddWidget(info)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (preview != null) {
                                    Image(
                                        bitmap = preview,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .width(110.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                }
                                Column {
                                    Text(info.loadLabel(pm), color = Color.White, fontSize = 15.sp)
                                    Text(
                                        info.provider.packageName,
                                        color = Color.White.copy(alpha = 0.5f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
