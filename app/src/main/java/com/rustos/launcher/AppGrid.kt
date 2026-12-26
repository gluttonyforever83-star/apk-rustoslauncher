package com.rustos.launcher

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

fun Context.label(text: String, size: Float) = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(Color.WHITE)
    setShadowLayer(4f, 0f, 1f, 0x99000000.toInt())
    gravity = Gravity.CENTER
    setPadding(dp(8), dp(8), dp(8), dp(8))
}

/** Ячейка приложения: переиспользуется адаптером и доком. */
class AppCell(
    context: Context,
    private val prefs: Prefs,
    showLabel: Boolean,
    private val open: (AppEntry, View) -> Unit,
    private val menu: (AppEntry) -> Unit
) : LinearLayout(context) {
    private val image = ImageView(context)
    private val title = context.label("", 12f).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(context.dp(2), context.dp(4), context.dp(2), 0)
        visibility = if (showLabel) View.VISIBLE else View.GONE
    }
    private var entry: AppEntry? = null

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setPadding(0, context.dp(8), 0, context.dp(8))
        val size = context.dp(prefs.iconSize)
        addView(image, LayoutParams(size, size))
        addView(title, LayoutParams(-1, -2))
        setOnClickListener { view -> entry?.let { open(it, view) } }
        setOnLongClickListener { entry?.let(menu); true }
    }

    fun bind(app: AppEntry) {
        entry = app
        // своя копия Drawable: общий экземпляр в доке и сетке портит размеры
        image.setImageDrawable(app.icon.constantState?.newDrawable() ?: app.icon)
        title.text = app.label
        contentDescription = app.label
        scaleX = 1f
        scaleY = 1f
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (prefs.animations) {
            val scale = when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> 0.9f
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> 1f
                else -> null
            }
            if (scale != null) animate().scaleX(scale).scaleY(scale).setDuration(90).start()
        }
        return super.onTouchEvent(event)
    }
}

class AppAdapter(private val create: () -> AppCell) : BaseAdapter() {
    var items: List<AppEntry> = emptyList()
        set(value) { field = value; notifyDataSetChanged() }

    override fun getCount() = items.size
    override fun getItem(position: Int) = items[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getView(position: Int, convert: View?, parent: ViewGroup?): View =
        (convert as? AppCell ?: create()).apply { bind(items[position]) }
}

fun Context.appGrid(columns: Int, adapter: AppAdapter) = GridView(this).apply {
    numColumns = columns
    this.adapter = adapter
    isVerticalScrollBarEnabled = false
    selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
}
