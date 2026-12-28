package com.zenflix.core.ui

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.zenflix.core.database.DeviceProfiler
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.io.File

object CoilSetup {
    fun buildImageLoader(
        context: Context,
        okHttpClient: OkHttpClient,
        deviceProfiler: DeviceProfiler
    ): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, deviceProfiler.recommendedCoilMemoryPercent())
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(context.cacheDir, "image_cache").toOkioPath())
                    .maxSizeBytes(96L * 1024L * 1024L)
                    .build()
            }
            .crossfade(!deviceProfiler.isLowRamDevice)
            .build()
    }
}
