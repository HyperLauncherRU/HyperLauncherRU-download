package com.hyper.launcher

import android.animation.ValueAnimator
import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Process
import android.provider.MediaStore
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.view.animation.PathInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.*

/** Горизонтальный пейджер: страницы «примагничиваются», флик листает на одну страницу. */
class Pager(c: Context) : HorizontalScrollView(c) {
    private var flung = false
    init { isHorizontalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER }

    private fun go(t: Int) {
        val w = width.coerceAtLeast(1)
        val max = (getChildAt(0).width / w - 1).coerceAtLeast(0)
        smoothScrollTo(t.coerceIn(0, max) * w, 0)
    }

    override fun fling(velocityX: Int) {
        flung = true
        val c = scrollX.toFloat() / width.coerceAtLeast(1)
        go(if (velocityX > 0) Math.ceil(c.toDouble()).toInt() else Math.floor(c.toDouble()).toInt())
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val r = super.onTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (!flung) go(Math.round(scrollX.toFloat() / width.coerceAtLeast(1)))
            flung = false
        }
        return r
    }
}

class LauncherActivity : Activity() {
    private lateinit var p: Prefs
    private lateinit var la: LauncherApps
    private lateinit var home: LinearLayout
    private lateinit var pages: LinearLayout
    private lateinit var pager: Pager
    private lateinit var dots: LinearLayout
    private lateinit var dock: LinearLayout
    private lateinit var overlay: LinearLayout
    private lateinit var grid: GridView
    private lateinit var search: EditText
    private var apps = listOf<LauncherActivityInfo>()
    private var shown = listOf<LauncherActivityInfo>()
    private var sig = ""
    private var styleKey = ""
    private var loading = false
    private var away = false
    private var drawer = false
    private var page = -1
    private var blur = 0
    private val ease = PathInterpolator(.2f, 0f, 0f, 1f)
    private val dur: Long get() = longArrayOf(160L, 230L, 330L)[p.speed]
    private val iconPx get() = dp(56)

    private val gd by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (!drawer && vy < -1500f && Math.abs(vy) > Math.abs(vx) * 1.6f) { showDrawer(); return true }
                return false
            }
        })
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        p = Prefs(this)
        la = getSystemService(LauncherApps::class.java)
        window.setDecorFitsSystemWindows(false)
        window.isNavigationBarContrastEnforced = false

        pager = Pager(this)
        pages = LinearLayout(this)
        pager.addView(pages, FrameLayout.LayoutParams(-2, -1))
        pager.setOnScrollChangeListener { _, x, _, _, _ -> mark((x + pager.width / 2) / pager.width.coerceAtLeast(1)) }
        dots = LinearLayout(this).apply { gravity = Gravity.CENTER }
        dock = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(10), dp(8), dp(10)) }
        home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(pager, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(dots, LinearLayout.LayoutParams(-1, dp(22)))
            addView(dock, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(14), 0, dp(14), dp(10)) })
        }

        search = EditText(this).apply {
            hint = "Поиск приложений"; setHintTextColor(Color.argb(170, 255, 255, 255)); setTextColor(Color.WHITE)
            textSize = 16f; isSingleLine = true; setPadding(dp(20), 0, dp(20), 0)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { filter(s?.toString() ?: "") }
                override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
                override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
            })
        }
        grid = GridView(this).apply {
            numColumns = 4; verticalSpacing = dp(16); clipToPadding = false
            setPadding(dp(8), dp(16), dp(8), dp(24)); selector = ColorDrawable(Color.TRANSPARENT)
            adapter = object : BaseAdapter() {
                override fun getCount() = shown.size
                override fun getItem(i: Int): Any = shown[i]
                override fun getItemId(i: Int) = i.toLong()
                override fun getView(i: Int, v: View?, g: ViewGroup?): View = cell(shown[i], true)
            }
        }
        overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            setBackgroundColor(Color.argb(80, 0, 0, 0))
            addView(search, LinearLayout.LayoutParams(-1, dp(50)).apply { setMargins(dp(16), dp(8), dp(16), 0) })
            addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        }

        val root = FrameLayout(this).apply { addView(home, -1, -1); addView(overlay, -1, -1) }
        root.setOnApplyWindowInsetsListener { _, ins ->
            val s = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            home.setPadding(s.left, s.top, s.right, s.bottom)
            overlay.setPadding(s.left, s.top, s.right, s.bottom)
            WindowInsets.CONSUMED
        }
        setContentView(root)
    }

    // ───────── данные ─────────
    private fun query() = la.getActivityList(null, Process.myUserHandle()).sortedBy { it.label.toString().lowercase() }

    private fun refresh() {
        if (loading) return
        loading = true
        Thread {
            val list = query()
            val k = p.iconKey()
            if (k != styleKey) { Icons.clear(); styleKey = k }
            val s = p.sig() + list.joinToString("|") { it.componentName.flattenToShortString() }
            val changed = s != sig
            if (changed) list.forEach { Icons.get(it, iconPx, p) }          // иконки готовим не в UI-потоке
            val d = if (changed) dockApps(list) else emptyList()
            runOnUiThread { loading = false; if (changed) { sig = s; apps = list; build(d) } }
        }.start()
    }

    /** Док: приложения по умолчанию для звонков, сообщений, браузера и камеры. */
    private fun dockApps(list: List<LauncherActivityInfo>): List<LauncherActivityInfo> {
        val want = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER),
            Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        )
        return want.mapNotNull { i ->
            val pkg = packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            list.firstOrNull { it.componentName.packageName == pkg }
        }.distinct()
    }

    // ───────── интерфейс ─────────
    private fun build(d: List<LauncherActivityInfo>) {
        pages.removeAllViews(); dock.removeAllViews(); dots.removeAllViews()
        val w = resources.displayMetrics.widthPixels
        apps.chunked(24).forEach { chunk ->
            val g = GridLayout(this).apply { columnCount = 4; rowCount = 6; isLongClickable = true; setOnLongClickListener { settings(); true } }
            for (i in 0 until 24) {
                val lp = GridLayout.LayoutParams(GridLayout.spec(i / 4, 1f), GridLayout.spec(i % 4, 1f)).apply { width = 0; height = 0 }
                g.addView(if (i < chunk.size) cell(chunk[i], true) else Space(this), lp)
            }
            pages.addView(g, LinearLayout.LayoutParams(w, -1))
        }
        dock.background = Glass.bg(this, p, 30)
        search.background = Glass.bg(this, p, 25)
        d.forEach { dock.addView(cell(it, false), LinearLayout.LayoutParams(0, -2, 1f)) }
        if (pages.childCount > 1) repeat(pages.childCount) {
            dots.addView(View(this), LinearLayout.LayoutParams(dp(6), dp(6)).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        page = -1
        mark((pager.scrollX + pager.width / 2) / pager.width.coerceAtLeast(1))
        shown = apps
        (grid.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun cell(a: LauncherActivityInfo, label: Boolean): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        addView(ImageView(context).apply { setImageBitmap(Icons.get(a, iconPx, p)) }, LinearLayout.LayoutParams(iconPx, iconPx))
        if (label) addView(TextView(context).apply {
            text = a.label; textSize = 11f; setTextColor(Color.WHITE); maxLines = 1; gravity = Gravity.CENTER
            ellipsize = TextUtils.TruncateAt.END; setPadding(dp(3), dp(5), dp(3), 0)
            setShadowLayer(6f, 0f, 2f, Color.argb(150, 0, 0, 0))
        }, LinearLayout.LayoutParams(-1, -2))
        setOnClickListener { launch(a, it) }
        setOnLongClickListener { settings(); true }
    }

    private fun mark(i: Int) {
        if (i == page) return
        page = i
        for (k in 0 until dots.childCount) dots.getChildAt(k).background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (k == i) p.accent else Color.argb(110, 255, 255, 255))
        }
    }

    private fun filter(q: String) {
        val s = q.trim().lowercase()
        shown = if (s.isEmpty()) apps else apps.filter { it.label.toString().lowercase().contains(s) }
        (grid.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun settings() = startActivity(Intent(this, SettingsActivity::class.java))

    // ───────── анимации ─────────
    private fun launch(a: LauncherActivityInfo, v: View) {
        val anim = intArrayOf(R.anim.app_open_fast, R.anim.app_open_normal, R.anim.app_open_soft)[p.speed]
        val r = Rect(); v.getGlobalVisibleRect(r)
        try {
            la.startMainActivity(a.componentName, a.user, r, ActivityOptions.makeCustomAnimation(this, anim, R.anim.hold).toBundle())
            if (drawer) hideDrawer()
        } catch (e: Exception) { }
    }

    /** Возврат на рабочий стол после закрытия приложения: лёгкий «наезд» и проявление. */
    private fun popIn() {
        for (v in arrayOf<View>(pager, dots, dock)) {
            v.alpha = 0f; v.scaleX = 1.1f; v.scaleY = 1.1f
            v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(dur).setInterpolator(ease).start()
        }
    }

    private fun blurTo(t: Int) {
        ValueAnimator.ofInt(blur, t).apply {
            duration = dur + 80
            addUpdateListener { blur = it.animatedValue as Int; window.setBackgroundBlurRadius(blur) }
        }.start()
    }

    private fun showDrawer() {
        drawer = true
        search.setText("")
        overlay.visibility = View.VISIBLE; overlay.alpha = 0f; overlay.translationY = dp(70).toFloat()
        overlay.animate().alpha(1f).translationY(0f).setDuration(dur + 70).setInterpolator(ease).start()
        home.animate().alpha(0f).scaleX(.94f).scaleY(.94f).setDuration(dur).setInterpolator(ease).start()
        blurTo(Glass.blur(this, p))
    }

    private fun hideDrawer() {
        drawer = false
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(search.windowToken, 0)
        overlay.animate().alpha(0f).translationY(dp(70).toFloat()).setDuration(dur).setInterpolator(ease)
            .withEndAction { overlay.visibility = View.GONE }.start()
        home.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(dur).setInterpolator(ease).start()
        blurTo(0)
    }

    // ───────── жизненный цикл ─────────
    override fun onResume() {
        super.onResume()
        refresh()
        if (away) { away = false; if (!drawer) popIn() }
    }

    override fun onPause() { super.onPause(); away = true }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (drawer) hideDrawer() else pager.smoothScrollTo(0, 0)
    }

    override fun onBackPressed() { if (drawer) hideDrawer() else pager.smoothScrollTo(0, 0) }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean { gd.onTouchEvent(e); return super.dispatchTouchEvent(e) }
}
