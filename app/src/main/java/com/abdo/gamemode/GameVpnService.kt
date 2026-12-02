package com.abdo.gamemode

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicBoolean

class GameVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.abdo.gamemode.START"
        const val ACTION_STOP = "com.abdo.gamemode.STOP"
        const val EXTRA_GAME_PKGS = "game_pkgs"
        val running = AtomicBoolean(false)
    }

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val gamePkgs = intent.getStringArrayListExtra(EXTRA_GAME_PKGS)
                    ?: arrayListOf("jp.konami.pesam")
                startVpn(gamePkgs)
            }
        }
        return START_STICKY
    }

    private fun startVpn(gamePkgs: List<String>) {
        if (running.get()) return
        startForeground(1, buildNotification())
        val builder = Builder()
            .setSession("وضع اللعب")
            .addAddress("10.77.0.2", 32)
            .addAddress("fd00:77::2", 128)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)
            .setMtu(1500)
        val allowed = gamePkgs + listOf("com.google.android.gms", "com.android.vending", packageName)
        for (pkg in allowed) {
            try {
                builder.addDisallowedApplication(pkg)
            } catch (e: Exception) {
            }
        }
        tun = builder.establish()
        if (tun == null) {
            stopSelf()
            return
        }
        running.set(true)
        val input = FileInputStream(tun!!.fileDescriptor)
        worker = Thread {
            val buffer = ByteArray(32767)
            try {
                while (running.get()) {
                    val n = input.read(buffer)
                    if (n <= 0) break
                }
            } catch (e: Exception) {
            }
        }
        worker?.start()
    }

    private fun buildNotification(): Notification {
        val channelId = "game_mode"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(
                NotificationChannel(channelId, "وضع اللعب", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, channelId) else Notification.Builder(this)
        return b.setContentTitle("وضع اللعب شغال")
            .setContentText("النت مقفول عن كل التطبيقات إلا ألعابك")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }

    private fun stopVpn() {
        running.set(false)
        try {
            worker?.interrupt()
        } catch (e: Exception) {
        }
        try {
            tun?.close()
        } catch (e: Exception) {
        }
        tun = null
        @Suppress("DEPRECATION")
        stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }
}
