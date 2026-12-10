package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.data.update.OtaReleaseInfo
import com.example.data.update.OtaUpdateUiState
import com.example.ui.theme.AlertAmber
import com.example.ui.theme.AlertAmberBg
import com.example.ui.theme.ArokyaGreenAccent
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.WarmOffWhite
import java.io.File
import java.util.Locale

@Composable
fun OtaUpdateDialog(
    uiState: OtaUpdateUiState,
    installedVersionCode: Int = BuildConfig.VERSION_CODE,
    installedVersionName: String = BuildConfig.VERSION_NAME,
    onUpdateNow: (OtaReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallDownloadedApk: (OtaReleaseInfo, File) -> Unit,
    onOpenInstallSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val releaseInfo = when (uiState) {
        OtaUpdateUiState.Hidden -> return
        is OtaUpdateUiState.Available -> uiState.info
        is OtaUpdateUiState.Downloading -> uiState.info
        is OtaUpdateUiState.PermissionRequired -> uiState.info
        is OtaUpdateUiState.ReadyToInstall -> uiState.info
        is OtaUpdateUiState.Failed -> uiState.info
    }

    val isMandatory = releaseInfo.isMandatory

    Dialog(
        onDismissRequest = {
            if (!isMandatory && uiState !is OtaUpdateUiState.Downloading) {
                onDismiss()
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !isMandatory && uiState !is OtaUpdateUiState.Downloading,
            dismissOnClickOutside = !isMandatory && uiState !is OtaUpdateUiState.Downloading,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            color = CardSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, HairlineBorder),
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 390.dp)
                .testTag("ota_update_dialog")
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp)
            ) {
                val (badgeBg, badgeTint, badgeIcon) = when (uiState) {
                    is OtaUpdateUiState.PermissionRequired -> Triple(AlertAmberBg, AlertAmber, Icons.Outlined.Security)
                    is OtaUpdateUiState.ReadyToInstall -> Triple(SoftSage, ArokyaGreenAccent, Icons.Outlined.CheckCircle)
                    is OtaUpdateUiState.Failed -> Triple(CrimsonErrorBg, CrimsonError, Icons.Outlined.SystemUpdate)
                    else -> Triple(SoftSage, ArokyaGreenAccent, Icons.Outlined.SystemUpdate)
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(badgeBg)
                ) {
                    Icon(
                        imageVector = badgeIcon,
                        contentDescription = "New Version Available",
                        tint = badgeTint,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "New Version Available",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("ota_dialog_title")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    color = SoftSage,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "v$installedVersionName ($installedVersionCode)  →  ${releaseInfo.displayVersionLabel} (${releaseInfo.latestVersionCode})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ArokyaGreenAccent,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Surface(
                    color = WarmOffWhite,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = "WHAT'S NEW",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = SecondaryMuted
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = releaseInfo.releaseNotes,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = PrimaryInk,
                            modifier = Modifier.testTag("ota_release_notes_text")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                when (uiState) {
                    is OtaUpdateUiState.Available -> {
                        Button(
                            onClick = { onUpdateNow(uiState.info) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreen,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("ota_update_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Update Now",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (!isMandatory) {
                            Spacer(modifier = Modifier.height(4.dp))
                            TextButton(
                                onClick = onDismiss,
                                colors = ButtonDefaults.textButtonColors(contentColor = SecondaryMuted),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("ota_update_later_button")
                            ) {
                                Text(
                                    text = "Later",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    is OtaUpdateUiState.Downloading -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (uiState.totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { (uiState.progressPercent / 100f).coerceIn(0f, 1f) },
                                    color = ArokyaGreenAccent,
                                    trackColor = SoftSage,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = ArokyaGreenAccent,
                                    trackColor = SoftSage,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (uiState.totalBytes > 0L) {
                                        "Downloading update… ${uiState.progressPercent}%"
                                    } else {
                                        "Preparing APK download..."
                                    },
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ArokyaGreenAccent
                                )
                                if (uiState.totalBytes > 0L) {
                                    Text(
                                        text = "${formatMegabytes(uiState.downloadedBytes)} / ${formatMegabytes(uiState.totalBytes)}",
                                        fontSize = 11.5.sp,
                                        color = SecondaryMuted
                                    )
                                }
                            }

                            if (!isMandatory) {
                                TextButton(
                                    onClick = onCancelDownload,
                                    colors = ButtonDefaults.textButtonColors(contentColor = SecondaryMuted),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("ota_cancel_download_button")
                                ) {
                                    Text("Cancel", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }

                    is OtaUpdateUiState.PermissionRequired -> {
                        Surface(
                            color = AlertAmberBg,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Allow installs from VJ Agency in Android Settings to complete the update.",
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Medium,
                                color = AlertAmber,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onOpenInstallSettings,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreen,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("ota_open_install_settings_button")
                        ) {
                            Text("Open Install Settings", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { onInstallDownloadedApk(uiState.info, uiState.apkFile) },
                            border = BorderStroke(1.dp, HairlineBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ota_install_update_button")
                        ) {
                            Text(
                                text = "Install Update",
                                color = PrimaryInk,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    is OtaUpdateUiState.ReadyToInstall -> {
                        Button(
                            onClick = { onInstallDownloadedApk(uiState.info, uiState.apkFile) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreen,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("ota_install_update_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.InstallMobile,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Install Update",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (!isMandatory) {
                            Spacer(modifier = Modifier.height(4.dp))
                            TextButton(
                                onClick = onDismiss,
                                colors = ButtonDefaults.textButtonColors(contentColor = SecondaryMuted),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("ota_update_later_button")
                            ) {
                                Text("Later", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    is OtaUpdateUiState.Failed -> {
                        Surface(
                            color = CrimsonErrorBg,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = uiState.message,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.Medium,
                                color = CrimsonError,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { onUpdateNow(uiState.info) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ForestGreen,
                                contentColor = PureWhite
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("ota_retry_update_button")
                        ) {
                            Text("Retry Update", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (!isMandatory) {
                            Spacer(modifier = Modifier.height(4.dp))
                            TextButton(
                                onClick = onDismiss,
                                colors = ButtonDefaults.textButtonColors(contentColor = SecondaryMuted),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("ota_update_later_button")
                            ) {
                                Text("Later", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    OtaUpdateUiState.Hidden -> Unit
                }
            }
        }
    }
}

private fun formatMegabytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}
