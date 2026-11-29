package com.hyper.launcher

import android.content.pm.LauncherActivityInfo
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import java.util.concurrent.ConcurrentHashMap

object Icons {
    private val cache = ConcurrentHashMap<String, Bitmap>()
    fun clear() = cache.clear()

    fun get(a: LauncherActivityInfo, px: Int, p: Prefs): Bitmap =
        cache.getOrPut(a.componentName.flattenToShortString() + "/" + p.iconKey() + "/" + px) {
            try { make(a.getIcon(0), px, p.shape, p.accent, p.tint) }
            catch (e: Exception) { Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888) }
        }

    private fun shape(kind: Int, s: Float): Path {
        val p = Path()
        when (kind) {
            1 -> p.addCircle(s / 2, s / 2, s / 2, Path.Direction.CW)
            2 -> p.addRoundRect(RectF(0f, 0f, s, s), s * .26f, s * .26f, Path.Direction.CW)
            3 -> p.addRoundRect(RectF(0f, 0f, s, s), floatArrayOf(s / 2, s / 2, s / 2, s / 2, s / 2, s / 2, s * .1f, s * .1f), Path.Direction.CW)
            else -> {   // сквиркл (суперэллипс)
                val h = s / 2.0
                for (i in 0..128) {
                    val t = i * 2 * Math.PI / 128
                    val c = Math.cos(t); val d = Math.sin(t)
                    val x = (h + h * Math.signum(c) * Math.pow(Math.abs(c), 0.42)).toFloat()
                    val y = (h + h * Math.signum(d) * Math.pow(Math.abs(d), 0.42)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
            }
        }
        return p
    }

    private fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())

    private fun dark(a: Int): Int { val h = FloatArray(3); Color.colorToHSV(a, h); h[2] *= .3f; return Color.HSVToColor(h) }
    private fun light(a: Int): Int { val h = FloatArray(3); Color.colorToHSV(a, h); h[1] *= .14f; h[2] = 1f; return Color.HSVToColor(h) }

    /** Градиентная карта: тени -> тёмный акцент, середина -> акцент, света -> светлый акцент. */
    private fun toned(b: Bitmap, accent: Int, amt: Float) {
        val dk = dark(accent); val lt = light(accent)
        val n = b.width * b.height
        val px = IntArray(n); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        for (i in 0 until n) {
            val c = px[i]
            val l = (.299f * Color.red(c) + .587f * Color.green(c) + .114f * Color.blue(c)) / 255f
            val m = if (l < .5f) mix(dk, accent, l * 2) else mix(accent, lt, (l - .5f) * 2)
            px[i] = mix(c, m, amt)
        }
        b.setPixels(px, 0, b.width, 0, 0, b.width, b.height)
    }

    fun make(d: Drawable, px: Int, kind: Int, accent: Int, tint: Int): Bitmap {
        val raw = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(raw)
        c.drawColor(0xFFF2F2F7.toInt())
        var amt = tint / 100f
        if (d is AdaptiveIconDrawable) {
            val ov = (px * .25f).toInt()
            val mono = if (Build.VERSION.SDK_INT >= 33 && tint == 100) d.monochrome else null
            if (mono != null) {      // тематическая иконка: монохромный слой на плашке акцентного цвета
                c.drawColor(mix(dark(accent), accent, .55f))
                mono.setBounds(-ov, -ov, px + ov, px + ov); mono.setTint(light(accent)); mono.draw(c)
                amt = 0f
            } else {
                d.background?.let { it.setBounds(-ov, -ov, px + ov, px + ov); it.draw(c) }
                d.foreground?.let { it.setBounds(-ov, -ov, px + ov, px + ov); it.draw(c) }
            }
        } else {
            val i = (px * .16f).toInt()
            d.setBounds(i, i, px - i, px - i); d.draw(c)
        }
        if (amt > 0f) toned(raw, accent, amt)

        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val o = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        o.drawPath(shape(kind, px.toFloat()), paint)                  // сглаженная маска формы
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        o.drawBitmap(raw, 0f, 0f, paint)
        return out
    }
}
