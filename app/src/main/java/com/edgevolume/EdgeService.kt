package com.edgevolume

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.PixelFormat
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class EdgeService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var am: AudioManager
    private val handler = Handler(Looper.getMainLooper())

    private var edgeView: View? = null
    private var panel: PanelLayout? = null
    private var slider: SliderView? = null
    private var bell: IconButton? = null
    private var moon: IconButton? = null
    private var observing = false
    private var lastVol = -1

    private val hideRunnable = Runnable { hidePanel() }
    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = refreshUi()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        am = getSystemService(AUDIO_SERVICE) as AudioManager
        startInForeground()
        if (Settings.canDrawOverlays(this)) addEdgeView() else stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        hidePanel()
        removeEdgeView()
        super.onDestroy()
    }

    // Ekran döndüğünde: panel kapanır, sağ kenar şeridi yeni ekran boyutuna göre güncellenir.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hidePanel()
        edgeView?.let {
            try {
                wm.updateViewLayout(it, edgeParams())
            } catch (_: Exception) {
            }
        }
    }

    // ---------- Foreground bildirimi ----------

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("edge", "Ses paneli", NotificationManager.IMPORTANCE_MIN)
        )
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, "edge")
            .setSmallIcon(R.drawable.ic_volume)
            .setContentTitle("Kenar Ses çalışıyor")
            .setContentText("Sağ kenardan merkeze kaydırın")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    // ---------- Ekran ölçüsü ----------

    private fun screenHeight(): Int {
        if (Build.VERSION.SDK_INT >= 30) return wm.currentWindowMetrics.bounds.height()
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        return dm.heightPixels
    }

    // ---------- Sağ kenar algılama şeridi ----------

    private fun edgeParams() = WindowManager.LayoutParams(
        dp(16),
        (screenHeight() * 0.7f).toInt(),
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply {
        // RIGHT (END değil): RTL dillerde bile hep fiziksel sağ kenar
        gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
    }

    private fun addEdgeView() {
        removeEdgeView()
        val threshold = dp(36)
        var downX = 0f
        var downY = 0f
        var fired = false
        val v = View(this)
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; fired = false
                }
                MotionEvent.ACTION_MOVE -> if (!fired) {
                    val dx = downX - e.rawX          // sola (merkeze) doğru hareket > 0
                    val dy = abs(e.rawY - downY)
                    if (dx > threshold && dx > dy * 1.5f) {
                        fired = true
                        showPanel()
                    }
                }
            }
            true
        }
        wm.addView(v, edgeParams())
        edgeView = v
    }

    private fun removeEdgeView() {
        edgeView?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        edgeView = null
    }

    // ---------- Ses paneli ----------

    private fun showPanel() {
        if (panel != null) return  // çift panel olmasın
        val sliderH = (screenHeight() * 0.85f - dp(110)).toInt().coerceIn(dp(110), dp(240))
        val w = dp(62)

        val s = SliderView(this) { f -> setMusic(f) }
        val b = IconButton(this, R.drawable.ic_bell) { toggleRinger() }
        val m = IconButton(this, R.drawable.ic_moon) { toggleDnd() }

        val root = PanelLayout(this) { scheduleHide() }
        root.orientation = LinearLayout.VERTICAL
        root.addView(s, LinearLayout.LayoutParams(w, sliderH))
        root.addView(b, LinearLayout.LayoutParams(w, dp(42)).apply { topMargin = dp(8) })
        root.addView(m, LinearLayout.LayoutParams(w, dp(42)).apply { topMargin = dp(8) })
        root.onOutside = { hidePanel() }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            x = dp(10)
        }

        wm.addView(root, lp)
        panel = root; slider = s; bell = b; moon = m
        lastVol = -1

        root.translationX = dp(80).toFloat()
        root.alpha = 0f
        root.animate().translationX(0f).alpha(1f).setDuration(160).start()

        // Sistem ayarları değişince (ör. başka yoldan ses değişirse) paneli güncelle
        contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        observing = true

        refreshUi()
        scheduleHide()
    }

    private fun hidePanel() {
        handler.removeCallbacks(hideRunnable)
        if (observing) {
            contentResolver.unregisterContentObserver(observer)
            observing = false
        }
        val p = panel ?: return
        panel = null; slider = null; bell = null; moon = null
        try {
            wm.removeView(p)
        } catch (_: Exception) {
        }
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideRunnable)
        handler.postDelayed(hideRunnable, 4000)
    }

    private fun refreshUi() {
        val s = slider ?: return
        if (!s.dragging) {
            val mx = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (mx > 0) s.setLevel(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / mx)
        }
        bell?.update(active = false, dim = am.ringerMode != AudioManager.RINGER_MODE_NORMAL)
        moon?.update(active = isDndOn(), dim = false)
    }

    // ---------- Gerçek ses işlemleri ----------

    private fun setMusic(f: Float) {
        val mx = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val v = (f * mx).roundToInt().coerceIn(0, mx)
        if (v == lastVol) return
        lastVol = v
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
        } catch (_: SecurityException) {
        }
    }

    /** Zil: zil sesi açık <-> titreşim arasında geçiş. Açarken zil sesi 0 ise yarıya getirir. */
    private fun toggleRinger() {
        try {
            if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
            } else {
                am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                if (am.getStreamVolume(AudioManager.STREAM_RING) == 0) {
                    val mx = am.getStreamMaxVolume(AudioManager.STREAM_RING)
                    am.setStreamVolume(AudioManager.STREAM_RING, max(1, mx / 2), 0)
                }
            }
        } catch (_: SecurityException) {
        }
        refreshUi()
        scheduleHide()
    }

    private fun isDndOn(): Boolean {
        val f = getSystemService(NotificationManager::class.java).currentInterruptionFilter
        return f != NotificationManager.INTERRUPTION_FILTER_ALL &&
            f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    /** Ay: Rahatsız Etmeyin aç/kapat. İzin yoksa Android ayar ekranını açar. */
    private fun toggleDnd() {
        val nm = getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            hidePanel()
            startActivity(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val on = isDndOn()
        nm.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_ALL
            else NotificationManager.INTERRUPTION_FILTER_PRIORITY
        )
        refreshUi()
        scheduleHide()
    }
}
