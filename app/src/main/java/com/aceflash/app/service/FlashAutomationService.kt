package com.aceflash.app.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aceflash.app.AceFlashApp
import com.aceflash.app.MainActivity
import com.aceflash.app.R

/**
 * Foreground Service keeping Insta360 BLE link and Flash/Clap automation active
 * even when the spare phone screen is dimmed or locked.
 */
class FlashAutomationService : Service() {

    companion object {
        private const val CHANNEL_ID = "aceflash_channel"
        private const val NOTIF_ID = 3601

        const val ACTION_START = "com.aceflash.action.START"
        const val ACTION_STOP = "com.aceflash.action.STOP"
        const val ACTION_FIRE_PHOTO = "com.aceflash.action.FIRE_PHOTO"
        const val ACTION_TOGGLE_TORCH = "com.aceflash.action.TOGGLE_TORCH"

        fun startOrUpdate(context: Context) {
            val intent = Intent(context, FlashAutomationService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FlashAutomationService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    private val coordinator: AceFlashCoordinator
        get() = (application as AceFlashApp).coordinator

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_FIRE_PHOTO -> {
                coordinator.triggerAutoPhotoFlashSync("Notification")
            }
            ACTION_TOGGLE_TORCH -> {
                coordinator.toggleManualTorch()
            }
            ACTION_STOP -> {
                coordinator.shutdownAll()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                startForegroundSafe()
            }
        }
        return START_STICKY
    }

    private fun startForegroundSafe() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            val hasMicPerm = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                hasMicPerm &&
                coordinator.settings.value.clapTriggerEnabled
            ) {
                serviceType = serviceType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            try {
                startForeground(NOTIF_ID, notification, serviceType)
            } catch (_: Exception) {
                // Fallback if Bluetooth connect permission isn't granted yet
                try {
                    startForeground(NOTIF_ID, notification)
                } catch (_: Exception) {
                }
            }
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val fireIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FlashAutomationService::class.java).setAction(ACTION_FIRE_PHOTO),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val torchIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FlashAutomationService::class.java).setAction(ACTION_TOGGLE_TORCH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, FlashAutomationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val isId = coordinator.isIndonesian()
        val statusText = when {
            coordinator.bleClient.state.value.status == com.aceflash.app.ble.Insta360BleClient.ConnectionState.CONNECTED -> {
                val dev = coordinator.bleClient.state.value.deviceName ?: "Ace Pro 2"
                if (isId) "Terhubung ke $dev" else "Connected to $dev"
            }
            coordinator.remoteServer.state.value.connectedCameraAddress != null ->
                if (isId) "GPS Remote CE80 Terhubung ke Ace Pro 2" else "GPS Remote CE80 Connected to Ace Pro 2"
            coordinator.remoteServer.state.value.isRunning ->
                if (isId) "GPS Remote CE80 Standby (Menunggu Pair)" else "GPS Remote CE80 Standby (Waiting to Pair)"
            else ->
                if (isId) "AceFlash Standby (Siap Auto Flash)" else "AceFlash Standby (Auto Flash Ready)"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle(if (isId) "AceFlash Aktif" else "AceFlash Active")
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, if (isId) "Jepret+Flash" else "Shutter+Flash", fireIntent)
            .addAction(0, "Torch", torchIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AceFlash BLE Automation",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Ace Pro 2 Bluetooth link and automated flash triggers active"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }
}
