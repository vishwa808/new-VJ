package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.UserEntity
import com.example.data.model.UserRole
import com.example.ui.theme.ArokyaGreenAccent
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonErrorBg
import com.example.ui.theme.ForestGreen
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.LightCrimsonError
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SecondaryMuted
import com.example.ui.theme.SoftSage
import com.example.ui.theme.TabularAmountStyle
import com.example.ui.theme.WarmOffWhite
import com.example.util.ReportGeneratorEngine
import com.example.util.ReportGeneratorEngine.ReportFormat
import com.example.util.ReportGeneratorEngine.ReportPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Material 3 Export Dialog for downloading and sharing reports in PDF or Excel format.
 * Features role-based scope badges, format selector cards, and native Android Share Sheet invocation.
 */
@Composable
fun ReportExportDialog(
    payload: ReportPayload,
    currentUser: UserEntity,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFormat by remember { mutableStateOf(ReportFormat.PDF) }
    var isGenerating by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val isAdmin = currentUser.role == UserRole.ADMIN

    Dialog(
        onDismissRequest = { if (!isGenerating) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .padding(vertical = 16.dp)
                .testTag("report_export_dialog"),
            shape = RoundedCornerShape(20.dp),
            color = CardSurface,
            border = BorderStroke(1.dp, HairlineBorder),
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "VJ AGENCY",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = ArokyaGreenAccent,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            // Scope Badge
                            AppleStatusPill(
                                text = if (isAdmin) "ADMIN • ALL RECORDS" else "STAFF • ROUTE SCOPE",
                                containerColor = SoftSage,
                                contentColor = ArokyaGreenAccent
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = payload.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryInk
                        )
                        Text(
                            text = "${payload.rows.size} records  •  ${payload.dateStr}",
                            fontSize = 12.sp,
                            color = SecondaryMuted
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        enabled = !isGenerating,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_export_dialog_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close",
                            tint = SecondaryMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Format Selection Label
                Text(
                    text = "SELECT EXPORT FORMAT",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = ArokyaGreenAccent,
                    letterSpacing = 0.5.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                // Format Cards (PDF vs Excel)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // PDF Option Card
                    FormatCard(
                        title = "PDF Document",
                        fileExt = ".pdf",
                        description = "Formatted vector report with header, summary KPIs & tables.",
                        icon = Icons.Outlined.Description,
                        accentColor = CrimsonError,
                        accentContainer = CrimsonErrorBg,
                        isSelected = selectedFormat == ReportFormat.PDF,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("select_pdf_format_btn"),
                        onClick = { selectedFormat = ReportFormat.PDF }
                    )

                    // Excel Option Card
                    FormatCard(
                        title = "Excel Sheet",
                        fileExt = ".csv",
                        description = "Spreadsheet with UTF-8 BOM, formulas & column alignments.",
                        icon = Icons.Outlined.TableChart,
                        accentColor = ArokyaGreenAccent,
                        accentContainer = SoftSage,
                        isSelected = selectedFormat == ReportFormat.EXCEL,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("select_excel_format_btn"),
                        onClick = { selectedFormat = ReportFormat.EXCEL }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Summary Metrics Preview (if available)
                if (payload.summaryKpis.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = WarmOffWhite,
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Report Highlights",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SecondaryMuted
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                payload.summaryKpis.take(3).forEach { kpi ->
                                    Column {
                                        Text(
                                            text = kpi.label,
                                            fontSize = 10.sp,
                                            color = SecondaryMuted
                                        )
                                        Text(
                                            text = kpi.value,
                                            style = TabularAmountStyle.copy(
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PrimaryInk
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // WhatsApp Business notice
                Text(
                    text = "Exported files include official VJ AGENCY branding and support contact: ${ReportGeneratorEngine.BUSINESS_PHONE}",
                    fontSize = 10.5.sp,
                    color = SecondaryMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isGenerating,
                        border = BorderStroke(1.dp, HairlineBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PrimaryInk),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("cancel_export_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            isGenerating = true
                            statusMessage = "Generating ${selectedFormat.name} report..."
                            scope.launch {
                                try {
                                    val generatedFile = withContext(Dispatchers.IO) {
                                        if (selectedFormat == ReportFormat.PDF) {
                                            ReportGeneratorEngine.generatePdf(context, payload)
                                        } else {
                                            ReportGeneratorEngine.generateExcel(context, payload)
                                        }
                                    }

                                    isGenerating = false
                                    Toast.makeText(
                                        context,
                                        "VJ AGENCY ${selectedFormat.name} report ready!",
                                        Toast.LENGTH_SHORT
                                    ).show()

                                    // Launch Android Share Sheet
                                    val shareIntent = ReportGeneratorEngine.createShareIntent(
                                        context = context,
                                        file = generatedFile,
                                        format = selectedFormat,
                                        payload = payload
                                    )
                                    context.startActivity(shareIntent)

                                    onDismiss()
                                } catch (e: Exception) {
                                    isGenerating = false
                                    statusMessage = "Export failed: ${e.message}"
                                    Toast.makeText(
                                        context,
                                        "Export error: ${e.message}",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        },
                        enabled = !isGenerating && payload.rows.isNotEmpty(),
                        modifier = Modifier
                            .weight(1.5f)
                            .heightIn(min = 48.dp)
                            .testTag("confirm_export_share_btn"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedFormat == ReportFormat.PDF) LightCrimsonError else ForestGreen,
                            contentColor = PureWhite
                        )
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = PureWhite
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Generating...", color = PureWhite)
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Share,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = PureWhite
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Export & Share ${selectedFormat.name}",
                                fontWeight = FontWeight.SemiBold,
                                color = PureWhite
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatCard(
    title: String,
    fileExt: String,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accentColor: Color,
    accentContainer: Color,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) accentContainer.copy(alpha = 0.6f) else WarmOffWhite
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) accentColor else HairlineBorder
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppleIconBadge(
                    icon = icon,
                    containerColor = accentContainer,
                    iconTint = accentColor,
                    badgeSize = 36.dp,
                    iconSize = 20.dp
                )

                if (isSelected) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Selected",
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = PrimaryInk
                )
                Spacer(modifier = Modifier.width(4.dp))
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = accentContainer
                ) {
                    Text(
                        text = fileExt,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                color = SecondaryMuted
            )
        }
    }
}
