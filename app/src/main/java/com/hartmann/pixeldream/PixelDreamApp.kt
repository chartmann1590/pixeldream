package com.hartmann.pixeldream

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics
import com.google.firebase.perf.performance
import com.hartmann.pixeldream.gallery.GallerySafetySweep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PixelDreamApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // All Firebase calls are wrapped: a misconfigured or unavailable
        // Firebase project must never prevent the app from starting.
        runCatching { Firebase.analytics.setAnalyticsCollectionEnabled(true) }
        runCatching { Firebase.crashlytics.setCrashlyticsCollectionEnabled(true) }
        runCatching { Firebase.crashlytics.log("PixelDream application started") }
        runCatching { Firebase.performance.isPerformanceCollectionEnabled = true }
        // Check pictures made before the image safety check existed, once.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            runCatching { GallerySafetySweep.runIfNeeded(this@PixelDreamApp) }
                .onFailure { runCatching { Firebase.crashlytics.recordException(it) } }
        }
    }
}
