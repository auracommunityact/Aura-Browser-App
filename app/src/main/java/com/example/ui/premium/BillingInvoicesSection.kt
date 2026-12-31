package com.example.ui.premium

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.premium.InvoiceSummary
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Customer Billing History / My Invoices section rendered inside Account Profile.
 * Downloads original PDFs directly from the authenticated payments backend without
 * regenerating duplicate invoices or exposing public PDF URLs.
 */
@Composable
fun BillingInvoicesSection(
    invoices: List<InvoiceSummary>,
    isLoading: Boolean,
    downloadingInvoiceId: String?,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onDownloadPdf: (InvoiceSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("billing_invoices_section")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ReceiptLong,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Billing History & Invoices",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = "Official VEYRA receipts & payment PDFs",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.testTag("billing_invoices_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh invoices",
                        tint = colorScheme.primary
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = VeyraErrorRed.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, VeyraErrorRed.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = VeyraErrorRed,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            when {
                isLoading && invoices.isEmpty() -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Loading invoices...",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
                invoices.isEmpty() -> {
                    Text(
                        text = "No invoices yet. Verified payments will automatically appear here with downloadable PDF receipts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
                else -> {
                    invoices.forEachIndexed { index, invoice ->
                        if (index > 0) {
                            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                        InvoiceHistoryRow(
                            invoice = invoice,
                            isDownloading = downloadingInvoiceId == invoice.invoiceId,
                            onDownloadPdf = { onDownloadPdf(invoice) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InvoiceHistoryRow(
    invoice: InvoiceSummary,
    isDownloading: Boolean,
    onDownloadPdf: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val statusColor = invoiceStatusColor(invoice.status, colorScheme.onSurfaceVariant)
    val dateLabel = invoice.orderDateEpochMs?.let {
        SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(it))
    } ?: "N/A"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("invoice_row_${invoice.invoiceNumber}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = invoice.invoiceNumber,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${invoice.productName} • $dateLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (invoice.totalRefundSubunits > 0L) {
                    Text(
                        text = "Refunded: ${invoice.formattedRefund}",
                        style = MaterialTheme.typography.labelSmall,
                        color = VeyraWarningAmber
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = invoice.formattedAmount,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = statusColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = invoice.status.replace('_', ' '),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onDownloadPdf,
            enabled = !isDownloading,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .testTag("invoice_download_pdf_${invoice.invoiceNumber}")
        ) {
            if (isDownloading) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Downloading PDF...")
            } else {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "Download invoice PDF",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Download PDF")
            }
        }
    }
}

private fun invoiceStatusColor(status: String, fallback: Color): Color {
    return when (status.trim().uppercase(Locale.US)) {
        "PAID" -> VeyraSuccessGreen
        "PENDING" -> VeyraWarningAmber
        "FAILED" -> VeyraErrorRed
        "REFUNDED", "PARTIALLY_REFUNDED" -> VeyraWarningAmber
        else -> fallback
    }
}
