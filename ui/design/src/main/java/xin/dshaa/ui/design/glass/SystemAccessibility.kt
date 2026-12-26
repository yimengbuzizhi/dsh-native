package xin.dshaa.ui.design.glass

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.provider.Settings

/**
 * 系统无障碍偏好检测（仅作为默认值，用户主动修改的设置永远优先）。
 */
object SystemAccessibility {
    /** 开发者选项或无障碍中启用了「移除动画」。 */
    fun animationsOff(context: Context): Boolean =
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)

    /** 「高对比度文字」或 Android 14+ 中/高对比度主题。 */
    fun highContrast(context: Context): Boolean {
        val text = runCatching {
            Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1
        }.getOrDefault(false)
        if (text) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val ui = context.getSystemService(UiModeManager::class.java)
            if (ui != null && runCatching { ui.contrast }.getOrDefault(0f) >= 0.5f) return true
        }
        return false
    }
}
