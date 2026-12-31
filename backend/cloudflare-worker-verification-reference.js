/**
 * VEYRA Browser — Cloudflare Workers Razorpay Payment Links Backend & Webhook Handler
 * Publisher: Aura Community ACT
 * Worker URL: https://veyra-payments-api.auralearning.workers.dev
 * Firebase Project ID: gen-lang-client-0843144820
 *
 * Billing Model:
 *   - Regular Razorpay Payment Links ONLY (Manual renewal only — NO automatic recurring billing).
 *   - Monthly Premium: https://rzp.io/rzp/r4S9hTKY (30 days validity)
 *   - Yearly Premium:  https://rzp.io/rzp/dQdoEXA  (365 days validity)
 *   - Early renewals extend the existing active expiry timestamp rather than resetting it.
 *
 * Required Cloudflare Worker Secrets & Variables (configure via `wrangler secret put` & `wrangler.toml`):
 *   Secrets (NEVER expose in Android APK):
 *     - RAZORPAY_KEY_ID                    (Live Key ID: rzp_live_...)
 *     - RAZORPAY_KEY_SECRET                (Live Key Secret — server-side ONLY)
 *     - RAZORPAY_WEBHOOK_SECRET            (Webhook Secret from Razorpay Dashboard -> Webhooks)
 *
 *   Environment Variables (wrangler.toml [vars] or Worker Settings):
 *     - FIREBASE_PROJECT_ID                ("gen-lang-client-0843144820")
 *     - RAZORPAY_MONTHLY_PAYMENT_LINK_ID   (Razorpay Payment Link ID `plink_...` for https://rzp.io/rzp/r4S9hTKY)
 *     - RAZORPAY_YEARLY_PAYMENT_LINK_ID    (Razorpay Payment Link ID `plink_...` for https://rzp.io/rzp/dQdoEXA)
 *     - RAZORPAY_MONTHLY_AMOUNT_SUBUNITS   (Expected Monthly amount in paise/subunits, e.g. "9900" for ₹99)
 *     - RAZORPAY_YEARLY_AMOUNT_SUBUNITS    (Expected Yearly amount in paise/subunits, e.g. "99900" for ₹999)
 *     - RAZORPAY_CURRENCY                  (Expected ISO-4217 currency, default "INR")
 *
 *   Existing Storage Binding (reused — no duplicate tables created):
 *     - SUBSCRIPTIONS_KV                   (Cloudflare KV Namespace storing `user_sub:<uid>`,
 *                                           `payment_processed:<payment_id>`, `webhook_seen:<event_id>`,
 *                                           `intent:<intent_id>`, and `email_to_uid:<email>`)
 *
 * Supported Routes:
 *   - GET  /health
 *   - POST /api/auth/verify
 *   - GET  /api/subscriptions/plans   (alias: GET  /api/payment-links/plans)
 *   - POST /api/payment-links/initiate
 *   - POST /api/payment-links/verify
 *   - GET  /api/subscriptions/status  (alias: GET  /api/premium/status)
 *   - POST /api/webhooks/razorpay
 */

import {
  applyRefundToInvoice,
  buildInvoiceSummary,
  getInvoiceById,
  getInvoicePdfBytes,
  getRefundPdfBytes,
  INVOICE_STATUS,
  issueInvoiceForCapturedPayment,
  listInvoicesForUser,
  recordNonPaidInvoice,
  resendInvoiceEmail,
  searchInvoicesForAdmin,
} from "./veyra-invoice-service.js";

const DAY_MS = 24 * 60 * 60 * 1000;
const MAX_HISTORY_ENTRIES = 50;
const FIREBASE_JWKS_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const PAYMENT_ID_PATTERN = /^pay_[A-Za-z0-9]{8,40}$/;
const SUBSCRIPTION_ID_PATTERN = /^sub_[A-Za-z0-9]{8,40}$/;
const REFUND_ID_PATTERN = /^rfnd_[A-Za-z0-9]{8,40}$/;
const INVOICE_ID_PATTERN = /^inv_[A-Za-z0-9_-]{6,80}$/;
const SIGNATURE_HEX_PATTERN = /^[a-fA-F0-9]{64}$/;

export const PREMIUM_PLANS = {
  monthly: {
    key: "monthly",
    display_name: "Monthly Premium",
    plan_id: "plan_UAhPh8vJKD9Q12",
    payment_link_url: "https://rzp.io/rzp/r4S9hTKY",
    short_code: "r4S9hTKY",
    validity_days: 30,
    validity_ms: 30 * DAY_MS,
    interval: "monthly",
    default_total_count: 120,
    manual_renewal: true,
    auto_renew: false,
  },
  yearly: {
    key: "yearly",
    display_name: "Yearly Premium",
    plan_id: "plan_UAhRPaNcy1lpQh",
    payment_link_url: "https://rzp.io/rzp/dQdoEXA",
    short_code: "dQdoEXA",
    validity_days: 365,
    validity_ms: 365 * DAY_MS,
    interval: "yearly",
    default_total_count: 10,
    manual_renewal: true,
    auto_renew: false,
  },
};

export const CANONICAL_SUBSCRIPTION_STATUSES = new Set([
  "free",
  "pending",
  "active",
  "authentication_required",
  "payment_failed",
  "cancelled",
  "expired",
  "halted",
  "past_due",
]);

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
  });
}

function toHex(arrayBuffer) {
  return [...new Uint8Array(arrayBuffer)]
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function timingSafeEqualHex(aHex, bHex) {
  if (typeof aHex !== "string" || typeof bHex !== "string") return false;
  const a = aHex.trim().toLowerCase();
  const b = bHex.trim().toLowerCase();
  if (a.length === 0 || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function computeHmacSha256Hex(secret, message) {
  const encoder = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuffer = await crypto.subtle.sign("HMAC", key, encoder.encode(message));
  return toHex(sigBuffer);
}

/**
 * Verifies Razorpay Subscriptions payment signature:
 *   HMAC-SHA256(razorpay_payment_id + "|" + razorpay_subscription_id, RAZORPAY_KEY_SECRET)
 */
export async function verifySubscriptionSignature({
  paymentId,
  subscriptionId,
  signature,
  keySecret,
}) {
  if (!keySecret || typeof keySecret !== "string") return false;
  if (!PAYMENT_ID_PATTERN.test(String(paymentId || "").trim())) return false;
  if (!SUBSCRIPTION_ID_PATTERN.test(String(subscriptionId || "").trim())) return false;
  if (!SIGNATURE_HEX_PATTERN.test(String(signature || "").trim())) return false;

  const expected = await computeHmacSha256Hex(
    keySecret,
    `${String(paymentId).trim()}|${String(subscriptionId).trim()}`
  );
  return timingSafeEqualHex(expected, String(signature).trim());
}

function base64UrlToUint8Array(base64Url) {
  const normalized = base64Url.replace(/-/g, "+").replace(/_/g, "/");
  const padding = normalized.length % 4 === 0 ? "" : "=".repeat(4 - (normalized.length % 4));
  const binary = atob(normalized + padding);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function normalizeEmail(raw) {
  if (typeof raw !== "string") return null;
  const clean = raw.trim().toLowerCase();
  return clean.includes("@") && clean.length >= 5 ? clean : null;
}

function normalizePlanKey(raw) {
  const value = typeof raw === "string" ? raw.trim().toLowerCase() : "";
  if (
    value === "monthly" ||
    value === "r4s9htky" ||
    value === PREMIUM_PLANS.monthly.plan_id.toLowerCase()
  ) {
    return "monthly";
  }
  if (
    value === "yearly" ||
    value === "annual" ||
    value === "dqdoexa" ||
    value === PREMIUM_PLANS.yearly.plan_id.toLowerCase()
  ) {
    return "yearly";
  }
  return null;
}

function parsePositiveIntEnv(value) {
  if (value === undefined || value === null || value === "") return null;
  const parsed = Number.parseInt(String(value).trim(), 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : null;
}

function getExpectedCurrency(env) {
  return (env.RAZORPAY_CURRENCY || "INR").trim().toUpperCase();
}

function getPlanEnvConfig(env, planKey) {
  const base = PREMIUM_PLANS[planKey];
  if (!base) return null;
  if (planKey === "monthly") {
    return {
      ...base,
      planId: (env.RAZORPAY_MONTHLY_PLAN_ID || base.plan_id).trim(),
      totalCount: parsePositiveIntEnv(env.RAZORPAY_MONTHLY_TOTAL_COUNT) ?? base.default_total_count,
      expectedLinkId: (env.RAZORPAY_MONTHLY_PAYMENT_LINK_ID || "").trim() || null,
      expectedAmountSubunits: parsePositiveIntEnv(env.RAZORPAY_MONTHLY_AMOUNT_SUBUNITS),
      expectedCurrency: getExpectedCurrency(env),
    };
  }
  return {
    ...base,
    planId: (env.RAZORPAY_YEARLY_PLAN_ID || base.plan_id).trim(),
    totalCount: parsePositiveIntEnv(env.RAZORPAY_YEARLY_TOTAL_COUNT) ?? base.default_total_count,
    expectedLinkId: (env.RAZORPAY_YEARLY_PAYMENT_LINK_ID || "").trim() || null,
    expectedAmountSubunits: parsePositiveIntEnv(env.RAZORPAY_YEARLY_AMOUNT_SUBUNITS),
    expectedCurrency: getExpectedCurrency(env),
  };
}

function resolvePlanKeyByPlanId(env, planId) {
  const clean = String(planId || "").trim();
  if (!clean) return null;
  const monthlyCfg = getPlanEnvConfig(env, "monthly");
  const yearlyCfg = getPlanEnvConfig(env, "yearly");
  if (clean === monthlyCfg.planId || clean === PREMIUM_PLANS.monthly.plan_id) return "monthly";
  if (clean === yearlyCfg.planId || clean === PREMIUM_PLANS.yearly.plan_id) return "yearly";
  return null;
}

function epochSecToMs(value) {
  if (typeof value !== "number" || !Number.isFinite(value) || value <= 0) return null;
  return value > 10_000_000_000 ? Math.floor(value) : Math.floor(value * 1000);
}

export function mapRazorpaySubscriptionStatus(rawStatus, currentEndMs = null, nowMs = Date.now()) {
  const s = String(rawStatus || "").trim().toLowerCase();
  switch (s) {
    case "active":
      if (currentEndMs !== null && currentEndMs <= nowMs) return "expired";
      return "active";
    case "authenticated":
      return "authentication_required";
    case "created":
    case "pending_verification":
      return "pending";
    case "pending":
      return "past_due";
    case "halted":
      return "halted";
    case "cancelled":
    case "canceled":
      return "cancelled";
    case "completed":
    case "expired":
      return "expired";
    case "paused":
      return "cancelled";
    case "payment_failed":
    case "failed":
      return "payment_failed";
    case "past_due":
      return "past_due";
    case "authentication_required":
      return "authentication_required";
    case "free":
      return "free";
    default:
      return CANONICAL_SUBSCRIPTION_STATUSES.has(s) ? s : "pending";
  }
}

function classifyRazorpayHttpStatus(status) {
  if (status === 401 || status === 403) return "auth_failed";
  if (status === 404) return "not_found";
  if (status === 429) return "rate_limited";
  if (status === 400) return "bad_request";
  if (status >= 500) return "upstream_error";
  return "http_error";
}

class RazorpayApiError extends Error {
  constructor(status, category, errorCode = null, message = null) {
    super(message || `Razorpay API error (${status ?? category})`);
    this.name = "RazorpayApiError";
    this.status = typeof status === "number" ? status : null;
    this.category = category;
    this.errorCode = errorCode;
  }
}

function parsePositiveAmountSubunits(value) {
  if (typeof value === "number" && Number.isFinite(value) && value > 0) {
    return Math.round(value);
  }
  if (typeof value === "string" && /^\d+$/.test(value.trim())) {
    const parsed = Number.parseInt(value.trim(), 10);
    return Number.isFinite(parsed) && parsed > 0 ? parsed : null;
  }
  return null;
}

/**
 * Extracts pricing strictly from Razorpay GET /v1/plans/{plan_id} response.item.
 * Per Razorpay Plan API docs, pricing lives under response.item.amount (or item.unit_amount)
 * and response.item.currency — never top-level response.amount/response.currency.
 */
export function extractRazorpayPlanPricing(planApi) {
  const item = planApi?.item;
  const amount =
    parsePositiveAmountSubunits(item?.amount) ??
    parsePositiveAmountSubunits(item?.unit_amount) ??
    null;
  const currency =
    typeof item?.currency === "string" && item.currency.trim().length > 0
      ? item.currency.trim().toUpperCase()
      : null;
  const period =
    typeof planApi?.period === "string" && planApi.period.trim().length > 0
      ? planApi.period.trim().toLowerCase()
      : null;
  return { amount, currency, period };
}

function safeLogRazorpayFailure(context, err) {
  const status = err instanceof RazorpayApiError ? err.status : null;
  const category = err instanceof RazorpayApiError ? err.category : "network_error";
  const errorCode = err instanceof RazorpayApiError ? err.errorCode : null;
  // Never log credentials, Authorization headers, or sensitive response headers/bodies
  console.error(
    JSON.stringify({
      event: "razorpay_plan_fetch_failed",
      ...context,
      http_status: status,
      error_category: category,
      ...(errorCode ? { error_code: errorCode } : {}),
    })
  );
  return category;
}

function razorpayAuthHeader(env) {
  const keyId = typeof env.RAZORPAY_KEY_ID === "string" ? env.RAZORPAY_KEY_ID.trim() : "";
  const keySecret = typeof env.RAZORPAY_KEY_SECRET === "string" ? env.RAZORPAY_KEY_SECRET.trim() : "";
  if (!keyId || !keySecret) {
    throw new RazorpayApiError(
      503,
      "credentials_missing",
      null,
      "Razorpay server credentials are not configured."
    );
  }
  const credentials = btoa(`${keyId}:${keySecret}`);
  return `Basic ${credentials}`;
}

async function fetchRazorpayJson(env, path, options = {}) {
  const method = options.method || "GET";
  const init = {
    method,
    headers: {
      Authorization: razorpayAuthHeader(env),
      "Content-Type": "application/json",
    },
  };
  if (options.body !== undefined) {
    init.body = JSON.stringify(options.body);
  }
  let res;
  try {
    res = await fetch(`https://api.razorpay.com/v1${path}`, init);
  } catch {
    throw new RazorpayApiError(null, "network_error", null, "Network error calling Razorpay API.");
  }
  const text = await res.text();
  if (!res.ok) {
    let safeErrorCode = null;
    try {
      const parsed = text ? JSON.parse(text) : null;
      if (typeof parsed?.error?.code === "string" && /^[A-Z0-9_]{2,64}$/i.test(parsed.error.code)) {
        safeErrorCode = parsed.error.code;
      }
    } catch {
      safeErrorCode = null;
    }
    throw new RazorpayApiError(
      res.status,
      classifyRazorpayHttpStatus(res.status),
      safeErrorCode,
      `Razorpay API error (${res.status})`
    );
  }
  return text ? JSON.parse(text) : {};
}

/**
 * Cryptographically verifies Firebase Auth ID Tokens (RS256) against Google's official JWKS.
 */
export async function verifyFirebaseIdToken(request, env) {
  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) return null;
  const token = authHeader.slice(7).trim();
  const parts = token.split(".");
  if (parts.length !== 3) return null;

  try {
    const header = JSON.parse(new TextDecoder().decode(base64UrlToUint8Array(parts[0])));
    const payload = JSON.parse(new TextDecoder().decode(base64UrlToUint8Array(parts[1])));
    const signatureBytes = base64UrlToUint8Array(parts[2]);

    const projectId = (env.FIREBASE_PROJECT_ID || "gen-lang-client-0843144820").trim();
    const nowSec = Math.floor(Date.now() / 1000);
    if (header.alg !== "RS256" || !header.kid) return null;
    if (payload.aud !== projectId) return null;
    if (payload.iss !== `https://securetoken.google.com/${projectId}`) return null;
    if (typeof payload.sub !== "string" || payload.sub.length === 0) return null;
    if (typeof payload.exp !== "number" || payload.exp <= nowSec) return null;
    if (typeof payload.iat !== "number" || payload.iat > nowSec + 300) return null;

    // Cache Google JWKS in KV for 1 hour to minimize latency
    let jwks = env.SUBSCRIPTIONS_KV
      ? await env.SUBSCRIPTIONS_KV.get("cache:firebase_jwks_v1", "json")
      : null;
    let jwk = jwks?.keys?.find((k) => k.kid === header.kid);
    if (!jwk) {
      const res = await fetch(FIREBASE_JWKS_URL);
      if (!res.ok) return null;
      jwks = await res.json();
      if (env.SUBSCRIPTIONS_KV) {
        await env.SUBSCRIPTIONS_KV.put("cache:firebase_jwks_v1", JSON.stringify(jwks), {
          expirationTtl: 3600,
        });
      }
      jwk = jwks?.keys?.find((k) => k.kid === header.kid);
    }
    if (!jwk) return null;

    const cryptoKey = await crypto.subtle.importKey(
      "jwk",
      jwk,
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["verify"]
    );
    const signedData = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
    const valid = await crypto.subtle.verify(
      "RSASSA-PKCS1-v1_5",
      cryptoKey,
      signatureBytes,
      signedData
    );
    if (!valid) return null;

    return {
      uid: payload.sub,
      email: normalizeEmail(payload.email),
      emailVerified: Boolean(payload.email_verified),
      name: typeof payload.name === "string" ? payload.name : null,
    };
  } catch {
    return null;
  }
}

async function appendPaymentHistory(env, uid, entry) {
  if (!env.SUBSCRIPTIONS_KV || !uid || !entry?.payment_id) return [];
  const key = `sub_history:${uid}`;
  const existing = (await env.SUBSCRIPTIONS_KV.get(key, "json")) || [];
  const list = Array.isArray(existing) ? existing : [];
  const filtered = list.filter((item) => item?.payment_id !== entry.payment_id);
  const updated = [entry, ...filtered].slice(0, MAX_HISTORY_ENTRIES);
  await env.SUBSCRIPTIONS_KV.put(key, JSON.stringify(updated));
  return updated;
}

async function getPaymentHistory(env, uid) {
  if (!env.SUBSCRIPTIONS_KV || !uid) return [];
  const existing = await env.SUBSCRIPTIONS_KV.get(`sub_history:${uid}`, "json");
  return Array.isArray(existing) ? existing : [];
}

/**
 * Pure helper computing new Premium activation & expiry timestamps.
 * - Monthly: +30 days
 * - Yearly:  +365 days
 * - Early renewal: extends existing active expiry timestamp rather than resetting it!
 */
export function computePremiumValidityWindow(existingRecord, planKey, nowMs = Date.now()) {
  const plan = PREMIUM_PLANS[planKey];
  if (!plan) {
    throw new Error(`Unsupported premium plan: ${planKey}`);
  }
  const existingExpiry =
    typeof existingRecord?.expires_at === "number"
      ? existingRecord.expires_at
      : typeof existingRecord?.current_end === "number"
        ? existingRecord.current_end * 1000
        : null;

  const isActiveEarlyRenewal =
    Boolean(existingRecord?.verified) &&
    existingExpiry !== null &&
    existingExpiry > nowMs;

  if (isActiveEarlyRenewal) {
    return {
      activated_at: existingRecord.activated_at || nowMs,
      last_renewed_at: nowMs,
      expires_at: existingExpiry + plan.validity_ms,
      extended_from_existing_expiry: true,
    };
  }

  return {
    activated_at: nowMs,
    last_renewed_at: nowMs,
    expires_at: nowMs + plan.validity_ms,
    extended_from_existing_expiry: false,
  };
}

export function validateSubscriptionAgainstPlan({
  subscription,
  payment = null,
  planMeta = null,
  env,
  expectedPlanHint = null,
}) {
  if (!subscription || typeof subscription !== "object") {
    return { ok: false, reason: "Missing Razorpay subscription object." };
  }
  const subId = String(subscription.id || "").trim();
  if (!SUBSCRIPTION_ID_PATTERN.test(subId)) {
    return { ok: false, reason: "Invalid Razorpay subscription ID." };
  }

  const planId = String(subscription.plan_id || "").trim();
  const matchedPlanKey = resolvePlanKeyByPlanId(env, planId);
  if (!matchedPlanKey) {
    return {
      ok: false,
      reason: "Subscription does not belong to an authorized VEYRA Monthly or Yearly plan.",
    };
  }
  if (expectedPlanHint && matchedPlanKey !== expectedPlanHint) {
    return {
      ok: false,
      reason: `Subscription belongs to '${matchedPlanKey}', not '${expectedPlanHint}'.`,
    };
  }

  const cfg = getPlanEnvConfig(env, matchedPlanKey);
  const extractedPlan = extractRazorpayPlanPricing(planMeta);

  if (payment) {
    const payStatus = String(payment.status || "").trim().toLowerCase();
    if (payStatus !== "captured") {
      return {
        ok: false,
        reason: `Payment status is '${payStatus || "unknown"}'; only captured payments can activate Premium.`,
      };
    }

    const expectedCurrency = String(extractedPlan.currency || cfg.expectedCurrency).toUpperCase();
    const actualCurrency = String(payment.currency || "").trim().toUpperCase();
    if (!actualCurrency || actualCurrency !== expectedCurrency) {
      return {
        ok: false,
        reason: `Currency mismatch: expected ${expectedCurrency}, got ${actualCurrency || "none"}.`,
      };
    }

    const planAmount = extractedPlan.amount ?? cfg.expectedAmountSubunits;
    const actualAmount = Number(payment.amount);
    if (!planAmount || !Number.isFinite(actualAmount) || actualAmount !== planAmount) {
      return {
        ok: false,
        reason: "Payment amount could not be verified against the configured plan price.",
      };
    }
  }

  return {
    ok: true,
    planKey: matchedPlanKey,
    planId: cfg.planId,
    subscriptionId: subId,
    amountSubunits: payment
      ? Number(payment.amount)
      : extractedPlan.amount ?? cfg.expectedAmountSubunits ?? null,
    currency: payment
      ? String(payment.currency).toUpperCase()
      : String(extractedPlan.currency || cfg.expectedCurrency).toUpperCase(),
  };
}

/**
 * Resolves and strictly validates which Premium plan a Razorpay Payment + Payment Link belongs to.
 * Validates:
 *   1) Payment status === "captured"
 *   2) Payment Link identity matches configured Monthly (r4S9hTKY) or Yearly (dQdoEXA) link
 *   3) Currency matches expected ISO currency (default INR)
 *   4) Amount strictly matches expected plan amount (env or authoritative Payment Link amount)
 */
export function validatePaymentAgainstPlan({ payment, paymentLink, env, expectedPlanHint = null }) {
  if (!payment || typeof payment !== "object") {
    return { ok: false, reason: "Missing Razorpay payment object." };
  }
  const status = String(payment.status || "").toLowerCase();
  if (status !== "captured") {
    return {
      ok: false,
      reason: `Payment status is '${status || "unknown"}'; only captured payments can activate Premium.`,
    };
  }

  const shortUrl = String(
    paymentLink?.short_url ||
      payment?.notes?.payment_link_url ||
      payment?.notes?.short_url ||
      ""
  ).trim();
  const linkId = String(
    paymentLink?.id ||
      payment?.payment_link_id ||
      payment?.notes?.payment_link_id ||
      ""
  ).trim();

  const monthlyCfg = getPlanEnvConfig(env, "monthly");
  const yearlyCfg = getPlanEnvConfig(env, "yearly");

  let matchedPlan = null;
  const matchesLink = (cfg) => {
    if (cfg.expectedLinkId && linkId && linkId === cfg.expectedLinkId) return true;
    if (shortUrl && shortUrl.toLowerCase().includes(cfg.short_code.toLowerCase())) return true;
    return false;
  };

  if (matchesLink(monthlyCfg)) {
    matchedPlan = monthlyCfg;
  } else if (matchesLink(yearlyCfg)) {
    matchedPlan = yearlyCfg;
  } else {
    return {
      ok: false,
      reason:
        "Payment is not associated with an authorized VEYRA Monthly or Yearly Razorpay Payment Link.",
    };
  }

  if (expectedPlanHint && matchedPlan.key !== expectedPlanHint) {
    return {
      ok: false,
      reason: `Payment belongs to '${matchedPlan.key}', not '${expectedPlanHint}'.`,
    };
  }

  const expectedCurrency = matchedPlan.expectedCurrency;
  const actualCurrency = String(payment.currency || "").trim().toUpperCase();
  if (!actualCurrency || actualCurrency !== expectedCurrency) {
    return {
      ok: false,
      reason: `Currency mismatch: expected ${expectedCurrency}, got ${actualCurrency || "none"}.`,
    };
  }

  const actualAmount = Number(payment.amount);
  const authoritativeExpectedAmount =
    matchedPlan.expectedAmountSubunits ??
    (typeof paymentLink?.amount === "number" && paymentLink.amount > 0 ? paymentLink.amount : null);

  if (!authoritativeExpectedAmount || !Number.isFinite(actualAmount) || actualAmount <= 0) {
    return {
      ok: false,
      reason:
        "Expected plan amount is not configured or verifiable on the server (set RAZORPAY_MONTHLY_AMOUNT_SUBUNITS / RAZORPAY_YEARLY_AMOUNT_SUBUNITS).",
    };
  }
  if (actualAmount !== authoritativeExpectedAmount) {
    return {
      ok: false,
      reason: `Amount mismatch: expected ${authoritativeExpectedAmount}, got ${actualAmount}.`,
    };
  }

  return {
    ok: true,
    planKey: matchedPlan.key,
    paymentLinkId: linkId || matchedPlan.expectedLinkId || null,
    paymentLinkUrl: matchedPlan.payment_link_url,
    amountSubunits: actualAmount,
    currency: actualCurrency,
  };
}

function buildEntitlementPayload(uid, record, nowMs = Date.now(), paymentHistory = null) {
  if (!record) {
    return {
      uid,
      verified: false,
      is_premium: false,
      status: "free",
      auto_renew: false,
      renewal_mode: "automatic",
      payment_history: Array.isArray(paymentHistory) ? paymentHistory : [],
    };
  }

  const expiresAtMs =
    typeof record.expires_at === "number"
      ? record.expires_at
      : epochSecToMs(record.current_end);
  const activatedAtMs =
    typeof record.activated_at === "number"
      ? record.activated_at
      : epochSecToMs(record.current_start);
  const nextBillingAtMs =
    typeof record.next_billing_at === "number"
      ? record.next_billing_at
      : epochSecToMs(record.charge_at) ?? (record.auto_renew ? expiresAtMs : null);

  let status = mapRazorpaySubscriptionStatus(record.status || "free", expiresAtMs, nowMs);
  if (status === "active" && expiresAtMs !== null && expiresAtMs <= nowMs) {
    status = "expired";
  }

  const isCancelAtCycleEnd =
    Boolean(record.cancel_at_cycle_end) ||
    String(record.cancellation_status || "").toLowerCase() === "scheduled_at_cycle_end";

  const withinPaidGraceWindow =
    status === "cancelled" &&
    isCancelAtCycleEnd &&
    Boolean(record.verified) &&
    expiresAtMs !== null &&
    expiresAtMs > nowMs;

  const verified = Boolean(record.verified) && (status === "active" || withinPaidGraceWindow);
  const planKey = normalizePlanKey(record.plan);
  const planMeta = planKey ? PREMIUM_PLANS[planKey] : null;
  const isRecurring =
    record.renewal_mode === "automatic" ||
    (typeof record.subscription_id === "string" && record.subscription_id.startsWith("sub_"));
  const autoRenew =
    isRecurring &&
    Boolean(record.auto_renew) &&
    !isCancelAtCycleEnd &&
    status === "active";

  return {
    uid,
    verified,
    is_premium: verified,
    status,
    razorpay_status: record.razorpay_status || (verified ? "active" : status),
    plan: planKey,
    plan_id: record.plan_id || planMeta?.plan_id || null,
    subscription_id: record.subscription_id || null,
    short_url: record.short_url || null,
    payment_link_url: record.payment_link_url || planMeta?.payment_link_url || null,
    payment_link_id: record.payment_link_id || null,
    last_payment_id: record.last_payment_id || null,
    last_payment_status: record.last_payment_status || null,
    activated_at: activatedAtMs,
    next_billing_at: autoRenew ? nextBillingAtMs : null,
    expires_at: expiresAtMs,
    current_period_end: expiresAtMs,
    auto_renew: autoRenew,
    renewal_mode: isRecurring ? "automatic" : "manual",
    cancel_at_cycle_end: isCancelAtCycleEnd,
    cancellation_status:
      record.cancellation_status ||
      (status === "cancelled"
        ? isCancelAtCycleEnd
          ? "scheduled_at_cycle_end"
          : "cancelled"
        : "none"),
    cancelled_at: typeof record.cancelled_at === "number" ? record.cancelled_at : null,
    updated_at: record.updated_at || nowMs,
    payment_history: Array.isArray(paymentHistory) ? paymentHistory : [],
  };
}

/**
 * Atomically applies a verified, captured Razorpay Payment Link payment to a user's entitlement.
 */
async function applyVerifiedPaymentForUser({ env, uid, payment, validation }) {
  const paymentId = String(payment.id).trim();
  const processedKey = `payment_processed:${paymentId}`;

  const alreadyProcessed = await env.SUBSCRIPTIONS_KV.get(processedKey, "json");
  if (alreadyProcessed) {
    if (alreadyProcessed.uid && alreadyProcessed.uid !== uid) {
      return {
        conflict: true,
        error: "This payment has already been associated with a different account.",
      };
    }
    const existingRecord = await env.SUBSCRIPTIONS_KV.get(`user_sub:${uid}`, "json");
    return {
      duplicate: true,
      record: existingRecord,
    };
  }

  const existingRecord = (await env.SUBSCRIPTIONS_KV.get(`user_sub:${uid}`, "json")) || null;
  const nowMs = Date.now();
  const window = computePremiumValidityWindow(existingRecord, validation.planKey, nowMs);

  const updatedRecord = {
    uid,
    verified: true,
    status: "active",
    razorpay_status: "captured",
    plan: validation.planKey,
    plan_id: getPlanEnvConfig(env, validation.planKey)?.planId || null,
    subscription_id: existingRecord?.subscription_id || null,
    payment_link_id: validation.paymentLinkId,
    payment_link_url: validation.paymentLinkUrl,
    last_payment_id: paymentId,
    last_payment_status: "captured",
    last_amount_subunits: validation.amountSubunits,
    last_currency: validation.currency,
    activated_at: window.activated_at,
    last_renewed_at: window.last_renewed_at,
    expires_at: window.expires_at,
    next_billing_at: null,
    auto_renew: false,
    renewal_mode: "manual",
    cancel_at_cycle_end: false,
    cancellation_status: "none",
    updated_at: nowMs,
  };

  await Promise.all([
    env.SUBSCRIPTIONS_KV.put(
      processedKey,
      JSON.stringify({
        payment_id: paymentId,
        uid,
        plan: validation.planKey,
        amount: validation.amountSubunits,
        currency: validation.currency,
        processed_at: nowMs,
        source: "payment_link",
      })
    ),
    env.SUBSCRIPTIONS_KV.put(`user_sub:${uid}`, JSON.stringify(updatedRecord)),
    env.SUBSCRIPTIONS_KV.delete(`user_pending_intent:${uid}`),
    appendPaymentHistory(env, uid, {
      payment_id: paymentId,
      subscription_id: null,
      plan: validation.planKey,
      amount: validation.amountSubunits,
      currency: validation.currency,
      status: "captured",
      paid_at: epochSecToMs(payment.created_at) || nowMs,
      source: "payment_link",
    }),
  ]);

  let issuedInvoice = null;
  try {
    const invoiceRes = await issueInvoiceForCapturedPayment({
      env,
      uid,
      payment,
      planKey: validation.planKey,
      customerEmail: normalizeEmail(payment?.email),
      source: "payment_link",
    });
    issuedInvoice = invoiceRes?.invoice || null;
  } catch (err) {
    console.error(
      JSON.stringify({
        event: "invoice_generation_failed",
        source: "payment_link",
        payment_id: paymentId,
        error_name: err?.name || "Error",
      })
    );
  }

  return {
    duplicate: false,
    extended: window.extended_from_existing_expiry,
    record: updatedRecord,
    invoice: issuedInvoice ? buildInvoiceSummary(issuedInvoice) : null,
  };
}

async function applyAuthoritativeSubscriptionState({
  env,
  uid,
  subscription,
  payment = null,
  planKey,
  planId,
  eventReason = "sync",
}) {
  const nowMs = Date.now();
  const subId = String(subscription.id).trim();
  const existingRecord = (await env.SUBSCRIPTIONS_KV.get(`user_sub:${uid}`, "json")) || null;

  const paymentId = payment?.id ? String(payment.id).trim() : null;
  if (paymentId) {
    const processedKey = `payment_processed:${paymentId}`;
    const already = await env.SUBSCRIPTIONS_KV.get(processedKey, "json");
    if (already && already.uid && already.uid !== uid) {
      return {
        conflict: true,
        error: "This payment has already been associated with a different account.",
      };
    }
    if (already && eventReason === "verify") {
      return {
        duplicate: true,
        record: existingRecord,
      };
    }
  }

  const rawStatus = String(subscription.status || "").trim().toLowerCase();
  const currentEndMs =
    epochSecToMs(subscription.current_end) ??
    epochSecToMs(subscription.end_at) ??
    (existingRecord?.subscription_id === subId ? existingRecord?.expires_at ?? null : null);
  const currentStartMs =
    epochSecToMs(subscription.current_start) ??
    epochSecToMs(subscription.start_at) ??
    (existingRecord?.subscription_id === subId ? existingRecord?.activated_at ?? null : null);
  const chargeAtMs = epochSecToMs(subscription.charge_at) ?? currentEndMs;

  let canonicalStatus = mapRazorpaySubscriptionStatus(rawStatus, currentEndMs, nowMs);
  if (eventReason === "payment_failed") {
    canonicalStatus = "payment_failed";
  }

  const isPaymentCaptured = String(payment?.status || "").toLowerCase() === "captured";
  const isActivated = canonicalStatus === "active" || isPaymentCaptured;
  const effectiveStatus =
    isPaymentCaptured && canonicalStatus === "pending" ? "active" : canonicalStatus;

  const planMeta = PREMIUM_PLANS[planKey];
  const resolvedExpiresAt =
    currentEndMs ??
    (isActivated ? (currentStartMs || nowMs) + (planMeta?.validity_ms || 30 * DAY_MS) : null);

  const isCancelled = effectiveStatus === "cancelled";
  const cancelAtCycleEnd = Boolean(
    subscription.cancel_at_cycle_end ||
      (isCancelled && existingRecord?.cancel_at_cycle_end) ||
      (isCancelled &&
        resolvedExpiresAt !== null &&
        resolvedExpiresAt > nowMs &&
        subscription.ended_at == null)
  );
  const autoRenew = effectiveStatus === "active" && !cancelAtCycleEnd;

  const updatedRecord = {
    ...(existingRecord || {}),
    uid,
    verified:
      isActivated &&
      (effectiveStatus === "active" ||
        (isCancelled && cancelAtCycleEnd && resolvedExpiresAt !== null && resolvedExpiresAt > nowMs)),
    status: effectiveStatus,
    razorpay_status: rawStatus || effectiveStatus,
    plan: planKey,
    plan_id: planId,
    subscription_id: subId,
    short_url: subscription.short_url || existingRecord?.short_url || null,
    last_payment_id: paymentId || existingRecord?.last_payment_id || null,
    last_payment_status: payment?.status
      ? String(payment.status).toLowerCase()
      : eventReason === "payment_failed"
        ? "failed"
        : existingRecord?.last_payment_status || null,
    last_amount_subunits:
      typeof payment?.amount === "number"
        ? payment.amount
        : existingRecord?.last_amount_subunits ?? null,
    last_currency: payment?.currency
      ? String(payment.currency).toUpperCase()
      : existingRecord?.last_currency || getExpectedCurrency(env),
    activated_at: isActivated
      ? currentStartMs || existingRecord?.activated_at || nowMs
      : existingRecord?.activated_at || null,
    last_renewed_at: isPaymentCaptured ? nowMs : existingRecord?.last_renewed_at || null,
    next_billing_at: autoRenew ? chargeAtMs : null,
    expires_at: resolvedExpiresAt,
    auto_renew: autoRenew,
    renewal_mode: "automatic",
    cancel_at_cycle_end: cancelAtCycleEnd,
    cancellation_status: isCancelled
      ? cancelAtCycleEnd
        ? "scheduled_at_cycle_end"
        : "cancelled"
      : existingRecord?.cancellation_status === "scheduled_at_cycle_end" &&
          effectiveStatus === "active"
        ? "none"
        : existingRecord?.cancellation_status || "none",
    cancelled_at: isCancelled
      ? existingRecord?.cancelled_at || epochSecToMs(subscription.ended_at) || nowMs
      : null,
    previous_subscription_id:
      existingRecord?.subscription_id && existingRecord.subscription_id !== subId
        ? existingRecord.subscription_id
        : existingRecord?.previous_subscription_id || null,
    updated_at: nowMs,
  };

  const writes = [
    env.SUBSCRIPTIONS_KV.put(`user_sub:${uid}`, JSON.stringify(updatedRecord)),
    env.SUBSCRIPTIONS_KV.put(
      `sub_owner:${subId}`,
      JSON.stringify({
        uid,
        plan: planKey,
        plan_id: planId,
        email: normalizeEmail(subscription?.notes?.email || payment?.email) || null,
        updated_at: nowMs,
      })
    ),
  ];

  if (paymentId && payment) {
    if (isPaymentCaptured) {
      writes.push(
        env.SUBSCRIPTIONS_KV.put(
          `payment_processed:${paymentId}`,
          JSON.stringify({
            payment_id: paymentId,
            subscription_id: subId,
            uid,
            plan: planKey,
            amount: payment.amount ?? null,
            currency: payment.currency
              ? String(payment.currency).toUpperCase()
              : getExpectedCurrency(env),
            processed_at: nowMs,
            source: "subscription",
          })
        )
      );
    }
    writes.push(
      appendPaymentHistory(env, uid, {
        payment_id: paymentId,
        subscription_id: subId,
        plan: planKey,
        amount: typeof payment.amount === "number" ? payment.amount : null,
        currency: payment.currency
          ? String(payment.currency).toUpperCase()
          : getExpectedCurrency(env),
        status: String(payment.status || "unknown").toLowerCase(),
        paid_at: epochSecToMs(payment.created_at) || nowMs,
        source: "subscription",
      })
    );
  }

  await Promise.all(writes);

  let issuedInvoice = null;
  if (paymentId && payment) {
    const rawPayStatus = String(payment.status || "").toLowerCase();
    try {
      if (isPaymentCaptured) {
        const invRes = await issueInvoiceForCapturedPayment({
          env,
          uid,
          payment,
          subscription,
          planKey,
          customerEmail: normalizeEmail(payment?.email || subscription?.notes?.email),
          source: "subscription",
        });
        issuedInvoice = invRes?.invoice || null;
      } else if (rawPayStatus === "failed") {
        const invRes = await recordNonPaidInvoice({
          env,
          uid,
          payment,
          subscription,
          planKey,
          customerEmail: normalizeEmail(payment?.email || subscription?.notes?.email),
          status: INVOICE_STATUS.FAILED,
          source: "subscription",
        });
        issuedInvoice = invRes?.invoice || null;
      }
    } catch (err) {
      console.error(
        JSON.stringify({
          event: "invoice_generation_failed",
          source: "subscription",
          payment_id: paymentId,
          error_name: err?.name || "Error",
        })
      );
    }
  }

  return {
    duplicate: false,
    record: updatedRecord,
    invoice: issuedInvoice ? buildInvoiceSummary(issuedInvoice) : null,
  };
}

function hasCompletePlanPricing(plans) {
  return Boolean(
    plans?.monthly?.amount > 0 &&
      typeof plans.monthly.currency === "string" &&
      plans.monthly.currency.trim().length > 0 &&
      plans?.yearly?.amount > 0 &&
      typeof plans.yearly.currency === "string" &&
      plans.yearly.currency.trim().length > 0
  );
}

/**
 * 1. GET /api/subscriptions/plans (and /api/payment-links/plans)
 */
export async function handleGetPlans(env) {
  // v4 bypasses any previously cached null-pricing entries stored under v3
  const cacheKey = "cache:razorpay_plans_v4";
  if (env.SUBSCRIPTIONS_KV) {
    const cached = await env.SUBSCRIPTIONS_KV.get(cacheKey, "json");
    if (hasCompletePlanPricing(cached)) {
      return jsonResponse({ plans: cached, payment_mode: "LIVE", renewal_mode: "automatic" });
    }
  }

  const fetchPlanPricing = async (planKey) => {
    const cfg = getPlanEnvConfig(env, planKey);
    let amount = cfg.expectedAmountSubunits;
    let currency = cfg.expectedCurrency;
    let billingPeriod = cfg.interval;
    let pricingError = null;

    const hasKeyId = typeof env.RAZORPAY_KEY_ID === "string" && env.RAZORPAY_KEY_ID.trim().length > 0;
    const hasKeySecret =
      typeof env.RAZORPAY_KEY_SECRET === "string" && env.RAZORPAY_KEY_SECRET.trim().length > 0;

    if (!hasKeyId || !hasKeySecret) {
      pricingError = safeLogRazorpayFailure(
        { plan: planKey, plan_id: cfg.planId },
        new RazorpayApiError(503, "credentials_missing")
      );
    } else {
      try {
        const planApi = await fetchRazorpayJson(env, `/plans/${encodeURIComponent(cfg.planId)}`);
        const extracted = extractRazorpayPlanPricing(planApi);
        if (extracted.amount !== null) {
          amount = extracted.amount;
        }
        if (extracted.currency !== null) {
          currency = extracted.currency;
        }
        if (extracted.period !== null) {
          billingPeriod = extracted.period;
        }
        if (extracted.amount === null || extracted.currency === null) {
          pricingError = safeLogRazorpayFailure(
            { plan: planKey, plan_id: cfg.planId },
            new RazorpayApiError(200, "invalid_plan_response")
          );
        }
      } catch (err) {
        const category = safeLogRazorpayFailure({ plan: planKey, plan_id: cfg.planId }, err);
        pricingError = category;

        // Avoid masking auth/credential failures with a doomed Payment Link call
        if (
          cfg.expectedLinkId &&
          category !== "auth_failed" &&
          category !== "credentials_missing"
        ) {
          try {
            const plink = await fetchRazorpayJson(
              env,
              `/payment_links/${encodeURIComponent(cfg.expectedLinkId)}`
            );
            const linkAmount = parsePositiveAmountSubunits(plink?.amount);
            if (linkAmount !== null) {
              amount = linkAmount;
            }
            if (typeof plink?.currency === "string" && plink.currency.trim()) {
              currency = plink.currency.trim().toUpperCase();
            }
            if (amount !== null && currency) {
              pricingError = null;
            }
          } catch (linkErr) {
            safeLogRazorpayFailure(
              { plan: planKey, plan_id: cfg.planId, fallback: "payment_link" },
              linkErr
            );
          }
        }
      }
    }

    return {
      plan: planKey,
      plan_id: cfg.planId,
      billing_period: billingPeriod,
      payment_link_url: cfg.payment_link_url,
      payment_link_id: cfg.expectedLinkId,
      validity_days: cfg.validity_days,
      manual_renewal: false,
      auto_renew: true,
      amount: amount ?? null,
      currency: amount ? currency : null,
      ...(amount ? {} : { pricing_error: pricingError || "unavailable" }),
    };
  };

  const [monthly, yearly] = await Promise.all([
    fetchPlanPricing("monthly"),
    fetchPlanPricing("yearly"),
  ]);
  const plans = { monthly, yearly };

  // Never cache null or incomplete pricing responses
  if (env.SUBSCRIPTIONS_KV && hasCompletePlanPricing(plans)) {
    await env.SUBSCRIPTIONS_KV.put(cacheKey, JSON.stringify(plans), { expirationTtl: 600 });
  }
  return jsonResponse({ plans, payment_mode: "LIVE", renewal_mode: "automatic" });
}

/**
 * 2. POST /api/auth/verify
 * Verifies the Firebase ID Token and registers the verified email -> UID lookup in KV
 * so Razorpay Payment Link webhooks securely map back to this account.
 */
export async function handleVerifyAuth(request, env, authVerifier = verifyFirebaseIdToken) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  if (verifiedUser.email && env.SUBSCRIPTIONS_KV) {
    await env.SUBSCRIPTIONS_KV.put(
      `email_to_uid:${verifiedUser.email}`,
      JSON.stringify({
        uid: verifiedUser.uid,
        email: verifiedUser.email,
        updated_at: Date.now(),
      })
    );
  }
  return jsonResponse({
    ok: true,
    uid: verifiedUser.uid,
    email: verifiedUser.email || null,
  });
}

/**
 * 3. POST /api/payment-links/initiate
 * Records an authenticated checkout intent bound to the verified Firebase UID & email,
 * and returns the canonical Razorpay Payment Link URL for the selected plan.
 */
export async function handleInitiatePaymentLink(request, env, authVerifier = verifyFirebaseIdToken) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  const body = await request.json().catch(() => null);
  const planKey = normalizePlanKey(body?.plan);
  if (!planKey) {
    return jsonResponse({ error: "Invalid plan. Choose 'monthly' or 'yearly'." }, 400);
  }

  const planCfg = getPlanEnvConfig(env, planKey);
  const intentId = `int_${crypto.randomUUID().replace(/-/g, "")}`;
  const nowMs = Date.now();
  const intentRecord = {
    intent_id: intentId,
    uid: verifiedUser.uid,
    email: verifiedUser.email || null,
    plan: planKey,
    payment_link_url: planCfg.payment_link_url,
    payment_link_id: planCfg.expectedLinkId,
    created_at: nowMs,
  };

  if (env.SUBSCRIPTIONS_KV) {
    const writes = [
      env.SUBSCRIPTIONS_KV.put(`intent:${intentId}`, JSON.stringify(intentRecord), {
        expirationTtl: 86400,
      }),
      env.SUBSCRIPTIONS_KV.put(`user_pending_intent:${verifiedUser.uid}`, JSON.stringify(intentRecord), {
        expirationTtl: 86400,
      }),
    ];
    if (verifiedUser.email) {
      writes.push(
        env.SUBSCRIPTIONS_KV.put(
          `email_to_uid:${verifiedUser.email}`,
          JSON.stringify({
            uid: verifiedUser.uid,
            email: verifiedUser.email,
            last_intent_id: intentId,
            updated_at: nowMs,
          })
        )
      );
    }
    await Promise.all(writes);
  }

  return jsonResponse({
    intent_id: intentId,
    plan: planKey,
    payment_link_url: planCfg.payment_link_url,
    validity_days: planCfg.validity_days,
    manual_renewal: true,
    auto_renew: false,
  });
}

/**
 * 4. POST /api/payment-links/verify
 * Headers: Authorization: Bearer <FIREBASE_ID_TOKEN>
 * Body: { payment_id: "pay_...", plan?: "monthly" | "yearly" }
 *
 * Queries Razorpay REST API directly to verify:
 *   - Payment exists and is `captured`
 *   - Payment belongs to an official VEYRA Monthly or Yearly Payment Link
 *   - Amount and currency match expected plan values
 *   - Payment email / notes match the authenticated user's account
 *   - Payment ID has not already been processed (prevents duplicate activation)
 */
export async function handleVerifyPaymentLinkPayment(
  request,
  env,
  authVerifier = verifyFirebaseIdToken
) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  const body = await request.json().catch(() => null);
  const paymentId = String(body?.payment_id || body?.razorpay_payment_id || "").trim();
  const planHint = normalizePlanKey(body?.plan);

  if (!PAYMENT_ID_PATTERN.test(paymentId)) {
    return jsonResponse({ error: "Enter a valid Razorpay Payment ID (e.g. pay_...)." }, 400);
  }

  // Query Razorpay REST API directly — NEVER trust client assertions
  const payment = await fetchRazorpayJson(env, `/payments/${encodeURIComponent(paymentId)}`);

  let paymentLink = null;
  const plinkId = payment?.payment_link_id || payment?.notes?.payment_link_id || null;
  if (plinkId) {
    paymentLink = await fetchRazorpayJson(env, `/payment_links/${encodeURIComponent(plinkId)}`);
  } else if (payment?.order_id) {
    // Some Razorpay payment links expose link metadata via order notes
    const order = await fetchRazorpayJson(env, `/orders/${encodeURIComponent(payment.order_id)}`).catch(
      () => null
    );
    const orderPlinkId = order?.notes?.payment_link_id || null;
    if (orderPlinkId) {
      paymentLink = await fetchRazorpayJson(env, `/payment_links/${encodeURIComponent(orderPlinkId)}`);
    }
  }

  const validation = validatePaymentAgainstPlan({
    payment,
    paymentLink,
    env,
    expectedPlanHint: planHint,
  });
  if (!validation.ok) {
    return jsonResponse({ error: validation.reason, verified: false }, 403);
  }

  // Strict account ownership verification
  const paymentEmail = normalizeEmail(payment?.email || paymentLink?.customer?.email);
  const noteUid =
    String(payment?.notes?.firebase_uid || paymentLink?.notes?.firebase_uid || "").trim() || null;

  const ownsByUid = noteUid !== null && noteUid === verifiedUser.uid;
  const ownsByEmail =
    verifiedUser.email !== null &&
    paymentEmail !== null &&
    paymentEmail === verifiedUser.email;

  if (!ownsByUid && !ownsByEmail) {
    return jsonResponse(
      {
        error:
          "This payment does not match your signed-in Google account email. Sign in with the same email used on Razorpay.",
        verified: false,
      },
      403
    );
  }

  const result = await applyVerifiedPaymentForUser({
    env,
    uid: verifiedUser.uid,
    payment,
    validation,
  });

  if (result.conflict) {
    return jsonResponse({ error: result.error, verified: false }, 409);
  }

  const history = await getPaymentHistory(env, verifiedUser.uid);
  return jsonResponse({
    ...buildEntitlementPayload(verifiedUser.uid, result.record, Date.now(), history),
    duplicate_ignored: Boolean(result.duplicate),
    extended_from_existing_expiry: Boolean(result.extended),
  });
}

/**
 * POST /api/subscriptions/create
 * Creates a recurring Razorpay Subscription bound to the authenticated Firebase UID.
 */
export async function handleCreateSubscription(request, env, authVerifier = verifyFirebaseIdToken) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  const body = await request.json().catch(() => null);
  const planKey = normalizePlanKey(body?.plan || body?.plan_id);
  if (!planKey) {
    return jsonResponse({ error: "Invalid plan. Choose 'monthly' or 'yearly'." }, 400);
  }
  const isUpgrade = Boolean(body?.upgrade);

  const planCfg = getPlanEnvConfig(env, planKey);
  if (!env.RAZORPAY_KEY_ID || !env.RAZORPAY_KEY_SECRET) {
    return jsonResponse({ error: "Payment service is not configured on the server." }, 503);
  }

  const existingRecord = env.SUBSCRIPTIONS_KV
    ? await env.SUBSCRIPTIONS_KV.get(`user_sub:${verifiedUser.uid}`, "json")
    : null;

  let planMeta = null;
  try {
    planMeta = await fetchRazorpayJson(env, `/plans/${encodeURIComponent(planCfg.planId)}`);
  } catch {
    planMeta = null;
  }

  const createPayload = {
    plan_id: planCfg.planId,
    total_count: planCfg.totalCount,
    quantity: 1,
    customer_notify: 1,
    notes: {
      firebase_uid: verifiedUser.uid,
      plan: planKey,
      ...(verifiedUser.email ? { email: verifiedUser.email } : {}),
      ...(isUpgrade ? { upgrade_from_plan: existingRecord?.plan || "unknown" } : {}),
    },
  };

  let razorpaySub;
  try {
    razorpaySub = await fetchRazorpayJson(env, "/subscriptions", {
      method: "POST",
      body: createPayload,
    });
  } catch {
    return jsonResponse(
      { error: "Unable to create Razorpay subscription right now. Please try again." },
      502
    );
  }

  const subId = String(razorpaySub?.id || "").trim();
  if (!SUBSCRIPTION_ID_PATTERN.test(subId)) {
    return jsonResponse({ error: "Unexpected response from payment provider." }, 502);
  }

  const nowMs = Date.now();
  if (env.SUBSCRIPTIONS_KV) {
    const writes = [
      env.SUBSCRIPTIONS_KV.put(
        `sub_owner:${subId}`,
        JSON.stringify({
          uid: verifiedUser.uid,
          email: verifiedUser.email || null,
          plan: planKey,
          plan_id: planCfg.planId,
          created_at: nowMs,
          upgrade_from_subscription_id: isUpgrade ? existingRecord?.subscription_id || null : null,
        })
      ),
    ];
    if (verifiedUser.email) {
      writes.push(
        env.SUBSCRIPTIONS_KV.put(
          `email_to_uid:${verifiedUser.email}`,
          JSON.stringify({
            uid: verifiedUser.uid,
            email: verifiedUser.email,
            updated_at: nowMs,
          })
        )
      );
    }

    const currentIsActive =
      Boolean(existingRecord?.verified) &&
      String(existingRecord?.status || "").toLowerCase() === "active" &&
      (typeof existingRecord?.expires_at !== "number" || existingRecord.expires_at > nowMs);

    if (!currentIsActive) {
      writes.push(
        env.SUBSCRIPTIONS_KV.put(
          `user_sub:${verifiedUser.uid}`,
          JSON.stringify({
            uid: verifiedUser.uid,
            verified: false,
            status: "pending",
            razorpay_status: String(razorpaySub.status || "created").toLowerCase(),
            plan: planKey,
            plan_id: planCfg.planId,
            subscription_id: subId,
            short_url: razorpaySub.short_url || null,
            auto_renew: true,
            renewal_mode: "automatic",
            cancel_at_cycle_end: false,
            cancellation_status: "none",
            updated_at: nowMs,
          })
        )
      );
    }
    await Promise.all(writes);
  }

  const extractedPlan = extractRazorpayPlanPricing(planMeta);
  const amount = extractedPlan.amount ?? planCfg.expectedAmountSubunits ?? null;
  const currency = amount
    ? String(extractedPlan.currency || planCfg.expectedCurrency).toUpperCase()
    : null;

  return jsonResponse({
    subscription_id: subId,
    short_url: razorpaySub.short_url || null,
    key_id: env.RAZORPAY_KEY_ID,
    plan: planKey,
    plan_id: planCfg.planId,
    status: mapRazorpaySubscriptionStatus(razorpaySub.status || "created"),
    validity_days: planCfg.validity_days,
    auto_renew: true,
    renewal_mode: "automatic",
    amount,
    currency,
    upgrade: isUpgrade,
  });
}

/**
 * POST /api/subscriptions/verify
 * Independently verifies HMAC signature (when provided), ownership, and authoritative Razorpay state.
 */
export async function handleVerifySubscriptionPayment(
  request,
  env,
  authVerifier = verifyFirebaseIdToken
) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  const body = await request.json().catch(() => null);
  const paymentId = String(body?.razorpay_payment_id || body?.payment_id || "").trim();
  const subscriptionId = String(body?.razorpay_subscription_id || body?.subscription_id || "").trim();
  const signature = String(body?.razorpay_signature || body?.signature || "").trim();

  if (!SUBSCRIPTION_ID_PATTERN.test(subscriptionId)) {
    return jsonResponse({ error: "Invalid Razorpay Subscription ID." }, 400);
  }
  if (paymentId && !PAYMENT_ID_PATTERN.test(paymentId)) {
    return jsonResponse({ error: "Invalid Razorpay Payment ID." }, 400);
  }

  if (signature) {
    if (!paymentId) {
      return jsonResponse({ error: "Payment ID is required to verify payment signature." }, 400);
    }
    const validSig = await verifySubscriptionSignature({
      paymentId,
      subscriptionId,
      signature,
      keySecret: env.RAZORPAY_KEY_SECRET,
    });
    if (!validSig) {
      return jsonResponse({ error: "Invalid payment signature.", verified: false }, 403);
    }
  }

  const ownerRecord = env.SUBSCRIPTIONS_KV
    ? await env.SUBSCRIPTIONS_KV.get(`sub_owner:${subscriptionId}`, "json")
    : null;
  if (ownerRecord?.uid && ownerRecord.uid !== verifiedUser.uid) {
    return jsonResponse(
      { error: "This subscription belongs to a different account.", verified: false },
      403
    );
  }

  let subscription;
  let payment = null;
  let planMeta = null;
  try {
    subscription = await fetchRazorpayJson(
      env,
      `/subscriptions/${encodeURIComponent(subscriptionId)}`
    );
    if (paymentId) {
      payment = await fetchRazorpayJson(env, `/payments/${encodeURIComponent(paymentId)}`);
    }
    if (subscription?.plan_id) {
      planMeta = await fetchRazorpayJson(
        env,
        `/plans/${encodeURIComponent(subscription.plan_id)}`
      ).catch(() => null);
    }
  } catch {
    return jsonResponse(
      { error: "Unable to verify subscription with Razorpay right now.", verified: false },
      502
    );
  }

  const noteUid = String(subscription?.notes?.firebase_uid || "").trim() || null;
  const ownerEmail = normalizeEmail(subscription?.notes?.email || payment?.email);
  const ownsByKv = ownerRecord?.uid === verifiedUser.uid;
  const ownsByNote = noteUid !== null && noteUid === verifiedUser.uid;
  const ownsByEmail =
    verifiedUser.email !== null && ownerEmail !== null && ownerEmail === verifiedUser.email;

  if (!ownsByKv && !ownsByNote && !ownsByEmail) {
    return jsonResponse(
      { error: "This subscription does not match your signed-in account.", verified: false },
      403
    );
  }

  if (payment?.subscription_id && payment.subscription_id !== subscriptionId) {
    return jsonResponse({ error: "Payment does not belong to this subscription.", verified: false }, 403);
  }

  const validation = validateSubscriptionAgainstPlan({
    subscription,
    payment,
    planMeta,
    env,
  });
  if (!validation.ok) {
    return jsonResponse({ error: validation.reason, verified: false }, 403);
  }

  const result = await applyAuthoritativeSubscriptionState({
    env,
    uid: verifiedUser.uid,
    subscription,
    payment,
    planKey: validation.planKey,
    planId: validation.planId,
    eventReason: "verify",
  });

  if (result.conflict) {
    return jsonResponse({ error: result.error, verified: false }, 409);
  }

  if (
    ownerRecord?.upgrade_from_subscription_id &&
    ownerRecord.upgrade_from_subscription_id !== subscriptionId &&
    result.record?.verified
  ) {
    await fetchRazorpayJson(
      env,
      `/subscriptions/${encodeURIComponent(ownerRecord.upgrade_from_subscription_id)}/cancel`,
      { method: "POST", body: { cancel_at_cycle_end: 1 } }
    ).catch(() => null);
  }

  const history = await getPaymentHistory(env, verifiedUser.uid);
  return jsonResponse({
    ...buildEntitlementPayload(verifiedUser.uid, result.record, Date.now(), history),
    duplicate_ignored: Boolean(result.duplicate),
    signature_verified: Boolean(signature),
  });
}

/**
 * POST /api/subscriptions/cancel
 * Cancels subscription via authoritative Razorpay API (never simulated locally).
 */
export async function handleCancelSubscription(request, env, authVerifier = verifyFirebaseIdToken) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  const body = await request.json().catch(() => ({}));
  const cancelAtCycleEnd = body?.cancel_at_cycle_end !== false;

  const record = await env.SUBSCRIPTIONS_KV.get(`user_sub:${verifiedUser.uid}`, "json");
  const subId = String(body?.subscription_id || record?.subscription_id || "").trim();

  if (!SUBSCRIPTION_ID_PATTERN.test(subId)) {
    return jsonResponse(
      { error: "No recurring Razorpay subscription found to cancel for this account." },
      400
    );
  }

  const owner = await env.SUBSCRIPTIONS_KV.get(`sub_owner:${subId}`, "json");
  if (
    (owner?.uid && owner.uid !== verifiedUser.uid) ||
    (record?.subscription_id && record.subscription_id !== subId && !owner)
  ) {
    return jsonResponse({ error: "You do not own this subscription." }, 403);
  }

  let cancelledSub;
  try {
    cancelledSub = await fetchRazorpayJson(
      env,
      `/subscriptions/${encodeURIComponent(subId)}/cancel`,
      {
        method: "POST",
        body: { cancel_at_cycle_end: cancelAtCycleEnd ? 1 : 0 },
      }
    );
  } catch {
    return jsonResponse(
      { error: "Unable to cancel subscription with Razorpay right now. Please try again." },
      502
    );
  }

  const nowMs = Date.now();
  const planKey = resolvePlanKeyByPlanId(env, cancelledSub?.plan_id) || normalizePlanKey(record?.plan);
  const expiresAtMs =
    epochSecToMs(cancelledSub?.current_end) ??
    epochSecToMs(cancelledSub?.end_at) ??
    record?.expires_at ??
    null;

  const updatedRecord = {
    ...(record || {}),
    uid: verifiedUser.uid,
    subscription_id: subId,
    plan: planKey,
    plan_id: cancelledSub?.plan_id || record?.plan_id || null,
    status: "cancelled",
    razorpay_status: String(cancelledSub?.status || "cancelled").toLowerCase(),
    auto_renew: false,
    cancel_at_cycle_end: cancelAtCycleEnd,
    cancellation_status: cancelAtCycleEnd ? "scheduled_at_cycle_end" : "cancelled",
    cancelled_at: nowMs,
    expires_at: expiresAtMs,
    verified: Boolean(record?.verified) && cancelAtCycleEnd && expiresAtMs !== null && expiresAtMs > nowMs,
    updated_at: nowMs,
  };

  await env.SUBSCRIPTIONS_KV.put(`user_sub:${verifiedUser.uid}`, JSON.stringify(updatedRecord));
  const history = await getPaymentHistory(env, verifiedUser.uid);

  return jsonResponse({
    ...buildEntitlementPayload(verifiedUser.uid, updatedRecord, nowMs, history),
    cancelled: true,
  });
}

/**
 * GET /api/subscriptions/history
 */
export async function handleGetPaymentHistory(request, env, authVerifier = verifyFirebaseIdToken) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  const history = await getPaymentHistory(env, verifiedUser.uid);
  return jsonResponse({ uid: verifiedUser.uid, payment_history: history });
}

/**
 * 5. GET /api/subscriptions/status (and /api/premium/status)
 */
export async function handleGetPremiumStatus(request, env, authVerifier = verifyFirebaseIdToken) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  if (verifiedUser.email && env.SUBSCRIPTIONS_KV) {
    await env.SUBSCRIPTIONS_KV.put(
      `email_to_uid:${verifiedUser.email}`,
      JSON.stringify({
        uid: verifiedUser.uid,
        email: verifiedUser.email,
        updated_at: Date.now(),
      })
    );
  }

  let record = await env.SUBSCRIPTIONS_KV.get(`user_sub:${verifiedUser.uid}`, "json");
  const history = await getPaymentHistory(env, verifiedUser.uid);
  if (!record) {
    return jsonResponse(buildEntitlementPayload(verifiedUser.uid, null, Date.now(), history));
  }

  const nowMs = Date.now();
  const payload = buildEntitlementPayload(verifiedUser.uid, record, nowMs, history);

  if (record.status === "active" && payload.status === "expired") {
    record = {
      ...record,
      status: "expired",
      verified: false,
      auto_renew: false,
      updated_at: nowMs,
    };
    await env.SUBSCRIPTIONS_KV.put(`user_sub:${verifiedUser.uid}`, JSON.stringify(record));
  }

  return jsonResponse(payload);
}

async function resolveWebhookOwnerUid(env, { subscriptionId, notes, email }) {
  if (subscriptionId && env.SUBSCRIPTIONS_KV) {
    const owner = await env.SUBSCRIPTIONS_KV.get(`sub_owner:${subscriptionId}`, "json");
    if (owner?.uid) return owner.uid;
  }
  const noteUid = String(notes?.firebase_uid || "").trim();
  if (noteUid) return noteUid;
  const cleanEmail = normalizeEmail(email);
  if (cleanEmail && env.SUBSCRIPTIONS_KV) {
    const mapped = await env.SUBSCRIPTIONS_KV.get(`email_to_uid:${cleanEmail}`, "json");
    if (mapped?.uid) return mapped.uid;
  }
  return null;
}

const SUBSCRIPTION_WEBHOOK_EVENTS = new Set([
  "subscription.authenticated",
  "subscription.activated",
  "subscription.charged",
  "subscription.pending",
  "subscription.halted",
  "subscription.cancelled",
  "subscription.completed",
  "subscription.paused",
  "subscription.resumed",
]);

/**
 * 6. POST /api/webhooks/razorpay
 * Authoritative Razorpay Webhook Handler for Subscriptions & Payment Links.
 */
export async function handleRazorpayWebhook(request, env) {
  const rawBody = await request.text();
  const signatureHeader = request.headers.get("X-Razorpay-Signature") || "";
  const eventId = (request.headers.get("x-razorpay-event-id") || "").trim();

  if (!env.RAZORPAY_WEBHOOK_SECRET || !signatureHeader) {
    return jsonResponse({ error: "Missing webhook signature" }, 401);
  }

  const expectedWebhookSig = await computeHmacSha256Hex(env.RAZORPAY_WEBHOOK_SECRET, rawBody);
  if (!timingSafeEqualHex(expectedWebhookSig, signatureHeader)) {
    return jsonResponse({ error: "Invalid webhook signature" }, 401);
  }

  if (eventId) {
    const seen = await env.SUBSCRIPTIONS_KV.get(`webhook_seen:${eventId}`);
    if (seen) {
      return jsonResponse({ received: true, duplicate: true });
    }
  }

  let payload;
  try {
    payload = JSON.parse(rawBody);
  } catch {
    return jsonResponse({ error: "Malformed webhook JSON" }, 400);
  }

  const eventName = String(payload?.event || "").trim();
  const webhookPayment = payload?.payload?.payment?.entity || null;
  const webhookPaymentLink = payload?.payload?.payment_link?.entity || null;
  const webhookSubscription = payload?.payload?.subscription?.entity || null;

  if (SUBSCRIPTION_WEBHOOK_EVENTS.has(eventName) && webhookSubscription?.id) {
    const subId = String(webhookSubscription.id).trim();
    if (SUBSCRIPTION_ID_PATTERN.test(subId)) {
      const authoritativeSub = await fetchRazorpayJson(
        env,
        `/subscriptions/${encodeURIComponent(subId)}`
      );
      let authoritativePayment = null;
      const paymentId = String(webhookPayment?.id || "").trim();
      if (PAYMENT_ID_PATTERN.test(paymentId)) {
        authoritativePayment = await fetchRazorpayJson(
          env,
          `/payments/${encodeURIComponent(paymentId)}`
        ).catch(() => null);
      }

      const planMeta = authoritativeSub?.plan_id
        ? await fetchRazorpayJson(
            env,
            `/plans/${encodeURIComponent(authoritativeSub.plan_id)}`
          ).catch(() => null)
        : null;

      const validation = validateSubscriptionAgainstPlan({
        subscription: authoritativeSub,
        payment: authoritativePayment,
        planMeta,
        env,
      });

      if (validation.ok) {
        const uid = await resolveWebhookOwnerUid(env, {
          subscriptionId: subId,
          notes: authoritativeSub?.notes || webhookSubscription?.notes,
          email: authoritativePayment?.email || authoritativeSub?.notes?.email,
        });
        if (uid) {
          await applyAuthoritativeSubscriptionState({
            env,
            uid,
            subscription: authoritativeSub,
            payment: authoritativePayment,
            planKey: validation.planKey,
            planId: validation.planId,
            eventReason: eventName,
          });
        }
      }
    }
  } else if (eventName === "payment.failed") {
    const paymentId = String(webhookPayment?.id || "").trim();
    const subId = String(webhookPayment?.subscription_id || webhookSubscription?.id || "").trim();
    const uid = await resolveWebhookOwnerUid(env, {
      subscriptionId: SUBSCRIPTION_ID_PATTERN.test(subId) ? subId : null,
      notes: webhookPayment?.notes,
      email: webhookPayment?.email,
    });
    if (uid && env.SUBSCRIPTIONS_KV) {
      const existing = (await env.SUBSCRIPTIONS_KV.get(`user_sub:${uid}`, "json")) || {};
      const nowMs = Date.now();
      const stillActive =
        Boolean(existing.verified) &&
        String(existing.status || "").toLowerCase() === "active" &&
        typeof existing.expires_at === "number" &&
        existing.expires_at > nowMs;

      const updated = {
        ...existing,
        uid,
        status: stillActive ? "past_due" : "payment_failed",
        last_payment_id: PAYMENT_ID_PATTERN.test(paymentId) ? paymentId : existing.last_payment_id || null,
        last_payment_status: "failed",
        razorpay_status: "failed",
        updated_at: nowMs,
      };
      const writes = [env.SUBSCRIPTIONS_KV.put(`user_sub:${uid}`, JSON.stringify(updated))];
      if (PAYMENT_ID_PATTERN.test(paymentId)) {
        writes.push(
          appendPaymentHistory(env, uid, {
            payment_id: paymentId,
            subscription_id: SUBSCRIPTION_ID_PATTERN.test(subId) ? subId : null,
            plan: normalizePlanKey(existing.plan),
            amount: typeof webhookPayment?.amount === "number" ? webhookPayment.amount : null,
            currency: webhookPayment?.currency
              ? String(webhookPayment.currency).toUpperCase()
              : getExpectedCurrency(env),
            status: "failed",
            paid_at: epochSecToMs(webhookPayment?.created_at) || nowMs,
            source: SUBSCRIPTION_ID_PATTERN.test(subId) ? "subscription" : "payment_link",
          })
        );
      }
      await Promise.all(writes);

      if (PAYMENT_ID_PATTERN.test(paymentId)) {
        await recordNonPaidInvoice({
          env,
          uid,
          payment: webhookPayment,
          planKey: normalizePlanKey(existing.plan),
          customerEmail: normalizeEmail(webhookPayment?.email),
          status: INVOICE_STATUS.FAILED,
          source: SUBSCRIPTION_ID_PATTERN.test(subId) ? "subscription" : "payment_link",
          reason: webhookPayment?.error_description || "Payment failed at Razorpay",
        }).catch(() => null);
      }
    }
  } else if (
    eventName === "refund.created" ||
    eventName === "refund.processed" ||
    eventName === "refund.failed" ||
    eventName === "payment.refunded"
  ) {
    const webhookRefund = payload?.payload?.refund?.entity || null;
    const paymentId = String(webhookRefund?.payment_id || webhookPayment?.id || "").trim();
    if (PAYMENT_ID_PATTERN.test(paymentId)) {
      const authoritativePayment = await fetchRazorpayJson(
        env,
        `/payments/${encodeURIComponent(paymentId)}`
      ).catch(() => webhookPayment);

      let refundEntity = webhookRefund;
      if (webhookRefund?.id && REFUND_ID_PATTERN.test(String(webhookRefund.id))) {
        refundEntity = await fetchRazorpayJson(
          env,
          `/refunds/${encodeURIComponent(String(webhookRefund.id))}`
        ).catch(() => webhookRefund);
      }

      if (refundEntity?.id) {
        await applyRefundToInvoice({
          env,
          paymentId,
          refund: refundEntity,
          payment: authoritativePayment,
        }).catch(() => null);
      } else {
        // payment.refunded payload may omit refund entity; fetch refunds list for this payment
        const refundList = await fetchRazorpayJson(
          env,
          `/payments/${encodeURIComponent(paymentId)}/refunds`
        ).catch(() => null);
        const items = Array.isArray(refundList?.items) ? refundList.items : [];
        for (const r of items) {
          if (r?.id) {
            await applyRefundToInvoice({
              env,
              paymentId,
              refund: r,
              payment: authoritativePayment,
            }).catch(() => null);
          }
        }
      }
    }
  } else if (eventName === "payment_link.paid" || eventName === "payment.captured") {
    const paymentId = String(webhookPayment?.id || "").trim();
    if (PAYMENT_ID_PATTERN.test(paymentId)) {
      const authoritativePayment = await fetchRazorpayJson(
        env,
        `/payments/${encodeURIComponent(paymentId)}`
      );

      const linkedSubId = String(authoritativePayment?.subscription_id || "").trim();
      if (SUBSCRIPTION_ID_PATTERN.test(linkedSubId)) {
        const authoritativeSub = await fetchRazorpayJson(
          env,
          `/subscriptions/${encodeURIComponent(linkedSubId)}`
        );
        const planMeta = authoritativeSub?.plan_id
          ? await fetchRazorpayJson(
              env,
              `/plans/${encodeURIComponent(authoritativeSub.plan_id)}`
            ).catch(() => null)
          : null;
        const subValidation = validateSubscriptionAgainstPlan({
          subscription: authoritativeSub,
          payment: authoritativePayment,
          planMeta,
          env,
        });
        if (subValidation.ok) {
          const uid = await resolveWebhookOwnerUid(env, {
            subscriptionId: linkedSubId,
            notes: authoritativeSub?.notes || authoritativePayment?.notes,
            email: authoritativePayment?.email,
          });
          if (uid) {
            await applyAuthoritativeSubscriptionState({
              env,
              uid,
              subscription: authoritativeSub,
              payment: authoritativePayment,
              planKey: subValidation.planKey,
              planId: subValidation.planId,
              eventReason: eventName,
            });
          }
        }
      } else {
        const plinkId =
          webhookPaymentLink?.id ||
          authoritativePayment?.payment_link_id ||
          authoritativePayment?.notes?.payment_link_id ||
          null;
        const authoritativeLink = plinkId
          ? await fetchRazorpayJson(env, `/payment_links/${encodeURIComponent(plinkId)}`)
          : webhookPaymentLink;

        const validation = validatePaymentAgainstPlan({
          payment: authoritativePayment,
          paymentLink: authoritativeLink,
          env,
        });

        if (validation.ok) {
          const uid = await resolveWebhookOwnerUid(env, {
            subscriptionId: null,
            notes: authoritativePayment?.notes || authoritativeLink?.notes,
            email: authoritativePayment?.email || authoritativeLink?.customer?.email,
          });

          if (uid) {
            await applyVerifiedPaymentForUser({
              env,
              uid,
              payment: authoritativePayment,
              validation,
            });
          } else {
            await env.SUBSCRIPTIONS_KV.put(
              `unclaimed_payment:${paymentId}`,
              JSON.stringify({
                payment_id: paymentId,
                plan: validation.planKey,
                email: normalizeEmail(
                  authoritativePayment?.email || authoritativeLink?.customer?.email
                ),
                received_at: Date.now(),
              }),
              { expirationTtl: 86400 * 30 }
            );
          }
        }
      }
    }
  }

  if (eventId) {
    await env.SUBSCRIPTIONS_KV.put(`webhook_seen:${eventId}`, "1", {
      expirationTtl: 86400 * 14,
    });
  }

  return jsonResponse({ received: true, event: eventName });
}

function pdfResponse(pdfBytes, filename) {
  return new Response(pdfBytes, {
    status: 200,
    headers: {
      "Content-Type": "application/pdf",
      "Content-Disposition": `attachment; filename="${String(filename).replace(/[^A-Za-z0-9._-]/g, "_")}"`,
      "Cache-Control": "private, no-store",
      "X-Content-Type-Options": "nosniff",
      "X-Frame-Options": "DENY",
      "Referrer-Policy": "no-referrer",
    },
  });
}

function timingSafeEqualString(a, b) {
  const sa = String(a || "");
  const sb = String(b || "");
  if (!sa || sa.length !== sb.length) return false;
  let diff = 0;
  for (let i = 0; i < sa.length; i++) {
    diff |= sa.charCodeAt(i) ^ sb.charCodeAt(i);
  }
  return diff === 0;
}

function verifyInternalAdminSecret(request, env) {
  const configured = String(env.PAYMENTS_ADMIN_SECRET || "").trim();
  if (!configured) {
    return {
      ok: false,
      status: 503,
      error: "Admin invoice endpoint is not configured (set PAYMENTS_ADMIN_SECRET).",
    };
  }
  const headerSecret =
    request.headers.get("X-Internal-Admin-Secret") ||
    (request.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "").trim();
  if (!headerSecret || !timingSafeEqualString(configured, headerSecret)) {
    return { ok: false, status: 401, error: "Unauthorized internal admin request." };
  }
  return { ok: true };
}

/**
 * GET /api/invoices — Customer's own invoices & billing history (Firebase auth required).
 */
export async function handleListCustomerInvoices(request, env, authVerifier = verifyFirebaseIdToken) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  const invoices = await listInvoicesForUser(env, verifiedUser.uid);
  return jsonResponse({
    ok: true,
    uid: verifiedUser.uid,
    count: invoices.length,
    invoices,
  });
}

/**
 * GET /api/invoices/:invoiceId — Single invoice metadata (strict ownership check).
 */
export async function handleGetCustomerInvoice(
  request,
  env,
  invoiceId,
  authVerifier = verifyFirebaseIdToken
) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  if (!INVOICE_ID_PATTERN.test(invoiceId)) {
    return jsonResponse({ error: "Invalid invoice ID." }, 400);
  }
  const invoice = await getInvoiceById(env, invoiceId);
  if (!invoice) {
    return jsonResponse({ error: "Invoice not found." }, 404);
  }
  if (invoice.uid !== verifiedUser.uid) {
    return jsonResponse({ error: "Forbidden: this invoice belongs to another account." }, 403);
  }
  return jsonResponse({ ok: true, invoice });
}

/**
 * GET /api/invoices/:invoiceId/pdf — Private authenticated PDF download (never public URL).
 */
export async function handleDownloadCustomerInvoicePdf(
  request,
  env,
  invoiceId,
  authVerifier = verifyFirebaseIdToken
) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  if (!INVOICE_ID_PATTERN.test(invoiceId)) {
    return jsonResponse({ error: "Invalid invoice ID." }, 400);
  }
  const invoice = await getInvoiceById(env, invoiceId);
  if (!invoice) {
    return jsonResponse({ error: "Invoice not found." }, 404);
  }
  if (invoice.uid !== verifiedUser.uid) {
    return jsonResponse({ error: "Forbidden: this invoice belongs to another account." }, 403);
  }
  const pdfBytes = await getInvoicePdfBytes(env, invoice);
  return pdfResponse(pdfBytes, `VEYRA-Invoice-${invoice.invoice_number}.pdf`);
}

/**
 * GET /api/invoices/:invoiceId/refunds/:refundId/pdf — Private authenticated Refund Receipt PDF download.
 */
export async function handleDownloadCustomerRefundPdf(
  request,
  env,
  invoiceId,
  refundId,
  authVerifier = verifyFirebaseIdToken
) {
  const verifiedUser = await authVerifier(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  if (!INVOICE_ID_PATTERN.test(invoiceId) || !REFUND_ID_PATTERN.test(refundId)) {
    return jsonResponse({ error: "Invalid invoice or refund ID." }, 400);
  }
  const invoice = await getInvoiceById(env, invoiceId);
  if (!invoice) {
    return jsonResponse({ error: "Invoice not found." }, 404);
  }
  if (invoice.uid !== verifiedUser.uid) {
    return jsonResponse({ error: "Forbidden: this invoice belongs to another account." }, 403);
  }
  const pdfBytes = await getRefundPdfBytes(env, invoice, refundId);
  if (!pdfBytes) {
    return jsonResponse({ error: "Refund receipt not found." }, 404);
  }
  return pdfResponse(pdfBytes, `VEYRA-Refund-${invoice.invoice_number}-${refundId}.pdf`);
}

/**
 * Internal Admin Invoice Endpoints (called exclusively by veyra-admin-api via Service Binding).
 */
export async function handleAdminListInvoices(request, env, url) {
  const auth = verifyInternalAdminSecret(request, env);
  if (!auth.ok) return jsonResponse({ ok: false, error: auth.error }, auth.status);

  const query = url.searchParams.get("q") || "";
  const status = url.searchParams.get("status") || "";
  const limit = Number.parseInt(url.searchParams.get("limit") || "100", 10);
  const invoices = await searchInvoicesForAdmin(env, { query, status, limit });
  return jsonResponse({
    ok: true,
    count: invoices.length,
    query: query.trim() || null,
    status: status.trim().toUpperCase() || null,
    invoices,
  });
}

export async function handleAdminGetInvoice(request, env, invoiceId) {
  const auth = verifyInternalAdminSecret(request, env);
  if (!auth.ok) return jsonResponse({ ok: false, error: auth.error }, auth.status);
  if (!INVOICE_ID_PATTERN.test(invoiceId)) {
    return jsonResponse({ ok: false, error: "Invalid invoice ID." }, 400);
  }
  const invoice = await getInvoiceById(env, invoiceId);
  if (!invoice) return jsonResponse({ ok: false, error: "Invoice not found." }, 404);
  return jsonResponse({ ok: true, invoice });
}

export async function handleAdminDownloadInvoicePdf(request, env, invoiceId) {
  const auth = verifyInternalAdminSecret(request, env);
  if (!auth.ok) return jsonResponse({ ok: false, error: auth.error }, auth.status);
  if (!INVOICE_ID_PATTERN.test(invoiceId)) {
    return jsonResponse({ ok: false, error: "Invalid invoice ID." }, 400);
  }
  const invoice = await getInvoiceById(env, invoiceId);
  if (!invoice) return jsonResponse({ ok: false, error: "Invoice not found." }, 404);
  const pdfBytes = await getInvoicePdfBytes(env, invoice);
  return pdfResponse(pdfBytes, `VEYRA-Invoice-${invoice.invoice_number}.pdf`);
}

export async function handleAdminDownloadRefundPdf(request, env, invoiceId, refundId) {
  const auth = verifyInternalAdminSecret(request, env);
  if (!auth.ok) return jsonResponse({ ok: false, error: auth.error }, auth.status);
  if (!INVOICE_ID_PATTERN.test(invoiceId) || !REFUND_ID_PATTERN.test(refundId)) {
    return jsonResponse({ ok: false, error: "Invalid invoice or refund ID." }, 400);
  }
  const invoice = await getInvoiceById(env, invoiceId);
  if (!invoice) return jsonResponse({ ok: false, error: "Invoice not found." }, 404);
  const pdfBytes = await getRefundPdfBytes(env, invoice, refundId);
  if (!pdfBytes) return jsonResponse({ ok: false, error: "Refund receipt not found." }, 404);
  return pdfResponse(pdfBytes, `VEYRA-Refund-${invoice.invoice_number}-${refundId}.pdf`);
}

export async function handleAdminResendInvoiceEmail(request, env, invoiceId) {
  const auth = verifyInternalAdminSecret(request, env);
  if (!auth.ok) return jsonResponse({ ok: false, error: auth.error }, auth.status);
  if (!INVOICE_ID_PATTERN.test(invoiceId)) {
    return jsonResponse({ ok: false, error: "Invalid invoice ID." }, 400);
  }
  const result = await resendInvoiceEmail(env, invoiceId);
  return jsonResponse(result, result.status || 200);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";
    const method = request.method.toUpperCase();

    if (method === "GET" && path === "/health") {
      return jsonResponse({
        ok: true,
        service: "veyra-payments-api",
        mode: "subscriptions_and_payment_links",
        renewal_mode: "automatic",
        invoicing_enabled: true,
      });
    }
    if (method === "POST" && path === "/api/auth/verify") {
      return handleVerifyAuth(request, env);
    }
    if (
      method === "GET" &&
      (path === "/api/subscriptions/plans" || path === "/api/payment-links/plans")
    ) {
      return handleGetPlans(env);
    }
    if (method === "POST" && path === "/api/subscriptions/create") {
      return handleCreateSubscription(request, env);
    }
    if (method === "POST" && path === "/api/subscriptions/verify") {
      return handleVerifySubscriptionPayment(request, env);
    }
    if (method === "POST" && path === "/api/subscriptions/cancel") {
      return handleCancelSubscription(request, env);
    }
    if (method === "GET" && path === "/api/subscriptions/history") {
      return handleGetPaymentHistory(request, env);
    }
    if (method === "POST" && path === "/api/payment-links/initiate") {
      return handleInitiatePaymentLink(request, env);
    }
    if (method === "POST" && path === "/api/payment-links/verify") {
      return handleVerifyPaymentLinkPayment(request, env);
    }
    if (
      method === "GET" &&
      (path === "/api/subscriptions/status" || path === "/api/premium/status")
    ) {
      return handleGetPremiumStatus(request, env);
    }
    if (method === "POST" && path === "/api/webhooks/razorpay") {
      return handleRazorpayWebhook(request, env);
    }

    // Customer Invoice / Billing History routes (strictly Firebase-authenticated + owner-scoped)
    if (method === "GET" && path === "/api/invoices") {
      return handleListCustomerInvoices(request, env);
    }
    const custRefundPdfMatch = path.match(/^\/api\/invoices\/([^/]+)\/refunds\/([^/]+)\/pdf$/);
    if (method === "GET" && custRefundPdfMatch) {
      return handleDownloadCustomerRefundPdf(
        request,
        env,
        decodeURIComponent(custRefundPdfMatch[1]),
        decodeURIComponent(custRefundPdfMatch[2])
      );
    }
    const custPdfMatch = path.match(/^\/api\/invoices\/([^/]+)\/pdf$/);
    if (method === "GET" && custPdfMatch) {
      return handleDownloadCustomerInvoicePdf(request, env, decodeURIComponent(custPdfMatch[1]));
    }
    const custInvMatch = path.match(/^\/api\/invoices\/([^/]+)$/);
    if (method === "GET" && custInvMatch) {
      return handleGetCustomerInvoice(request, env, decodeURIComponent(custInvMatch[1]));
    }

    // Internal Admin Invoice routes (strictly PAYMENTS_ADMIN_SECRET protected)
    if (method === "GET" && path === "/api/admin/invoices") {
      return handleAdminListInvoices(request, env, url);
    }
    const admRefundPdfMatch = path.match(/^\/api\/admin\/invoices\/([^/]+)\/refunds\/([^/]+)\/pdf$/);
    if (method === "GET" && admRefundPdfMatch) {
      return handleAdminDownloadRefundPdf(
        request,
        env,
        decodeURIComponent(admRefundPdfMatch[1]),
        decodeURIComponent(admRefundPdfMatch[2])
      );
    }
    const admPdfMatch = path.match(/^\/api\/admin\/invoices\/([^/]+)\/pdf$/);
    if (method === "GET" && admPdfMatch) {
      return handleAdminDownloadInvoicePdf(request, env, decodeURIComponent(admPdfMatch[1]));
    }
    const admResendMatch = path.match(/^\/api\/admin\/invoices\/([^/]+)\/resend$/);
    if (method === "POST" && admResendMatch) {
      return handleAdminResendInvoiceEmail(request, env, decodeURIComponent(admResendMatch[1]));
    }
    const admInvMatch = path.match(/^\/api\/admin\/invoices\/([^/]+)$/);
    if (method === "GET" && admInvMatch) {
      return handleAdminGetInvoice(request, env, decodeURIComponent(admInvMatch[1]));
    }

    return jsonResponse({ error: "Not found" }, 404);
  },
};
