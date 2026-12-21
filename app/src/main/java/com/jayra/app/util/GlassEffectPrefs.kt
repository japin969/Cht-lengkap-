package com.jayra.app.util

import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf

/**
 * Konfigurasi global surface UI untuk branch `feat/ios-ui-no-blur`.
 *
 * Seluruh efek blur / RenderEffect / glassmorphism berat dinonaktifkan agar
 * performa tetap ringan dan visual flat iOS / Auralys konsisten di semua device.
 */
object GlassEffectPrefs {
    private const val PREFS = "jayra_ui_prefs"
    private const val KEY = "glass_effect_enabled"

    private var deviceTier: GlassTier = GlassTier.OFF

    val enabledState: MutableState<Boolean> = mutableStateOf(false)

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        deviceTier = GlassTier.OFF
        enabledState.value = prefs.getBoolean(KEY, false) && false
    }

    fun set(context: Context, enabled: Boolean) {
        // Branch no-blur: selalu paksa flat solid/translucent tanpa GPU blur
        deviceTier = GlassTier.OFF
        enabledState.value = false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY, false)
            .apply()
    }

    /** Real blur dinonaktifkan pada build iOS / Auralys no-blur. */
    fun supportsRealBlur(): Boolean = false

    fun resolveTier(): GlassTier = GlassTier.OFF
}

/**
 * Tier performa render surface (dipertahankan untuk kompatibilitas API).
 */
enum class GlassTier { HIGH, MEDIUM, LOW, OFF }
