package com.rustos.launcher

/**
 * Native Rust implementation for gesture and pager calculations.
 * The Kotlin fallback keeps the launcher usable when the optional native
 * library has not yet been built for the device ABI.
 */
internal object RustCore {
    private val available: Boolean = try {
        System.loadLibrary("rustos_core")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    @JvmStatic private external fun nativeSnapTarget(
        currentPage: Int, scrollPage: Float, velocityX: Float,
        minFling: Int, pageCount: Int
    ): Int

    @JvmStatic private external fun nativeGestureDirection(dx: Float, dy: Float, threshold: Float): Int
    @JvmStatic private external fun nativeCategoryCode(category: Int, flags: Int): Int
    @JvmStatic private external fun nativePageCount(itemCount: Int, columns: Int, rows: Int): Int
    @JvmStatic private external fun nativePageForIndex(index: Int, columns: Int, rows: Int): Int
    @JvmStatic private external fun nativeMoveTarget(current: Int, step: Int, visibleCount: Int): Int
    @JvmStatic private external fun nativeClampPage(page: Int, count: Int): Int

    fun snapTarget(currentPage: Int, scrollPage: Float, velocityX: Float, minFling: Int, pageCount: Int): Int {
        if (available) return nativeSnapTarget(currentPage, scrollPage, velocityX, minFling, pageCount)
        val near = kotlin.math.round(scrollPage).toInt()
        val fling = minFling * 6
        val target = when {
            kotlin.math.abs(velocityX) < fling -> near
            velocityX < 0 -> currentPage + 1
            else -> currentPage - 1
        }
        return target.coerceIn(0, maxOf(0, pageCount - 1))
    }

    fun categoryCode(category: Int, flags: Int): Int {
        if (available) return nativeCategoryCode(category, flags)
        return when {
            category == 0 || flags and (1 shl 1) != 0 -> 1
            category == 4 -> 2
            category in 1..3 -> 3
            else -> 0
        }
    }

    fun pageCount(itemCount: Int, columns: Int, rows: Int): Int {
        if (available) return nativePageCount(itemCount, columns, rows)
        val capacity = columns.coerceAtLeast(1) * rows.coerceAtLeast(1)
        return ((itemCount.coerceAtLeast(0) + capacity - 1) / capacity).coerceAtLeast(1)
    }

    fun pageForIndex(index: Int, columns: Int, rows: Int): Int {
        if (available) return nativePageForIndex(index, columns, rows)
        return index.coerceAtLeast(0) / (columns.coerceAtLeast(1) * rows.coerceAtLeast(1))
    }

    fun moveTarget(current: Int, step: Int, visibleCount: Int): Int {
        if (available) return nativeMoveTarget(current, step, visibleCount)
        val target = current + step.compareTo(0)
        return if (current !in 0 until visibleCount || target !in 0 until visibleCount) -1 else target
    }

    fun clampPage(page: Int, count: Int): Int {
        if (available) return nativeClampPage(page, count)
        return page.coerceIn(0, maxOf(0, count - 1))
    }

    fun gestureDirection(dx: Float, dy: Float, threshold: Float): Int {
        if (available) return nativeGestureDirection(dx, dy, threshold)
        return when {
            kotlin.math.abs(dx) >= threshold && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.35f -> if (dx < 0) 1 else 2
            kotlin.math.abs(dy) >= threshold && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.35f -> if (dy < 0) 3 else 4
            else -> 0
        }
    }
}
