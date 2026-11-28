package com.example.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import com.example.MainActivity
import com.example.R
import com.example.data.model.CallType

object CallNotificationManager {

    const val CHANNEL_INCOMING_CALLS = "mamun_talk_incoming_calls"
    const val CHANNEL_ACTIVE_CALLS = "mamun_talk_active_calls"
    const val CHANNEL_MESSAGES = "mamun_talk_messages"

    const val NOTIFICATION_ID_INCOMING_CALL = 4101
    const val NOTIFICATION_ID_ACTIVE_CALL = 4102

    const val EXTRA_CALL_ID = "extra_call_id"
    const val EXTRA_CALL_ACTION = "extra_call_action"
    const val ACTION_OPEN_CALL = "action_open_call"
    const val ACTION_ACCEPT_CALL = "action_accept_call"
    const val ACTION_DECLINE_CALL = "action_decline_call"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val incomingChannel = NotificationChannel(
            CHANNEL_INCOMING_CALLS,
            context.getString(R.string.channel_incoming_calls),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Full-screen incoming audio and video calls"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(true)
        }

        val activeChannel = NotificationChannel(
            CHANNEL_ACTIVE_CALLS,
            context.getString(R.string.channel_active_calls),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Ongoing Mamun Talk audio and video calls"
            setSound(null, null)
        }

        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            context.getString(R.string.channel_messages),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Real-time chat messages"
        }

        nm.createNotificationChannel(incomingChannel)
        nm.createNotificationChannel(activeChannel)
        nm.createNotificationChannel(msgChannel)
    }

    fun showIncomingCallNotification(
        context: Context,
        callId: String,
        callerName: String,
        callType: CallType
    ) {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_CALL_ACTION, ACTION_OPEN_CALL)
        }
        val fullScreenPending = PendingIntent.getActivity(
            context, 100, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val acceptIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_CALL_ACTION, ACTION_ACCEPT_CALL)
        }
        val acceptPending = PendingIntent.getActivity(
            context, 101, acceptIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_CALL_ID, callId)
            putExtra(EXTRA_CALL_ACTION, ACTION_DECLINE_CALL)
        }
        val declinePending = PendingIntent.getActivity(
            context, 102, declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val caller = Person.Builder().setName(callerName).setImportant(true).build()
        val callStyle = NotificationCompat.CallStyle.forIncomingCall(caller, declinePending, acceptPending)
            .setIsVideo(callType == CallType.VIDEO)

        val notification = NotificationCompat.Builder(context, CHANNEL_INCOMING_CALLS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(callerName)
            .setContentText(
                if (callType == CallType.VIDEO) "Incoming HD Video Call" else "Incoming HD Audio Call"
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .setStyle(callStyle)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            nm.notify(NOTIFICATION_ID_INCOMING_CALL, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelIncomingCallNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID_INCOMING_CALL)
    }

    fun buildActiveCallNotification(
        context: Context,
        peerName: String,
        statusLabel: String,
        isVideo: Boolean
    ): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            context, 103, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ACTIVE_CALLS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$peerName • MAMUN TALK")
            .setContentText(if (isVideo) "$statusLabel (HD Video)" else "$statusLabel (HD Voice)")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(pending)
            .build()
    }
}
