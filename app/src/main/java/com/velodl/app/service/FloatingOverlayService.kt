package com.velodl.app.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.velodl.app.MainActivity
import kotlin.math.abs

/**
 * Display Over Other Apps (SYSTEM_ALERT_WINDOW) draggable golden glass floating download bubble.
 */
class FloatingOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        attachFloatingBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        removeBubble()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    private fun attachFloatingBubble() {
        val wm = getSystemService(WindowManager::class.java) ?: return
        windowManager = wm

        val density = resources.displayMetrics.density
        val sizePx = (54 * density).toInt()

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (16 * density).toInt()
            y = (240 * density).toInt()
        }

        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#FFD21E"), Color.parseColor("#FF9800"))
        ).apply {
            cornerRadius = 18 * density
            setStroke((1.5f * density).toInt(), Color.argb(215, 255, 255, 255))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = bg
            elevation = 10 * density
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            minimumWidth = sizePx
            minimumHeight = sizePx
        }

        val arrowText = TextView(this).apply {
            text = "⬇"
            textSize = 18f
            setTextColor(Color.parseColor("#14120A"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val labelText = TextView(this).apply {
            text = "VeloDL"
            textSize = 8.5f
            setTextColor(Color.parseColor("#14120A"))
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }

        container.addView(arrowText)
        container.addView(labelText)

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        isDragging = true
                    }
                    params.x = initialX + dx
                    params.y = initialY + dy
                    runCatching { wm.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        launchQuickDownloadFromOverlay()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = container
        runCatching { wm.addView(container, params) }
    }

    private fun launchQuickDownloadFromOverlay() {
        val clipboardUrl = runCatching {
            val cm = getSystemService(ClipboardManager::class.java)
            val clip = cm?.primaryClip
            val raw = clip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            Regex("""https?://\S+""").find(raw)?.value
        }.getOrNull()

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OVERLAY_URL, clipboardUrl ?: "")
            putExtra(MainActivity.EXTRA_FROM_OVERLAY, true)
        }
        startActivity(openIntent)
    }

    private fun removeBubble() {
        bubbleView?.let { v ->
            runCatching { windowManager?.removeView(v) }
        }
        bubbleView = null
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, FloatingOverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("الفقاعة العائمة نشطة (VeloDL)")
            .setContentText("اضغط الفقاعة فوق أي تطبيق لتحميل الرابط المنسوخ فوراً")
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "إخفاء الفقاعة", stopPending)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "الفقاعة العائمة فوق التطبيقات",
                NotificationManager.IMPORTANCE_MIN
            )
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_STOP = "com.velodl.app.STOP_OVERLAY"
        private const val CHANNEL_ID = "velodl_overlay"
        private const val NOTIFICATION_ID = 1002
    }
}
