package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.example.data.config.AppRemoteConfigManager
import com.example.util.CoilImageDownscalingPolicy
import com.example.util.CrashReporter

/**
 * Custom Application entry point configuring Coil's global [ImageLoader] with an OOM-safe
 * downscaling and cache eviction policy for older and memory-constrained Android devices.
 */
class AgencyApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        CrashReporter.setRoleContext(role = "UNAUTHENTICATED")
        AppRemoteConfigManager.initializeAndFetchAsync(this)
    }

    override fun newImageLoader(): ImageLoader {
        return CoilImageDownscalingPolicy.createImageLoader(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            runCatching {
                Coil.imageLoader(this).memoryCache?.clear()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching {
            Coil.imageLoader(this).memoryCache?.clear()
        }
    }
}
