package com.example

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import coil.size.Dimension
import coil.size.Precision
import coil.size.Scale
import coil.size.Size
import com.example.util.CoilImageDownscalingPolicy
import com.example.util.DeviceMemoryTier
import com.example.util.DownscalingSizeCapInterceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = AgencyApplication::class)
class CoilImageDownscalingPolicyTest {

    @Test
    fun resolveMemoryTier_selectsLowRamOnOlderApiOrLimitedMemoryDevices() {
        assertEquals(
            DeviceMemoryTier.LOW_RAM,
            CoilImageDownscalingPolicy.resolveMemoryTier(
                isLowRamDevice = true,
                memoryClassMb = 256,
                sdkInt = Build.VERSION_CODES.TIRAMISU
            )
        )
        assertEquals(
            DeviceMemoryTier.LOW_RAM,
            CoilImageDownscalingPolicy.resolveMemoryTier(
                isLowRamDevice = false,
                memoryClassMb = 128,
                sdkInt = Build.VERSION_CODES.TIRAMISU
            )
        )
        assertEquals(
            DeviceMemoryTier.LOW_RAM,
            CoilImageDownscalingPolicy.resolveMemoryTier(
                isLowRamDevice = false,
                memoryClassMb = 256,
                sdkInt = Build.VERSION_CODES.N
            )
        )
        assertEquals(
            DeviceMemoryTier.STANDARD,
            CoilImageDownscalingPolicy.resolveMemoryTier(
                isLowRamDevice = false,
                memoryClassMb = 512,
                sdkInt = Build.VERSION_CODES.TIRAMISU
            )
        )
    }

    @Test
    fun downscalingSizeCapInterceptor_clampsOriginalAndOversizedThumbnailsPreservingAspectRatio() {
        // Unbounded Size.ORIGINAL must be clamped to hard cap
        val clampedOriginal = DownscalingSizeCapInterceptor.clampSize(Size.ORIGINAL, maxDimensionPx = 384)
        assertEquals(Dimension.Pixels(384), clampedOriginal.width)
        assertEquals(Dimension.Pixels(384), clampedOriginal.height)

        // 4000x2000 high-res photo should scale down proportionally to 384x192
        val clampedWide = DownscalingSizeCapInterceptor.clampSize(Size(4000, 2000), maxDimensionPx = 384)
        assertEquals(Dimension.Pixels(384), clampedWide.width)
        assertEquals(Dimension.Pixels(192), clampedWide.height)

        // Already-small 96x96 thumbnail should not be upscaled
        val unchangedSmall = DownscalingSizeCapInterceptor.clampSize(Size(96, 96), maxDimensionPx = 384)
        assertEquals(Dimension.Pixels(96), unchangedSmall.width)
        assertEquals(Dimension.Pixels(96), unchangedSmall.height)
    }

    @Test
    fun buildThumbnailRequests_enforceInexactPrecisionRgb565AndBoundedDimensions() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val lowRamCard = CoilImageDownscalingPolicy.buildThumbnailRequest(
            context = context,
            imageUrl = "https://images.unsplash.com/photo-1550583724-b2692b85b150",
            maxWidthPx = 2000,
            maxHeightPx = 1500,
            tier = DeviceMemoryTier.LOW_RAM
        )
        assertEquals(Precision.INEXACT, lowRamCard.precision)
        assertEquals(Scale.FILL, lowRamCard.scale)
        assertEquals(Bitmap.Config.RGB_565, lowRamCard.bitmapConfig)
        assertTrue(lowRamCard.allowRgb565)
        assertFalse(lowRamCard.allowHardware)

        val compactChip = CoilImageDownscalingPolicy.buildCompactThumbnailRequest(
            context = context,
            imageUrl = "https://images.unsplash.com/photo-1571212515416-fef01fc43637"
        )
        assertEquals(Precision.INEXACT, compactChip.precision)
        assertTrue(compactChip.allowRgb565)
    }

    @Test
    fun agencyApplication_providesConfiguredCoilImageLoaderWithDownscalingInterceptor() {
        val app = ApplicationProvider.getApplicationContext<AgencyApplication>()
        val loader = app.newImageLoader()

        assertNotNull(loader.memoryCache)
        assertNotNull(loader.diskCache)
        assertEquals(Precision.INEXACT, loader.defaults.precision)
        assertTrue(loader.defaults.allowRgb565)
        assertTrue(
            "Global DownscalingSizeCapInterceptor must be registered on ImageLoader",
            loader.components.interceptors.any { it is DownscalingSizeCapInterceptor }
        )
    }
}
