package com.pocketcat

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView

/** The settings screen: permissions, start/stop, size and colour. */
class MainActivity : Activity() {

    private companion object {
        const val REQ_NOTIF = 1
    }

    private lateinit var status: TextView
    private val colorIds = intArrayOf(R.id.colorGinger, R.id.colorGrey, R.id.colorBlack, R.id.colorCream)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById<TextView>(R.id.status)!!

        findViewById<Button>(R.id.btnOverlay)!!.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }

        val notifButton = findViewById<Button>(R.id.btnNotif)!!
        if (Build.VERSION.SDK_INT >= 33) {
            notifButton.setOnClickListener {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            }
        } else {
            notifButton.visibility = View.GONE
        }

        findViewById<Button>(R.id.btnStart)!!.setOnClickListener { startCat() }

        findViewById<Button>(R.id.btnStop)!!.setOnClickListener {
            stopService(Intent(this, CatOverlayService::class.java))
            status.postDelayed({ updateStatus() }, 300)
        }

        findViewById<Button>(R.id.btnBattery)!!.setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }

        // Size slider: 0..100 -> MIN_SIZE..MAX_SIZE
        val seek = findViewById<SeekBar>(R.id.seekSize)!!
        val range = Prefs.MAX_SIZE - Prefs.MIN_SIZE
        seek.progress = ((Prefs.size(this) - Prefs.MIN_SIZE) / range * 100f).toInt()
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, progress: Int, fromUser: Boolean) {}
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {
                Prefs.setSize(this@MainActivity, Prefs.MIN_SIZE + s.progress / 100f * range)
                refreshCat()
            }
        })

        // Fur colour
        val group = findViewById<RadioGroup>(R.id.colorGroup)!!
        group.check(colorIds[Prefs.color(this)])
        group.setOnCheckedChangeListener { _, checkedId ->
            val index = colorIds.indexOf(checkedId)
            if (index >= 0) {
                Prefs.setColor(this, index)
                refreshCat()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        updateStatus()
    }

    private fun startCat() {
        if (!Settings.canDrawOverlays(this)) {
            status.text = "First allow \"Display over other apps\" (button 1)."
            return
        }
        startForegroundService(
            Intent(this, CatOverlayService::class.java).setAction(CatOverlayService.ACTION_START)
        )
        status.postDelayed({ updateStatus() }, 300)
    }

    /** Tell a running cat that its size or colour changed. */
    private fun refreshCat() {
        if (CatOverlayService.isRunning) {
            startService(
                Intent(this, CatOverlayService::class.java).setAction(CatOverlayService.ACTION_REFRESH)
            )
        }
    }

    private fun updateStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        val notifOk = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        status.text = buildString {
            append(if (overlayOk) "✅ Can draw over other apps\n" else "❌ Needs \"Display over other apps\"\n")
            append(if (notifOk) "✅ Notifications allowed\n" else "⚠️ Notifications off (optional)\n")
            append(if (CatOverlayService.isRunning) "🐱 Your cat is out!" else "💤 Cat is not running")
        }
    }
}
