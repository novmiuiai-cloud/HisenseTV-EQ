package com.novmiui.hisenseeq

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import android.os.IBinder
import kotlin.math.roundToInt

class AudioFxService : Service() {

    companion object {
        const val ACTION_APPLY = "com.novmiui.hisenseeq.ACTION_APPLY"
        private const val CHANNEL_ID = "tv_eq_dsp_channel"
        private const val NOTIF_ID = 101

        @Volatile
        var engineStatus: String = "Menyiapkan DSP..."

        fun triggerApply(ctx: Context) {
            val intent = Intent(ctx, AudioFxService::class.java).apply {
                action = ACTION_APPLY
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

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIF_ID, buildNotification())
        initAndApply()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        initAndApply()
        return START_STICKY
    }

    override fun onDestroy() {
        releaseAll()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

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
