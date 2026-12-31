package com.zenflix.core.network

import android.app.Activity
import android.app.Application
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks the foreground Activity so background helpers (such as the hidden WebView
 * coordinator) can show a short-lived overlay when a site requires a user tap.
 *
 * Injecting this into the Application during startup ensures the lifecycle callbacks
 * are registered before the first Activity resumes.
 */
@Singleton
class ForegroundActivityTracker @Inject constructor(
    @ApplicationContext context: Context
) {
    private var currentRef: WeakReference<Activity>? = null

    init {
        (context.applicationContext as? Application)?.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) = Unit

                override fun onActivityStarted(activity: Activity) = Unit

                override fun onActivityResumed(activity: Activity) {
                    currentRef = WeakReference(activity)
                }

                override fun onActivityPaused(activity: Activity) {
                    if (currentRef?.get() === activity) currentRef = null
                }

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) = Unit

                override fun onActivityDestroyed(activity: Activity) {
                    if (currentRef?.get() === activity) currentRef = null
                }
            }
        )
    }

    fun current(): Activity? = currentRef?.get()?.takeUnless { it.isFinishing || it.isDestroyed }
}
