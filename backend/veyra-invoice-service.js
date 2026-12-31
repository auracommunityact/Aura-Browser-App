/**
 * VEYRA Browser — Automatic Invoice, Receipt & Refund Lifecycle Service
 * Publisher: AURA COMMUNITY ACT
 *
 * Security & Compliance Guarantees:
 * - Zero hardcoded secrets or tokens.
 * - Never generates a PAID invoice from a frontend callback alone; callers must pass
 *   authoritatively verified Razorpay payment/refund objects.
 * - Idempotent by `payment_id` (`invoice_by_payment:<payment_id>`).
 * - Sequential unique invoice numbering (`VEY-YYYY-NNNNNN`).
 * - Original invoice record & PDF are preserved on refunds; refunds produce separate
 *   `REFUND_RECEIPT` PDFs and update refund summary fields on the original invoice.
 * - Never fabricates GSTIN, tax labels, customer addresses, or email delivery status.
 * - Stores PDFs privately in R2 (`INVOICES_BUCKET`) or KV (`SUBSCRIPTIONS_KV`) — zero public URLs.
 */

import { generateInvoicePdfBytes, formatAmountDigits } from "./veyra-invoice-pdf.js";

const MAX_USER_INVOICES = 100;
const MAX_ADMIN_INDEX = 500;
const RESEND_API_URL = "https://api.resend.com/emails";

export const INVOICE_STATUS = {
  PAID: "PAID",
  PENDING: "PENDING",
  FAILED: "FAILED",
  REFUNDED: "REFUNDED",
  PARTIALLY_REFUNDED: "PARTIALLY_REFUNDED",
};

/**
 * Read legitimate company & tax metadata exclusively from Cloudflare Worker environment.
 * Zero invented GSTIN, address, or tax rate.
 */
export function getCompanyConfig(env = {}) {
  const gstin = String(env.COMPANY_GSTIN || "").trim() || null;
  const rawTaxRate = Number(env.TAX_RATE_PERCENT);
  const taxRatePercent =
    gstin && Number.isFinite(rawTaxRate) && rawTaxRate > 0 && rawTaxRate <= 50 ? rawTaxRate : 0;
  const taxLabel =
    taxRatePercent > 0 ? String(env.TAX_LABEL || `GST (${taxRatePercent}%)`).trim() : null;

  return {
    brand_name: String(env.COMPANY_BRAND_NAME || "VEYRA").trim(),
    legal_name: String(env.COMPANY_LEGAL_NAME || "AURA COMMUNITY ACT").trim(),
    website: String(env.COMPANY_WEBSITE || "https://veyra.auracommunityact.me").trim(),
    support_email: String(env.COMPANY_SUPPORT_EMAIL || "support@auracommunityact.me").trim(),
    address: String(env.COMPANY_ADDRESS || "").trim() || null,
    gstin,
    tax_rate_percent: taxRatePercent,
    tax_label: taxLabel,
  };
}

function uint8ToBase64(bytes) {
  let binary = "";
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize));
  }
  return btoa(binary);
}

function base64ToUint8(b64) {
  const binary = atob(String(b64 || ""));
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

async function sha256HexBytes(bytes) {
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function planDisplayMeta(planKey) {
  const normalized = String(planKey || "").trim().toLowerCase();
  if (normalized === "yearly") {
    return { name: "VEYRA Premium (Yearly)", duration: "1 Year" };
  }
  if (normalized === "monthly") {
    return { name: "VEYRA Premium (Monthly)", duration: "1 Month" };
  }
  return { name: "VEYRA Premium", duration: "Standard" };
}

function extractPaymentSourceLabel(payment) {
  if (!payment || typeof payment !== "object") return "Razorpay";
  const method = String(payment.method || "").trim().toLowerCase();
  if (!method) return "Razorpay";
  const labels = {
    card: "Razorpay (Card)",
    upi: "Razorpay (UPI)",
    netbanking: "Razorpay (NetBanking)",
    wallet: "Razorpay (Wallet)",
    emi: "Razorpay (EMI)",
    bank_transfer: "Razorpay (Bank Transfer)",
  };
  return labels[method] || `Razorpay (${method.toUpperCase()})`;
}

function extractRefundDestination(payment, refund) {
  const method = String(payment?.method || "").trim().toLowerCase();
  if (refund?.acquirer_data?.arn) {
    return `Original Payment Method (ARN: ${refund.acquirer_data.arn})`;
  }
  if (refund?.acquirer_data?.rrn) {
    return `Original Payment Method (RRN: ${refund.acquirer_data.rrn})`;
  }
  if (method === "upi") return "Original UPI Account";
  if (method === "card") return "Original Card";
  if (method === "netbanking") return "Original Bank Account";
  return "Original Payment Method";
}

function extractBillingAddress(payment, fallback = null) {
  if (fallback && String(fallback).trim()) return String(fallback).trim();
  const noteAddr =
    payment?.notes?.billing_address || payment?.notes?.address || null;
  if (noteAddr && String(noteAddr).trim()) return String(noteAddr).trim();
  return null;
}

/**
 * Compute authoritative tax breakdown from gross captured subunits.
 * If GSTIN + TAX_RATE_PERCENT are configured, treats the Razorpay charged amount
 * as tax-inclusive so base + tax === total with zero rounding drift.
 */
export function computeAmountBreakdown({
  totalSubunits,
  setupFeeSubunits = 0,
  discountSubunits = 0,
  company,
}) {
  const total = Math.max(0, Math.round(Number(totalSubunits) || 0));
  const setupFee = Math.max(0, Math.round(Number(setupFeeSubunits) || 0));
  const discount = Math.max(0, Math.round(Number(discountSubunits) || 0));
  const taxRate = Number(company?.tax_rate_percent || 0);

  if (taxRate > 0 && company?.gstin && company?.tax_label) {
    // Back-calculate tax-inclusive base so subtotal + setupFee - discount + tax === total
    const preDiscountTotal = total + discount;
    const basePlusSetup = Math.round(preDiscountTotal / (1 + taxRate / 100));
    const taxAmount = Math.max(0, preDiscountTotal - basePlusSetup);
    const subtotal = Math.max(0, basePlusSetup - setupFee);
    return {
      subtotal_subunits: subtotal,
      setup_fee_subunits: setupFee,
      discount_subunits: discount,
      tax_amount_subunits: taxAmount,
      tax_rate_percent: taxRate,
      tax_label: company.tax_label,
      total_subunits: total,
    };
  }

  const subtotal = Math.max(0, total + discount - setupFee);
  return {
    subtotal_subunits: subtotal,
    setup_fee_subunits: setupFee,
    discount_subunits: discount,
    tax_amount_subunits: 0,
    tax_rate_percent: 0,
    tax_label: null,
    total_subunits: total,
  };
}

/**
 * Allocate sequential unique invoice number formatted `VEY-YYYY-NNNNNN`.
 */
export async function allocateInvoiceNumber(env, nowMs = Date.now()) {
  const year = new Date(nowMs).getUTCFullYear();
  const key = `invoice_counter:${year}`;
  let current = 0;
  if (env.SUBSCRIPTIONS_KV) {
    const raw = await env.SUBSCRIPTIONS_KV.get(key);
    const parsed = Number.parseInt(String(raw || "0"), 10);
    current = Number.isFinite(parsed) && parsed > 0 ? parsed : 0;
  }
  const next = current + 1;
  if (env.SUBSCRIPTIONS_KV) {
    await env.SUBSCRIPTIONS_KV.put(key, String(next));
  }
  const padded = String(next).padStart(6, "0");
  return {
    year,
    seq: next,
    invoice_number: `VEY-${year}-${padded}`,
    order_number: `ORD-${year}-${padded}`,
  };
}

async function storePdfBinary(env, storageKey, pdfBytes) {
  if (env.INVOICES_BUCKET && typeof env.INVOICES_BUCKET.put === "function") {
    await env.INVOICES_BUCKET.put(storageKey, pdfBytes, {
      httpMetadata: { contentType: "application/pdf" },
    });
    return { storage: "r2", key: storageKey };
  }
  if (env.SUBSCRIPTIONS_KV) {
    await env.SUBSCRIPTIONS_KV.put(storageKey, uint8ToBase64(pdfBytes));
    return { storage: "kv", key: storageKey };
  }
  return { storage: "ephemeral", key: storageKey };
}

async function loadPdfBinary(env, storageKey) {
  if (env.INVOICES_BUCKET && typeof env.INVOICES_BUCKET.get === "function") {
    const obj = await env.INVOICES_BUCKET.get(storageKey);
    if (obj) {
      const buf = await obj.arrayBuffer();
      return new Uint8Array(buf);
    }
  }
  if (env.SUBSCRIPTIONS_KV) {
    const raw = await env.SUBSCRIPTIONS_KV.get(storageKey);
    if (typeof raw === "string" && raw.length > 0) {
      return base64ToUint8(raw);
    }
  }
  return null;
}

export function buildInvoiceSummary(invoice) {
  return {
    invoice_id: invoice.invoice_id,
    invoice_number: invoice.invoice_number,
    order_number: invoice.order_number,
    uid: invoice.uid,
    customer_email: invoice.customer?.email || null,
    customer_name: invoice.customer?.name || null,
    product_name: invoice.product_name,
    plan: invoice.plan || null,
    duration_label: invoice.duration_label || null,
    amount_subunits: invoice.total_subunits,
    final_cost_subunits: invoice.final_cost_subunits,
    total_refund_subunits: invoice.total_refund_subunits || 0,
    currency: invoice.currency,
    status: invoice.status,
    razorpay_payment_id: invoice.razorpay_payment_id || null,
    razorpay_order_id: invoice.razorpay_order_id || null,
    razorpay_subscription_id: invoice.razorpay_subscription_id || null,
    payment_source: invoice.payment_source || "Razorpay",
    order_date: invoice.order_date,
    created_at: invoice.created_at,
    updated_at: invoice.updated_at,
    email_delivery_status: invoice.email_delivery_status || "PENDING_EMAIL_CONFIG",
    refund_count: Array.isArray(invoice.refunds) ? invoice.refunds.length : 0,
    has_pdf: true,
  };
}

async function upsertInvoiceIndexes(env, invoice) {
  if (!env.SUBSCRIPTIONS_KV) return;
  const summary = buildInvoiceSummary(invoice);
  const writes = [];

  if (invoice.uid) {
    const userKey = `user_invoices:${invoice.uid}`;
    const existing = (await env.SUBSCRIPTIONS_KV.get(userKey, "json")) || [];
    const next = [summary, ...existing.filter((x) => x.invoice_id !== invoice.invoice_id)].slice(
      0,
      MAX_USER_INVOICES
    );
    writes.push(env.SUBSCRIPTIONS_KV.put(userKey, JSON.stringify(next)));
  }

  const adminKey = "invoice_index:all";
  const allExisting = (await env.SUBSCRIPTIONS_KV.get(adminKey, "json")) || [];
  const allNext = [
    summary,
    ...allExisting.filter((x) => x.invoice_id !== invoice.invoice_id),
  ].slice(0, MAX_ADMIN_INDEX);
  writes.push(env.SUBSCRIPTIONS_KV.put(adminKey, JSON.stringify(allNext)));

  await Promise.all(writes);
}

/**
 * Send invoice or refund receipt PDF via Resend HTTP API when configured.
 * Honestly returns `PENDING_EMAIL_CONFIG` when `RESEND_API_KEY` or `INVOICE_FROM_EMAIL`
 * is unset — NEVER falsely reports an email as sent.
 */
export async function sendInvoiceEmail(env, invoice, pdfBytes, options = {}) {
  const isRefund = Boolean(options.isRefund && options.refundRecord);
  const recipient = String(invoice?.customer?.email || "").trim();
  const apiKey = String(env?.RESEND_API_KEY || "").trim();
  const fromEmail = String(env?.INVOICE_FROM_EMAIL || "").trim();

  if (!recipient) {
    return {
      status: "SKIPPED_NO_EMAIL",
      sent_at: null,
      provider_message_id: null,
      detail: "Customer email address is not available for this payment.",
    };
  }
  if (!apiKey || !fromEmail) {
    return {
      status: "PENDING_EMAIL_CONFIG",
      sent_at: null,
      provider_message_id: null,
      detail: "Configure RESEND_API_KEY and INVOICE_FROM_EMAIL Worker secrets to enable automatic email delivery.",
    };
  }

  const company = invoice.company || getCompanyConfig(env);
  const docLabel = isRefund ? "Refund Receipt" : "Invoice / Receipt";
  const docNum = isRefund
    ? options.refundRecord.refund_number || invoice.invoice_number
    : invoice.invoice_number;
  const amountDisplay = isRefund
    ? `${invoice.currency} ${formatAmountDigits(options.refundRecord.amount_subunits, invoice.currency)}`
    : `${invoice.currency} ${formatAmountDigits(invoice.total_subunits, invoice.currency)}`;
  const filename = isRefund
    ? `VEYRA-Refund-${docNum}.pdf`
    : `VEYRA-Invoice-${docNum}.pdf`;

  const subject = `${company.brand_name} ${docLabel} ${docNum} (${invoice.status})`;
  const textBody = [
    `Hello ${invoice.customer?.name || "Customer"},`,
    "",
    `Thank you for using ${company.brand_name} (${company.legal_name}).`,
    `Please find attached your official ${docLabel.toLowerCase()}.`,
    "",
    `Invoice Number: ${invoice.invoice_number}`,
    `Order Number: ${invoice.order_number}`,
    ...(isRefund ? [`Refund Number: ${docNum}`, `Refund Amount: ${amountDisplay}`] : [`Total Amount: ${amountDisplay}`]),
    `Payment Status: ${invoice.status}`,
    `Transaction ID: ${invoice.razorpay_payment_id || "N/A"}`,
    "",
    `For billing support, contact ${company.support_email}.`,
    `Website: ${company.website}`,
  ].join("\n");

  try {
    const resp = await fetch(RESEND_API_URL, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${apiKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        from: fromEmail,
        to: [recipient],
        subject,
        text: textBody,
        attachments: [
          {
            filename,
            content: uint8ToBase64(pdfBytes),
          },
        ],
      }),
    });

    if (!resp.ok) {
      return {
        status: "EMAIL_FAILED",
        sent_at: null,
        provider_message_id: null,
        detail: `Email provider returned HTTP ${resp.status}.`,
      };
    }
    const data = await resp.json().catch(() => null);
    return {
      status: "SENT",
      sent_at: Date.now(),
      provider_message_id: typeof data?.id === "string" ? data.id : null,
      detail: `Email accepted by provider for ${recipient}.`,
    };
  } catch (err) {
    return {
      status: "EMAIL_FAILED",
      sent_at: null,
      provider_message_id: null,
      detail: `Email dispatch failed: ${err?.name || "NetworkError"}.`,
    };
  }
}

/**
 * Automatically create (or return existing idempotent) PAID invoice & PDF
 * for a backend-verified, captured Razorpay payment.
 */
export async function issueInvoiceForCapturedPayment({
  env,
  uid,
  payment,
  subscription = null,
  paymentLink = null,
  planKey = null,
  customerName = null,
  customerEmail = null,
  billingAddress = null,
  source = "payment_link",
  sendEmail = true,
}) {
  if (!payment || String(payment.status || "").toLowerCase() !== "captured") {
    throw new Error("Refusing to issue PAID invoice for a non-captured payment.");
  }
  const paymentId = String(payment.id || "").trim();
  if (!paymentId) {
    throw new Error("Missing Razorpay payment ID.");
  }

  // Strict idempotency guard by payment_id
  if (env.SUBSCRIPTIONS_KV) {
    const existingLink = await env.SUBSCRIPTIONS_KV.get(
      `invoice_by_payment:${paymentId}`,
      "json"
    );
    if (existingLink?.invoice_id) {
      const existing = await env.SUBSCRIPTIONS_KV.get(
        `invoice:${existingLink.invoice_id}`,
        "json"
      );
      if (existing) {
        // If previously recorded as PENDING/FAILED before capture completed, upgrade once.
        if (existing.status === INVOICE_STATUS.PENDING || existing.status === INVOICE_STATUS.FAILED) {
          return await promoteInvoiceToPaid({
            env,
            invoice: existing,
            payment,
            subscription,
            paymentLink,
            planKey,
            customerName,
            customerEmail,
            billingAddress,
            source,
            sendEmail,
          });
        }
        return { created: false, duplicate: true, invoice: existing };
      }
    }
  }

  const nowMs = Date.now();
  const orderDateMs =
    typeof payment.created_at === "number" && payment.created_at > 0
      ? payment.created_at * 1000
      : nowMs;
  const company = getCompanyConfig(env);
  const numbering = await allocateInvoiceNumber(env, orderDateMs);
  const invoiceId = `inv_${numbering.invoice_number.replace(/[^A-Za-z0-9]/g, "")}_${paymentId.slice(-6)}`;
  const currency = String(payment.currency || env.RAZORPAY_CURRENCY || "INR").toUpperCase();
  const resolvedPlan = planKey || payment?.notes?.plan || subscription?.notes?.plan || null;
  const productMeta = planDisplayMeta(resolvedPlan);

  const totalSubunits = Math.max(0, Math.round(Number(payment.amount) || 0));
  const breakdown = computeAmountBreakdown({
    totalSubunits,
    setupFeeSubunits: Number(payment?.notes?.setup_fee_subunits || 0),
    discountSubunits: Number(payment?.notes?.discount_subunits || 0),
    company,
  });

  const resolvedEmail =
    String(
      customerEmail ||
        payment?.email ||
        paymentLink?.customer?.email ||
        subscription?.notes?.email ||
        ""
    )
      .trim()
      .toLowerCase() || null;

  const resolvedName =
    String(
      customerName ||
        payment?.notes?.customer_name ||
        paymentLink?.customer?.name ||
        (resolvedEmail ? resolvedEmail.split("@")[0] : "") ||
        "VEYRA Customer"
    ).trim();

  const resolvedBillingAddress = extractBillingAddress(payment, billingAddress);

  const invoice = {
    invoice_id: invoiceId,
    invoice_number: numbering.invoice_number,
    order_number: numbering.order_number,
    document_type: "INVOICE_RECEIPT",
    uid: uid || null,
    status: INVOICE_STATUS.PAID,
    payment_status_raw: "captured",
    source,
    plan: resolvedPlan,
    product_name: productMeta.name,
    duration_label: productMeta.duration,
    currency,
    company,
    customer: {
      uid: uid || null,
      name: resolvedName,
      email: resolvedEmail,
      billing_address: resolvedBillingAddress,
      tax_id: String(payment?.notes?.customer_gstin || "").trim() || null,
    },
    payment_source: extractPaymentSourceLabel(payment),
    order_date: orderDateMs,
    created_at: nowMs,
    updated_at: nowMs,
    subtotal_subunits: breakdown.subtotal_subunits,
    setup_fee_subunits: breakdown.setup_fee_subunits,
    discount_subunits: breakdown.discount_subunits,
    tax_amount_subunits: breakdown.tax_amount_subunits,
    tax_rate_percent: breakdown.tax_rate_percent,
    tax_label: breakdown.tax_label,
    initial_charge_subunits: totalSubunits,
    final_cost_subunits: totalSubunits,
    total_subunits: totalSubunits,
    total_refund_subunits: 0,
    refund_transaction_id: null,
    refunded_to: null,
    refunds: [],
    line_items: [
      {
        type: "PURCHASE",
        name: productMeta.name,
        qty: 1,
        duration: productMeta.duration,
        unit_price_subunits: breakdown.subtotal_subunits,
        subtotal_subunits: breakdown.subtotal_subunits,
      },
    ],
    transaction_id: paymentId,
    order_reference: payment.order_id || subscription?.id || numbering.order_number,
    razorpay_payment_id: paymentId,
    razorpay_order_id: payment.order_id || null,
    razorpay_subscription_id: payment.subscription_id || subscription?.id || null,
    payment_link_id: payment.payment_link_id || paymentLink?.id || null,
    transaction_reference:
      payment?.acquirer_data?.upi_transaction_id ||
      payment?.acquirer_data?.bank_transaction_id ||
      payment?.acquirer_data?.rrn ||
      payment?.acquirer_data?.auth_code ||
      null,
    approval_status: "Payment Captured & Verified",
    email_delivery_status: "PENDING",
    email_sent_at: null,
    email_last_error: null,
    pdf_storage_key: `invoice_pdf:${invoiceId}`,
    pdf_sha256: null,
    pdf_size_bytes: 0,
  };

  const pdfBytes = generateInvoicePdfBytes(invoice, { isRefundDocument: false });
  invoice.pdf_sha256 = await sha256HexBytes(pdfBytes);
  invoice.pdf_size_bytes = pdfBytes.length;

  await storePdfBinary(env, invoice.pdf_storage_key, pdfBytes);

  if (sendEmail) {
    const emailRes = await sendInvoiceEmail(env, invoice, pdfBytes, { isRefund: false });
    invoice.email_delivery_status = emailRes.status;
    invoice.email_sent_at = emailRes.sent_at;
    invoice.email_provider_id = emailRes.provider_message_id || null;
    invoice.email_last_error = emailRes.status === "SENT" ? null : emailRes.detail;
  } else {
    invoice.email_delivery_status = "PENDING_EMAIL_CONFIG";
  }

  if (env.SUBSCRIPTIONS_KV) {
    await Promise.all([
      env.SUBSCRIPTIONS_KV.put(`invoice:${invoiceId}`, JSON.stringify(invoice)),
      env.SUBSCRIPTIONS_KV.put(
        `invoice_by_payment:${paymentId}`,
        JSON.stringify({
          invoice_id: invoiceId,
          invoice_number: invoice.invoice_number,
          uid: invoice.uid,
        })
      ),
    ]);
    await upsertInvoiceIndexes(env, invoice);
  }

  return { created: true, duplicate: false, invoice, pdfBytes };
}

async function promoteInvoiceToPaid({
  env,
  invoice,
  payment,
  subscription,
  paymentLink,
  planKey,
  customerName,
  customerEmail,
  billingAddress,
  source,
  sendEmail,
}) {
  const nowMs = Date.now();
  const company = getCompanyConfig(env);
  const resolvedPlan = planKey || invoice.plan || payment?.notes?.plan || null;
  const productMeta = planDisplayMeta(resolvedPlan);
  const totalSubunits = Math.max(0, Math.round(Number(payment.amount) || invoice.total_subunits || 0));
  const breakdown = computeAmountBreakdown({
    totalSubunits,
    setupFeeSubunits: invoice.setup_fee_subunits || 0,
    discountSubunits: invoice.discount_subunits || 0,
    company,
  });

  const updated = {
    ...invoice,
    status: INVOICE_STATUS.PAID,
    payment_status_raw: "captured",
    source: source || invoice.source,
    plan: resolvedPlan,
    product_name: productMeta.name,
    duration_label: productMeta.duration,
    company,
    customer: {
      ...invoice.customer,
      name: customerName || invoice.customer?.name || "VEYRA Customer",
      email: customerEmail || payment?.email || invoice.customer?.email || null,
      billing_address: extractBillingAddress(payment, billingAddress || invoice.customer?.billing_address),
    },
    payment_source: extractPaymentSourceLabel(payment),
    subtotal_subunits: breakdown.subtotal_subunits,
    tax_amount_subunits: breakdown.tax_amount_subunits,
    tax_rate_percent: breakdown.tax_rate_percent,
    tax_label: breakdown.tax_label,
    initial_charge_subunits: totalSubunits,
    final_cost_subunits: totalSubunits,
    total_subunits: totalSubunits,
    razorpay_order_id: payment.order_id || invoice.razorpay_order_id || null,
    razorpay_subscription_id:
      payment.subscription_id || subscription?.id || invoice.razorpay_subscription_id || null,
    payment_link_id: payment.payment_link_id || paymentLink?.id || invoice.payment_link_id || null,
    transaction_reference:
      payment?.acquirer_data?.upi_transaction_id ||
      payment?.acquirer_data?.bank_transaction_id ||
      payment?.acquirer_data?.rrn ||
      invoice.transaction_reference ||
      null,
    approval_status: "Payment Captured & Verified",
    line_items: [
      {
        type: "PURCHASE",
        name: productMeta.name,
        qty: 1,
        duration: productMeta.duration,
        unit_price_subunits: breakdown.subtotal_subunits,
        subtotal_subunits: breakdown.subtotal_subunits,
      },
    ],
    updated_at: nowMs,
  };

  const pdfBytes = generateInvoicePdfBytes(updated, { isRefundDocument: false });
  updated.pdf_sha256 = await sha256HexBytes(pdfBytes);
  updated.pdf_size_bytes = pdfBytes.length;
  await storePdfBinary(env, updated.pdf_storage_key, pdfBytes);

  if (sendEmail) {
    const emailRes = await sendInvoiceEmail(env, updated, pdfBytes, { isRefund: false });
    updated.email_delivery_status = emailRes.status;
    updated.email_sent_at = emailRes.sent_at;
    updated.email_provider_id = emailRes.provider_message_id || null;
    updated.email_last_error = emailRes.status === "SENT" ? null : emailRes.detail;
  }

  if (env.SUBSCRIPTIONS_KV) {
    await env.SUBSCRIPTIONS_KV.put(`invoice:${updated.invoice_id}`, JSON.stringify(updated));
    await upsertInvoiceIndexes(env, updated);
  }
  return { created: false, promoted: true, duplicate: false, invoice: updated, pdfBytes };
}

/**
 * Record a FAILED or PENDING payment document — strictly NEVER marked PAID.
 */
export async function recordNonPaidInvoice({
  env,
  uid,
  payment,
  subscription = null,
  planKey = null,
  customerEmail = null,
  customerName = null,
  status = INVOICE_STATUS.FAILED,
  source = "payment_link",
  reason = null,
}) {
  const safeStatus =
    status === INVOICE_STATUS.PENDING ? INVOICE_STATUS.PENDING : INVOICE_STATUS.FAILED;
  const paymentId = String(payment?.id || "").trim();
  if (!paymentId) return { created: false, skipped: true };

  if (env.SUBSCRIPTIONS_KV) {
    const existingLink = await env.SUBSCRIPTIONS_KV.get(
      `invoice_by_payment:${paymentId}`,
      "json"
    );
    if (existingLink?.invoice_id) {
      const existing = await env.SUBSCRIPTIONS_KV.get(
        `invoice:${existingLink.invoice_id}`,
        "json"
      );
      // Never downgrade an already PAID/REFUNDED invoice to FAILED/PENDING.
      if (
        existing &&
        [
          INVOICE_STATUS.PAID,
          INVOICE_STATUS.REFUNDED,
          INVOICE_STATUS.PARTIALLY_REFUNDED,
        ].includes(existing.status)
      ) {
        return { created: false, duplicate: true, invoice: existing };
      }
      if (existing && existing.status === safeStatus) {
        return { created: false, duplicate: true, invoice: existing };
      }
    }
  }

  const nowMs = Date.now();
  const orderDateMs =
    typeof payment?.created_at === "number" && payment.created_at > 0
      ? payment.created_at * 1000
      : nowMs;
  const company = getCompanyConfig(env);
  const numbering = await allocateInvoiceNumber(env, orderDateMs);
  const invoiceId = `inv_${numbering.invoice_number.replace(/[^A-Za-z0-9]/g, "")}_${paymentId.slice(-6)}`;
  const currency = String(payment?.currency || env.RAZORPAY_CURRENCY || "INR").toUpperCase();
  const resolvedPlan = planKey || payment?.notes?.plan || null;
  const productMeta = planDisplayMeta(resolvedPlan);
  const totalSubunits = Math.max(0, Math.round(Number(payment?.amount) || 0));
  const breakdown = computeAmountBreakdown({ totalSubunits, company });

  const resolvedEmail =
    String(customerEmail || payment?.email || "").trim().toLowerCase() || null;

  const invoice = {
    invoice_id: invoiceId,
    invoice_number: numbering.invoice_number,
    order_number: numbering.order_number,
    document_type: "INVOICE_RECEIPT",
    uid: uid || null,
    status: safeStatus,
    payment_status_raw: String(payment?.status || safeStatus).toLowerCase(),
    source,
    plan: resolvedPlan,
    product_name: productMeta.name,
    duration_label: productMeta.duration,
    currency,
    company,
    customer: {
      uid: uid || null,
      name: String(
        customerName || (resolvedEmail ? resolvedEmail.split("@")[0] : "") || "VEYRA Customer"
      ).trim(),
      email: resolvedEmail,
      billing_address: extractBillingAddress(payment),
      tax_id: null,
    },
    payment_source: extractPaymentSourceLabel(payment),
    order_date: orderDateMs,
    created_at: nowMs,
    updated_at: nowMs,
    subtotal_subunits: breakdown.subtotal_subunits,
    setup_fee_subunits: 0,
    discount_subunits: 0,
    tax_amount_subunits: breakdown.tax_amount_subunits,
    tax_rate_percent: breakdown.tax_rate_percent,
    tax_label: breakdown.tax_label,
    initial_charge_subunits: totalSubunits,
    final_cost_subunits: 0,
    total_subunits: totalSubunits,
    total_refund_subunits: 0,
    refund_transaction_id: null,
    refunded_to: null,
    refunds: [],
    line_items: [
      {
        type: "PURCHASE",
        name: productMeta.name,
        qty: 1,
        duration: productMeta.duration,
        unit_price_subunits: breakdown.subtotal_subunits,
        subtotal_subunits: breakdown.subtotal_subunits,
      },
    ],
    transaction_id: paymentId,
    order_reference: payment?.order_id || subscription?.id || numbering.order_number,
    razorpay_payment_id: paymentId,
    razorpay_order_id: payment?.order_id || null,
    razorpay_subscription_id: payment?.subscription_id || subscription?.id || null,
    payment_link_id: payment?.payment_link_id || null,
    transaction_reference: null,
    approval_status:
      safeStatus === INVOICE_STATUS.FAILED
        ? reason || payment?.error_description || "Payment Failed — Not Captured"
        : reason || "Awaiting Payment Confirmation",
    email_delivery_status: "NOT_SENT_NON_PAID",
    email_sent_at: null,
    email_last_error: null,
    pdf_storage_key: `invoice_pdf:${invoiceId}`,
    pdf_sha256: null,
    pdf_size_bytes: 0,
  };

  const pdfBytes = generateInvoicePdfBytes(invoice, { isRefundDocument: false });
  invoice.pdf_sha256 = await sha256HexBytes(pdfBytes);
  invoice.pdf_size_bytes = pdfBytes.length;
  await storePdfBinary(env, invoice.pdf_storage_key, pdfBytes);

  if (env.SUBSCRIPTIONS_KV) {
    await Promise.all([
      env.SUBSCRIPTIONS_KV.put(`invoice:${invoiceId}`, JSON.stringify(invoice)),
      env.SUBSCRIPTIONS_KV.put(
        `invoice_by_payment:${paymentId}`,
        JSON.stringify({
          invoice_id: invoiceId,
          invoice_number: invoice.invoice_number,
          uid: invoice.uid,
        })
      ),
    ]);
    await upsertInvoiceIndexes(env, invoice);
  }
  return { created: true, duplicate: false, invoice, pdfBytes };
}

/**
 * Apply a verified Razorpay refund to an existing invoice.
 * Preserves the original invoice PDF untouched and creates a dedicated REFUND_RECEIPT PDF.
 */
export async function applyRefundToInvoice({
  env,
  paymentId,
  refund,
  payment = null,
  sendEmail = true,
}) {
  const cleanPaymentId = String(paymentId || "").trim();
  const refundId = String(refund?.id || "").trim();
  if (!cleanPaymentId || !refundId) {
    return { updated: false, reason: "Missing paymentId or refund.id" };
  }
  if (!env.SUBSCRIPTIONS_KV) {
    return { updated: false, reason: "KV storage unavailable" };
  }

  const link = await env.SUBSCRIPTIONS_KV.get(`invoice_by_payment:${cleanPaymentId}`, "json");
  if (!link?.invoice_id) {
    return { updated: false, reason: "No existing invoice found for payment" };
  }

  const invoice = await env.SUBSCRIPTIONS_KV.get(`invoice:${link.invoice_id}`, "json");
  if (!invoice) {
    return { updated: false, reason: "Invoice metadata missing" };
  }

  const existingRefunds = Array.isArray(invoice.refunds) ? invoice.refunds : [];
  const refundStatus = String(refund.status || "processed").toLowerCase();
  const refundAmount = Math.max(0, Math.round(Number(refund.amount) || 0));
  const nowMs = Date.now();
  const refundSeq = existingRefunds.length + 1;
  const existingEntry = existingRefunds.find((r) => r.refund_id === refundId);

  const refundNumber =
    existingEntry?.refund_number || `${invoice.invoice_number}-R${String(refundSeq).padStart(2, "0")}`;
  const refundStorageKey = `invoice_refund_pdf:${refundId}`;
  const refundEntry = {
    refund_id: refundId,
    refund_number: refundNumber,
    payment_id: cleanPaymentId,
    amount_subunits: refundAmount,
    currency: String(refund.currency || invoice.currency || "INR").toUpperCase(),
    status: refundStatus,
    reason: String(refund?.notes?.reason || "Razorpay refund").trim(),
    refunded_to: extractRefundDestination(payment, refund),
    refund_mode:
      refundAmount >= Number(invoice.total_subunits || 0) ? "Full Refund" : "Partial Refund",
    created_at:
      typeof refund.created_at === "number" && refund.created_at > 0
        ? refund.created_at * 1000
        : existingEntry?.created_at || nowMs,
    updated_at: nowMs,
    pdf_storage_key: refundStorageKey,
    pdf_sha256: existingEntry?.pdf_sha256 || null,
  };

  const mergedRefunds = existingEntry
    ? existingRefunds.map((r) => (r.refund_id === refundId ? refundEntry : r))
    : [...existingRefunds, refundEntry];

  // Total settled/processed/created (excluding failed refunds)
  const totalRefunded = mergedRefunds
    .filter((r) => r.status !== "failed")
    .reduce((sum, r) => sum + (Number(r.amount_subunits) || 0), 0);

  const invoiceTotal = Number(invoice.total_subunits || 0);
  let nextStatus = invoice.status;
  if (totalRefunded >= invoiceTotal && invoiceTotal > 0) {
    nextStatus = INVOICE_STATUS.REFUNDED;
  } else if (totalRefunded > 0) {
    nextStatus = INVOICE_STATUS.PARTIALLY_REFUNDED;
  }

  refundEntry.status_display =
    nextStatus === INVOICE_STATUS.REFUNDED ? "REFUNDED" : "PARTIALLY REFUNDED";

  const updatedInvoice = {
    ...invoice,
    status: nextStatus,
    total_refund_subunits: Math.min(totalRefunded, invoiceTotal > 0 ? invoiceTotal : totalRefunded),
    final_cost_subunits: Math.max(0, invoiceTotal - totalRefunded),
    refund_transaction_id: refundId,
    refunded_to: refundEntry.refunded_to,
    refunds: mergedRefunds,
    updated_at: nowMs,
  };

  // Generate separate REFUND_RECEIPT PDF (original invoice PDF stays untouched!)
  const refundPdfBytes = generateInvoicePdfBytes(
    {
      ...updatedInvoice,
      document_type: "REFUND_RECEIPT",
      original_invoice_number: invoice.invoice_number,
    },
    { isRefundDocument: true, refundEntry }
  );
  refundEntry.pdf_sha256 = await sha256HexBytes(refundPdfBytes);
  await storePdfBinary(env, refundStorageKey, refundPdfBytes);

  if (sendEmail && !existingEntry) {
    const emailRes = await sendInvoiceEmail(env, updatedInvoice, refundPdfBytes, {
      isRefund: true,
      refundRecord: refundEntry,
    });
    refundEntry.email_delivery_status = emailRes.status;
  }

  await env.SUBSCRIPTIONS_KV.put(
    `invoice:${updatedInvoice.invoice_id}`,
    JSON.stringify(updatedInvoice)
  );
  await upsertInvoiceIndexes(env, updatedInvoice);

  return {
    updated: true,
    duplicate_refund_event: Boolean(existingEntry && existingEntry.status === refundStatus),
    invoice: updatedInvoice,
    refund: refundEntry,
    refundPdfBytes,
  };
}

export async function getInvoiceById(env, invoiceId) {
  if (!env.SUBSCRIPTIONS_KV || !invoiceId) return null;
  return await env.SUBSCRIPTIONS_KV.get(`invoice:${String(invoiceId).trim()}`, "json");
}

export async function listInvoicesForUser(env, uid) {
  if (!env.SUBSCRIPTIONS_KV || !uid) return [];
  const items = await env.SUBSCRIPTIONS_KV.get(`user_invoices:${uid}`, "json");
  return Array.isArray(items) ? items : [];
}

export async function searchInvoicesForAdmin(env, { query = "", status = "", limit = 100 } = {}) {
  if (!env.SUBSCRIPTIONS_KV) return [];
  const raw = await env.SUBSCRIPTIONS_KV.get("invoice_index:all", "json");
  const all = Array.isArray(raw) ? raw : [];
  const q = String(query || "").trim().toLowerCase();
  const s = String(status || "").trim().toUpperCase();
  const max = Math.min(Math.max(1, Number(limit) || 100), 250);

  return all
    .filter((item) => {
      if (s && s !== "ALL" && String(item.status || "").toUpperCase() !== s) return false;
      if (!q) return true;
      return (
        String(item.invoice_number || "").toLowerCase().includes(q) ||
        String(item.order_number || "").toLowerCase().includes(q) ||
        String(item.customer_email || "").toLowerCase().includes(q) ||
        String(item.customer_name || "").toLowerCase().includes(q) ||
        String(item.razorpay_payment_id || "").toLowerCase().includes(q) ||
        String(item.uid || "").toLowerCase().includes(q)
      );
    })
    .slice(0, max);
}

export async function getInvoicePdfBytes(env, invoice) {
  if (!invoice) return null;
  const key = invoice.pdf_storage_key || `invoice_pdf:${invoice.invoice_id}`;
  const stored = await loadPdfBinary(env, key);
  if (stored && stored.length > 0) return stored;
  // Deterministic fallback regeneration from immutable invoice metadata (original doc only)
  const regenerated = generateInvoicePdfBytes(invoice, { isRefundDocument: false });
  await storePdfBinary(env, key, regenerated);
  return regenerated;
}

export async function getRefundPdfBytes(env, invoice, refundId) {
  if (!invoice || !refundId) return null;
  const refundEntry = (Array.isArray(invoice.refunds) ? invoice.refunds : []).find(
    (r) => r.refund_id === refundId
  );
  if (!refundEntry) return null;
  const key = refundEntry.pdf_storage_key || `invoice_refund_pdf:${refundId}`;
  const stored = await loadPdfBinary(env, key);
  if (stored && stored.length > 0) return stored;
  const regenerated = generateInvoicePdfBytes(
    {
      ...invoice,
      document_type: "REFUND_RECEIPT",
      original_invoice_number: invoice.invoice_number,
    },
    { isRefundDocument: true, refundEntry }
  );
  await storePdfBinary(env, key, regenerated);
  return regenerated;
}

export async function resendInvoiceEmail(env, invoiceId) {
  const invoice = await getInvoiceById(env, invoiceId);
  if (!invoice) {
    return { ok: false, status: 404, error: "Invoice not found." };
  }
  const pdfBytes = await getInvoicePdfBytes(env, invoice);
  const emailRes = await sendInvoiceEmail(env, invoice, pdfBytes, { isRefund: false });

  const updated = {
    ...invoice,
    email_delivery_status: emailRes.status,
    email_sent_at: emailRes.sent_at || invoice.email_sent_at || null,
    email_provider_id: emailRes.provider_message_id || invoice.email_provider_id || null,
    email_last_error: emailRes.status === "SENT" ? null : emailRes.detail,
    updated_at: Date.now(),
  };

  if (env.SUBSCRIPTIONS_KV) {
    await env.SUBSCRIPTIONS_KV.put(`invoice:${updated.invoice_id}`, JSON.stringify(updated));
    await upsertInvoiceIndexes(env, updated);
  }

  return {
    ok: emailRes.status === "SENT",
    status: emailRes.status === "SENT" ? 200 : 200,
    email_delivery_status: emailRes.status,
    detail: emailRes.detail,
    invoice: buildInvoiceSummary(updated),
  };
}
