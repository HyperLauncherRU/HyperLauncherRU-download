package com.hyper.launcher

import android.content.Context

class Prefs(c: Context) {
    private val sp = c.getSharedPreferences("hl", Context.MODE_PRIVATE)
    private fun g(k: String, d: Int) = sp.getInt(k, d)
    private fun s(k: String, v: Int) = sp.edit().putInt(k, v).apply()

    var accent: Int
        get() = g("accent", 0xFFFF6700.toInt())
        set(v) = s("accent", v)
    var tint: Int           // 0..100 — насколько иконки окрашены акцентом (100 = «тематические» иконки)
        get() = g("tint", 0)
        set(v) = s("tint", v)
    var shape: Int          // 0 сквиркл, 1 круг, 2 скруглённый квадрат, 3 капля
        get() = g("shape", 0)
        set(v) = s("shape", v)
    var glass: Int          // 0 выкл, 1 мягкое, 2 матовое
        get() = g("glass", 1)
        set(v) = s("glass", v)
    var blur: Int           // 0..100
        get() = g("blur", 60)
        set(v) = s("blur", v)
    var speed: Int          // 0 быстро, 1 баланс, 2 мягко
        get() = g("speed", 0)
        set(v) = s("speed", v)

    fun iconKey() = "$accent/$tint/$shape"
    fun sig() = "$accent/$tint/$shape/$glass/$blur/$speed"
}
