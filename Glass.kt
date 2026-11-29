package com.hyper.launcher

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

object Glass {
    /** Панель-«стекло»: 0 — тёмная плашка, 1 — мягкое (светлое), 2 — матовое (дымчатое). */
    fun bg(c: Context, p: Prefs, r: Int): Drawable {
        fun g(fill: Int, stroke: Int = 0) = GradientDrawable().apply {
            cornerRadius = c.dp(r).toFloat(); setColor(fill)
            if (stroke != 0) setStroke(c.dp(1), stroke)
        }
        return when (p.glass) {
            0 -> g(Color.argb(175, 24, 24, 28))
            1 -> LayerDrawable(arrayOf<Drawable>(g(Color.argb(36, 0, 0, 0)), g(Color.argb(52, 255, 255, 255), Color.argb(120, 255, 255, 255))))
            else -> LayerDrawable(arrayOf<Drawable>(g(Color.argb(110, 26, 26, 32)), g(Color.argb(22, 255, 255, 255), Color.argb(64, 255, 255, 255))))
        }
    }

    /** Радиус размытия обоев позади окна (px). */
    fun blur(c: Context, p: Prefs) = if (p.glass == 0) 0 else c.dp(p.blur / 2)
}
