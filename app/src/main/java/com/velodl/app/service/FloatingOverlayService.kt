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
import com.velodl.app.VeloDLApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Display Over Other Apps (SYSTEM_ALERT_WINDOW) draggable golden floating download bubble:
 * - Drag down to the bottom "✕" dismiss target to remove/close it immediately
 * - Auto-hides while VeloDL itself is open so it never blocks in-app UI
 */
class FloatingOverlayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var dismissTargetView: TextView? = null
    private var isTemporarilyHidden = false

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        attachOverlayViews()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                disableSettingAndStop()
                return START_NOT_STICKY
            }
            ACTION_HIDE_TEMP -> {
                isTemporarilyHidden = true
                bubbleView?.visibility = View.GONE
                dismissTargetView?.visibility = View.GONE
            }
            ACTION_SHOW_TEMP -> {
                isTemporarilyHidden = false
                bubbleView?.visibility = View.VISIBLE
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        removeOverlayViews()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOverlayViews() {
        val wm = getSystemService(WindowManager::class.java) ?: return
        windowManager = wm

        val density = resources.displayMetrics.density
        val screenHeight = resources.displayMetrics.heightPixels
        val sizePx = (52 * density).toInt()
        val dismissSizePx = (60 * density).toInt()

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // 1. Bottom-center Drag-to-Dismiss "✕" Zone
        val dismissBgNormal = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(195, 30, 30, 36))
            setStroke((1.5f * density).toInt(), Color.argb(200, 255, 255, 255))
        }
        val dismissBgHot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#EF4444"))
            setStroke((2f * density).toInt(), Color.WHITE)
        }

        val dismissParams = WindowManager.LayoutParams(
            dismissSizePx,
            dismissSizePx,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (42 * density).toInt()
        }

        val dismissView = TextView(this).apply {
            text = "✕"
            textSize = 22f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = dismissBgNormal
            visibility = View.GONE
        }
        dismissTargetView = dismissView
        runCatching { wm.addView(dismissView, dismissParams) }

        // 2. Draggable Golden Bubble
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (14 * density).toInt()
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
            minimumWidth = sizePx
            minimumHeight = sizePx
            visibility = if (isTemporarilyHidden) View.GONE else View.VISIBLE
        }

        val arrowText = TextView(this).apply {
            text = "⬇"
            textSize = 17f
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
        var inDismissZone = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    inDismissZone = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        isDragging = true
                        dismissView.visibility = View.VISIBLE
                    }
                    params.x = initialX + dx
                    params.y = initialY + dy
                    runCatching { wm.updateViewLayout(container, params) }

                    val nowInZone = event.rawY >= screenHeight * 0.80f
                    if (nowInZone != inDismissZone) {
                        inDismissZone = nowInZone
                        dismissView.background = if (nowInZone) dismissBgHot else dismissBgNormal
                        dismissView.scaleX = if (nowInZone) 1.2f else 1f
                        dismissView.scaleY = if (nowInZone) 1.2f else 1f
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dismissView.visibility = View.GONE
                    dismissView.background = dismissBgNormal
                    dismissView.scaleX = 1f
                    dismissView.scaleY = 1f

                    if (isDragging && inDismissZone) {
                        disableSettingAndStop()
                    } else if (!isDragging) {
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

    private fun disableSettingAndStop() {
        runCatching {
            val app = application as? VeloDLApp
            scope.launch {
                app?.settingsRepository?.updateFloatingOverlay(false)
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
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

    private fun removeOverlayViews() {
        bubbleView?.let { v -> runCatching { windowManager?.removeView(v) } }
        dismissTargetView?.let { v -> runCatching { windowManager?.removeView(v) } }
        bubbleView = null
        dismissTargetView = null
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
            .setContentText("اسحب الفقاعة للأسفل (✕) لإزالتها في أي وقت")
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
        @Volatile
        var isRunning: Boolean = false
            private set

        const val ACTION_STOP = "com.velodl.app.STOP_OVERLAY"
        const val ACTION_HIDE_TEMP = "com.velodl.app.HIDE_OVERLAY_TEMP"
        const val ACTION_SHOW_TEMP = "com.velodl.app.SHOW_OVERLAY_TEMP"
        private const val CHANNEL_ID = "velodl_overlay"
        private const val NOTIFICATION_ID = 1002
    }
}
