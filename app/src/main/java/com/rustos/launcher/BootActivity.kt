package com.rustos.launcher

import android.animation.ValueAnimator
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ProgressBar

object Motion {
    fun ease() = PathInterpolator(0.2f, 0.7f, 0.2f, 1f)

    /** Плавное появление снизу. */
    fun appear(view: View, delay: Long = 0, duration: Long = 300) {
        view.alpha = 0f
        view.translationY = view.context.dp(16).toFloat()
        view.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(duration)
            .setInterpolator(ease()).start()
    }

    fun isDefault(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 29)
            return context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == context.packageName
    }

    /**
     * Показывает загрузку один раз после назначения RustOS главным экраном,
     * каким бы способом его ни выбрали.
     */
    fun bootIfChosen(activity: Activity, prefs: Prefs): Boolean {
        if (!isDefault(activity)) {
            prefs.booted = false
            return false
        }
        if (prefs.booted) return false
        prefs.booted = true
        Journal.add("RustOS назначен главным экраном")
        activity.startActivity(Intent(activity, BootActivity::class.java))
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        return true
    }
}

/** Та же последовательность и тайминги, что в rustos-installer.html. */
class BootActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var progress: ValueAnimator? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val prefs = Prefs(this)
        Edge.apply(this, true)
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 10000
            progressTintList = ColorStateList.valueOf(0xFF8E75FF.toInt())
            progressBackgroundTintList = ColorStateList.valueOf(0xFF1A1B1E.toInt())
        }
        val message = Ui.text(this, "Подготовка среды RustOS…", 12f, Ui.MUTED).apply { gravity = Gravity.CENTER }
        val load = Ui.column(this).apply {
            addView(bar, -1, -2)
            addView(message)
            message.setPadding(0, dp(14), 0, 0)
        }
        val logo = Ui.text(this, "RustOS", 56f, bold = true).apply {
            Ui.paintGradient(this, "glass")
            setPadding(dp(8), 0, dp(8), 0)
            alpha = 0f
            scaleX = 0.95f
            scaleY = 0.95f
        }
        frame.addView(load, FrameLayout.LayoutParams(dp(240), -2, Gravity.CENTER))
        frame.addView(logo, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setContentView(frame)
        Motion.appear(load, duration = 500)

        // значение 0..1 по времени; сама полоса: 0 → 60% → 100% за 3,5 с
        progress = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3500
            interpolator = android.view.animation.LinearInterpolator()
            val curve = AccelerateDecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                val value = if (t < 0.5f) 0.6f * curve.getInterpolation(t * 2)
                    else 0.6f + 0.4f * curve.getInterpolation((t - 0.5f) * 2)
                bar.progress = (value * 10000).toInt()
            }
            start()
        }

        fun say(text: String) {
            message.animate().alpha(0f).setDuration(200).withEndAction {
                message.text = text
                message.animate().alpha(1f).setDuration(200).start()
            }.start()
        }
        handler.postDelayed({ say(if (prefs.aiButton) "Интеграция ИИ-ядра…" else "Настройка компонентов…") }, 1200)
        handler.postDelayed({ say("Запуск RustOS…") }, 2600)
        handler.postDelayed({ load.animate().alpha(0f).setDuration(450).start() }, 3500)
        handler.postDelayed({
            logo.animate().alpha(1f).setDuration(1100).start()
            logo.animate().scaleX(1f).scaleY(1f).setInterpolator(Motion.ease()).setDuration(1800).start()
        }, 5300)
        handler.postDelayed({ done(prefs) }, 8300)
    }

    private fun done(prefs: Prefs) {
        val next = if (prefs.onboarded) MainActivity::class.java else SettingsActivity::class.java
        startActivity(Intent(this, next).putExtra("fromBoot", true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        progress?.cancel()
        super.onDestroy()
    }
}
