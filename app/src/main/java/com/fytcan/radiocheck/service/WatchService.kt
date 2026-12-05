package com.fytcan.radiocheck.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.fytcan.radiocheck.data.RadioRepository
import com.fytcan.radiocheck.ui.MainActivity
import com.fytcan.radiocore.Freq
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Giữ kết nối trong lúc bạn thao tác trên app radio gốc (app này bị đẩy xuống nền),
 * và hiện một bảng nổi nhỏ: tần số, stereo, số đài đã bắt, nút "Xong".
 */
class WatchService : LifecycleService() {
    private var panel: LinearLayout? = null
    private var text: TextView? = null

    override fun onCreate() {
        super.onCreate()
        RadioRepository.init(this)
        RadioRepository.acquire()
        startForegroundCompat()
        if (Settings.canDrawOverlays(this)) showPanel()
        lifecycleScope.launch {
            combine(RadioRepository.state, RadioRepository.scanLive, RadioRepository.scanRunning) { s, live, running ->
                buildString {
                    append(Freq.label(s.freqKhz))
                    if (s.stereo == true) append("  ST")
                    if (s.searching) append("  đang dò…")
                    if (running && live != null) append("\nĐài bắt được: ${live.stations}  (stereo ${live.stereoKhz.size})")
                    else if (!running) append("\nChưa bấm Bắt đầu quét")
                }
            }.collect { text?.text = it }
        }
        lifecycleScope.launch {
            RadioRepository.scanRunning.collect { running -> if (wasRunning && !running) stopSelf(); wasRunning = running }
        }
    }

    private var wasRunning = false

    override fun onDestroy() {
        panel?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        panel = null
        RadioRepository.release()
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Theo dõi radio", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("RadioCheck đang theo dõi radio")
            .setContentText("Chỉ đọc, không điều khiển radio")
            .setContentIntent(pi)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID, n)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showPanel() {
        val wm = getSystemService(WindowManager::class.java)
        val dp = resources.displayMetrics.density
        val tv = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 18f
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
        }
        val done = Button(this).apply {
            text = "Xong"
            setOnClickListener {
                RadioRepository.stopScan()
                startActivity(Intent(this@WatchService, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                stopSelf()
            }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { setColor(0xDD1B5E20.toInt()); cornerRadius = 12 * dp }
            addView(tv); addView(done)
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.END; x = (16 * dp).toInt(); y = (80 * dp).toInt() }
        // Kéo để di chuyển bảng.
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0
        tv.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = ox - (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt()
                    runCatching { wm.updateViewLayout(box, lp) }
                }
            }
            true
        }
        runCatching { wm.addView(box, lp) }.onSuccess { panel = box; text = tv }
    }

    companion object {
        private const val CHANNEL = "watch"
        private const val ID = 7

        fun start(c: Context) = c.startForegroundService(Intent(c, WatchService::class.java))
        fun stop(c: Context) = c.stopService(Intent(c, WatchService::class.java))
    }
}
