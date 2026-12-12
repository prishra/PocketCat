package com.pocketcat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager

/**
 * A foreground service that keeps a small window with the cat on top of every app.
 *
 * Why a small window that moves (and not one big transparent window)?
 * Android only lets touches reach the app underneath if they land OUTSIDE our window.
 * So the window is exactly cat-sized and we move it around the screen every frame.
 */
class CatOverlayService : Service(), CatView.Listener {

    companion object {
        const val ACTION_START = "com.pocketcat.START"
        const val ACTION_TOGGLE = "com.pocketcat.TOGGLE"
        const val ACTION_STOP = "com.pocketcat.STOP"
        const val ACTION_REFRESH = "com.pocketcat.REFRESH"
        private const val CHANNEL_ID = "cat"
        private const val NOTIF_ID = 1
        private const val TAG = "PocketCat"

        /** Lets the settings screen know whether the cat is out. */
        @Volatile
        var isRunning = false
            private set
    }

    private lateinit var windowContext: Context
    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private var catView: CatView? = null
    private val cat = Cat()

    private var isForeground = false
    private var hiddenByUser = false
    private var screenOn = true
    private var looping = false
    private var lastFrameNanos = 0L
    private var sinceDraw = 0f
    private var sinceMetrics = 0f

    // Usable screen area in pixels
    private var screenW = 0
    private var screenH = 0
    private var insetLeft = 0
    private var insetTop = 0
    private var insetRight = 0
    private var insetBottom = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // On Android 11+ windows must be added from a "window context".
        windowContext = if (Build.VERSION.SDK_INT >= 30) {
            val display = getSystemService(DisplayManager::class.java)!!.getDisplay(Display.DEFAULT_DISPLAY)
            createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        } else {
            this
        }
        wm = windowContext.getSystemService(WindowManager::class.java)!!
        createChannel()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopEverything()
                return Service.START_NOT_STICKY
            }
            ACTION_TOGGLE -> if (isForeground) {
                hiddenByUser = !hiddenByUser
                syncVisibility()
                updateNotification()
                return Service.START_STICKY
            }
            ACTION_REFRESH -> if (isForeground) {
                applyAppearance()
                return Service.START_STICKY
            }
        }

        // ACTION_START, or the system restarting us after it killed the app.
        if (!Settings.canDrawOverlays(this)) {
            goForeground()      // must still be called after startForegroundService()
            stopEverything()
            return Service.START_NOT_STICKY
        }
        hiddenByUser = false
        syncVisibility()        // show the window first (Android 15 wants a visible overlay)
        if (!goForeground()) {
            stopEverything()
            return Service.START_NOT_STICKY
        }
        return Service.START_STICKY
    }

    override fun onDestroy() {
        removeCat()
        try {
            unregisterReceiver(screenReceiver)
        } catch (_: Exception) {
        }
        isRunning = false
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshScreenMetrics()     // screen rotated or resized
    }

    // ------------------------------------------------------------ window

    private fun syncVisibility() {
        val shouldShow = !hiddenByUser
        if (shouldShow && catView == null) addCat()
        if (!shouldShow && catView != null) removeCat()
        updateLoop()
    }

    private fun addCat() {
        refreshScreenMetrics()
        cat.resize(resources.displayMetrics.density * 0.9f * Prefs.size(this))
        cat.update(0f, insetLeft, insetTop, screenW - insetRight, screenH - insetBottom)

        val view = CatView(windowContext, this, cat)
        view.palette = CatPalette.ALL[Prefs.color(this)]

        params = WindowManager.LayoutParams(
            cat.widthPx,
            cat.heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or          // keyboard & back go to other apps
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = cat.x.toInt()
            y = cat.y.toInt()
            if (Build.VERSION.SDK_INT >= 30) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            wm.addView(view, params)
            catView = view
        } catch (e: Exception) {
            Log.e(TAG, "Could not show the cat", e)
        }
    }

    private fun removeCat() {
        catView?.let { v ->
            try {
                wm.removeView(v)
            } catch (_: Exception) {
            }
        }
        catView = null
        updateLoop()
    }

    /** Size or colour changed in the settings screen. */
    private fun applyAppearance() {
        if (catView != null) {
            removeCat()
            addCat()
        }
        updateLoop()
    }

    private fun refreshScreenMetrics() {
        if (Build.VERSION.SDK_INT >= 30) {
            val m = wm.currentWindowMetrics
            screenW = m.bounds.width()
            screenH = m.bounds.height()
            val ins = m.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.navigationBars() or WindowInsets.Type.statusBars()
            )
            insetLeft = ins.left
            insetTop = ins.top
            insetRight = ins.right
            insetBottom = ins.bottom
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            screenW = dm.widthPixels
            screenH = dm.heightPixels
            insetLeft = 0
            insetRight = 0
            insetTop = dp(24)
            insetBottom = dp(48)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------ animation loop

    /** Runs once per screen refresh (about 60 times a second). */
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!looping) return
            val dt = if (lastFrameNanos == 0L) 0.016f
            else ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastFrameNanos = frameTimeNanos
            tick(dt)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun updateLoop() {
        val shouldLoop = catView != null && screenOn
        if (shouldLoop && !looping) {
            looping = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        } else if (!shouldLoop && looping) {
            looping = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    private fun tick(dt: Float) {
        val view = catView ?: return

        sinceMetrics += dt
        if (sinceMetrics > 1f) {            // catch rotations, fold/unfold, etc.
            sinceMetrics = 0f
            refreshScreenMetrics()
        }

        cat.update(dt, insetLeft, insetTop, screenW - insetRight, screenH - insetBottom)

        val nx = cat.x.toInt()
        val ny = cat.y.toInt()
        if (nx != params.x || ny != params.y) {
            params.x = nx
            params.y = ny
            try {
                wm.updateViewLayout(view, params)
            } catch (_: Exception) {
            }
        }

        // Sitting and sleeping only need ~15 redraws a second: saves battery.
        sinceDraw += dt
        val interval = if (cat.isCalm) 1f / 15f else 0f
        if (sinceDraw >= interval) {
            sinceDraw = 0f
            view.invalidate()
        }
    }

    /** Pause everything while the screen is off. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action != Intent.ACTION_SCREEN_OFF
            updateLoop()
        }
    }

    // ------------------------------------------------------------ touch events from CatView

    override fun onCatTapped() = cat.tap()
    override fun onDragStart() = cat.startDrag()
    override fun onDragTo(x: Float, y: Float) = cat.dragTo(x, y)
    override fun onDragEnd(vx: Float, vy: Float) = cat.release(vx, vy)

    // ------------------------------------------------------------ notification

    private fun goForeground(): Boolean {
        val n = buildNotification()
        return try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, n)
            }
            isForeground = true
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not start in the foreground", e)
            false
        }
    }

    private fun stopEverything() {
        removeCat()
        stopForeground(Service.STOP_FOREGROUND_REMOVE)
        isForeground = false
        stopSelf()
    }

    private fun createChannel() {
        val ch = NotificationChannel(CHANNEL_ID, "Pocket Cat", NotificationManager.IMPORTANCE_LOW)
        ch.description = "Keeps your cat on the screen"
        ch.setShowBadge(false)
        getSystemService(NotificationManager::class.java)!!.createNotificationChannel(ch)
    }

    private fun updateNotification() {
        if (isForeground) {
            getSystemService(NotificationManager::class.java)!!.notify(NOTIF_ID, buildNotification())
        }
    }

    private fun buildNotification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), flags)
        val toggle = PendingIntent.getService(
            this, 1, Intent(this, CatOverlayService::class.java).setAction(ACTION_TOGGLE), flags
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, CatOverlayService::class.java).setAction(ACTION_STOP), flags
        )
        val icon = Icon.createWithResource(this, R.drawable.ic_stat_cat)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_cat)
            .setContentTitle(if (hiddenByUser) "Your cat is hiding" else "Your cat is out and about")
            .setContentText("Tap it to make it jump. Drag to carry it.")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(icon, if (hiddenByUser) "Show" else "Hide", toggle).build())
            .addAction(Notification.Action.Builder(icon, "Stop", stop).build())
            .build()
    }
}
