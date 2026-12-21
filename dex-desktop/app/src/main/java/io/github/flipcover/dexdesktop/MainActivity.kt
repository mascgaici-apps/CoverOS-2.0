package io.github.flipcover.dexdesktop

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Phase-0 shell: display inventory and explicit target selection.
 *
 * Safety invariants:
 * - Never assume a display ID is stable across boots or reconnects.
 * - Never silently fall back to the default display when a selected target is unavailable.
 * - Do not change any Cover OS component or setting.
 */
class MainActivity : Activity(), DisplayManager.DisplayListener {
    private lateinit var displayManager: DisplayManager
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private lateinit var displayList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        buildUi()
        displayManager.registerDisplayListener(this, null)
        refreshDisplays()
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(this)
        super.onDestroy()
    }

    override fun onDisplayAdded(displayId: Int) = refreshDisplays()
    override fun onDisplayRemoved(displayId: Int) = refreshDisplays()
    override fun onDisplayChanged(displayId: Int) = refreshDisplays()

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(20))
            setBackgroundColor(0xFF101722.toInt())
        }
        val title = TextView(this).apply {
            text = "Z Flip5 DeX Desktop"
            textSize = 25f
            setTextColor(0xFFFFFFFF.toInt())
        }
        val subtitle = TextView(this).apply {
            text = "独立桌面原型 · Phase 0"
            textSize = 14f
            setTextColor(0xFFB8C7D9.toInt())
            setPadding(0, dp(5), 0, dp(16))
        }
        status = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF9FE3B1.toInt())
            setPadding(0, 0, 0, dp(12))
        }
        val refresh = Button(this).apply {
            text = "刷新显示器"
            setOnClickListener { refreshDisplays() }
        }
        val section = TextView(this).apply {
            text = "可用显示器"
            textSize = 18f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, dp(18), 0, dp(8))
        }
        displayList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(displayList)
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(status)
        root.addView(refresh)
        root.addView(section)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        content = root
        setContentView(root)
    }

    private fun refreshDisplays() {
        if (!::displayList.isInitialized) return
        displayList.removeAllViews()
        val displays = displayManager.displays
            .sortedWith(compareBy<Display> { it.displayId != Display.DEFAULT_DISPLAY }.thenBy { it.displayId })

        status.text = "检测到 ${displays.size} 个显示器。选择目标前请确认显示器身份；不会自动切换到主屏。"

        if (displays.isEmpty()) {
            displayList.addView(label("系统暂未报告可用显示器。"))
            return
        }

        displays.forEach { display ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setBackgroundColor(0xFF1C2938.toInt())
                val params = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                layoutParams = params
            }
            val name = TextView(this).apply {
                text = display.name
                textSize = 17f
                setTextColor(0xFFFFFFFF.toInt())
            }
            val details = TextView(this).apply {
                text = buildString {
                    append("Display ID: ${display.displayId}")
                    append("  ·  ${display.mode.physicalWidth}×${display.mode.physicalHeight}")
                    append("  ·  ${stateName(display.state)}")
                    append("\nflags=0x${display.flags.toString(16)}")
                    if (display.displayId == Display.DEFAULT_DISPLAY) append("  ·  默认主屏")
                }
                textSize = 12f
                setTextColor(0xFFB8C7D9.toInt())
                setPadding(0, dp(5), 0, dp(8))
            }
            val action = Button(this).apply {
                text = if (display.displayId == Display.DEFAULT_DISPLAY) {
                    "当前主屏（仅查看）"
                } else {
                    "尝试在此显示器打开桌面"
                }
                isEnabled = display.displayId != Display.DEFAULT_DISPLAY &&
                    display.state == Display.STATE_ON
                setOnClickListener { launchOnDisplay(display.displayId) }
            }
            card.addView(name)
            card.addView(details)
            card.addView(action)
            displayList.addView(card)
        }
    }

    private fun launchOnDisplay(displayId: Int) {
        val current = displayManager.getDisplay(displayId)
        if (current == null || current.state != Display.STATE_ON) {
            status.text = "目标显示器已断开或关闭。没有执行启动，也没有回退到主屏。"
            return
        }
        try {
            val options = ActivityOptions.makeBasic().apply {
                setLaunchDisplayId(displayId)
            }
            val intent = Intent(this, DesktopSurfaceActivity::class.java).apply {
                putExtra(DesktopSurfaceActivity.EXTRA_DISPLAY_ID, displayId)
            }
            startActivity(intent, options.toBundle())
            status.text = "已请求在 Display $displayId 打开桌面；最终是否允许由系统策略决定。"
        } catch (security: SecurityException) {
            status.text = "系统拒绝在此显示器启动活动（权限或固件策略限制）。未回退到主屏。"
        } catch (error: RuntimeException) {
            status.text = "启动失败：${error.javaClass.simpleName}。未回退到主屏。"
        }
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 14f
        setTextColor(0xFFB8C7D9.toInt())
        setPadding(0, dp(12), 0, dp(12))
    }

    private fun stateName(state: Int): String = when (state) {
        Display.STATE_ON -> "ON"
        Display.STATE_OFF -> "OFF"
        Display.STATE_DOZE -> "DOZE"
        Display.STATE_DOZE_SUSPEND -> "DOZE_SUSPEND"
        Display.STATE_UNKNOWN -> "UNKNOWN"
        else -> "STATE_$state"
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
