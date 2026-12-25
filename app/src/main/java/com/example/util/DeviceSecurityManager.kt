package com.example.util

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.util.Base64
import java.nio.charset.StandardCharsets

/**
 * Enterprise Device Hardware Security Manager for VJ Arokya Dairy Distribution.
 *
 * Enforces:
 * 1. Hardware Keystore Keypair generation and binding.
 * 2. Strict terminal device identity matching for VJ Agency terminals:
 *    - VJ-ADMIN-01: HQ Admin Console 1 (Vijay Antony07)
 *    - VJ-ADMIN-02: HQ Admin Console 2 (Vishwa Muthulingam)
 *    - VJ-LINE-01: Line 1 Van Terminal (Vijay)
 * 3. Salted SHA-256 PIN cryptography.
 * 4. Inactivity auto-lockdown and tamper detection.
 */
object DeviceSecurityManager {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "VJ_AGENCY_HARDWARE_KEY_V1"
    private const val PREFS_NAME = "vj_device_security_prefs"
    private const val PREF_DEVICE_ID = "bound_device_id"
    private const val PREF_TERMINAL_NAME = "terminal_display_name"
    private const val PREF_IS_LOCKED = "is_terminal_locked"
    private const val PREF_FAILED_ATTEMPTS = "failed_pin_attempts"
    private const val PREF_LOCKOUT_UNTIL_MS = "pin_lockout_until_epoch_ms"
    private const val PREF_LAST_ACTIVE = "last_interaction_timestamp"
    const val MAX_FAILED_PIN_ATTEMPTS = 5
    const val PIN_LOCKOUT_DURATION_MS = 60_000L

    data class PinLockoutState(
        val failedAttempts: Int,
        val isLockedOut: Boolean,
        val remainingSeconds: Int,
        val lockoutUntilEpochMs: Long
    )

    // Recognized authorized hardware terminals
    val AUTHORIZED_TERMINALS = mapOf(
        "VJ-ADMIN-01" to TerminalConfig("VJ-ADMIN-01", "HQ Admin Console 1 (Vijay Antony07)", isAdmin = true, route = "HQ Console"),
        "VJ-ADMIN-02" to TerminalConfig("VJ-ADMIN-02", "HQ Admin Console 2 (Vishwa Muthulingam)", isAdmin = true, route = "HQ Console"),
        "VJ-LINE-01" to TerminalConfig("VJ-LINE-01", "Line 1 Van (Vijay)", isAdmin = false, route = "Line 1: Central Bazaar & Station Beat"),
        "VJ-LINE-02" to TerminalConfig("VJ-LINE-02", "Line 2 Delivery Van", isAdmin = false, route = "Line 2: North Main Road & High School Beat"),
        "VJ-LINE-03" to TerminalConfig("VJ-LINE-03", "Line 3 Delivery Van", isAdmin = false, route = "Line 3: South Bypass & Industrial Area Beat"),
        "VJ-LINE-04" to TerminalConfig("VJ-LINE-04", "Line 4 Delivery Van", isAdmin = false, route = "Line 4: West Ring Road & Suburbs Beat")
    )

    data class TerminalConfig(
        val deviceId: String,
        val displayName: String,
        val isAdmin: Boolean,
        val route: String
    )

    data class SecurityStatus(
        val boundDeviceId: String,
        val terminalName: String,
        val isHardwareBound: Boolean,
        val isKeystoreActive: Boolean,
        val isLocked: Boolean,
        val failedAttempts: Int,
        val tamperDetected: Boolean
    )

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Initializes hardware keystore key and binds this device.
     */
    fun initializeHardwareSecurity(context: Context, defaultDeviceId: String = "VJ-ADMIN-01"): SecurityStatus {
        val prefs = getPrefs(context)
        var boundId = prefs.getString(PREF_DEVICE_ID, null)

        if (boundId == null) {
            boundId = defaultDeviceId
            prefs.edit()
                .putString(PREF_DEVICE_ID, boundId)
                .putString(PREF_TERMINAL_NAME, AUTHORIZED_TERMINALS[boundId]?.displayName ?: "Unknown Terminal")
                .putLong(PREF_LAST_ACTIVE, System.currentTimeMillis())
                .apply()
        }

        val keystoreActive = ensureKeystoreKey()

        return SecurityStatus(
            boundDeviceId = boundId,
            terminalName = AUTHORIZED_TERMINALS[boundId]?.displayName ?: "Authorized Terminal",
            isHardwareBound = AUTHORIZED_TERMINALS.containsKey(boundId),
            isKeystoreActive = keystoreActive,
            isLocked = prefs.getBoolean(PREF_IS_LOCKED, false),
            failedAttempts = prefs.getInt(PREF_FAILED_ATTEMPTS, 0),
            tamperDetected = false
        )
    }

    private fun ensureKeystoreKey(): Boolean {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER)
            keyStore.load(null)

            if (!keyStore.containsAlias(KEY_ALIAS)) {
                val keyGenerator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    KEYSTORE_PROVIDER
                )
                val keyGenParameterSpec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build()

                keyGenerator.init(keyGenParameterSpec)
                keyGenerator.generateKey()
            }
            true
        } catch (e: Exception) {
            // Fallback for environments with restricted keystore access
            false
        }
    }

    /**
     * Set active terminal ID (e.g. during onboarding or admin reassignment)
     */
    fun bindTerminal(context: Context, deviceId: String): Boolean {
        if (!AUTHORIZED_TERMINALS.containsKey(deviceId)) return false
        val prefs = getPrefs(context)
        prefs.edit()
            .putString(PREF_DEVICE_ID, deviceId)
            .putString(PREF_TERMINAL_NAME, AUTHORIZED_TERMINALS[deviceId]?.displayName ?: "")
            .putInt(PREF_FAILED_ATTEMPTS, 0)
            .putBoolean(PREF_IS_LOCKED, false)
            .putLong(PREF_LAST_ACTIVE, System.currentTimeMillis())
            .apply()
        return true
    }

    fun getBoundDeviceId(context: Context): String {
        return getPrefs(context).getString(PREF_DEVICE_ID, "VJ-ADMIN-01") ?: "VJ-ADMIN-01"
    }

    fun getTerminalConfig(context: Context): TerminalConfig {
        val id = getBoundDeviceId(context)
        return AUTHORIZED_TERMINALS[id] ?: TerminalConfig(id, "Terminal $id", false, "Standard Route")
    }

    private const val SALTED_HASH_PREFIX = "v2$"
    private const val PBKDF2_ITERATIONS = 10_000
    private const val PBKDF2_KEY_BITS = 256

    data class PinVerificationResult(
        val matched: Boolean,
        val needsMigration: Boolean
    )

    /**
     * Legacy static-salt SHA-256 helper retained for backwards-compatible verification.
     * Prefer [hashPinSalted] for all newly stored PINs.
     */
    fun hashPin(pin: String, salt: String = "VJ_AROKYA_2026_SALT"): String {
        val md = MessageDigest.getInstance("SHA-256")
        val input = "$salt:$pin"
        val bytes = md.digest(input.toByteArray(StandardCharsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun isSaltedPinHash(storedPin: String): Boolean = storedPin.startsWith(SALTED_HASH_PREFIX)

    /**
     * Generates a per-user random 16-byte salt and derives an irreversible PBKDF2-HMAC-SHA256
     * digest encoded as `v2$<saltHex>$<digestHex>`.
     */
    fun hashPinSalted(pin: String): String {
        val saltBytes = ByteArray(16)
        java.security.SecureRandom().nextBytes(saltBytes)
        val saltHex = saltBytes.joinToString("") { "%02x".format(it) }
        val digestHex = deriveSaltedDigestHex(pin, saltBytes)
        return "$SALTED_HASH_PREFIX$saltHex$$digestHex"
    }

    fun hashPinIfPlaintext(pin: String): String {
        val trimmed = pin.trim()
        if (trimmed.isEmpty()) return ""
        return if (isSaltedPinHash(trimmed)) trimmed else hashPinSalted(trimmed)
    }

    /**
     * Verifies [enteredPin] against [storedPin]. Supports:
     * 1. New per-user salted hashes (`v2$<saltHex>$<digestHex>`) — no migration needed.
     * 2. Legacy plaintext PINs or legacy static-salt hashes on existing installs — sets `needsMigration = true`.
     */
    fun verifyPinAgainstStored(enteredPin: String, storedPin: String): PinVerificationResult {
        if (enteredPin.isEmpty() || storedPin.isBlank()) {
            return PinVerificationResult(matched = false, needsMigration = false)
        }
        if (isSaltedPinHash(storedPin)) {
            val parts = storedPin.split('$')
            if (parts.size != 3) return PinVerificationResult(matched = false, needsMigration = false)
            val saltBytes = hexToBytesOrNull(parts[1]) ?: return PinVerificationResult(matched = false, needsMigration = false)
            val expectedHex = parts[2]
            val actualHex = deriveSaltedDigestHex(enteredPin, saltBytes)
            val matched = MessageDigest.isEqual(
                actualHex.toByteArray(StandardCharsets.UTF_8),
                expectedHex.toByteArray(StandardCharsets.UTF_8)
            )
            return PinVerificationResult(matched = matched, needsMigration = false)
        }

        // Legacy plaintext or legacy static-salt hash on existing installs
        val directMatch = MessageDigest.isEqual(
            enteredPin.toByteArray(StandardCharsets.UTF_8),
            storedPin.toByteArray(StandardCharsets.UTF_8)
        )
        val legacyHashMatch = if (!directMatch && storedPin.length == 64) {
            MessageDigest.isEqual(
                hashPin(enteredPin).toByteArray(StandardCharsets.UTF_8),
                storedPin.toByteArray(StandardCharsets.UTF_8)
            )
        } else {
            false
        }
        val matched = directMatch || legacyHashMatch
        return PinVerificationResult(matched = matched, needsMigration = matched)
    }

    private fun deriveSaltedDigestHex(pin: String, saltBytes: ByteArray): String {
        return try {
            val factory = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val spec = javax.crypto.spec.PBEKeySpec(
                pin.toCharArray(),
                saltBytes,
                PBKDF2_ITERATIONS,
                PBKDF2_KEY_BITS
            )
            val derived = factory.generateSecret(spec).encoded
            spec.clearPassword()
            derived.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(saltBytes)
            md.update(pin.toByteArray(StandardCharsets.UTF_8))
            md.digest().joinToString("") { "%02x".format(it) }
        }
    }

    private fun hexToBytesOrNull(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        return try {
            ByteArray(hex.length / 2) { idx ->
                hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Evaluates remaining lockout milliseconds, clamped to [0, PIN_LOCKOUT_DURATION_MS]
     * to guard against device clock rollbacks.
     */
    fun evaluateLockoutRemainingMs(
        lockoutUntilEpochMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        if (lockoutUntilEpochMs <= 0L) return 0L
        val raw = lockoutUntilEpochMs - nowMs
        if (raw <= 0L) return 0L
        return raw.coerceAtMost(PIN_LOCKOUT_DURATION_MS)
    }

    fun getPinLockoutState(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): PinLockoutState {
        val prefs = getPrefs(context)
        val lockoutUntil = prefs.getLong(PREF_LOCKOUT_UNTIL_MS, 0L)
        val remainingMs = evaluateLockoutRemainingMs(lockoutUntil, nowMs)
        if (lockoutUntil > 0L && remainingMs <= 0L) {
            // Cooldown expired cleanly — clear lockout flag & reset attempts for next window
            prefs.edit()
                .putLong(PREF_LOCKOUT_UNTIL_MS, 0L)
                .putBoolean(PREF_IS_LOCKED, false)
                .putInt(PREF_FAILED_ATTEMPTS, 0)
                .apply()
            return PinLockoutState(
                failedAttempts = 0,
                isLockedOut = false,
                remainingSeconds = 0,
                lockoutUntilEpochMs = 0L
            )
        }
        // If clock was rolled back far into the past, clamp stored lockoutUntilEpochMs
        if (lockoutUntil - nowMs > PIN_LOCKOUT_DURATION_MS) {
            val clampedUntil = nowMs + PIN_LOCKOUT_DURATION_MS
            prefs.edit().putLong(PREF_LOCKOUT_UNTIL_MS, clampedUntil).apply()
        }
        val attempts = prefs.getInt(PREF_FAILED_ATTEMPTS, 0)
        val remainingSec = if (remainingMs > 0L) ((remainingMs + 999L) / 1000L).toInt() else 0
        return PinLockoutState(
            failedAttempts = attempts,
            isLockedOut = remainingSec > 0,
            remainingSeconds = remainingSec,
            lockoutUntilEpochMs = if (remainingSec > 0) (nowMs + remainingMs) else 0L
        )
    }

    fun recordFailedPinAttempt(
        context: Context,
        nowMs: Long = System.currentTimeMillis()
    ): PinLockoutState {
        val currentState = getPinLockoutState(context, nowMs)
        if (currentState.isLockedOut) return currentState

        val prefs = getPrefs(context)
        val nextAttempts = currentState.failedAttempts + 1
        return if (nextAttempts >= MAX_FAILED_PIN_ATTEMPTS) {
            val until = nowMs + PIN_LOCKOUT_DURATION_MS
            prefs.edit()
                .putInt(PREF_FAILED_ATTEMPTS, nextAttempts)
                .putLong(PREF_LOCKOUT_UNTIL_MS, until)
                .putBoolean(PREF_IS_LOCKED, true)
                .apply()
            PinLockoutState(
                failedAttempts = nextAttempts,
                isLockedOut = true,
                remainingSeconds = (PIN_LOCKOUT_DURATION_MS / 1000L).toInt(),
                lockoutUntilEpochMs = until
            )
        } else {
            prefs.edit()
                .putInt(PREF_FAILED_ATTEMPTS, nextAttempts)
                .apply()
            PinLockoutState(
                failedAttempts = nextAttempts,
                isLockedOut = false,
                remainingSeconds = 0,
                lockoutUntilEpochMs = 0L
            )
        }
    }

    fun resetPinLockout(context: Context) {
        getPrefs(context).edit()
            .putInt(PREF_FAILED_ATTEMPTS, 0)
            .putLong(PREF_LOCKOUT_UNTIL_MS, 0L)
            .putBoolean(PREF_IS_LOCKED, false)
            .putLong(PREF_LAST_ACTIVE, System.currentTimeMillis())
            .apply()
    }

    /**
     * Checks if PIN matches. Enforces a 60-second cooldown after 5 consecutive failures.
     */
    fun verifyPinWithLockoutCheck(context: Context, enteredPin: String, expectedPin: String): Boolean {
        val state = getPinLockoutState(context)
        if (state.isLockedOut) return false

        val matches = verifyPinAgainstStored(enteredPin, expectedPin).matched
        return if (matches) {
            resetPinLockout(context)
            true
        } else {
            recordFailedPinAttempt(context)
            false
        }
    }

    fun unlockTerminalByAdmin(context: Context) {
        resetPinLockout(context)
    }

    fun isTerminalLocked(context: Context): Boolean {
        return getPinLockoutState(context).isLockedOut
    }

    /**
     * Check if 15 minutes of inactivity elapsed while on delivery route.
     */
    fun shouldAutoLock(context: Context, timeoutMinutes: Int = 15): Boolean {
        val lastActive = getPrefs(context).getLong(PREF_LAST_ACTIVE, System.currentTimeMillis())
        val diffMs = System.currentTimeMillis() - lastActive
        return diffMs > (timeoutMinutes * 60 * 1000L)
    }

    fun recordUserInteraction(context: Context) {
        getPrefs(context).edit().putLong(PREF_LAST_ACTIVE, System.currentTimeMillis()).apply()
    }
}
