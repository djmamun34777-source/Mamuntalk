package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.example.call.CallNotificationManager
import com.example.ui.MamunTalkRoot

class MainActivity : ComponentActivity() {

    private val pendingCallIntent = mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CallNotificationManager.ensureChannels(this)
        handleCallIntent(intent)

        setContent {
            MamunTalkRoot(
                pendingCallIntent = pendingCallIntent.value,
                onConsumedCallIntent = { pendingCallIntent.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleCallIntent(intent)
    }

    private fun handleCallIntent(intent: Intent?) {
        val callId = intent?.getStringExtra(CallNotificationManager.EXTRA_CALL_ID)
        val action = intent?.getStringExtra(CallNotificationManager.EXTRA_CALL_ACTION)
        if (!callId.isNullOrBlank() && !action.isNullOrBlank()) {
            pendingCallIntent.value = callId to action
        }
    }
}
