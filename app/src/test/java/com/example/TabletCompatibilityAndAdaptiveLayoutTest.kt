package com.example

import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.AgencyTabletNavigationRail
import com.example.ui.components.SyncDiagnosticsUtilityRow
import com.example.ui.navigation.AppRoute
import com.example.ui.theme.MyApplicationTheme
import com.example.util.AdaptiveLayoutSpec
import com.example.util.DeviceCompatibilityChecker
import com.example.util.LocalAdaptiveLayoutSpec
import com.example.util.WindowLayoutClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TabletCompatibilityAndAdaptiveLayoutTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun adaptiveLayoutSpec_classifiesPhoneMediumTabletAndExpandedTabletCorrectly() {
        val narrowPhone = AdaptiveLayoutSpec.fromWidth(320.dp)
        assertEquals(WindowLayoutClass.COMPACT, narrowPhone.layoutClass)
        assertFalse(narrowPhone.useNavigationRail)
        assertEquals(1, narrowPhone.gridColumns)

        val standardPhone = AdaptiveLayoutSpec.fromWidth(412.dp)
        assertEquals(WindowLayoutClass.COMPACT, standardPhone.layoutClass)
        assertFalse(standardPhone.useNavigationRail)
        assertEquals(1, standardPhone.gridColumns)

        val sevenInchTablet = AdaptiveLayoutSpec.fromWidth(600.dp)
        assertEquals(WindowLayoutClass.MEDIUM, sevenInchTablet.layoutClass)
        assertTrue(sevenInchTablet.useNavigationRail)
        assertEquals(2, sevenInchTablet.gridColumns)

        val tenInchTablet = AdaptiveLayoutSpec.fromWidth(840.dp)
        assertEquals(WindowLayoutClass.EXPANDED, tenInchTablet.layoutClass)
        assertTrue(tenInchTablet.useNavigationRail)
        assertEquals(3, tenInchTablet.gridColumns)
    }

    @Test
    fun deviceCompatibilityChecker_inspectsApiLevelAndFormatsDiagnosticReport() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = DeviceCompatibilityChecker.inspect(context, WindowLayoutClass.MEDIUM)

        assertTrue("API level should be >= 24 on supported device", info.isOsSupported)
        assertEquals(24, info.minSupportedApi)
        assertEquals("Medium Tablet", info.layoutClassLabel)

        val report = info.toDiagnosticReport()
        assertTrue(report.contains("VJ Agency Device Compatibility Report"))
        assertTrue(report.contains("Android 7.0 (API 24)"))
        assertTrue(report.contains("Medium Tablet"))
        assertTrue(report.contains("Android 4.4.4 KitKat"))
    }

    @Test
    fun tabletNavigationRail_rendersAndNavigatesBetweenAdminDestinations() {
        var navigatedRoute: AppRoute? = null

        composeTestRule.setContent {
            MyApplicationTheme {
                BoxWithConstraints(modifier = Modifier.size(width = 768.dp, height = 900.dp)) {
                    val spec = AdaptiveLayoutSpec.fromWidth(maxWidth)
                    CompositionLocalProvider(LocalAdaptiveLayoutSpec provides spec) {
                        AgencyTabletNavigationRail(
                            isInAdminMode = true,
                            currentRoute = AppRoute.AdminDashboard,
                            unreadAdminOrderAlertCount = 2,
                            lowStockAlertCount = 3,
                            cartItemCount = 0,
                            onNavigate = { navigatedRoute = it }
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("tablet_navigation_rail").assertIsDisplayed()
        composeTestRule.onNodeWithTag("admin_nav_live_monitor").assertIsDisplayed().performClick()
        assertEquals(AppRoute.AdminFleetMonitor, navigatedRoute)
    }

    @Test
    fun syncDiagnosticsUtilityRow_displaysRefreshAndCopyInfoWithoutCompatibilityCard() {
        composeTestRule.setContent {
            MyApplicationTheme {
                CompositionLocalProvider(LocalAdaptiveLayoutSpec provides AdaptiveLayoutSpec.fromWidth(720.dp)) {
                    SyncDiagnosticsUtilityRow()
                }
            }
        }

        composeTestRule.onNodeWithTag("sync_diagnostics_utility_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_compat_refresh").assertIsDisplayed()
        composeTestRule.onNodeWithTag("btn_compat_copy").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText("Copied").assertIsDisplayed()
        composeTestRule.onNodeWithTag("device_compatibility_health_card").assertDoesNotExist()
        composeTestRule.onNodeWithTag("btn_compat_install_guide").assertDoesNotExist()
    }
}
