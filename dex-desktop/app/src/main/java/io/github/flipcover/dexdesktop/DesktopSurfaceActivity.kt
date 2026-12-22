package io.github.flipcover.dexdesktop

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
import java.util.Date

/**
 * Phase 2: desktop shell only. Cross-app window management remains a firmware
 * capability. No Cover OS components or settings are changed.
 */
class DesktopSurfaceActivity : Activity() {
    companion object {
        const val EXTRA_DISPLAY_ID = "io.github.flipcover.dexdesktop.extra.DISPLAY_ID"
    }

    private var targetDisplayId = -1
    private lateinit var root: LinearLayout
    private lateinit var grid: LinearLayout
    private lateinit var favorites: LinearLayout
    private lateinit var favoritesSection: LinearLayout
    private lateinit var search: EditText
    private lateinit var clock: TextView
    private var apps: List<ResolveInfo> = emptyList()
    private var columns = 5
    private var menuOpen = true
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (::clock.isInitialized) updateClock()
            handler.postDelayed(this, 15000L)
        }
    }
    private val prefs by lazy { getSharedPreferences("desktop_shell", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        targetDisplayId = intent.getIntExtra(EXTRA_DISPLAY_ID, currentDisplayId())
        if (currentDisplayId() != targetDisplayId || targetDisplayId == Display.DEFAULT_DISPLAY) {
            Toast.makeText(this, "显示器路由不匹配，已退出桌面。", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        menuOpen = savedInstanceState?.getBoolean("menu", true) ?: true
        buildDesktop()
        loadApps()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("menu", menuOpen)
        super.onSaveInstanceState(outState)
    }

    private fun buildDesktop() {
        val width = resources.configuration.screenWidthDp
        columns = (width / 96).coerceIn(3, 8)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(8))
            background = wallpaper(prefs.getInt("wallpaper", 0))
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = panel(0xDD1C2938.toInt())
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        header.addView(label("Z Flip5 Desktop", 20f), LinearLayout.LayoutParams(0, dp(44), 1f))
        clock = label("", 14f).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        header.addView(clock)
        root.addView(header)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(8))
        }
        search = EditText(this).apply {
            hint = "搜索应用"
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(0xFFB8C7D9.toInt())
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = panel(0xDD1C2938.toInt())
        }
        body.addView(search)
        favoritesSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        favoritesSection.addView(label("收藏应用（长按应用图标可添加/移除）", 13f))
        favorites = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val favoritesScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(favorites)
        }
        favoritesSection.addView(favoritesScroll)
        body.addView(favoritesSection)
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(grid) }
        body.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        body.tag = "app_menu"
        body.visibility = if (menuOpen) View.VISIBLE else View.GONE
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val taskbar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = panel(0xEE1C2938.toInt())
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        val start = Button(this).apply {
            text = "应用"
            isAllCaps = false
            setOnClickListener {
                menuOpen = !menuOpen
                body.visibility = if (menuOpen) View.VISIBLE else View.GONE
            }
        }
        taskbar.addView(start)
        taskbar.addView(Button(this).apply {
            text = "最近打开"
            isAllCaps = false
            setOnClickListener { showRecentApps() }
        })
        taskbar.addView(Button(this).apply {
            text = if (prefs.getBoolean("sort_recent", false)) "按名称" else "按最近"
            isAllCaps = false
            setOnClickListener {
                val recentFirst = !prefs.getBoolean("sort_recent", false)
                prefs.edit().putBoolean("sort_recent", recentFirst).apply()
                text = if (recentFirst) "按名称" else "按最近"
                renderApps(search.text.toString())
            }
        })
        taskbar.addView(label("桌面 · Display $targetDisplayId", 12f),
            LinearLayout.LayoutParams(0, dp(44), 1f))
        taskbar.addView(Button(this).apply {
            text = "壁纸"
            isAllCaps = false
            setOnClickListener { chooseWallpaper() }
        })
        taskbar.addView(Button(this).apply {
            text = "退出"
            isAllCaps = false
            setOnClickListener { finish() }
        })
        root.addView(taskbar)
        setContentView(root)
        updateClock()
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderApps(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(tick)
        handler.post(tick)
        if (::search.isInitialized) loadApps()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun chooseWallpaper() {
        val names = arrayOf("深海蓝", "紫色星夜", "墨绿")
        AlertDialog.Builder(this)
            .setTitle("桌面壁纸")
            .setSingleChoiceItems(names, prefs.getInt("wallpaper", 0)) { dialog, which ->
                prefs.edit().putInt("wallpaper", which).apply()
                root.background = wallpaper(which)
                dialog.dismiss()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun wallpaper(index: Int): GradientDrawable {
        val colors = when (index) {
            1 -> intArrayOf(0xFF33234F.toInt(), 0xFF62436F.toInt(), 0xFF171529.toInt())
            2 -> intArrayOf(0xFF163A38.toInt(), 0xFF306357.toInt(), 0xFF101F20.toInt())
            else -> intArrayOf(0xFF162B46.toInt(), 0xFF284B67.toInt(), 0xFF101722.toInt())
        }
        return GradientDrawable(GradientDrawable.Orientation.TL_BR, colors)
    }

    private fun updateClock() {
        clock.text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        renderApps(search.text.toString())
    }

    private fun renderApps(query: String) {
        renderFavorites()
        grid.removeAllViews()
        val matching = apps.filter {
            it.loadLabel(packageManager).toString().contains(query.trim(), ignoreCase = true)
        }
        val filtered = if (prefs.getBoolean("sort_recent", false)) {
            val recentOrder = recentComponents().withIndex().associate { it.value to it.index }
            matching.sortedWith(
                compareBy<ResolveInfo> { recentOrder[componentOf(it)] ?: Int.MAX_VALUE }
                    .thenBy { it.loadLabel(packageManager).toString().lowercase() }
            )
        } else {
            matching.sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        }
        if (filtered.isEmpty()) {
            grid.addView(label("没有找到应用", 14f))
            return
        }
        filtered.chunked(columns).forEach { rowApps ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowApps.forEach { app ->
                val button = Button(this).apply {
                    text = app.loadLabel(packageManager).toString()
                    textSize = 12f
                    isAllCaps = false
                    maxLines = 2
                    background = panel(0xCC24374B.toInt())
                    setTextColor(Color.WHITE)
                    val icon = app.loadIcon(packageManager).mutate()
                    icon.setBounds(0, 0, dp(32), dp(32))
                    setCompoundDrawables(null, icon, null, null)
                    compoundDrawablePadding = dp(4)
                    setOnClickListener { launchApp(app) }
                    setOnLongClickListener {
                        toggleFavorite(app)
                        true
                    }
                }
                row.addView(button, LinearLayout.LayoutParams(0, dp(88), 1f).apply {
                    setMargins(dp(3), dp(4), dp(3), dp(4))
                })
            }
            repeat(columns - rowApps.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(88), 1f))
            }
            grid.addView(row)
        }
    }

    private fun favoriteComponents(): List<String> =
        prefs.getString("favorite_components", "").orEmpty()
            .split("\n").filter { it.isNotBlank() }

    private fun componentOf(app: ResolveInfo): String =
        android.content.ComponentName(app.activityInfo.packageName, app.activityInfo.name)
            .flattenToString()

    private fun toggleFavorite(app: ResolveInfo) {
        val component = componentOf(app)
        val current = favoriteComponents()
        val updated = if (component in current) current - component else current + component
        prefs.edit().putString("favorite_components", updated.joinToString("\n")).apply()
        renderApps(search.text.toString())
        Toast.makeText(
            this,
            if (component in current) "已从收藏移除" else "已添加到收藏",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun renderFavorites() {
        favorites.removeAllViews()
        val favoriteApps = favoriteComponents().mapNotNull { component ->
            apps.firstOrNull { componentOf(it) == component }
        }
        favoritesSection.visibility = if (favoriteApps.isEmpty()) View.GONE else View.VISIBLE
        favoriteApps.forEach { app ->
            val button = Button(this).apply {
                text = app.loadLabel(packageManager).toString()
                isAllCaps = false
                textSize = 11f
                maxLines = 1
                setOnClickListener { launchApp(app) }
                setOnLongClickListener {
                    toggleFavorite(app)
                    true
                }
            }
            favorites.addView(button, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)
            ).apply { setMargins(dp(3), dp(2), dp(3), dp(2)) })
        }
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayId(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        display?.displayId ?: -1
    } else {
        windowManager.defaultDisplay.displayId
    }

    private fun launchApp(app: ResolveInfo) {
        val manager = getSystemService(DISPLAY_SERVICE) as DisplayManager
        val target = manager.getDisplay(targetDisplayId)
        if (target == null || target.state != Display.STATE_ON ||
            currentDisplayId() != targetDisplayId) {
            Toast.makeText(this, "目标显示器不可用，未回退到主屏。", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.activityInfo.packageName, app.activityInfo.name)
        try {
            val options = ActivityOptions.makeBasic().apply { setLaunchDisplayId(targetDisplayId) }
            startActivity(intent, options.toBundle())
            rememberLaunch(app)
        } catch (_: SecurityException) {
            Toast.makeText(this, "系统不允许在此显示器启动应用。", Toast.LENGTH_LONG).show()
        } catch (_: RuntimeException) {
            Toast.makeText(this, "应用启动失败，未回退到主屏。", Toast.LENGTH_LONG).show()
        }
    }

    // Local launch history only; this is not a system running-task list.
    private fun rememberLaunch(app: ResolveInfo) {
        val component = android.content.ComponentName(
            app.activityInfo.packageName, app.activityInfo.name
        ).flattenToString()
        val recent = (listOf(component) + recentComponents().filter { it != component }).take(8)
        prefs.edit().putString("recent_components", recent.joinToString("\n")).apply()
    }

    private fun recentComponents(): List<String> =
        prefs.getString("recent_components", "").orEmpty().split("\n").filter { it.isNotBlank() }

    private fun showRecentApps() {
        val recent = recentComponents().mapNotNull { component ->
            apps.firstOrNull {
                android.content.ComponentName(it.activityInfo.packageName, it.activityInfo.name)
                    .flattenToString() == component
            }
        }
        if (recent.isEmpty()) {
            Toast.makeText(this, "暂无桌面启动记录", Toast.LENGTH_SHORT).show()
            return
        }
        val names = recent.map { it.loadLabel(packageManager).toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("最近从桌面打开")
            .setItems(names) { _, which -> launchApp(recent[which]) }
            .setNegativeButton("关闭", null)
            .setNeutralButton("清空记录") { _, _ -> confirmClearRecent() }
            .show()
    }

    private fun confirmClearRecent() {
        AlertDialog.Builder(this)
            .setTitle("清空桌面启动记录？")
            .setMessage("仅清除本桌面的最近打开记录，不会关闭应用或影响系统任务列表。")
            .setNegativeButton("取消", null)
            .setPositiveButton("清空") { _, _ ->
                prefs.edit().remove("recent_components").apply()
                Toast.makeText(this, "桌面启动记录已清空", Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun panel(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    private fun label(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
