package com.zenflix.core.database

import android.app.ActivityManager
import android.content.Context
import com.zenflix.core.model.LiteGraphicsMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceProfiler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    val isLowRamDevice: Boolean by lazy {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            val totalMb = memInfo.totalMem / (1024L * 1024L)
            am.isLowRamDevice || totalMb <= 2200L
        } else {
            Runtime.getRuntime().maxMemory() <= 256L * 1024L * 1024L
        }
    }

    fun shouldUseLiteEffects(mode: LiteGraphicsMode): Boolean = when (mode) {
        LiteGraphicsMode.LITE -> true
        LiteGraphicsMode.FULL -> false
        LiteGraphicsMode.AUTO -> isLowRamDevice
    }

    fun recommendedCoilMemoryPercent(): Double = if (isLowRamDevice) 0.12 else 0.20

    fun recommendedCoilDiskCacheBytes(): Long =
        if (isLowRamDevice) 64L * 1024L * 1024L else 256L * 1024L * 1024L
}
