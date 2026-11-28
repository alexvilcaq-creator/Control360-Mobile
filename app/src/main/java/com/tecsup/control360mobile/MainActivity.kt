package com.tecsup.control360mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tecsup.control360mobile.ui.home.HomeRoute
import com.tecsup.control360mobile.ui.theme.Control360MobileTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Control360MobileTheme {
                HomeRoute()
            }
        }
    }
}
