package com.novmiui.hisenseeq

import android.content.Context

object EqPrefs {
    private const val PREF_NAME = "hisense_tv_eq_prefs"
    private const val KEY_ENABLED = "eq_enabled"
    private const val KEY_PRESET = "eq_preset"
    private const val KEY_BAND_PREFIX = "band_"

    val BAND_FREQS = floatArrayOf(60f, 120f, 350f, 1000f, 3500f, 8000f, 13000f)
    val BAND_LABELS = arrayOf(
        "60 Hz",
        "120 Hz",
        "350 Hz",
        "1 kHz",
        "3.5 kHz",
        "8 kHz",
        "13 kHz"
    )
    val BAND_ROLES = arrayOf(
        "Sub-Bass Dalam",
        "Bass Punch",
        "Potong Bindeng",
        "Vokal Utama",
        "Detail Instrumen",
        "Treble Renyah",
        "Tweeter / Air"
    )

    data class Preset(val id: String, val name: String, val gains: FloatArray)

    val PRESETS = listOf(
        Preset("anti_bindeng", "Anti-Bindeng Pro", floatArrayOf(5.5f, 4.0f, -5.5f, 1.0f, 3.5f, 6.5f, 8.0f)),
        Preset("v_shape", "Bass & Tweeter", floatArrayOf(7.0f, 5.0f, -4.5f, 0.0f, 3.0f, 7.5f, 9.0f)),
        Preset("vocal", "Vokal Jernih", floatArrayOf(2.0f, 1.5f, -4.0f, 3.5f, 4.5f, 4.0f, 4.5f)),
        Preset("night", "Malam Lembut", floatArrayOf(2.5f, 2.0f, -3.5f, 1.5f, 2.5f, 4.0f, 4.5f)),
        Preset("flat", "Flat (Asli TV)", floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f))
    )

    fun isEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(ctx: Context, enabled: Boolean) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getPresetId(ctx: Context): String =
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PRESET, "anti_bindeng") ?: "anti_bindeng"

    fun getGains(ctx: Context): FloatArray {
        val sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val def = PRESETS.first().gains
        return FloatArray(BAND_FREQS.size) { i ->
            sp.getFloat("$KEY_BAND_PREFIX$i", def[i])
        }
    }

    fun saveBand(ctx: Context, index: Int, gainDb: Float) {
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRESET, "custom")
            .putFloat("$KEY_BAND_PREFIX$index", gainDb)
            .apply()
    }

    fun applyPreset(ctx: Context, preset: Preset) {
        val ed = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
        ed.putString(KEY_PRESET, preset.id)
        preset.gains.forEachIndexed { i, g ->
            ed.putFloat("$KEY_BAND_PREFIX$i", g)
        }
        ed.apply()
    }
}
