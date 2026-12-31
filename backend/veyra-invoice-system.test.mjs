import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";

import {
  generateInvoicePdfBytes,
  formatAmountDigits,
} from "./veyra-invoice-pdf.js";
import {
  applyRefundToInvoice,
  computeAmountBreakdown,
  getCompanyConfig,
  getInvoiceById,
  getInvoicePdfBytes,
  getRefundPdfBytes,
  INVOICE_STATUS,
  issueInvoiceForCapturedPayment,
  recordNonPaidInvoice,
  resendInvoiceEmail,
  searchInvoicesForAdmin,
} from "./veyra-invoice-service.js";
import {
  handleAdminDownloadInvoicePdf,
  handleAdminListInvoices,
  handleAdminResendInvoiceEmail,
  handleDownloadCustomerInvoicePdf,
  handleDownloadCustomerRefundPdf,
  handleGetCustomerInvoice,
  handleListCustomerInvoices,
  handleRazorpayWebhook,
} from "./cloudflare-worker-verification-reference.js";

function createMockKv() {
  const store = new Map();
  return {
    async get(key, type) {
      if (!store.has(key)) return null;
      const val = store.get(key);
      if (type === "json") return JSON.parse(val);
      return val;
    },
    async put(key, value) {
      store.set(key, typeof value === "string" ? value : String(value));
    },
    async delete(key) {
      store.delete(key);
    },
    _dump() {
      return store;
    },
  };
}

function hmacHex(secret, body) {
  return crypto.createHmac("sha256", secret).update(body).digest("hex");
}

function makeEnv(overrides = {}) {
  return {
    SUBSCRIPTIONS_KV: createMockKv(),
    FIREBASE_PROJECT_ID: "gen-lang-client-0843144820",
    RAZORPAY_KEY_ID: "rzp_test_key",
    RAZORPAY_KEY_SECRET: "rzp_test_secret_12345",
    RAZORPAY_WEBHOOK_SECRET: "whsec_test_99999",
    RAZORPAY_CURRENCY: "INR",
    PAYMENTS_ADMIN_SECRET: "adm_secret_super_strong_key",
    COMPANY_BRAND_NAME: "VEYRA",
    COMPANY_LEGAL_NAME: "AURA COMMUNITY ACT",
    COMPANY_WEBSITE: "https://veyra.auracommunityact.me",
    COMPANY_SUPPORT_EMAIL: "support@auracommunityact.me",
    ...overrides,
  };
}

function assertValidPdfStructure(pdfBytes) {
  assert.ok(pdfBytes instanceof Uint8Array);
  assert.ok(pdfBytes.length > 1200, `PDF should be non-trivial, got ${pdfBytes.length} bytes`);
  const text = Buffer.from(pdfBytes).toString("latin1");
  assert.ok(text.startsWith("%PDF-1.4\n"), "Missing %PDF-1.4 header");
  assert.ok(text.trimEnd().endsWith("%%EOF"), "Missing %%EOF trailer");
  assert.ok(text.includes("/MediaBox [0 0 595.28 841.89]"), "Must be A4 portrait");

  // Verify xref byte offsets match actual object start positions
  const startXrefMatch = text.match(/startxref\n(\d+)\n%%EOF/);
  assert.ok(startXrefMatch, "Missing startxref pointer");
  const xrefPos = Number(startXrefMatch[1]);
  assert.equal(text.slice(xrefPos, xrefPos + 5), "xref\n", "startxref does not point to xref table");

  const xrefSection = text.slice(xrefPos).split("trailer")[0];
  const lines = xrefSection.trim().split("\n");
  const entries = lines.slice(2); // skip "xref" and "0 N"
  assert.equal(entries.length, 8, "Expected 8 xref entries (0 + 7 objects)");
  for (let objNum = 1; objNum <= 7; objNum++) {
    const offset = Number(entries[objNum].slice(0, 10));
    const expectedPrefix = `${objNum} 0 obj\n`;
    const actualSlice = text.slice(offset, offset + expectedPrefix.length);
    assert.equal(actualSlice, expectedPrefix, `xref offset mismatch for object ${objNum}`);
  }
  return text;
}

test("formatAmountDigits formats Indian and USD grouping accurately", () => {
  assert.equal(formatAmountDigits(49900, "INR"), "499.00");
  assert.equal(formatAmountDigits(129900, "INR"), "1,299.00");
  assert.equal(formatAmountDigits(123456789, "INR"), "12,34,567.89");
  assert.equal(formatAmountDigits(4999, "USD"), "49.99");
});

test("PDF renders traditional Namecheap-style layout with VEYRA branding and zero Namecheap text", () => {
  const env = makeEnv();
  const company = getCompanyConfig(env);
  const invoice = {
    invoice_id: "inv_VEY2026000001_ab1234",
    invoice_number: "VEY-2026-000001",
    order_number: "ORD-2026-000001",
    status: "PAID",
    currency: "INR",
    company,
    customer: {
      name: "Asha Rao",
      email: "asha@example.com",
      billing_address: "12 MG Road, Bengaluru, KA",
    },
    payment_source: "Razorpay (UPI)",
    order_date: Date.UTC(2026, 4, 10, 10, 30, 0),
    created_at: Date.UTC(2026, 4, 10, 10, 30, 5),
    subtotal_subunits: 49900,
    setup_fee_subunits: 0,
    discount_subunits: 0,
    tax_amount_subunits: 0,
    initial_charge_subunits: 49900,
    final_cost_subunits: 49900,
    total_subunits: 49900,
    total_refund_subunits: 0,
    line_items: [
      {
        type: "PURCHASE",
        name: "VEYRA Premium (Monthly)",
        qty: 1,
        duration: "1 Month",
        unit_price_subunits: 49900,
        subtotal_subunits: 49900,
      },
    ],
    order_reference: "order_TEST12345678",
    razorpay_payment_id: "pay_TEST12345678",
    razorpay_order_id: "order_TEST12345678",
    transaction_reference: "UPI1234567890",
    approval_status: "Payment Captured & Verified",
  };

  const pdfBytes = generateInvoicePdfBytes(invoice);
  const text = assertValidPdfStructure(pdfBytes);

  assert.ok(text.includes("(VEYRA)"), "Must include VEYRA brand");
  assert.ok(text.includes("(AURA COMMUNITY ACT)"), "Must include AURA COMMUNITY ACT legal name");
  assert.ok(text.includes("(INVOICE / RECEIPT)"), "Must use INVOICE / RECEIPT when GSTIN unset");
  assert.ok(text.includes("(Order Information)"), "Must include Order Information section");
  assert.ok(text.includes("(Purchase Details)"), "Must include Purchase Details section");
  assert.ok(text.includes("(TYPE)") && text.includes("(SUB TOTAL)"), "Must include bordered table columns");
  assert.ok(text.includes("(PURCHASE)"), "Must include PURCHASE row type");
  assert.ok(text.includes("(499.00)"), "Must include calculated INR amount");
  assert.ok(text.includes("(Additional Transaction Details)"), "Must include bottom transaction section");
  assert.ok(text.includes("(pay_TEST12345678)"), "Must include Razorpay Payment ID");
  assert.ok(text.includes("No GST/VAT has been charged"), "Must transparently note no GST when unconfigured");
  assert.ok(!/namecheap/i.test(text), "Must NEVER mention Namecheap");
});

test("Tax breakdown omits GST when unconfigured and computes exact tax-inclusive GST when configured", () => {
  const noTaxEnv = makeEnv();
  const noTaxBreakdown = computeAmountBreakdown({
    totalSubunits: 49900,
    company: getCompanyConfig(noTaxEnv),
  });
  assert.equal(noTaxBreakdown.tax_amount_subunits, 0);
  assert.equal(noTaxBreakdown.tax_label, null);
  assert.equal(noTaxBreakdown.subtotal_subunits, 49900);

  const gstEnv = makeEnv({
    COMPANY_GSTIN: "29ABCDE1234F1Z5",
    TAX_RATE_PERCENT: "18",
    TAX_LABEL: "GST (18%)",
  });
  const gstCompany = getCompanyConfig(gstEnv);
  const gstBreakdown = computeAmountBreakdown({
    totalSubunits: 11800,
    company: gstCompany,
  });
  assert.equal(gstBreakdown.subtotal_subunits, 10000);
  assert.equal(gstBreakdown.tax_amount_subunits, 1800);
  assert.equal(gstBreakdown.tax_label, "GST (18%)");
  assert.equal(gstBreakdown.subtotal_subunits + gstBreakdown.tax_amount_subunits, 11800);

  const pdfText = assertValidPdfStructure(
    generateInvoicePdfBytes({
      invoice_number: "VEY-2026-000009",
      order_number: "ORD-2026-000009",
      status: "PAID",
      currency: "INR",
      company: gstCompany,
      customer: { name: "Test", email: "t@example.com" },
      subtotal_subunits: gstBreakdown.subtotal_subunits,
      tax_amount_subunits: gstBreakdown.tax_amount_subunits,
      tax_label: gstBreakdown.tax_label,
      total_subunits: gstBreakdown.total_subunits,
      final_cost_subunits: gstBreakdown.total_subunits,
      initial_charge_subunits: gstBreakdown.total_subunits,
    })
  );
  assert.ok(pdfText.includes("(TAX INVOICE / RECEIPT)"));
  assert.ok(pdfText.includes("(29ABCDE1234F1Z5)"));
  assert.ok(pdfText.includes("(GST \\(18%\\))"));
});

test("Captured payment generates sequential unique invoices idempotently by payment_id", async () => {
  const env = makeEnv();
  const res1 = await issueInvoiceForCapturedPayment({
    env,
    uid: "user_alice",
    planKey: "monthly",
    source: "payment_link",
    sendEmail: true,
    payment: {
      id: "pay_ALICE000001",
      order_id: "order_ALICE0001",
      status: "captured",
      amount: 9900,
      currency: "INR",
      method: "upi",
      email: "alice@example.com",
      created_at: Math.floor(Date.UTC(2026, 4, 1) / 1000),
    },
  });

  assert.equal(res1.created, true);
  assert.equal(res1.duplicate, false);
  assert.equal(res1.invoice.invoice_number, "VEY-2026-000001");
  assert.equal(res1.invoice.status, INVOICE_STATUS.PAID);
  assert.equal(res1.invoice.email_delivery_status, "PENDING_EMAIL_CONFIG");

  // Duplicate webhook / retry for exact same payment_id MUST NOT create a second invoice
  const dup = await issueInvoiceForCapturedPayment({
    env,
    uid: "user_alice",
    planKey: "monthly",
    source: "payment_link",
    payment: {
      id: "pay_ALICE000001",
      status: "captured",
      amount: 9900,
      currency: "INR",
      email: "alice@example.com",
    },
  });
  assert.equal(dup.created, false);
  assert.equal(dup.duplicate, true);
  assert.equal(dup.invoice.invoice_id, res1.invoice.invoice_id);
  assert.equal(dup.invoice.invoice_number, "VEY-2026-000001");

  // Second distinct payment gets next sequential number
  const res2 = await issueInvoiceForCapturedPayment({
    env,
    uid: "user_bob",
    planKey: "yearly",
    source: "subscription",
    payment: {
      id: "pay_BOB00000002",
      status: "captured",
      amount: 99900,
      currency: "INR",
      method: "card",
      email: "bob@example.com",
      created_at: Math.floor(Date.UTC(2026, 4, 2) / 1000),
    },
  });
  assert.equal(res2.invoice.invoice_number, "VEY-2026-000002");

  // Non-captured payment strictly rejected by issueInvoiceForCapturedPayment
  await assert.rejects(
    () =>
      issueInvoiceForCapturedPayment({
        env,
        uid: "user_bob",
        payment: { id: "pay_NOTCAPTURED", status: "authorized", amount: 9900, currency: "INR" },
      }),
    /non-captured/i
  );
});

test("Failed and pending payments never produce PAID receipts", async () => {
  const env = makeEnv();
  const failed = await recordNonPaidInvoice({
    env,
    uid: "user_fail",
    planKey: "monthly",
    status: INVOICE_STATUS.FAILED,
    payment: {
      id: "pay_FAIL0000001",
      status: "failed",
      amount: 9900,
      currency: "INR",
      email: "fail@example.com",
      error_description: "Insufficient funds",
    },
  });
  assert.equal(failed.invoice.status, INVOICE_STATUS.FAILED);
  assert.equal(failed.invoice.final_cost_subunits, 0);
  const failedPdf = assertValidPdfStructure(failed.pdfBytes);
  assert.ok(failedPdf.includes("STATUS: FAILED"));
  assert.ok(!failedPdf.includes("STATUS: PAID"));

  const pending = await recordNonPaidInvoice({
    env,
    uid: "user_pend",
    planKey: "monthly",
    status: INVOICE_STATUS.PENDING,
    payment: {
      id: "pay_PEND0000001",
      status: "created",
      amount: 9900,
      currency: "INR",
      email: "pend@example.com",
    },
  });
  assert.equal(pending.invoice.status, INVOICE_STATUS.PENDING);
  const pendingPdf = assertValidPdfStructure(pending.pdfBytes);
  assert.ok(pendingPdf.includes("STATUS: PENDING"));
});

test("Partial and full refunds preserve original invoice PDF and create distinct REFUND_RECEIPT PDFs", async () => {
  const env = makeEnv();
  const issued = await issueInvoiceForCapturedPayment({
    env,
    uid: "user_refund",
    planKey: "yearly",
    payment: {
      id: "pay_REFUNDTEST1",
      order_id: "order_REFUND1",
      status: "captured",
      amount: 99900,
      currency: "INR",
      method: "upi",
      email: "refund@example.com",
      created_at: Math.floor(Date.UTC(2026, 5, 1) / 1000),
    },
  });

  const originalPdfBytesBefore = await getInvoicePdfBytes(env, issued.invoice);
  const originalShaBefore = crypto.createHash("sha256").update(originalPdfBytesBefore).digest("hex");

  // Partial refund: ₹300.00 of ₹999.00
  const partialRes = await applyRefundToInvoice({
    env,
    paymentId: "pay_REFUNDTEST1",
    refund: {
      id: "rfnd_PARTIAL0001",
      amount: 30000,
      currency: "INR",
      status: "processed",
      created_at: Math.floor(Date.UTC(2026, 5, 5) / 1000),
    },
  });
  assert.equal(partialRes.updated, true);
  assert.equal(partialRes.invoice.status, INVOICE_STATUS.PARTIALLY_REFUNDED);
  assert.equal(partialRes.invoice.total_refund_subunits, 30000);
  assert.equal(partialRes.invoice.final_cost_subunits, 69900);

  const partialPdfText = assertValidPdfStructure(partialRes.refundPdfBytes);
  assert.ok(partialPdfText.includes("(REFUND RECEIPT)"));
  assert.ok(partialPdfText.includes("(STATUS: PARTIALLY REFUNDED)"));
  assert.ok(partialPdfText.includes("(rfnd_PARTIAL0001)"));

  // Remaining full refund: ₹699.00
  const fullRes = await applyRefundToInvoice({
    env,
    paymentId: "pay_REFUNDTEST1",
    refund: {
      id: "rfnd_FULL0000002",
      amount: 69900,
      currency: "INR",
      status: "processed",
      created_at: Math.floor(Date.UTC(2026, 5, 6) / 1000),
    },
  });
  assert.equal(fullRes.invoice.status, INVOICE_STATUS.REFUNDED);
  assert.equal(fullRes.invoice.total_refund_subunits, 99900);
  assert.equal(fullRes.invoice.final_cost_subunits, 0);

  // Original invoice PDF MUST remain byte-for-byte identical
  const originalInvReloaded = await getInvoiceById(env, issued.invoice.invoice_id);
  const originalPdfBytesAfter = await getInvoicePdfBytes(env, originalInvReloaded);
  const originalShaAfter = crypto.createHash("sha256").update(originalPdfBytesAfter).digest("hex");
  assert.equal(originalShaAfter, originalShaBefore, "Original invoice PDF must never be overwritten by refund");

  // Refund PDFs remain retrievable separately
  const refundPdf2 = await getRefundPdfBytes(env, originalInvReloaded, "rfnd_FULL0000002");
  const refundPdf2Text = assertValidPdfStructure(refundPdf2);
  assert.ok(refundPdf2Text.includes("(STATUS: REFUNDED)"));
});

test("Customer ownership authorization and private PDF headers are strictly enforced", async () => {
  const env = makeEnv();
  const issued = await issueInvoiceForCapturedPayment({
    env,
    uid: "owner_uid",
    planKey: "monthly",
    payment: {
      id: "pay_OWNER000001",
      status: "captured",
      amount: 9900,
      currency: "INR",
      email: "owner@example.com",
    },
  });
  await applyRefundToInvoice({
    env,
    paymentId: "pay_OWNER000001",
    refund: { id: "rfnd_OWN000001", amount: 9900, status: "processed" },
  });

  const unauthVerifier = async () => null;
  const otherVerifier = async () => ({ uid: "other_uid", email: "other@example.com" });
  const ownerVerifier = async () => ({ uid: "owner_uid", email: "owner@example.com" });

  const req = new Request(`https://veyra-payments-api.auralearning.workers.dev/api/invoices/${issued.invoice.invoice_id}/pdf`);

  assert.equal((await handleListCustomerInvoices(req, env, unauthVerifier)).status, 401);
  assert.equal((await handleGetCustomerInvoice(req, env, issued.invoice.invoice_id, otherVerifier)).status, 403);
  assert.equal((await handleDownloadCustomerInvoicePdf(req, env, issued.invoice.invoice_id, otherVerifier)).status, 403);
  assert.equal((await handleDownloadCustomerRefundPdf(req, env, issued.invoice.invoice_id, "rfnd_OWN000001", otherVerifier)).status, 403);

  const okPdfResp = await handleDownloadCustomerInvoicePdf(req, env, issued.invoice.invoice_id, ownerVerifier);
  assert.equal(okPdfResp.status, 200);
  assert.equal(okPdfResp.headers.get("Content-Type"), "application/pdf");
  assert.equal(okPdfResp.headers.get("Cache-Control"), "private, no-store");
  assert.equal(okPdfResp.headers.get("X-Content-Type-Options"), "nosniff");
  assert.ok(okPdfResp.headers.get("Content-Disposition").includes("VEYRA-Invoice-VEY-2026-000001.pdf"));
  assertValidPdfStructure(new Uint8Array(await okPdfResp.arrayBuffer()));

  const okList = await (await handleListCustomerInvoices(req, env, ownerVerifier)).json();
  assert.equal(okList.count, 1);
  assert.equal(okList.invoices[0].invoice_number, "VEY-2026-000001");
});

test("Admin endpoints enforce PAYMENTS_ADMIN_SECRET, support search by email/invoice #, PDF download, and resend email", async () => {
  const env = makeEnv();
  const inv1 = await issueInvoiceForCapturedPayment({
    env,
    uid: "u1",
    planKey: "monthly",
    payment: { id: "pay_ADMIN000001", status: "captured", amount: 9900, currency: "INR", email: "meera@example.com" },
  });
  await issueInvoiceForCapturedPayment({
    env,
    uid: "u2",
    planKey: "yearly",
    payment: { id: "pay_ADMIN000002", status: "captured", amount: 99900, currency: "INR", email: "rohan@example.com" },
  });

  // Unconfigured secret fails closed with 503
  const noSecretEnv = makeEnv({ PAYMENTS_ADMIN_SECRET: "" });
  const unconfResp = await handleAdminListInvoices(
    new Request("https://veyra-payments-api.auralearning.workers.dev/api/admin/invoices"),
    noSecretEnv,
    new URL("https://veyra-payments-api.auralearning.workers.dev/api/admin/invoices")
  );
  assert.equal(unconfResp.status, 503);

  // Wrong secret returns 401
  const wrongResp = await handleAdminListInvoices(
    new Request("https://veyra-payments-api.auralearning.workers.dev/api/admin/invoices", {
      headers: { "X-Internal-Admin-Secret": "wrong_secret" },
    }),
    env,
    new URL("https://veyra-payments-api.auralearning.workers.dev/api/admin/invoices")
  );
  assert.equal(wrongResp.status, 401);

  // Search by email
  const searchUrl = new URL("https://veyra-payments-api.auralearning.workers.dev/api/admin/invoices?q=meera@example.com");
  const emailResp = await handleAdminListInvoices(
    new Request(searchUrl.toString(), { headers: { "X-Internal-Admin-Secret": env.PAYMENTS_ADMIN_SECRET } }),
    env,
    searchUrl
  );
  assert.equal(emailResp.status, 200);
  const emailBody = await emailResp.json();
  assert.equal(emailBody.count, 1);
  assert.equal(emailBody.invoices[0].customer_email, "meera@example.com");

  // Search by invoice number
  const byInvNum = await searchInvoicesForAdmin(env, { query: "VEY-2026-000002" });
  assert.equal(byInvNum.length, 1);
  assert.equal(byInvNum[0].customer_email, "rohan@example.com");

  // Admin PDF download
  const pdfResp = await handleAdminDownloadInvoicePdf(
    new Request("https://veyra-payments-api.auralearning.workers.dev/x", {
      headers: { "X-Internal-Admin-Secret": env.PAYMENTS_ADMIN_SECRET },
    }),
    env,
    inv1.invoice.invoice_id
  );
  assert.equal(pdfResp.status, 200);
  assertValidPdfStructure(new Uint8Array(await pdfResp.arrayBuffer()));

  // Resend email without RESEND_API_KEY honestly reports PENDING_EMAIL_CONFIG
  const resendUnconf = await (
    await handleAdminResendInvoiceEmail(
      new Request("https://veyra-payments-api.auralearning.workers.dev/x", {
        method: "POST",
        headers: { "X-Internal-Admin-Secret": env.PAYMENTS_ADMIN_SECRET },
      }),
      env,
      inv1.invoice.invoice_id
    )
  ).json();
  assert.equal(resendUnconf.email_delivery_status, "PENDING_EMAIL_CONFIG");
  assert.equal(resendUnconf.ok, false);

  // Resend email with Resend configured (mocked global.fetch) sends attachment base64 cleanly
  const originalFetch = globalThis.fetch;
  let capturedEmailPayload = null;
  globalThis.fetch = async (url, init) => {
    if (String(url).includes("api.resend.com/emails")) {
      capturedEmailPayload = JSON.parse(init.body);
      return new Response(JSON.stringify({ id: "email_msg_123" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }
    return originalFetch(url, init);
  };
  try {
    const emailEnv = {
      ...env,
      RESEND_API_KEY: "re_test_key",
      INVOICE_FROM_EMAIL: "billing@auracommunityact.me",
    };
    const resendOk = await resendInvoiceEmail(emailEnv, inv1.invoice.invoice_id);
    assert.equal(resendOk.ok, true);
    assert.equal(resendOk.email_delivery_status, "SENT");
    assert.ok(capturedEmailPayload);
    assert.equal(capturedEmailPayload.to[0], "meera@example.com");
    assert.equal(capturedEmailPayload.attachments[0].filename, "VEYRA-Invoice-VEY-2026-000001.pdf");
    const decodedPdf = Buffer.from(capturedEmailPayload.attachments[0].content, "base64");
    assertValidPdfStructure(new Uint8Array(decodedPdf));
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Webhook payment.failed creates FAILED invoice and refund.processed updates invoice status", async () => {
  const env = makeEnv();
  await env.SUBSCRIPTIONS_KV.put(
    "email_to_uid:hook@example.com",
    JSON.stringify({ uid: "hook_uid", email: "hook@example.com" })
  );

  // 1. payment.failed webhook
  const failBody = JSON.stringify({
    event: "payment.failed",
    payload: {
      payment: {
        entity: {
          id: "pay_HOOKFAIL001",
          amount: 9900,
          currency: "INR",
          email: "hook@example.com",
          status: "failed",
          error_description: "Card declined",
        },
      },
    },
  });
  const failReq = new Request("https://veyra-payments-api.auralearning.workers.dev/api/webhooks/razorpay", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "X-Razorpay-Signature": hmacHex(env.RAZORPAY_WEBHOOK_SECRET, failBody),
      "x-razorpay-event-id": "evt_fail_1",
    },
    body: failBody,
  });
  assert.equal((await handleRazorpayWebhook(failReq, env)).status, 200);
  const afterFail = await searchInvoicesForAdmin(env, { query: "pay_HOOKFAIL001" });
  assert.equal(afterFail.length, 1);
  assert.equal(afterFail[0].status, "FAILED");

  // 2. Seed captured invoice then fire refund.processed webhook
  await issueInvoiceForCapturedPayment({
    env,
    uid: "hook_uid",
    planKey: "monthly",
    payment: {
      id: "pay_HOOKREF0001",
      status: "captured",
      amount: 9900,
      currency: "INR",
      email: "hook@example.com",
    },
  });

  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    const u = String(url);
    if (u.includes("/payments/pay_HOOKREF0001")) {
      return new Response(
        JSON.stringify({
          id: "pay_HOOKREF0001",
          status: "refunded",
          amount: 9900,
          currency: "INR",
          method: "upi",
          email: "hook@example.com",
        }),
        { status: 200 }
      );
    }
    if (u.includes("/refunds/rfnd_HOOKREF01")) {
      return new Response(
        JSON.stringify({
          id: "rfnd_HOOKREF01",
          payment_id: "pay_HOOKREF0001",
          amount: 9900,
          currency: "INR",
          status: "processed",
        }),
        { status: 200 }
      );
    }
    return new Response("not found", { status: 404 });
  };
  try {
    const refBody = JSON.stringify({
      event: "refund.processed",
      payload: {
        refund: {
          entity: {
            id: "rfnd_HOOKREF01",
            payment_id: "pay_HOOKREF0001",
            amount: 9900,
            currency: "INR",
            status: "processed",
          },
        },
      },
    });
    const refReq = new Request("https://veyra-payments-api.auralearning.workers.dev/api/webhooks/razorpay", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Razorpay-Signature": hmacHex(env.RAZORPAY_WEBHOOK_SECRET, refBody),
        "x-razorpay-event-id": "evt_refund_1",
      },
      body: refBody,
    });
    assert.equal((await handleRazorpayWebhook(refReq, env)).status, 200);
    const afterRef = await searchInvoicesForAdmin(env, { query: "pay_HOOKREF0001" });
    assert.equal(afterRef.length, 1);
    assert.equal(afterRef[0].status, "REFUNDED");
    assert.equal(afterRef[0].refund_count, 1);
  } finally {
    globalThis.fetch = originalFetch;
  }
});
