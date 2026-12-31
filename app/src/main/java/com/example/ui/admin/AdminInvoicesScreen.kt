package com.example.ui.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.admin.AdminInvoiceDetail
import com.example.admin.AdminInvoiceSummary
import com.example.admin.AdminUiState
import com.example.premium.formatCurrencyAmount
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val INVOICE_STATUS_FILTERS = listOf(
    "ALL" to "All",
    "PAID" to "Paid",
    "PENDING" to "Pending",
    "FAILED" to "Failed",
    "PARTIALLY_REFUNDED" to "Partial Refund",
    "REFUNDED" to "Refunded"
)

/**
 * Super Admin Invoices & Billing screen:
 * - List & search all invoices by customer email or invoice number
 * - Filter by payment status
 * - Inspect transaction details & refunds
 * - Download original invoice PDF or separate refund receipt PDF
 * - Resend invoice email to customer
 */
@Composable
fun AdminInvoicesScreen(
    uiState: AdminUiState,
    onClearMessages: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectStatusFilter: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onDismissDetail: () -> Unit,
    onDownloadPdf: (AdminInvoiceSummary) -> Unit,
    onDownloadRefundPdf: (invoiceId: String, invoiceNumber: String, refundId: String) -> Unit,
    onResendEmail: (AdminInvoiceSummary) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val invoices = uiState.invoicesData?.invoices.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("admin_invoices_root"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AdminFeedbackBanners(
                errorMessage = uiState.errorMessage,
                statusMessage = uiState.statusBannerMessage,
                onDismiss = onClearMessages
            )

            // Search bar (customer email, invoice number, order number, or Razorpay payment ID)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.invoiceSearchQuery,
                            onValueChange = onQueryChange,
                            placeholder = { Text("Search email or invoice #") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_invoice_search_input")
                        )
                        Button(
                            onClick = onSearch,
                            enabled = !uiState.isLoading,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 52.dp)
                                .testTag("admin_invoice_search_button")
                        ) {
                            Text("Search")
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        INVOICE_STATUS_FILTERS.forEach { (value, label) ->
                            FilterChip(
                                selected = uiState.invoiceStatusFilter.equals(value, ignoreCase = true),
                                onClick = { onSelectStatusFilter(value) },
                                label = { Text(label) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("admin_invoice_filter_$value")
                            )
                        }
                    }
                }
            }

            if (uiState.isLoading && invoices.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (invoices.isEmpty()) {
                AdminEmptyStateCard(
                    icon = Icons.Default.ReceiptLong,
                    title = "No invoices found",
                    body = "Verified Razorpay payments and failed/pending invoice records will appear here.",
                    actionLabel = "Refresh",
                    onAction = onSearch
                )
            } else {
                Text(
                    text = "${invoices.size} invoice(s)",
                    style = MaterialTheme.typography.labelLarge,
                    color = colorScheme.onSurfaceVariant
                )

                invoices.forEach { inv ->
                    AdminInvoiceCard(
                        invoice = inv,
                        isBusy = uiState.busyInvoiceId == inv.invoiceId,
                        onOpenDetail = { onOpenDetail(inv.invoiceId) },
                        onDownloadPdf = { onDownloadPdf(inv) },
                        onResendEmail = { onResendEmail(inv) }
                    )
                }
            }
        }
    }

    uiState.selectedInvoiceDetail?.let { detail ->
        AdminInvoiceDetailDialog(
            detail = detail,
            isBusy = uiState.busyInvoiceId == detail.summary.invoiceId,
            onDismiss = onDismissDetail,
            onDownloadPdf = { onDownloadPdf(detail.summary) },
            onDownloadRefundPdf = { refundId ->
                onDownloadRefundPdf(detail.summary.invoiceId, detail.summary.invoiceNumber, refundId)
            },
            onResendEmail = { onResendEmail(detail.summary) }
        )
    }
}

@Composable
private fun AdminInvoiceCard(
    invoice: AdminInvoiceSummary,
    isBusy: Boolean,
    onOpenDetail: () -> Unit,
    onDownloadPdf: () -> Unit,
    onResendEmail: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val statusColor = adminInvoiceStatusColor(invoice.status, colorScheme.onSurfaceVariant)
    val dateLabel = invoice.orderDateEpochMs?.let {
        SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(it))
    } ?: "N/A"

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_invoice_card_${invoice.invoiceNumber}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = invoice.invoiceNumber,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    Text(
                        text = invoice.customerEmail ?: "No email",
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${invoice.productName} • $dateLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = formatCurrencyAmount(invoice.amountSubunits, invoice.currency),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colorScheme.onSurface
                    )
                    AdminStatusBadge(
                        text = invoice.status.replace('_', ' '),
                        containerColor = statusColor.copy(alpha = 0.16f),
                        contentColor = statusColor
                    )
                }
            }

            if (invoice.totalRefundSubunits > 0L) {
                Text(
                    text = "Refunded: ${formatCurrencyAmount(invoice.totalRefundSubunits, invoice.currency)} (${invoice.refundCount} refund record(s))",
                    style = MaterialTheme.typography.labelSmall,
                    color = VeyraWarningAmber
                )
            }

            Text(
                text = "Email: ${invoice.emailDeliveryStatus}",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenDetail,
                    enabled = !isBusy,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("admin_invoice_detail_${invoice.invoiceNumber}")
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Details")
                }
                OutlinedButton(
                    onClick = onDownloadPdf,
                    enabled = !isBusy,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("admin_invoice_pdf_${invoice.invoiceNumber}")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("PDF")
                }
                OutlinedButton(
                    onClick = onResendEmail,
                    enabled = !isBusy && !invoice.customerEmail.isNullOrBlank(),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("admin_invoice_resend_${invoice.invoiceNumber}")
                ) {
                    Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Resend Email")
                }
            }
        }
    }
}

@Composable
private fun AdminInvoiceDetailDialog(
    detail: AdminInvoiceDetail,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onDownloadPdf: () -> Unit,
    onDownloadRefundPdf: (String) -> Unit,
    onResendEmail: () -> Unit
) {
    val inv = detail.summary
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Invoice ${inv.invoiceNumber}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DetailRow("Status", inv.status.replace('_', ' '))
                DetailRow("Order #", inv.orderNumber)
                DetailRow("Customer", inv.customerName ?: "N/A")
                DetailRow("Email", inv.customerEmail ?: "N/A")
                if (!detail.billingAddress.isNullOrBlank()) {
                    DetailRow("Billing Address", detail.billingAddress)
                }
                DetailRow("Amount", formatCurrencyAmount(inv.amountSubunits, inv.currency))
                if (detail.taxAmountSubunits > 0L && !detail.taxLabel.isNullOrBlank()) {
                    DetailRow(detail.taxLabel, formatCurrencyAmount(detail.taxAmountSubunits, inv.currency))
                }
                DetailRow("Payment Source", inv.paymentSource)
                DetailRow("Razorpay Payment ID", inv.razorpayPaymentId ?: "N/A")
                if (!inv.razorpayOrderId.isNullOrBlank()) {
                    DetailRow("Razorpay Order ID", inv.razorpayOrderId)
                }
                if (!inv.razorpaySubscriptionId.isNullOrBlank()) {
                    DetailRow("Subscription ID", inv.razorpaySubscriptionId)
                }
                if (!detail.paymentLinkId.isNullOrBlank()) {
                    DetailRow("Payment Link ID", detail.paymentLinkId)
                }
                if (!detail.transactionReference.isNullOrBlank()) {
                    DetailRow("Transaction Ref", detail.transactionReference)
                }
                if (!detail.approvalStatus.isNullOrBlank()) {
                    DetailRow("Confirmation", detail.approvalStatus)
                }
                DetailRow("Email Status", inv.emailDeliveryStatus)

                if (detail.refunds.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Text(
                        text = "Refunds (${detail.refunds.size})",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    detail.refunds.forEach { r ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${r.refundNumber} • ${formatCurrencyAmount(r.amountSubunits, r.currency)} (${r.status.uppercase(Locale.US)})",
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(
                                onClick = { onDownloadRefundPdf(r.refundId) },
                                enabled = !isBusy,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download Refund Receipt")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadPdf,
                enabled = !isBusy,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Download PDF")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onResendEmail,
                    enabled = !isBusy && !inv.customerEmail.isNullOrBlank(),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Resend")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun adminInvoiceStatusColor(status: String, fallback: Color): Color {
    return when (status.trim().uppercase(Locale.US)) {
        "PAID" -> VeyraSuccessGreen
        "PENDING" -> VeyraWarningAmber
        "FAILED" -> VeyraErrorRed
        "REFUNDED", "PARTIALLY_REFUNDED" -> VeyraWarningAmber
        else -> fallback
    }
}
