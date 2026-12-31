package com.zenflix.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.zenflix.core.database.DeviceProfiler
import com.zenflix.core.network.ForegroundActivityTracker
import com.zenflix.core.network.di.ImageOkHttp
import com.zenflix.core.ui.CoilSetup
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class ZenflixMobileApp : Application(), SingletonImageLoader.Factory {

    @ImageOkHttp @Inject lateinit var okHttpClient: OkHttpClient
    @Inject lateinit var deviceProfiler: DeviceProfiler
    @Inject lateinit var foregroundActivityTracker: ForegroundActivityTracker

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        CoilSetup.buildImageLoader(context, okHttpClient, deviceProfiler)
}
