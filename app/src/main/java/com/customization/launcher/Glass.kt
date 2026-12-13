package com.customization.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.io.FileOutputStream

/**
 * Backdrop used for the "glass" effect: a heavily blurred copy of the wallpaper.
 * Works on every Android version (own box-blur), so it also works on OnePlus 7.
 */
object GlassBackdrop {
    val blurred = mutableStateOf<ImageBitmap?>(null)
    val wallpaper = mutableStateOf<ImageBitmap?>(null)
    var rootW = 1080f
    var rootH = 2340f

    private fun wallFile(ctx: Context) = File(ctx.filesDir, "wallpaper.jpg")

    fun load(ctx: Context, prefs: LauncherPrefs) {
        val app = ctx.applicationContext
        val dm = app.resources.displayMetrics
        val sw = dm.widthPixels
        val sh = dm.heightPixels
        rootW = sw.toFloat()
        rootH = sh.toFloat()
        val radius = prefs.glassBlur
        Thread {
            try {
                val f = wallFile(app)
                var src: Bitmap? = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
                val inApp = src != null
                if (src == null) {
                    src = try {
                        val d = WallpaperManager.getInstance(app).drawable
                        (d as? BitmapDrawable)?.bitmap ?: d?.toBitmap()
                    } catch (e: Exception) {
                        null
                    }
                }
                val full = if (inApp && src != null) cropScale(src, sw, sh) else null
                val small = if (src != null) cropScale(src, maxOf(sw / 8, 8), maxOf(sh / 8, 8)) else null
                val blur = small?.let { boxBlur(it, radius) }
                Handler(Looper.getMainLooper()).post {
                    wallpaper.value = full?.asImageBitmap()
                    blurred.value = blur?.asImageBitmap()
                }
            } catch (e: Throwable) {
            }
        }.start()
    }

    fun saveWallpaper(ctx: Context, uri: Uri) {
        try {
            val dm = ctx.resources.displayMetrics
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= dm.widthPixels &&
                bounds.outHeight / (sample * 2) >= dm.heightPixels
            ) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bm = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return
            val out = cropScale(bm, dm.widthPixels, dm.heightPixels)
            FileOutputStream(wallFile(ctx)).use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        } catch (e: Throwable) {
        }
    }

    fun clearWallpaper(ctx: Context) {
        wallFile(ctx).delete()
    }

    private fun cropScale(src: Bitmap, tw: Int, th: Int): Bitmap {
        val srcRatio = src.width.toFloat() / src.height
        val dstRatio = tw.toFloat() / th
        val r = if (srcRatio > dstRatio) {
            val w = (src.height * dstRatio).toInt()
            Rect((src.width - w) / 2, 0, (src.width - w) / 2 + w, src.height)
        } else {
            val h = (src.width / dstRatio).toInt()
            Rect(0, (src.height - h) / 2, src.width, (src.height - h) / 2 + h)
        }
        val out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, r, Rect(0, 0, tw, th), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun boxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val a = IntArray(w * h)
        val b = IntArray(w * h)
        src.getPixels(a, 0, w, 0, 0, w, h)
        val r = radius.coerceIn(1, 40)
        repeat(3) {
            pass(a, b, w, h, r, true)
            pass(b, a, w, h, r, false)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(a, 0, w, 0, 0, w, h)
        return out
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val n = if (horizontal) w else h
        val lines = if (horizontal) h else w
        val div = 2 * r + 1
        for (line in 0 until lines) {
            var sr = 0
            var sg = 0
            var sb = 0
            for (i in -r..r) {
                val c = i.coerceIn(0, n - 1)
                val p = if (horizontal) src[line * w + c] else src[c * w + line]
                sr += (p shr 16) and 255
                sg += (p shr 8) and 255
                sb += p and 255
            }
            for (i in 0 until n) {
                val o = if (horizontal) line * w + i else i * w + line
                dst[o] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val ai = (i + r + 1).coerceIn(0, n - 1)
                val ri = (i - r).coerceIn(0, n - 1)
                val ap = if (horizontal) src[line * w + ai] else src[ai * w + line]
                val rp = if (horizontal) src[line * w + ri] else src[ri * w + line]
                sr += ((ap shr 16) and 255) - ((rp shr 16) and 255)
                sg += ((ap shr 8) and 255) - ((rp shr 8) and 255)
                sb += (ap and 255) - (rp and 255)
            }
        }
    }
}

val LabelShadow = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 2f), 6f))

/** iOS "liquid glass"-style surface: blurred wallpaper + tint + top highlight + bright rim. */
@Composable
fun Modifier.glass(shape: Shape, enabled: Boolean = true, tint: Float = 0.16f): Modifier {
    val bg = GlassBackdrop.blurred.value
    var origin by remember { mutableStateOf(Offset.Zero) }
    if (!enabled) {
        return this.clip(shape).background(Color.White.copy(alpha = tint + 0.12f))
    }
    return this
        .clip(shape)
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawBehind {
            if (bg != null) {
                withTransform({
                    translate(-origin.x, -origin.y)
                    scale(GlassBackdrop.rootW / bg.width, GlassBackdrop.rootH / bg.height, Offset.Zero)
                }) { drawImage(bg) }
            }
            drawRect(Color.White.copy(alpha = tint))
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.10f), Color.Transparent),
                    endY = size.height * 0.6f
                )
            )
        }
        .border(
            1.dp,
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.8f),
                    Color.White.copy(alpha = 0.06f),
                    Color.White.copy(alpha = 0.45f)
                )
            ),
            shape
        )
}
