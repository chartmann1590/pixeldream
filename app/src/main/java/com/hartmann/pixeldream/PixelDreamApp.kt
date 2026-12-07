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
        Firebase.analytics.setAnalyticsCollectionEnabled(true)
        Firebase.crashlytics.setCrashlyticsCollectionEnabled(true)
        Firebase.crashlytics.log("PixelDream application started")
        Firebase.performance.isPerformanceCollectionEnabled = true
        // Check pictures made before the image safety check existed, once.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            runCatching { GallerySafetySweep.runIfNeeded(this@PixelDreamApp) }
                .onFailure { Firebase.crashlytics.recordException(it) }
        }
    }
}
