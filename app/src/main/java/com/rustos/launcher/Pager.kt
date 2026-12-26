package com.rustos.launcher

import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import kotlin.math.abs

/** Горизонтальные страницы рабочего стола с доводкой до ближайшей. */
class Pager(context: Context) : HorizontalScrollView(context) {
    private val strip = LinearLayout(context)
    private var velocity: VelocityTracker? = null
    var page = 0
        private set
    var onPosition: ((Float) -> Unit)? = null
    var onSize: ((Int, Int) -> Unit)? = null

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        addView(strip, LayoutParams(-2, -1))
    }

    fun setPages(pages: List<android.view.View>, current: Int) {
        strip.removeAllViews()
        pages.forEach { strip.addView(it, LinearLayout.LayoutParams(width, -1)) }
        page = RustCore.clampPage(current, pages.size)
        post { scrollTo(page * width, 0); onPosition?.invoke(page.toFloat()) }
    }

    fun snapTo(target: Int) {
        page = RustCore.clampPage(target, strip.childCount)
        smoothScrollTo(page * width, 0)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        post { onSize?.invoke(w, h) }
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (width > 0) onPosition?.invoke(l / width.toFloat())
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) track(ev, true) else track(ev, false)
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        track(ev, false)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            velocity?.computeCurrentVelocity(1000)
            val speed = velocity?.xVelocity ?: 0f
            val scrollPage = if (width == 0) 0f else scrollX / width.toFloat()
            val target = RustCore.snapTarget(page, scrollPage, speed,
                ViewConfiguration.get(context).scaledMinimumFlingVelocity,
                strip.childCount)
            // родитель не должен запускать свою инерцию
            val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
            super.onTouchEvent(cancel)
            cancel.recycle()
            velocity?.recycle()
            velocity = null
            snapTo(target)
            return true
        }
        return super.onTouchEvent(ev)
    }

    private fun track(ev: MotionEvent, restart: Boolean) {
        if (restart) { velocity?.recycle(); velocity = null }
        val tracker = velocity ?: VelocityTracker.obtain().also { velocity = it }
        val raw = MotionEvent.obtain(ev).apply { setLocation(ev.rawX, ev.rawY) }
        tracker.addMovement(raw)
        raw.recycle()
    }
}

/** Индикатор страниц. */
class Dots(context: Context, private val colors: IntArray) : android.view.View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    var count = 1
    var position = 0f
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: android.graphics.Canvas) {
        if (count < 2) return
        val dot = context.dp(6).toFloat()
        val gap = context.dp(8).toFloat()
        val extra = context.dp(16).toFloat()
        var x = (width - (count * dot + (count - 1) * gap + extra)) / 2
        val top = (height - dot) / 2
        for (i in 0 until count) {
            // активная точка плавно растягивается в капсулу вслед за пальцем
            val active = (1f - abs(position - i)).coerceIn(0f, 1f)
            val w = dot + extra * active
            paint.color = if (active > 0.5f) colors[colors.size / 2] else 0x66FFFFFF
            canvas.drawRoundRect(x, top, x + w, top + dot, dot / 2, dot / 2, paint)
            x += w + gap
        }
    }
}

/** Заряд батареи: тонкая градиентная полоса и проценты. */
class BatteryLine(context: Context, private val colors: IntArray) : android.view.View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    var level = -1
        set(value) {
            field = value
            contentDescription = "Заряд $value%"
            invalidate()
        }

    override fun onDraw(canvas: android.graphics.Canvas) {
        if (level < 0) return
        val bar = context.dp(5).toFloat()
        val textWidth = context.dp(48).toFloat()
        val track = width - textWidth
        val top = (height - bar) / 2
        paint.shader = null
        paint.color = 0x40FFFFFF
        canvas.drawRoundRect(0f, top, track, top + bar, bar / 2, bar / 2, paint)
        paint.color = -1
        paint.shader = android.graphics.LinearGradient(0f, 0f, track, 0f, colors, null, android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRoundRect(0f, top, track * level / 100f, top + bar, bar / 2, bar / 2, paint)
        paint.shader = null
        paint.textSize = context.dp(13).toFloat()
        canvas.drawText("$level%", track + context.dp(10), height / 2f + context.dp(5), paint)
    }
}
