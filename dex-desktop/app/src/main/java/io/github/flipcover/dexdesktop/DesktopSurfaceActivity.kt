package io.github.flipcover.dexdesktop

import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Minimal desktop surface. This is deliberately an ordinary Activity:
 * freeform and cross-app windowing remain system/firmware capabilities,
 * not something this APK can grant itself.
 */
class DesktopSurfaceActivity : Activity() {
    companion object {
        const val EXTRA_DISPLAY_ID = "io.github.flipcover.dexdesktop.extra.DISPLAY_ID"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val requestedId = intent.getIntExtra(EXTRA_DISPLAY_ID, -1)
        val actualId = display?.displayId ?: -1
        val manager = getSystemService(DISPLAY_SERVICE) as DisplayManager
        val targetStillPresent = manager.getDisplay(requestedId) != null

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            setBackgroundColor(0xFF101722.toInt())
        }
        val heading = TextView(this).apply {
            text = "Z Flip5 DeX Desktop"
            textSize = 30f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }
        val info = TextView(this).apply {
            text = buildString {
                append("桌面原型已启动\n\n")
                append("请求目标 Display: $requestedId\n")
                append("实际运行 Display: $actualId\n")
                append("目标仍存在: $targetStillPresent\n\n")
                append("下一阶段：任务栏、应用网格、窗口启动与输入管理。")
            }
            textSize = 16f
            setTextColor(0xFFB8C7D9.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }
        root.addView(heading, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(info, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        setContentView(root)
    }
}
