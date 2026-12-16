package com.novmiui.hisenseeq

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

class EqKeyService : AccessibilityService() {

    private var wm: WindowManager? = null
    private var overlayView: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val ovValueViews = arrayOfNulls<TextView>(EqPrefs.BAND_FREQS.size)
    private var ovPowerBtn: TextView? = null
    private var ovPresetBtn: TextView? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        hideOverlay()
    }

    override fun onDestroy() {
        hideOverlay()
        super.onDestroy()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_PROG_RED) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                handler.post {
                    if (overlayView != null) hideOverlay() else openOverlay()
                }
            }
            return true
        }
        return super.onKeyEvent(event)
    }

    private fun dpPx(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun cardBg(fillHex: String, strokeHex: String, radiusDp: Int = 10, strokeDp: Int = 1): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = dpPx(radiusDp).toFloat()
            setStroke(dpPx(strokeDp), Color.parseColor(strokeHex))
        }
    }

    private fun focusableBg(normalFill: String, focusFill: String): StateListDrawable {
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), cardBg(focusFill, "#00E5A8", 8, 2))
            addState(intArrayOf(), cardBg(normalFill, "#2A3340", 8, 1))
        }
    }

    private fun openOverlay() {
        if (overlayView != null) {
            refreshOverlayUi()
            return
        }
        val windowManager = wm ?: (getSystemService(WINDOW_SERVICE) as WindowManager).also { wm = it }

        val root = object : LinearLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    hideOverlay()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg("#E60D1117", "#00E5A8", 14, 2)
            setPadding(dpPx(16), dpPx(14), dpPx(16), dpPx(14))
        }

        val title = TextView(this).apply {
            text = "TV SOUND EQ by novmiui"
            setTextColor(Color.parseColor("#F0F6FC"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
        root.addView(title)

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpPx(8), 0, dpPx(8))
        }

        ovPowerBtn = makeOvBtn("EQ: AKTIF") {
            val next = !EqPrefs.isEnabled(this)
            EqPrefs.setEnabled(this, next)
            AudioFxService.triggerApply(this)
            refreshOverlayUi()
        }
        topRow.addView(ovPowerBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val closeBtn = makeOvBtn("Tutup") { hideOverlay() }
        topRow.addView(closeBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dpPx(8)
        })
        root.addView(topRow)

        ovPresetBtn = makeOvBtn("Preset: Anti-Bindeng Pro") {
            val curId = EqPrefs.getPresetId(this)
            val idx = EqPrefs.PRESETS.indexOfFirst { it.id == curId }
            val nextPreset = EqPrefs.PRESETS[(idx + 1) % EqPrefs.PRESETS.size]
            EqPrefs.setEnabled(this, true)
            EqPrefs.applyPreset(this, nextPreset)
            AudioFxService.triggerApply(this)
            refreshOverlayUi()
        }
        root.addView(ovPresetBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpPx(8) })

        var firstBandRow: View? = null
        EqPrefs.BAND_FREQS.forEachIndexed { i, _ ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                isFocusableInTouchMode = true
                background = focusableBg("#181F2A", "#223042")
                setPadding(dpPx(10), dpPx(7), dpPx(10), dpPx(7))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (i > 0) topMargin = dpPx(5) }
            }
            if (i == 0) firstBandRow = row

            val lbl = TextView(this).apply {
                text = "${EqPrefs.BAND_LABELS[i]}  •  ${EqPrefs.BAND_ROLES[i]}"
                setTextColor(Color.parseColor("#E6EDF3"))
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(lbl)

            val valTxt = TextView(this).apply {
                textSize = 13f
                typeface = Typeface.MONOSPACE
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(dpPx(76), LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            ovValueViews[i] = valTxt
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

            root.addView(row)
        }

        val hint = TextView(this).apply {
            text = "KIRI/KANAN: Geser dB  •  OK Preset: Ganti  •  MERAH/BACK: Tutup"
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 10f
            setPadding(0, dpPx(8), 0, 0)
        }
        root.addView(hint)

        val params = WindowManager.LayoutParams(
            dpPx(340),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dpPx(20)
        }

        try {
            windowManager.addView(root, params)
            overlayView = root
            refreshOverlayUi()
            firstBandRow?.requestFocus()
        } catch (t: Throwable) {
            Toast.makeText(this, "Gagal popup: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun hideOverlay() {
        val v = overlayView ?: return
        try { wm?.removeView(v) } catch (_: Throwable) {}
        overlayView = null
    }

    private fun makeOvBtn(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#F0F6FC"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dpPx(10), dpPx(8), dpPx(10), dpPx(8))
            isFocusable = true
            isFocusableInTouchMode = true
            background = focusableBg("#161B22", "#1F2A37")
            setOnClickListener { onClick() }
        }
    }

    private fun stepBand(index: Int, delta: Float) {
        val current = EqPrefs.getGains(this)[index]
        val next = (((current + delta) * 2f).roundToInt() / 2f).coerceIn(-10.0f, 10.0f)
        EqPrefs.setEnabled(this, true)
        EqPrefs.saveBand(this, index, next)
        AudioFxService.triggerApply(this)
        refreshOverlayUi()
    }

    private fun refreshOverlayUi() {
        val enabled = EqPrefs.isEnabled(this)
        val gains = EqPrefs.getGains(this)
        val curId = EqPrefs.getPresetId(this)
        val presetName = EqPrefs.PRESETS.firstOrNull { it.id == curId }?.name ?: "Custom"

        ovPowerBtn?.text = if (enabled) "EQ: AKTIF" else "EQ: MATI"
        ovPowerBtn?.setTextColor(Color.parseColor(if (enabled) "#00E5A8" else "#FF7B72"))
        ovPresetBtn?.text = "Preset: $presetName (OK ganti)"
        ovPresetBtn?.setTextColor(Color.parseColor("#00E5A8"))

        gains.forEachIndexed { i, g ->
            val sign = if (g > 0f) "+" else ""
            ovValueViews[i]?.text = String.format(Locale.US, "%s%.1f dB", sign, g)
            ovValueViews[i]?.setTextColor(
                Color.parseColor(
                    when {
                        !enabled -> "#6E7681"
                        g < 0f -> "#79C0FF"
                        g > 0f -> "#00E5A8"
                        else -> "#C9D1D9"
                    }
                )
            )
        }
    }
}
