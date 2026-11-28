package com.tecsup.control360mobile

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tecsup.control360mobile.navigation.Control360App
import com.tecsup.control360mobile.notifications.OPEN_INBOX
import com.tecsup.control360mobile.ui.theme.Control360MobileTheme

class MainActivity : ComponentActivity() {
    private var openInbox by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openInbox = intent.action == OPEN_INBOX
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        val graph = (application as Control360Application).graph
        setContent {
            Control360MobileTheme {
                Control360App(graph, openInbox, ::consumeInbox)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == OPEN_INBOX) openInbox = true
    }

    private fun consumeInbox() {
        openInbox = false
        if (intent.action == OPEN_INBOX) setIntent(Intent(intent).setAction(null))
    }
}
