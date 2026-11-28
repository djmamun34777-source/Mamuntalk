package com.example.call

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Play-policy compliant Foreground Service keeping active WebRTC audio/video calls alive.
 * Uses only the exact foregroundServiceType bits matching currently granted permissions.
 */
class CallForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val peerName = intent?.getStringExtra(EXTRA_PEER_NAME) ?: "Call"
        val statusLabel = intent?.getStringExtra(EXTRA_STATUS_LABEL) ?: "Connected"
        val isVideo = intent?.getBooleanExtra(EXTRA_IS_VIDEO, false) ?: false

        val notification = CallNotificationManager.buildActiveCallNotification(
            context = this,
            peerName = peerName,
            statusLabel = statusLabel,
            isVideo = isVideo
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                var fgsType = 0
                val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val hasCam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                if (hasMic) fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                if (isVideo && hasCam) fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                if (fgsType != 0) {
                    startForeground(CallNotificationManager.NOTIFICATION_ID_ACTIVE_CALL, notification, fgsType)
                } else {
                    stopSelf()
                }
            } else {
                startForeground(CallNotificationManager.NOTIFICATION_ID_ACTIVE_CALL, notification)
            }
        } catch (_: Exception) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "com.example.call.ACTION_START"
        private const val ACTION_STOP = "com.example.call.ACTION_STOP"
        private const val EXTRA_PEER_NAME = "peer_name"
        private const val EXTRA_STATUS_LABEL = "status_label"
        private const val EXTRA_IS_VIDEO = "is_video"

        fun start(context: Context, peerName: String, statusLabel: String, isVideo: Boolean) {
            val intent = Intent(context, CallForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PEER_NAME, peerName)
                putExtra(EXTRA_STATUS_LABEL, statusLabel)
                putExtra(EXTRA_IS_VIDEO, isVideo)
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, CallForegroundService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
