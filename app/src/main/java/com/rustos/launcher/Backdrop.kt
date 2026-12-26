package com.rustos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import kotlin.math.max

object Backdrop {
    private var cachedName = ""
    private var cached: Bitmap? = null

    fun list(context: Context): List<String> = context.assets.list("wallpapers").orEmpty()
        .filter { it.substringAfterLast('.').lowercase() in listOf("jpg", "jpeg", "png", "webp") }

    /** Фон темы или обои. Большие картинки уменьшаются до размера экрана и кэшируются. */
    fun get(context: Context, prefs: Prefs): Drawable {
        val name = prefs.wall
        if (name.isNotEmpty()) {
            if (name != cachedName) {
                cachedName = name
                cached = runCatching { decode(context, "wallpapers/$name") }.getOrNull()
            }
            cached?.let { return CropDrawable(it) }
        }
        return plain(prefs)
    }

    /** Фон темы; для «Стекла» добавляется свечение, как в установщике. */
    fun plain(prefs: Prefs): Drawable {
        val base = android.graphics.drawable.ColorDrawable(Ui.bg(prefs.theme))
        if (prefs.theme != "glass") return base
        fun glow(color: Int, x: Float, y: Float) = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = 700f
            setGradientCenter(x, y)
            colors = intArrayOf(color, color and 0xFFFFFF)
        }
        return android.graphics.drawable.LayerDrawable(
            arrayOf(base, glow(0x558E75FF, 0.9f, 0.08f), glow(0x4438BDF8, 0f, 0.7f))
        )
    }

    private fun decode(context: Context, path: String): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }
        val screen = context.resources.displayMetrics
        val side = max(screen.widthPixels, screen.heightPixels)
        var sample = 1
        while (max(options.outWidth, options.outHeight) / (sample * 2) >= side) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        return context.assets.open(path).use { BitmapFactory.decodeStream(it, null, options) }
    }

    /** Center crop с лёгким затемнением, чтобы подписи читались. */
    private class CropDrawable(private val bitmap: Bitmap) : Drawable() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        override fun draw(canvas: Canvas) {
            val scale = max(bounds.width() / bitmap.width.toFloat(), bounds.height() / bitmap.height.toFloat())
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            val left = bounds.exactCenterX() - w / 2
            val top = bounds.exactCenterY() - h / 2
            canvas.drawBitmap(bitmap, null, RectF(left, top, left + w, top + h), paint)
            canvas.drawColor(0x40000000)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.OPAQUE
    }
}
