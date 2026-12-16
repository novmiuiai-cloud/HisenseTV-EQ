package com.novmiui.hisenseeq

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var statusView: TextView
    private lateinit var powerBtn: TextView
    private val presetViews = mutableMapOf<String, TextView>()
    private val valueViews = arrayOfNulls<TextView>(EqPrefs.BAND_FREQS.size)
    private val barFills = arrayOfNulls<View>(EqPrefs.BAND_FREQS.size)
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AudioFxService.triggerApply(this)
        setContentView(buildUi())
        refreshAllUi()
        handler.postDelayed({ statusView.text = AudioFxService.engineStatus }, 350)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun cardBg(fillHex: String, strokeHex: String, radiusDp: Int = 10, strokeDp: Int = 1): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(strokeDp), Color.parseColor(strokeHex))
        }
    }

    private fun focusableBg(normalFill: String, focusFill: String): StateListDrawable {
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), cardBg(focusFill, "#00E5A8", 10, 2))
            addState(intArrayOf(), cardBg(normalFill, "#2A3340", 10, 1))
        }
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0D1117"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(20), dp(28), dp(20))
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(14))
        }

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val title = TextView(this).apply {
            text = "HISENSE TV SOUND EQ by novmiui"
            setTextColor(Color.parseColor("#F0F6FC"))
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }

        statusView = TextView(this).apply {
            text = AudioFxService.engineStatus
            setTextColor(Color.parseColor("#00E5A8"))
            textSize = 13f
            setPadding(0, dp(2), 0, 0)
        }
        titleBox.addView(title)
        titleBox.addView(statusView)
        header.addView(titleBox)

        powerBtn = makeActionButton("EQ: AKTIF") {
            val next = !EqPrefs.isEnabled(this)
            EqPrefs.setEnabled(this, next)
            AudioFxService.triggerApply(this)
            refreshAllUi()
            handler.postDelayed({ statusView.text = AudioFxService.engineStatus }, 250)
        }
        header.addView(powerBtn)

        val stBtn = makeActionButton("Popup di SmartTube") {
            val pkgs = listOf("org.smarttube.stable", "org.smarttube.beta")
            val launch = pkgs.firstNotNullOfOrNull { pkg ->
                packageManager.getLeanbackLaunchIntentForPackage(pkg)
                    ?: packageManager.getLaunchIntentForPackage(pkg)
            }
            if (launch != null) {
                startActivity(launch)
                AudioFxService.showOverlay(this)
            } else {
                Toast.makeText(this, "SmartTube tidak ditemukan", Toast.LENGTH_SHORT).show()
            }
        }
        (stBtn.layoutParams as LinearLayout.LayoutParams).leftMargin = dp(10)
        header.addView(stBtn)

        root.addView(header)

        // Presets Row
        val presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(14))
        }

        EqPrefs.PRESETS.forEachIndexed { idx, preset ->
            val btn = TextView(this).apply {
                text = preset.name
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isFocusable = true
                isFocusableInTouchMode = true
                background = focusableBg("#161B22", "#1F2A37")
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) leftMargin = dp(8)
                }
                setOnClickListener {
                    EqPrefs.setEnabled(this@MainActivity, true)
                    EqPrefs.applyPreset(this@MainActivity, preset)
                    AudioFxService.triggerApply(this@MainActivity)
                    refreshAllUi()
                    handler.postDelayed({ statusView.text = AudioFxService.engineStatus }, 200)
                }
            }
            presetViews[preset.id] = btn
            presetRow.addView(btn)
        }
        root.addView(presetRow)

        // 7-Band EQ Panel
        val eqCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg("#141922", "#26303D", 12, 1)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        EqPrefs.BAND_FREQS.forEachIndexed { i, _ ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                background = focusableBg("#181F2A", "#222D3D")
                setPadding(dp(14), dp(9), dp(14), dp(9))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (i > 0) topMargin = dp(7)
                }
            }

            val freqCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(dp(175), LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            val freqTxt = TextView(this).apply {
                text = EqPrefs.BAND_LABELS[i]
                setTextColor(Color.parseColor("#F0F6FC"))
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
            }
            val roleTxt = TextView(this).apply {
                text = EqPrefs.BAND_ROLES[i]
                setTextColor(Color.parseColor("#8B949E"))
                textSize = 11f
            }
            freqCol.addView(freqTxt)
            freqCol.addView(roleTxt)
            row.addView(freqCol)

            // Visual Bar Track
            val track = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = cardBg("#0D1117", "#30363D", 6, 1)
                setPadding(dp(2), dp(2), dp(2), dp(2))
                layoutParams = LinearLayout.LayoutParams(0, dp(16), 1f).apply {
                    leftMargin = dp(10)
                    rightMargin = dp(12)
                }
            }
            val fill = View(this).apply {
                setBackgroundColor(Color.parseColor("#00E5A8"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.5f)
            }
            val empty = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.5f)
            }
            track.addView(fill)
            track.addView(empty)
            barFills[i] = fill
            row.addView(track)

            val valTxt = TextView(this).apply {
                setTextColor(Color.parseColor("#00E5A8"))
                textSize = 14f
                typeface = Typeface.MONOSPACE
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(dp(84), LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            valueViews[i] = valTxt
            row.addView(valTxt)

            row.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            stepBand(i, -0.5f)
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            stepBand(i, 0.5f)
                            true
                        }
                        else -> false
                    }
                } else false
            }

            eqCard.addView(row)
        }
        root.addView(eqCard)

        val hint = TextView(this).apply {
            text = "Remote TV: Tekan ATAS / BAWAH untuk pilih frekuensi • KIRI / KANAN untuk geser dB (-10 s/d +10)"
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 12f
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(hint)

        scroll.addView(root)
        return scroll
    }

    private fun makeActionButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#F0F6FC"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(10), dp(14), dp(10))
            isFocusable = true
            isFocusableInTouchMode = true
            background = focusableBg("#161B22", "#1F2A37")
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { onClick() }
        }
    }

    private fun stepBand(index: Int, delta: Float) {
        val current = EqPrefs.getGains(this)[index]
        val next = (((current + delta) * 2f).roundToInt() / 2f).coerceIn(-10.0f, 10.0f)
        EqPrefs.setEnabled(this, true)
        EqPrefs.saveBand(this, index, next)
        AudioFxService.triggerApply(this)
        refreshAllUi()
    }

    private fun refreshAllUi() {
        val enabled = EqPrefs.isEnabled(this)
        val activePreset = EqPrefs.getPresetId(this)
        val gains = EqPrefs.getGains(this)

        powerBtn.text = if (enabled) "EQ: AKTIF" else "EQ: MATI"
        powerBtn.setTextColor(Color.parseColor(if (enabled) "#00E5A8" else "#FF7B72"))

        presetViews.forEach { (id, view) ->
            val selected = enabled && id == activePreset
            view.setTextColor(Color.parseColor(if (selected) "#00E5A8" else "#C9D1D9"))
        }

        gains.forEachIndexed { i, g ->
            val sign = if (g > 0f) "+" else ""
            valueViews[i]?.text = String.format(Locale.US, "%s%.1f dB", sign, g)
            valueViews[i]?.setTextColor(
                Color.parseColor(
                    when {
                        !enabled -> "#6E7681"
                        g < 0f -> "#79C0FF"
                        g > 0f -> "#00E5A8"
                        else -> "#C9D1D9"
                    }
                )
            )
            val fill = barFills[i] ?: return@forEachIndexed
            val parent = fill.parent as? LinearLayout ?: return@forEachIndexed
            val ratio = ((g + 10f) / 20f).coerceIn(0.03f, 0.97f)
            (fill.layoutParams as LinearLayout.LayoutParams).weight = ratio
            (parent.getChildAt(1).layoutParams as LinearLayout.LayoutParams).weight = 1f - ratio
            fill.setBackgroundColor(Color.parseColor(if (g < 0f) "#58A6FF" else "#00E5A8"))
            fill.requestLayout()
        }
    }
}
