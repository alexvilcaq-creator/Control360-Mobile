package com.tecsup.control360mobile.data.repository

import android.os.Build
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.tecsup.control360mobile.BuildConfig

internal val vendiaUsesDebugAppCheck: Boolean
    get() = BuildConfig.VENDIA_AI_APP_CHECK_DEBUG && Build.HARDWARE in setOf("ranchu", "goldfish")

internal fun installVendiaAppCheck(app: FirebaseApp) {
    val provider = if (vendiaUsesDebugAppCheck) DebugAppCheckProviderFactory.getInstance()
    else PlayIntegrityAppCheckProviderFactory.getInstance()
    FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(provider)
}
