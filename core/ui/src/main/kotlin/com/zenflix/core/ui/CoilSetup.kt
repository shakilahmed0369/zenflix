package com.zenflix.core.ui

import android.content.Context
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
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
        val diskMb = if (deviceProfiler.isLowRamDevice) 48L else 96L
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
                    .maxSizeBytes(diskMb * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(deviceProfiler.isLowRamDevice)
            .crossfade(!deviceProfiler.isLowRamDevice)
            .build()
    }
}
