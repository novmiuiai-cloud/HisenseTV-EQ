package com.novmiui.hisenseeq

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

class AudioFxService : Service() {

    companion object {
        const val ACTION_APPLY = "com.novmiui.hisenseeq.ACTION_APPLY"
        const val ACTION_SHOW_OVERLAY = "com.novmiui.hisenseeq.ACTION_SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.novmiui.hisenseeq.ACTION_HIDE_OVERLAY"
        const val ACTION_TOGGLE_OVERLAY = "com.novmiui.hisenseeq.ACTION_TOGGLE_OVERLAY"
        private const val CHANNEL_ID = "tv_eq_dsp_channel"
        private const val NOTIF_ID = 101

        @Volatile
        var engineStatus: String = "Menyiapkan DSP..."

        fun triggerApply(ctx: Context) {
            sendAction(ctx, ACTION_APPLY)
        }

        fun showOverlay(ctx: Context) {
            sendAction(ctx, ACTION_SHOW_OVERLAY)
        }

        fun toggleOverlay(ctx: Context) {
            sendAction(ctx, ACTION_TOGGLE_OVERLAY)
        }

        private fun sendAction(ctx: Context, action: String) {
            val intent = Intent(ctx, AudioFxService::class.java).apply {
                this.action = action
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }
    }

    private var dp: DynamicsProcessing? = null
    private var legacyEq: Equalizer? = null
    private var legacyBass: BassBoost? = null

    private var wm: WindowManager? = null
    private var overlayView: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val ovValueViews = arrayOfNulls<TextView>(EqPrefs.BAND_FREQS.size)
    private var ovPowerBtn: TextView? = null
    private var ovPresetBtn: TextView? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForeground(NOTIF_ID, buildNotification())
        initAndApply()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        initAndApply()
        when (intent?.action) {
            ACTION_SHOW_OVERLAY -> {
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({ openOverlay() }, 900)
            }
            ACTION_HIDE_OVERLAY -> hideOverlay()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        hideOverlay()
        releaseAll()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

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
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izin popup overlay belum aktif", Toast.LENGTH_LONG).show()
            return
        }
        if (overlayView != null) {
            refreshOverlayUi()
            return
        }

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
            initAndApply()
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
            initAndApply()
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
            text = "KIRI/KANAN: Geser dB  •  OK Preset: Ganti  •  BACK: Tutup"
            setTextColor(Color.parseColor("#8B949E"))
            textSize = 10f
            setPadding(0, dpPx(8), 0, 0)
        }
        root.addView(hint)

        val params = WindowManager.LayoutParams(
            dpPx(340),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dpPx(20)
        }

        try {
            wm?.addView(root, params)
            overlayView = root
            refreshOverlayUi()
            firstBandRow?.requestFocus()
        } catch (t: Throwable) {
            Toast.makeText(this, "Gagal buka popup: ${t.message}", Toast.LENGTH_SHORT).show()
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
        initAndApply()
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

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "TV Sound EQ DSP",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(ch)
        }
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return b.setContentTitle("TV Sound EQ Aktif")
            .setContentText("Pengolah audio global Hisense TV berjalan")
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setOngoing(true)
            .build()
    }

    private fun initAndApply() {
        val enabled = EqPrefs.isEnabled(this)
        val gains = EqPrefs.getGains(this)

        if (!enabled) {
            try { dp?.enabled = false } catch (_: Throwable) {}
            try { legacyEq?.enabled = false } catch (_: Throwable) {}
            try { legacyBass?.enabled = false } catch (_: Throwable) {}
            engineStatus = "NONAKTIF (Bypass Suara Asli TV)"
            return
        }

        if (applyDynamicsProcessing(gains)) return
        if (applyLegacyNxp(gains)) return
        engineStatus = "GAGAL DSP • Cek Izin Audio TV"
    }

    private fun applyDynamicsProcessing(gains: FloatArray): Boolean {
        return try {
            if (dp == null) {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    true,
                    EqPrefs.BAND_FREQS.size,
                    false,
                    0,
                    false,
                    0,
                    true
                ).build()

                val limiter = DynamicsProcessing.Limiter(
                    true,
                    true,
                    0,
                    1.0f,
                    60.0f,
                    10.0f,
                    -1.5f,
                    0.0f
                )
                cfg.setLimiterAllChannelsTo(limiter)

                EqPrefs.BAND_FREQS.forEachIndexed { i, freq ->
                    cfg.setPreEqBandAllChannelsTo(
                        i,
                        DynamicsProcessing.EqBand(true, freq, gains[i])
                    )
                }
                dp = DynamicsProcessing(0, 0, cfg)
            } else {
                EqPrefs.BAND_FREQS.forEachIndexed { i, freq ->
                    dp?.setPreEqBandAllChannelsTo(
                        i,
                        DynamicsProcessing.EqBand(true, freq, gains[i])
                    )
                }
            }
            dp?.enabled = true
            engineStatus = "AKTIF • DynamicsProcessing 7-Band + Limiter"
            true
        } catch (_: Throwable) {
            try { dp?.release() } catch (_: Throwable) {}
            dp = null
            false
        }
    }

    private fun applyLegacyNxp(gains: FloatArray): Boolean {
        return try {
            val eq = legacyEq ?: Equalizer(0, 0).also { legacyEq = it }
            eq.enabled = true
            val numBands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()

            for (b in 0 until numBands) {
                val centerHz = eq.getCenterFreq(b.toShort()) / 1000f
                val mappedDb = when {
                    centerHz <= 100f -> gains[0]
                    centerHz <= 250f -> gains[1]
                    centerHz <= 600f -> gains[2]
                    centerHz <= 1800f -> gains[3]
                    centerHz <= 5000f -> gains[4]
                    centerHz <= 10000f -> gains[5]
                    else -> gains[6]
                }
                val mb = (mappedDb * 100f).roundToInt().coerceIn(minMb, maxMb)
                eq.setBandLevel(b.toShort(), mb.toShort())
            }

            val bass = legacyBass ?: BassBoost(0, 0).also { legacyBass = it }
            if (bass.strengthSupported) {
                val avgBass = ((gains[0] + gains[1]) / 2f).coerceAtLeast(0f)
                val strength = ((avgBass / 10f) * 700f).roundToInt().coerceIn(0, 750)
                bass.setStrength(strength.toShort())
                bass.enabled = strength > 0
            }

            engineStatus = "AKTIF • NXP Equalizer (${numBands}-Band) + BassBoost"
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun releaseAll() {
        try { dp?.release() } catch (_: Throwable) {}
        try { legacyEq?.release() } catch (_: Throwable) {}
        try { legacyBass?.release() } catch (_: Throwable) {}
        dp = null
        legacyEq = null
        legacyBass = null
    }
}
