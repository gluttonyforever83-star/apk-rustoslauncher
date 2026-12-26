package com.rustos.launcher

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import java.text.Collator
import java.util.concurrent.Executors

class AppEntry(
    val id: String,
    val info: LauncherActivityInfo,
    val label: String,
    val category: String,
    val icon: Drawable
)

/** Список приложений и иконки. Всё тяжёлое выполняется в фоновом потоке. */
class AppRepository(context: Context, private val onChanged: (List<AppEntry>) -> Unit) {
    private val app = context.applicationContext
    private val launcher = app.getSystemService(LauncherApps::class.java)
    private val users = app.getSystemService(UserManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    // только поток worker
    private val cache = HashMap<String, Drawable>()
    private var packName = ""
    private var pack: IconPack? = null
    @Volatile private var closed = false

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) = invalidate(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = invalidate(packageName)
        override fun onPackageRemoved(packageName: String, user: UserHandle) = invalidate(packageName)
        override fun onPackagesAvailable(names: Array<out String>, user: UserHandle, replacing: Boolean) =
            names.forEach { invalidate(it) }
        override fun onPackagesUnavailable(names: Array<out String>, user: UserHandle, replacing: Boolean) =
            names.forEach { invalidate(it) }
    }

    private var wanted = ""

    init { launcher.registerCallback(callback, main) }

    private fun invalidate(packageName: String) {
        if (closed) return
        worker.execute {
            if (packageName == packName) { packName = ""; pack = null; cache.clear() }
            else cache.keys.removeAll { it.startsWith("$packageName/") }
        }
        load(wanted)
    }

    fun load(iconPack: String) {
        wanted = iconPack
        if (closed) return
        worker.execute {
            val result = runCatching { query(iconPack) }.getOrNull() ?: return@execute
            main.post { if (!closed) onChanged(result) }
        }
    }

    private fun query(iconPack: String): List<AppEntry> {
        if (iconPack != packName) {
            packName = iconPack
            pack = if (iconPack.isEmpty()) null else IconPack.load(app, iconPack)
            cache.clear()
        }
        val collator = Collator.getInstance()
        val mine = Process.myUserHandle()
        return launcher.profiles.flatMap { user ->
            val suffix = if (user == mine) "" else "#" + users.getSerialNumberForUser(user)
            launcher.getActivityList(null, user)
                .filter { it.componentName.className != MainActivity::class.java.name || it.componentName.packageName != app.packageName }
                .map { info ->
                    val id = info.componentName.flattenToString() + suffix
                    val icon = cache.getOrPut(id) {
                        val custom = pack?.icon(info.componentName)
                        if (custom != null) app.packageManager.getUserBadgedIcon(custom, user)
                        else app.packageManager.getUserBadgedIcon(circle(info.getIcon(0)), user)
                    }
                    AppEntry(id, info, info.label.toString(), category(info.applicationInfo), icon)
                }
        }.sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    /** Фирменная форма RustOS: адаптивные значки обрезаются в мягкий квадрат. */
    private fun circle(icon: Drawable): Drawable {
        if (icon !is AdaptiveIconDrawable) return icon
        val size = (72 * app.resources.displayMetrics.density).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.clipPath(Path().apply {
            val corner = size * 0.32f
            addRoundRect(0f, 0f, size.toFloat(), size.toFloat(), corner, corner, Path.Direction.CW)
        })
        val extra = size / 4
        listOfNotNull(icon.background, icon.foreground).forEach {
            it.setBounds(-extra, -extra, size + extra, size + extra)
            it.draw(canvas)
        }
        return BitmapDrawable(app.resources, bitmap)
    }

    @Suppress("DEPRECATION")
    private fun category(info: ApplicationInfo): String = when (
        RustCore.categoryCode(info.category, info.flags)
    ) {
        1 -> "Игры"
        2 -> "Общение"
        3 -> "Медиа"
        else -> "Другие"
    }

    fun close() {
        closed = true
        launcher.unregisterCallback(callback)
        worker.shutdown()
    }
}
