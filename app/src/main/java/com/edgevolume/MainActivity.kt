package com.edgevolume

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var sw: Switch
    private lateinit var overlayTv: TextView
    private lateinit var dndTv: TextView
    private lateinit var overlayBtn: Button
    private lateinit var dndBtn: Button
    private var updating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(40), dp(24), dp(24))
            setBackgroundColor(0xFF121212.toInt())
        }

        fun text(size: Float, color: Int = Color.WHITE) = TextView(this).apply {
            textSize = size
            setTextColor(color)
        }

        root.addView(text(28f).apply { this.text = "Kenar Ses" })

        sw = Switch(this).apply {
            text = "Yüzen ses kontrolü"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(0, dp(24), 0, dp(16))
        }
        root.addView(sw)

        overlayTv = text(16f)
        overlayBtn = Button(this).apply {
            text = "Üstte gösterme iznini ver"
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }
        dndTv = text(16f)
        dndBtn = Button(this).apply {
            text = "Rahatsız Etmeyin erişimini ver"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            }
        }
        root.addView(overlayTv)
        root.addView(overlayBtn)
        root.addView(dndTv.apply { setPadding(0, dp(16), 0, 0) })
        root.addView(dndBtn)

        root.addView(
            text(15f, 0xFFBBBBBB.toInt()).apply {
                setPadding(0, dp(28), 0, 0)
                text = "Kullanım: Ekranın SAĞ kenarından merkeze doğru parmağınızı kaydırın, " +
                    "ses paneli açılır. Panelin dışına dokunursanız ya da birkaç saniye " +
                    "dokunmazsanız kapanır.\n\n" +
                    "Xiaomi / HyperOS: Ayarlar → Uygulamalar → Kenar Ses bölümünde " +
                    "\"Otomatik başlat\" açık, pil tasarrufu \"Kısıtlama yok\" olmalı ve " +
                    "\"Arka planda açılır pencere\" izni verilmeli. Aksi halde sistem " +
                    "servisi kapatabilir.\n\n" +
                    "Bu uygulamada internet izni yoktur; hiçbir veri toplanmaz, reklam gösterilmez."
            }
        )

        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF121212.toInt())
            addView(root)
        })

        sw.setOnCheckedChangeListener { _, on -> if (!updating) onSwitch(on) }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        // Kurtarma: etkin olması gerekiyorsa ve izin varsa servisi (tekrar) başlat
        if (Prefs.isEnabled(this) && Settings.canDrawOverlays(this)) startSvc()
    }

    private fun onSwitch(on: Boolean) {
        if (on) {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Önce \"üstte gösterme\" iznini verin", Toast.LENGTH_LONG).show()
                setSwitch(false)
                return
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
            Prefs.setEnabled(this, true)
            startSvc()
        } else {
            Prefs.setEnabled(this, false)
            stopService(Intent(this, EdgeService::class.java))
        }
    }

    private fun startSvc() {
        try {
            startForegroundService(Intent(this, EdgeService::class.java))
        } catch (_: Exception) {
        }
    }

    private fun setSwitch(v: Boolean) {
        updating = true
        sw.isChecked = v
        updating = false
    }

    private fun refresh() {
        val overlayOk = Settings.canDrawOverlays(this)
        val dndOk = getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        overlayTv.text = "Üstte gösterme izni: " + if (overlayOk) "✔ Verildi" else "✘ Verilmedi"
        dndTv.text = "Rahatsız Etmeyin erişimi: " + if (dndOk) "✔ Verildi" else "✘ Verilmedi"
        overlayBtn.visibility = if (overlayOk) android.view.View.GONE else android.view.View.VISIBLE
        dndBtn.visibility = if (dndOk) android.view.View.GONE else android.view.View.VISIBLE
        setSwitch(Prefs.isEnabled(this) && overlayOk)
    }
}
