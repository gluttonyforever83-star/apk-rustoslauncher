package com.rustos.launcher

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Палитра и элементы из rustos-installer.html. */
object Ui {
    const val TEXT = 0xFFE3E2E6.toInt()
    const val MUTED = 0xFF9AA0A6.toInt()
    const val LINE = 0xFF34373F.toInt()
    const val ACCENT = 0xFF8AB4F8.toInt()
    const val CHIP = 0xFF2A2D35.toInt()
    const val NAV = 0xFF1B1D22.toInt()
    const val GLASS = 0x26FFFFFF
    private const val CARD = 0xFF1E2025.toInt()

    fun isDev(context: Context) = context.packageName.endsWith(".dev")

    fun bg(theme: String) = when (theme) {
        "amoled" -> 0xFF000000.toInt()
        "cyber" -> 0xFF06121F.toInt()
        "retro" -> 0xFF061006.toInt()
        else -> 0xFF121316.toInt()
    }

    fun card(theme: String) = when (theme) {
        "amoled" -> 0xFF111214.toInt()
        "cyber" -> 0xFF0D2137.toInt()
        "retro" -> 0xFF0E1D0E.toInt()
        else -> CARD
    }

    fun grad(theme: String) = when (theme) {
        "cyber" -> intArrayOf(0xFF0066FF.toInt(), 0xFF00B8D9.toInt())
        "retro" -> intArrayOf(0xFF1B7F3A.toInt(), 0xFF2FAE55.toInt())
        else -> intArrayOf(0xFF4285F4.toInt(), 0xFF8E75FF.toInt(), 0xFF38BDF8.toInt())
    }

    fun shape(context: Context, color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = context.dp(radius).toFloat()
    }

    fun gradient(context: Context, theme: String, radius: Int) =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, grad(theme)).apply {
            cornerRadius = context.dp(radius).toFloat()
        }

    fun ripple(content: android.graphics.drawable.Drawable?, mask: android.graphics.drawable.Drawable? = content) =
        RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, mask)

    fun column(context: Context) = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun font(context: Context, weight: Int): Typeface {
        val base = context.resources.getFont(R.font.jakarta)
        return if (android.os.Build.VERSION.SDK_INT >= 28) Typeface.create(base, weight, false)
        else Typeface.create(base, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
    }

    fun text(context: Context, value: String, size: Float, color: Int = TEXT, bold: Boolean = false) =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            typeface = font(context, if (bold) 700 else 400)
        }

    /** Текст с градиентной заливкой. */
    fun paintGradient(view: TextView, theme: String) {
        val width = view.paint.measureText(view.text.toString())
        view.paint.shader = LinearGradient(0f, 0f, width, 0f, grad(theme), null, Shader.TileMode.CLAMP)
    }

    fun pill(context: Context, value: String, theme: String, primary: Boolean, action: () -> Unit) =
        text(context, value, 14f, if (primary) -1 else TEXT, true).apply {
            gravity = Gravity.CENTER
            setPadding(context.dp(18), context.dp(12), context.dp(18), context.dp(12))
            background = ripple(
                if (primary) gradient(context, theme, 99)
                else shape(context, 0, 99).apply { setStroke(context.dp(1), LINE) },
                shape(context, -1, 99)
            )
            setOnClickListener { action() }
            setOnTouchListener { v, e ->
                val scale = when (e.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> 0.96f
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> 1f
                    else -> null
                }
                if (scale != null) v.animate().scaleX(scale).scaleY(scale).setDuration(100).start()
                false
            }
        }

    fun row(context: Context, title: String, subtitle: String, action: () -> Unit) = column(context).apply {
        setPadding(context.dp(18), context.dp(12), context.dp(18), context.dp(12))
        background = ripple(null, ColorDrawable(-1))
        addView(text(context, title, 15f))
        if (subtitle.isNotEmpty()) addView(text(context, subtitle, 12f, MUTED))
        setOnClickListener { action() }
    }
}

/** Журнал событий текущего запуска. */
object Journal {
    private val lines = ArrayList<String>()
    fun add(text: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        lines.add("[$time] $text")
        if (lines.size > 200) lines.removeAt(0)
    }
    fun text() = if (lines.isEmpty()) "Пока пусто" else lines.joinToString("\n")
}
