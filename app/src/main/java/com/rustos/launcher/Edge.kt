package com.rustos.launcher

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager

/** Безрамочный режим: фон под вырезом и панелями, содержимое отступает от них. */
object Edge {
    @Suppress("DEPRECATION")
    fun flags(activity: Activity, immersive: Boolean) {
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (immersive) flags = flags or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        activity.window.decorView.systemUiVisibility = flags
    }

    @Suppress("DEPRECATION")
    fun apply(activity: Activity, immersive: Boolean = false) {
        val window = activity.window
        window.statusBarColor = 0
        window.navigationBarColor = 0
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        flags(activity, immersive)
    }

    /** Добавляет к отступам view системные панели, вырез и клавиатуру. */
    @Suppress("DEPRECATION")
    fun pad(view: View, top: Boolean = true, bottom: Boolean = true) {
        val l = view.paddingLeft
        val t = view.paddingTop
        val r = view.paddingRight
        val b = view.paddingBottom
        view.setOnApplyWindowInsetsListener { v, insets ->
            val left: Int
            val up: Int
            val right: Int
            val down: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                    WindowInsets.Type.ime())
                left = i.left; up = i.top; right = i.right; down = i.bottom
            } else {
                left = insets.systemWindowInsetLeft; up = insets.systemWindowInsetTop
                right = insets.systemWindowInsetRight; down = insets.systemWindowInsetBottom
            }
            v.setPadding(l + left, t + if (top) up else 0, r + right, b + if (bottom) down else 0)
            insets
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = v.requestApplyInsets()
            override fun onViewDetachedFromWindow(v: View) = Unit
        })
    }
}
