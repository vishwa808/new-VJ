package com.example.util

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import coil.ImageLoader
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.ImageResult
import coil.size.Dimension
import coil.size.Precision
import coil.size.Scale
import coil.size.Size
import kotlin.math.min

/**
 * Memory profile used to tailor Coil's bitmap decoding, cache ceilings, and downscaling limits
 * so older or low-RAM Android devices never hit OutOfMemoryError on high-resolution thumbnails.
 */
enum class DeviceMemoryTier(
    val maxDecodedDimensionPx: Int,
    val categoryCardWidthPx: Int,
    val categoryCardHeightPx: Int,
    val compactThumbnailPx: Int,
    val memoryCachePercent: Double,
    val diskCacheBytes: Long,
    val preferRgb565: Boolean,
    val allowHardwareBitmaps: Boolean,
    val enableCrossfade: Boolean
) {
    LOW_RAM(
        maxDecodedDimensionPx = 384,
        categoryCardWidthPx = 320,
        categoryCardHeightPx = 180,
        compactThumbnailPx = 128,
        memoryCachePercent = 0.10,
        diskCacheBytes = 20L * 1024L * 1024L,
        preferRgb565 = true,
        allowHardwareBitmaps = false,
        enableCrossfade = false
    ),
    STANDARD(
        maxDecodedDimensionPx = 512,
        categoryCardWidthPx = 400,
        categoryCardHeightPx = 224,
        compactThumbnailPx = 192,
        memoryCachePercent = 0.18,
        diskCacheBytes = 40L * 1024L * 1024L,
        preferRgb565 = true,
        allowHardwareBitmaps = true,
        enableCrossfade = true
    )
}

/**
 * Global Coil interceptor that enforces a hard upper bound on decoded pixel dimensions.
 * Prevents any unbounded or high-resolution URL (e.g. 4000x3000 photography) from being decoded
 * at full resolution into RAM even if a caller passes a raw String model to AsyncImage.
 */
class DownscalingSizeCapInterceptor(
    private val maxDimensionPx: Int
) : Interceptor {

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val clampedSize = clampSize(chain.size, maxDimensionPx)
        val clampedChain = if (clampedSize != chain.size) {
            chain.withSize(clampedSize)
        } else {
            chain
        }
        return clampedChain.proceed(clampedChain.request)
    }

    companion object {
        fun clampSize(size: Size, maxDimensionPx: Int): Size {
            val safeCap = maxDimensionPx.coerceAtLeast(64)
            val widthPx = (size.width as? Dimension.Pixels)?.px
            val heightPx = (size.height as? Dimension.Pixels)?.px

            return when {
                widthPx == null && heightPx == null -> Size(safeCap, safeCap)
                widthPx != null && heightPx == null -> Size(
                    width = Dimension.Pixels(min(widthPx, safeCap)),
                    height = Dimension.Pixels(safeCap)
                )
                widthPx == null && heightPx != null -> Size(
                    width = Dimension.Pixels(safeCap),
                    height = Dimension.Pixels(min(heightPx, safeCap))
                )
                else -> {
                    val w = widthPx ?: safeCap
                    val h = heightPx ?: safeCap
                    if (w <= safeCap && h <= safeCap) {
                        size
                    } else {
                        val scaleFactor = min(
                            safeCap.toDouble() / w.toDouble(),
                            safeCap.toDouble() / h.toDouble()
                        )
                        val scaledW = (w * scaleFactor).toInt().coerceAtLeast(1)
                        val scaledH = (h * scaleFactor).toInt().coerceAtLeast(1)
                        Size(scaledW, scaledH)
                    }
                }
            }
        }
    }
}

/**
 * Centralized Coil configuration and thumbnail request factory implementing OOM-safe downscaling.
 */
object CoilImageDownscalingPolicy {

    fun resolveMemoryTier(
        isLowRamDevice: Boolean,
        memoryClassMb: Int,
        sdkInt: Int = Build.VERSION.SDK_INT
    ): DeviceMemoryTier {
        return if (isLowRamDevice || memoryClassMb <= 192 || sdkInt < Build.VERSION_CODES.P) {
            DeviceMemoryTier.LOW_RAM
        } else {
            DeviceMemoryTier.STANDARD
        }
    }

    fun resolveMemoryTier(context: Context): DeviceMemoryTier {
        val activityManager = runCatching {
            context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        }.getOrNull()
        val isLowRam = runCatching { activityManager?.isLowRamDevice == true }.getOrDefault(false)
        val memoryClassMb = runCatching { activityManager?.memoryClass ?: 256 }.getOrDefault(256)
        return resolveMemoryTier(
            isLowRamDevice = isLowRam,
            memoryClassMb = memoryClassMb,
            sdkInt = Build.VERSION.SDK_INT
        )
    }

    /**
     * Creates the application-wide Coil [ImageLoader] with strict downscaling, RGB_565 memory savings,
     * bounded memory/disk caches, and global size-cap interception.
     */
    fun createImageLoader(context: Context): ImageLoader {
        val appContext = context.applicationContext ?: context
        val tier = resolveMemoryTier(appContext)
        val useHardware = tier.allowHardwareBitmaps && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

        return ImageLoader.Builder(appContext)
            .components {
                add(DownscalingSizeCapInterceptor(tier.maxDecodedDimensionPx))
            }
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizePercent(tier.memoryCachePercent)
                    .strongReferencesEnabled(true)
                    .weakReferencesEnabled(tier != DeviceMemoryTier.LOW_RAM)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(appContext.cacheDir.resolve("coil_thumbnail_cache"))
                    .maxSizeBytes(tier.diskCacheBytes)
                    .build()
            }
            .precision(Precision.INEXACT)
            .allowRgb565(tier.preferRgb565)
            .bitmapConfig(if (tier == DeviceMemoryTier.LOW_RAM) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .allowHardware(useHardware)
            .crossfade(tier.enableCrossfade)
            .respectCacheHeaders(false)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    /**
     * Builds a downscaled [ImageRequest] sized specifically for category banner thumbnails (e.g. 170dp x 84dp).
     */
    fun buildCategoryCardRequest(context: Context, imageUrl: String): ImageRequest {
        val tier = resolveMemoryTier(context)
        return buildThumbnailRequest(
            context = context,
            imageUrl = imageUrl,
            maxWidthPx = tier.categoryCardWidthPx,
            maxHeightPx = tier.categoryCardHeightPx,
            tier = tier
        )
    }

    /**
     * Builds a downscaled [ImageRequest] sized specifically for compact chip/list thumbnails (e.g. 36dp x 36dp).
     */
    fun buildCompactThumbnailRequest(context: Context, imageUrl: String): ImageRequest {
        val tier = resolveMemoryTier(context)
        return buildThumbnailRequest(
            context = context,
            imageUrl = imageUrl,
            maxWidthPx = tier.compactThumbnailPx,
            maxHeightPx = tier.compactThumbnailPx,
            tier = tier
        )
    }

    fun buildThumbnailRequest(
        context: Context,
        imageUrl: String,
        maxWidthPx: Int,
        maxHeightPx: Int,
        tier: DeviceMemoryTier = resolveMemoryTier(context)
    ): ImageRequest {
        val cappedWidth = min(maxWidthPx.coerceAtLeast(32), tier.maxDecodedDimensionPx)
        val cappedHeight = min(maxHeightPx.coerceAtLeast(32), tier.maxDecodedDimensionPx)
        val useHardware = tier.allowHardwareBitmaps && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

        return ImageRequest.Builder(context)
            .data(imageUrl)
            .size(cappedWidth, cappedHeight)
            .scale(Scale.FILL)
            .precision(Precision.INEXACT)
            .allowRgb565(tier.preferRgb565)
            .bitmapConfig(if (tier == DeviceMemoryTier.LOW_RAM) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .allowHardware(useHardware)
            .crossfade(tier.enableCrossfade)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }
}
