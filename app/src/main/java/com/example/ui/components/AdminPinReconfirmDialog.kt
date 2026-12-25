package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AgencyInputDefaults
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.util.DeviceSecurityManager
import kotlinx.coroutines.delay

/**
 * Pure evaluator for Admin PIN re-confirmation with persistent 5-attempt / 60-second cooldown.
 */
object AdminPinReconfirmEvaluator {
    fun evaluateAttempt(
        enteredPin: String,
        storedPin: String,
        lockoutState: DeviceSecurityManager.PinLockoutState
    ): Pair<Boolean, String?> {
        if (lockoutState.isLockedOut && lockoutState.remainingSeconds > 0) {
            return false to "Too many failed attempts. Wait ${lockoutState.remainingSeconds}s before trying again."
        }
        if (enteredPin.isBlank()) {
            return false to "Enter your Admin PIN to confirm."
        }
        val matched = DeviceSecurityManager.verifyPinAgainstStored(enteredPin, storedPin).matched
        return if (matched) {
            true to null
        } else {
            false to "Incorrect Admin PIN."
        }
    }
}

@Composable
fun AdminPinReconfirmDialog(
    title: String,
    message: String,
    confirmLabel: String = "Confirm",
    storedAdminPin: String,
    onDismiss: () -> Unit,
    onConfirmed: () -> Unit
) {
    val context = LocalContext.current
    var pinInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var lockoutRemainingSec by remember {
        mutableIntStateOf(DeviceSecurityManager.getPinLockoutState(context).remainingSeconds)
    }

    LaunchedEffect(lockoutRemainingSec) {
        if (lockoutRemainingSec > 0) {
            delay(1_000L)
            lockoutRemainingSec = DeviceSecurityManager.getPinLockoutState(context).remainingSeconds
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            pinInput = ""
            errorText = null
        }
    }

    val isLockedOut = lockoutRemainingSec > 0

    AlertDialog(
        onDismissRequest = {
            pinInput = ""
            errorText = null
            onDismiss()
        },
        icon = {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = ForestGreen
            )
        },
        title = {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = message,
                    fontSize = 13.sp,
                    color = SecondaryMuted
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        pinInput = it
                        errorText = null
                    },
                    label = { Text("Admin PIN / Password") },
                    singleLine = true,
                    enabled = !isLockedOut,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    colors = AgencyInputDefaults.inputColors(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_pin_reconfirm_input")
                )
                if (isLockedOut) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Too many wrong attempts. Try again in ${lockoutRemainingSec}s.",
                        color = CrimsonError,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("admin_pin_reconfirm_lockout")
                    )
                } else if (!errorText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorText.orEmpty(),
                        color = CrimsonError,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val stateBefore = DeviceSecurityManager.getPinLockoutState(context)
                    val (ok, msg) = AdminPinReconfirmEvaluator.evaluateAttempt(
                        enteredPin = pinInput,
                        storedPin = storedAdminPin,
                        lockoutState = stateBefore
                    )
                    if (ok) {
                        DeviceSecurityManager.resetPinLockout(context)
                        pinInput = ""
                        errorText = null
                        onConfirmed()
                    } else {
                        if (!stateBefore.isLockedOut && pinInput.isNotBlank()) {
                            val updated = DeviceSecurityManager.recordFailedPinAttempt(context)
                            lockoutRemainingSec = updated.remainingSeconds
                            val remainingTries = (DeviceSecurityManager.MAX_FAILED_PIN_ATTEMPTS - updated.failedAttempts).coerceAtLeast(0)
                            errorText = if (updated.isLockedOut) {
                                "Locked for ${updated.remainingSeconds}s after ${DeviceSecurityManager.MAX_FAILED_PIN_ATTEMPTS} failed attempts."
                            } else {
                                "Incorrect Admin PIN ($remainingTries attempts left)."
                            }
                        } else {
                            lockoutRemainingSec = stateBefore.remainingSeconds
                            errorText = msg
                        }
                        pinInput = ""
                    }
                },
                enabled = !isLockedOut && pinInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ForestGreen, contentColor = PureWhite),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("admin_pin_reconfirm_btn")
            ) {
                Text(if (isLockedOut) "Wait ${lockoutRemainingSec}s" else confirmLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    pinInput = ""
                    errorText = null
                    onDismiss()
                }
            ) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}
