package com.customization.launcher

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun rememberNow(): State<Date> {
    val s = remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            s.value = Date()
            delay(60_000L - System.currentTimeMillis() % 60_000L + 100L)
        }
    }
    return s
}

@Composable
fun ClockBlock(
    prefs: LauncherPrefs,
    sizeSp: Int,
    color: Color,
    bold: Boolean,
    modifier: Modifier = Modifier,
    gradient: Boolean = false
) {
    val now by rememberNow()
    val timeFmt = remember(prefs.clock24h) {
        SimpleDateFormat(if (prefs.clock24h) "HH:mm" else "h:mm", Locale.getDefault())
    }
    val dateFmt = remember { SimpleDateFormat("EEEE d MMMM", Locale.getDefault()) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            dateFmt.format(now),
            color = color.copy(alpha = 0.9f),
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium
        )
        if (gradient) {
            Text(
                timeFmt.format(now),
                style = TextStyle(
                    fontFamily = Inter,
                    brush = Brush.verticalGradient(listOf(color, color.copy(alpha = 0.55f))),
                    fontSize = sizeSp.sp,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Light,
                    letterSpacing = (-3).sp
                )
            )
        } else {
            Text(
                timeFmt.format(now),
                color = color,
                fontSize = sizeSp.sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Light,
                letterSpacing = (-2).sp
            )
        }
    }
}

@Composable
fun RoundButton(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(54.dp)
            .clip(CircleShape)
            .background(if (active) Color.White.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.35f))
            .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 22.sp)
    }
}

fun openSecureCamera(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        try {
            ctx.startActivity(
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {}
    }
}

@Composable
fun LockScreen(prefs: LauncherPrefs, onUnlock: () -> Unit) {
    val ctx = LocalContext.current
    var drag by remember { mutableFloatStateOf(0f) }
    var torch by remember { mutableStateOf(false) }

    val wall = GlassBackdrop.wallpaper.value
    if (wall != null) {
        Image(
            bitmap = wall,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x33000000), Color.Transparent, Color(0x55000000))
                )
            )
            .graphicsLayer { alpha = (1f + drag / 900f).coerceIn(0.2f, 1f) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (drag < -250f) onUnlock()
                        drag = 0f
                    },
                    onDragCancel = { drag = 0f }
                ) { _, dy -> drag = (drag + dy).coerceAtMost(0f) }
            }
    ) {
        ClockBlock(
            prefs = prefs,
            sizeSp = prefs.clockSize,
            color = Color(prefs.clockColor),
            bold = prefs.clockBold,
            gradient = true,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 60.dp)
                .offset { IntOffset(0, (drag / 3f).toInt()) }
        )

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 44.dp, end = 44.dp, bottom = 60.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RoundButton("\uD83D\uDD26", torch) {
                try {
                    val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                    val id = cm.cameraIdList.firstOrNull {
                        cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                    }
                    if (id != null) {
                        torch = !torch
                        cm.setTorchMode(id, torch)
                    }
                } catch (_: Exception) {}
            }
            RoundButton("\uD83D\uDCF7", false) { openSecureCamera(ctx) }
        }

        val notifs = Notifs.items.value.take(3)
        if (notifs.isNotEmpty()) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 140.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                notifs.forEach { n ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0x66202020))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(n.app, color = Color.White.copy(alpha = 0.65f), fontSize = 11.sp)
                        if (n.title.isNotBlank()) {
                            Text(
                                n.title, color = Color.White, fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold, maxLines = 1
                            )
                        }
                        if (n.text.isNotBlank()) {
                            Text(n.text, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, maxLines = 2)
                        }
                    }
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
                .size(width = 134.dp, height = 5.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.85f))
        )
    }
}

@Composable
fun AodScreen(prefs: LauncherPrefs, onTap: () -> Unit, onSleep: () -> Unit) {
    val ctx = LocalContext.current
    val now by rememberNow()
    val battery = remember(now) {
        (ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }
    // tiny pixel shift every few minutes to avoid AMOLED burn-in
    val minute = Calendar.getInstance().apply { time = now }.get(Calendar.MINUTE)
    val shift = ((minute % 5) - 2) * 3

    LaunchedEffect(Unit) {
        delay(prefs.aodSeconds * 1000L)
        onSleep()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.offset(x = shift.dp, y = (shift - 60).dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ClockBlock(prefs, 72, Color(0xFFB0B0B0), false)
            Text(
                "$battery%",
                color = Color(0xFF808080),
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}
