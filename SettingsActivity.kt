package com.hyper.launcher

import android.app.Activity
import android.content.pm.LauncherApps
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Process
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*

class SettingsActivity : Activity() {
    private lateinit var p: Prefs
    private lateinit var col: LinearLayout
    private val swatches = intArrayOf(
        0xFFFF6700.toInt(), 0xFFFF453A.toInt(), 0xFFFF375F.toInt(), 0xFFBF5AF2.toInt(), 0xFF0A84FF.toInt(),
        0xFF64D2FF.toInt(), 0xFF30D158.toInt(), 0xFFFFD60A.toInt(), 0xFF8E8E93.toInt(), 0xFFFFFFFF.toInt()
    )

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        p = Prefs(this)
        window.setDecorFitsSystemWindows(false)
        window.isNavigationBarContrastEnforced = false
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(24)) }
        val sv = ScrollView(this).apply {
            addView(col); clipToPadding = false; setBackgroundColor(Color.argb(120, 0, 0, 0))
            setOnApplyWindowInsetsListener { v, i ->
                val s = i.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(s.left, s.top, s.right, s.bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(sv)
        render()
    }

    private fun label(t: String, size: Float, bold: Boolean) = TextView(this).apply {
        text = t; textSize = size; setTextColor(Color.WHITE); if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun chip(t: String, on: Boolean, f: () -> Unit) = TextView(this).apply {
        text = t; gravity = Gravity.CENTER; textSize = 13f; setPadding(dp(8), dp(11), dp(8), dp(11))
        setTextColor(if (on && Color.luminance(p.accent) > .45f) Color.BLACK else Color.WHITE)
        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(if (on) p.accent else Color.argb(48, 255, 255, 255)) }
        setOnClickListener { f() }
    }

    private fun card(title: String? = null, body: LinearLayout.() -> Unit) {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(16)); background = Glass.bg(context, p, 24)
        }
        if (title != null) c.addView(label(title, 15f, true), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        c.body()
        col.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }

    private fun LinearLayout.chips(names: List<String>, sel: Int, set: (Int) -> Unit) {
        val r = LinearLayout(context)
        names.forEachIndexed { i, n ->
            r.addView(chip(n, i == sel) { set(i); render() }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = dp(8) })
        }
        addView(r)
    }

    private fun LinearLayout.seek(name: String, v: Int, set: (Int) -> Unit) {
        val t = label("$name: $v%", 14f, false)
        val sb = SeekBar(context).apply {
            max = 100; progress = v
            progressTintList = ColorStateList.valueOf(p.accent); thumbTintList = ColorStateList.valueOf(p.accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: SeekBar, x: Int, u: Boolean) { t.text = "$name: $x%" }
                override fun onStartTrackingTouch(b: SeekBar) {}
                override fun onStopTrackingTouch(b: SeekBar) { set(b.progress); render() }
            })
        }
        addView(t); addView(sb)
    }

    private fun render() {
        col.removeAllViews()
        val ac = p.accent
        col.addView(label("Hyper Launcher", 26f, true), LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(4), dp(8), 0, dp(14)) })

        card {   // живой предпросмотр
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER }
            getSystemService(LauncherApps::class.java).getActivityList(null, Process.myUserHandle()).take(5).forEach {
                row.addView(ImageView(context).apply { setImageBitmap(Icons.make(it.getIcon(0), dp(56), p.shape, p.accent, p.tint)) }, LinearLayout.LayoutParams(0, dp(56), 1f))
            }
            addView(row)
        }

        card("Акцентный цвет") {
            val row = LinearLayout(context)
            for (c in swatches) row.addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(c)
                    setStroke(dp(if (c == ac) 3 else 1), if (c == ac) Color.WHITE else Color.argb(90, 255, 255, 255))
                }
                setOnClickListener { p.accent = c; render() }
            }, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(10) })
            addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(row) })
            val f = EditText(context).apply {
                setText(String.format("#%06X", ac and 0xFFFFFF)); setTextColor(Color.WHITE); isSingleLine = true
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
            val r = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            r.addView(f, LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(chip("Применить", false) {
                try { p.accent = Color.parseColor(f.text.toString().trim()); render() } catch (e: Exception) { f.error = "#RRGGBB" }
            }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(10) })
            addView(r)
        }

        card("Цвет иконок") { seek("Интенсивность акцента (100% — тематические иконки)", p.tint) { p.tint = it } }
        card("Форма иконок") { chips(listOf("Сквиркл", "Круг", "Скругл.", "Капля"), p.shape) { p.shape = it } }
        card("Стекло") {
            chips(listOf("Выкл", "Мягкое", "Матовое"), p.glass) { p.glass = it }
            if (p.glass != 0) { addView(View(context), LinearLayout.LayoutParams(-1, dp(12))); seek("Размытие", p.blur) { p.blur = it } }
        }
        card("Анимации открытия и закрытия") { chips(listOf("Быстро", "Баланс", "Мягко"), p.speed) { p.speed = it } }

        col.addView(label("Свайп вверх на главном экране — поиск (там виден блюр). Долгое нажатие — эти настройки.", 12f, false).apply { alpha = .75f })
    }
}
