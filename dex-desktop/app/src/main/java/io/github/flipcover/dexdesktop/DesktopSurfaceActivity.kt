package io.github.flipcover.dexdesktop

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.ResolveInfo
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * First usable desktop surface: installed-app grid in the selected display.
 * Freeform and cross-app windowing remain controlled by Android/One UI.
 */
class DesktopSurfaceActivity : Activity() {
    companion object {
        const val EXTRA_DISPLAY_ID = "io.github.flipcover.dexdesktop.extra.DISPLAY_ID"
    }

    private var targetDisplayId: Int = -1
    private lateinit var appGrid: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        targetDisplayId = intent.getIntExtra(EXTRA_DISPLAY_ID, display?.displayId ?: -1)
        buildDesktop()
        loadApps()
    }

    private fun buildDesktop() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(18))
            setBackgroundColor(0xFF101722.toInt())
        }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(0xFF1C2938.toInt())
        }
        val title = TextView(this).apply {
            text = "Z Flip5 DeX"
            textSize = 20f
            setTextColor(0xFFFFFFFF.toInt())
        }
        val displayInfo = TextView(this).apply {
            text = "Display $targetDisplayId"
            textSize = 13f
            setTextColor(0xFFB8C7D9.toInt())
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        topBar.addView(title, LinearLayout.LayoutParams(0, dp(42), 1f))
        topBar.addView(displayInfo)

        val section = TextView(this).apply {
            text = "应用"
            textSize = 17f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(dp(2), dp(18), 0, dp(10))
        }
        appGrid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(appGrid)
        }
        root.addView(topBar)
        root.addView(section)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    @Suppress("DEPRECATION")
    private fun loadApps() {
        appGrid.removeAllViews()
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps: List<ResolveInfo> = packageManager
            .queryIntentActivities(launcherIntent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }

        if (apps.isEmpty()) {
            appGrid.addView(TextView(this).apply {
                text = "没有找到可启动的应用。"
                setTextColor(0xFFB8C7D9.toInt())
                textSize = 14f
            })
            return
        }

        apps.chunked(5).forEach { rowApps ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            rowApps.forEach { resolveInfo ->
                val button = Button(this).apply {
                    text = resolveInfo.loadLabel(packageManager).toString()
                    textSize = 11f
                    isAllCaps = false
                    minHeight = dp(76)
                    setCompoundDrawablesWithIntrinsicBounds(
                        null, resolveInfo.loadIcon(packageManager), null, null
                    )
                    compoundDrawablePadding = dp(5)
                    setOnClickListener { launchApp(resolveInfo) }
                }
                row.addView(button, LinearLayout.LayoutParams(0, dp(92), 1f).apply {
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                })
            }
            repeat(5 - rowApps.size) {
                row.addView(TextView(this), LinearLayout.LayoutParams(0, dp(92), 1f))
            }
            appGrid.addView(row)
        }
    }

    private fun launchApp(resolveInfo: ResolveInfo) {
        val manager = getSystemService(DISPLAY_SERVICE) as DisplayManager
        val target = manager.getDisplay(targetDisplayId)
        if (target == null || target.state != android.view.Display.STATE_ON) {
            Toast.makeText(this, "目标显示器已不可用，请重新选择；未回退到主屏。", Toast.LENGTH_LONG).show()
            return
        }
        val launchIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(resolveInfo.activityInfo.packageName, resolveInfo.activityInfo.name)
        try {
            val options = ActivityOptions.makeBasic().apply {
                setLaunchDisplayId(targetDisplayId)
            }
            startActivity(launchIntent, options.toBundle())
        } catch (_: SecurityException) {
            Toast.makeText(this, "系统不允许该应用在此显示器启动。", Toast.LENGTH_LONG).show()
        } catch (_: RuntimeException) {
            Toast.makeText(this, "应用启动失败，未回退到手机主屏。", Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
