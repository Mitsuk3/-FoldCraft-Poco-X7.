package com.tungsten.fcllibrary.util

import android.content.Context
import android.content.Context.MODE_PRIVATE
import android.content.res.Configuration

/**
 * 应用内 UI 缩放：按用户选择的档位覆盖 context 的 densityDpi，全部 dp/sp 尺寸随之等比缩放。
 * 默认 100% 时不做任何包装（opt-in），未调整设置的设备保持系统原生显示效果。
 */
object UiScale {

    /** 可选缩放档位（百分比） */
    @JvmField
    val SCALES = intArrayOf(75, 100, 125, 150, 175, 200)

    private const val KEY = "uiScale"
    private const val DPI_KEY = "astraCustomDpi"

    @JvmStatic
    fun getCustomDpi(context: Context): Int = context.getSharedPreferences("launcher", MODE_PRIVATE).getInt(DPI_KEY, 0).let { if (DpiGeometry.validCustom(it)) it else 0 }

    @JvmStatic
    fun setCustomDpi(context: Context, dpi: Int) {
        require(DpiGeometry.validCustom(dpi))
        context.getSharedPreferences("launcher", MODE_PRIVATE).edit().putInt(DPI_KEY, dpi).putInt(KEY, 100).apply()
    }

    @JvmStatic
    fun systemDpi(context: Context): Int = (context.applicationContext ?: context).resources.configuration.densityDpi

    @JvmStatic
    fun getScale(context: Context): Int =
        context.getSharedPreferences("launcher", MODE_PRIVATE).getInt(KEY, 100)

    @JvmStatic
    fun setScale(context: Context, scale: Int) {
        context.getSharedPreferences("launcher", MODE_PRIVATE).edit().putInt(KEY, scale).putInt(DPI_KEY, 0).apply()
    }

    /** 档位在 [SCALES] 中的位置，未知值回退到 100% 档 */
    @JvmStatic
    fun positionOf(scale: Int): Int =
        SCALES.indexOf(scale).takeIf { it >= 0 } ?: SCALES.indexOf(100)

    /** 按设置包装 context，覆盖 densityDpi；100% 时原样返回 */
    @JvmStatic
    fun wrap(context: Context): Context {
        val scale = getScale(context)
        val custom = getCustomDpi(context)
        if (scale == 100 && custom == 0) return context
        // Override density only; copying the full Configuration freezes orientation and screen bounds.
        val config = Configuration()
        config.densityDpi =
            DpiGeometry.effective(systemDpi(context), scale, custom)
        return context.createConfigurationContext(config)
    }
}
