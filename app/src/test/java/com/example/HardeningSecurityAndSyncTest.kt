package com.example

import com.example.data.firestore.PLACEHOLDER_FIREBASE_PROJECT_ID
import com.example.data.firestore.SyncDiagnosticKind
import com.example.data.firestore.buildSyncDiagnosticBanners
import com.example.data.local.getFranchiseUsers
import com.example.data.sheets.AppsScriptHtmlResponseException
import com.example.data.sheets.AppsScriptWebhookClient
import com.example.data.sheets.AppsScriptWebhookPayload
import com.example.data.sheets.WebhookPostResult
import com.example.data.sheets.WebhookTransport
import com.example.util.DeviceSecurityManager
import com.example.util.GoogleSignInHelper
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HardeningSecurityAndSyncTest {

    @Test
    fun seededFranchiseUsersUseExpectedProductionCredentials() {
        val users = getFranchiseUsers().associateBy { it.name }
        assertEquals("7707", users["Vijay Antony07"]?.pin)
        assertEquals("7777", users["Vishwa Muthulingam"]?.pin)
        assertEquals("1111", users["Vijay"]?.pin)
    }

    @Test
    fun saltedPinHashUsesRandomSaltAndVerifiesCorrectly() {
        val hashA = DeviceSecurityManager.hashPinSalted("8426")
        val hashB = DeviceSecurityManager.hashPinSalted("8426")

        assertTrue(DeviceSecurityManager.isSaltedPinHash(hashA))
        assertTrue(DeviceSecurityManager.isSaltedPinHash(hashB))
        assertNotEquals("Each salted PIN hash must use a fresh random salt", hashA, hashB)
        assertFalse(hashA.contains("8426"))

        val valid = DeviceSecurityManager.verifyPinAgainstStored("8426", hashA)
        assertTrue(valid.matched)
        assertFalse("Already salted v2 hash does not require migration", valid.needsMigration)

        val wrong = DeviceSecurityManager.verifyPinAgainstStored("9999", hashA)
        assertFalse(wrong.matched)
        assertFalse(wrong.needsMigration)
    }

    @Test
    fun legacyPlaintextAndStaticHashPinsMatchAndFlagMigration() {
        val legacyPlain = DeviceSecurityManager.verifyPinAgainstStored("4567", "4567")
        assertTrue(legacyPlain.matched)
        assertTrue("Legacy plaintext PIN must be flagged for salted migration", legacyPlain.needsMigration)

        val legacyStaticHash = DeviceSecurityManager.hashPin("4567")
        val legacyHashRes = DeviceSecurityManager.verifyPinAgainstStored("4567", legacyStaticHash)
        assertTrue(legacyHashRes.matched)
        assertTrue("Legacy static SHA-256 PIN must be flagged for salted migration", legacyHashRes.needsMigration)

        val emptyStored = DeviceSecurityManager.verifyPinAgainstStored("4567", "")
        assertFalse("Blank/unset PIN must never authenticate", emptyStored.matched)
    }

    @Test
    fun webhookClientHandlesUnsetGracefullyWithoutCrashing() = runBlocking {
        var transportCalled = false
        val fakeTransport = object : WebhookTransport {
            override suspend fun postJson(url: String, jsonBody: String): WebhookPostResult {
                transportCalled = true
                return WebhookPostResult(statusCode = 200, responseBody = """{"ok":true}""")
            }
        }
        val client = AppsScriptWebhookClient(
            transport = fakeTransport,
            defaultTokenProvider = { "UNSET" }
        )

        val unsetResult = client.postPayload(
            webhookUrl = "UNSET",
            payload = AppsScriptWebhookPayload(action = "NEW_BILL", branchId = "VJ-HQ")
        )
        assertTrue(unsetResult.isSuccess)
        assertTrue(unsetResult.getOrThrow().skipped)
        assertFalse("Transport must not be called when webhook URL is UNSET", transportCalled)
    }

    @Test
    fun webhookClientAttachesTokenOnlyWhenConfiguredAndRejectsHtmlResponse() = runBlocking {
        val capturedBodies = mutableListOf<String>()
        var nextBody = """{"ok":true}"""

        val fakeTransport = object : WebhookTransport {
            override suspend fun postJson(url: String, jsonBody: String): WebhookPostResult {
                capturedBodies += jsonBody
                return WebhookPostResult(statusCode = 200, responseBody = nextBody)
            }
        }

        // 1. Token = UNSET -> omitted from JSON payload
        val noTokenClient = AppsScriptWebhookClient(
            transport = fakeTransport,
            defaultTokenProvider = { "UNSET" }
        )
        val resNoToken = noTokenClient.postPayload(
            webhookUrl = "https://script.google.com/macros/s/test-deploy/exec",
            payload = AppsScriptWebhookPayload(action = "NEW_BILL", branchId = "VJ-HQ")
        )
        assertTrue(resNoToken.isSuccess)
        val jsonWithoutToken = JSONObject(capturedBodies.last())
        assertFalse("Token must be omitted when UNSET", jsonWithoutToken.has("token"))

        // 2. Token configured -> included in JSON payload
        val tokenClient = AppsScriptWebhookClient(
            transport = fakeTransport,
            defaultTokenProvider = { "secret-demo-token" }
        )
        val resWithToken = tokenClient.postPayload(
            webhookUrl = "https://script.google.com/macros/s/test-deploy/exec",
            payload = AppsScriptWebhookPayload(action = "NEW_BILL", branchId = "VJ-HQ")
        )
        assertTrue(resWithToken.isSuccess)
        val jsonWithToken = JSONObject(capturedBodies.last())
        assertEquals("secret-demo-token", jsonWithToken.getString("token"))

        // 3. Apps Script returns HTML login page -> fails cleanly with AppsScriptHtmlResponseException
        nextBody = "<!DOCTYPE html><html><head><title>Sign in - Google Accounts</title></head></html>"
        val htmlRes = tokenClient.postPayload(
            webhookUrl = "https://script.google.com/macros/s/test-deploy/exec",
            payload = AppsScriptWebhookPayload(action = "NEW_BILL", branchId = "VJ-HQ")
        )
        assertTrue(htmlRes.isFailure)
        assertTrue(htmlRes.exceptionOrNull() is AppsScriptHtmlResponseException)
    }

    @Test
    fun syncDiagnosticBannersDistinguishPlaceholderSignInPermissionDeniedAndHtml() {
        val placeholderBanners = buildSyncDiagnosticBanners(
            isPlaceholderConfig = true,
            isFirebaseSignedIn = false,
            lastFirestoreError = null,
            lastWebhookError = null
        )
        assertEquals(1, placeholderBanners.size)
        assertEquals(SyncDiagnosticKind.PLACEHOLDER_GOOGLE_SERVICES, placeholderBanners.first().kind)
        assertTrue(placeholderBanners.first().title.contains("Placeholder google-services", ignoreCase = true))
        assertTrue(placeholderBanners.first().detail.contains(PLACEHOLDER_FIREBASE_PROJECT_ID))

        val signedOutAndErrors = buildSyncDiagnosticBanners(
            isPlaceholderConfig = false,
            isFirebaseSignedIn = false,
            lastFirestoreError = "PERMISSION_DENIED: Missing or insufficient permissions",
            lastWebhookError = AppsScriptHtmlResponseException.HTML_RESPONSE_ERROR_MESSAGE
        )
        val kinds = signedOutAndErrors.map { it.kind }.toSet()
        assertTrue(SyncDiagnosticKind.GOOGLE_SIGN_IN_REQUIRED in kinds)
        assertTrue(SyncDiagnosticKind.FIRESTORE_PERMISSION_DENIED in kinds)
        assertTrue(SyncDiagnosticKind.APPS_SCRIPT_HTML_RESPONSE in kinds)
    }

    @Test
    fun googleSignInErrorClassifierReturnsClearUserMessages() {
        val networkMsg = GoogleSignInHelper.classifySignInError(UnknownHostException("offline"))
        assertTrue(networkMsg.contains("network", ignoreCase = true))

        val blockedMsg = GoogleSignInHelper.classifySignInError(IllegalStateException("12500: test user access_denied"))
        assertTrue(blockedMsg.contains("test user", ignoreCase = true))

        val cancelledMsg = GoogleSignInHelper.classifySignInError(IllegalStateException("User cancelled sign-in"))
        assertTrue(cancelledMsg.contains("cancelled", ignoreCase = true))
    }
}
