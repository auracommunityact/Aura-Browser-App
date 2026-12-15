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

const DAY_MS = 24 * 60 * 60 * 1000;
const FIREBASE_JWKS_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const PAYMENT_ID_PATTERN = /^pay_[A-Za-z0-9]{8,40}$/;

export const PREMIUM_PLANS = {
  monthly: {
    key: "monthly",
    display_name: "Monthly Premium",
    payment_link_url: "https://rzp.io/rzp/r4S9hTKY",
    short_code: "r4S9hTKY",
    validity_days: 30,
    validity_ms: 30 * DAY_MS,
    manual_renewal: true,
    auto_renew: false,
  },
  yearly: {
    key: "yearly",
    display_name: "Yearly Premium",
    payment_link_url: "https://rzp.io/rzp/dQdoEXA",
    short_code: "dQdoEXA",
    validity_days: 365,
    validity_ms: 365 * DAY_MS,
    manual_renewal: true,
    auto_renew: false,
  },
};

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
  if (value === "monthly" || value === "r4s9htky") return "monthly";
  if (value === "yearly" || value === "annual" || value === "dqdoexa") return "yearly";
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
      expectedLinkId: (env.RAZORPAY_MONTHLY_PAYMENT_LINK_ID || "").trim() || null,
      expectedAmountSubunits: parsePositiveIntEnv(env.RAZORPAY_MONTHLY_AMOUNT_SUBUNITS),
      expectedCurrency: getExpectedCurrency(env),
    };
  }
  return {
    ...base,
    expectedLinkId: (env.RAZORPAY_YEARLY_PAYMENT_LINK_ID || "").trim() || null,
    expectedAmountSubunits: parsePositiveIntEnv(env.RAZORPAY_YEARLY_AMOUNT_SUBUNITS),
    expectedCurrency: getExpectedCurrency(env),
  };
}

function razorpayAuthHeader(env) {
  if (!env.RAZORPAY_KEY_ID || !env.RAZORPAY_KEY_SECRET) {
    throw new Error("Razorpay server credentials are not configured.");
  }
  const credentials = btoa(`${env.RAZORPAY_KEY_ID}:${env.RAZORPAY_KEY_SECRET}`);
  return `Basic ${credentials}`;
}

async function fetchRazorpayJson(env, path) {
  const res = await fetch(`https://api.razorpay.com/v1${path}`, {
    method: "GET",
    headers: {
      Authorization: razorpayAuthHeader(env),
      "Content-Type": "application/json",
    },
  });
  const text = await res.text();
  if (!res.ok) {
    throw new Error(`Razorpay API error (${res.status}): ${text.slice(0, 200)}`);
  }
  return JSON.parse(text);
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

function buildEntitlementPayload(uid, record, nowMs = Date.now()) {
  if (!record) {
    return {
      uid,
      verified: false,
      is_premium: false,
      status: "free",
      auto_renew: false,
      renewal_mode: "manual",
    };
  }

  const expiresAtMs =
    typeof record.expires_at === "number"
      ? record.expires_at
      : typeof record.current_end === "number"
        ? record.current_end * 1000
        : null;
  const activatedAtMs =
    typeof record.activated_at === "number"
      ? record.activated_at
      : typeof record.current_start === "number"
        ? record.current_start * 1000
        : null;

  let status = String(record.status || "free").toLowerCase();
  if (status === "active" && expiresAtMs !== null && expiresAtMs <= nowMs) {
    status = "expired";
  }
  const verified = Boolean(record.verified) && status === "active";
  const planKey = normalizePlanKey(record.plan);
  const planMeta = planKey ? PREMIUM_PLANS[planKey] : null;

  return {
    uid,
    verified,
    is_premium: verified,
    status,
    razorpay_status: record.razorpay_status || (verified ? "captured" : status),
    plan: planKey,
    payment_link_url: record.payment_link_url || planMeta?.payment_link_url || null,
    payment_link_id: record.payment_link_id || null,
    last_payment_id: record.last_payment_id || null,
    activated_at: activatedAtMs,
    expires_at: expiresAtMs,
    current_period_end: expiresAtMs,
    auto_renew: false,
    renewal_mode: "manual",
    updated_at: record.updated_at || nowMs,
  };
}

/**
 * Atomically applies a verified, captured Razorpay Payment Link payment to a user's entitlement.
 * Prevents duplicate payment processing via `payment_processed:<paymentId>` in SUBSCRIPTIONS_KV.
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
    payment_link_id: validation.paymentLinkId,
    payment_link_url: validation.paymentLinkUrl,
    last_payment_id: paymentId,
    last_amount_subunits: validation.amountSubunits,
    last_currency: validation.currency,
    activated_at: window.activated_at,
    last_renewed_at: window.last_renewed_at,
    expires_at: window.expires_at,
    auto_renew: false,
    renewal_mode: "manual",
    updated_at: nowMs,
  };

  // Persist idempotency marker + updated user entitlement in the existing KV store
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
      })
    ),
    env.SUBSCRIPTIONS_KV.put(`user_sub:${uid}`, JSON.stringify(updatedRecord)),
    env.SUBSCRIPTIONS_KV.delete(`user_pending_intent:${uid}`),
  ]);

  return {
    duplicate: false,
    extended: window.extended_from_existing_expiry,
    record: updatedRecord,
  };
}

/**
 * 1. GET /api/subscriptions/plans (and /api/payment-links/plans)
 * Returns canonical Razorpay Payment Links, validity durations (30 / 365 days), manual renewal flag,
 * and authoritative server pricing fetched from Razorpay Payment Links API (or env vars).
 */
export async function handleGetPlans(env) {
  const cacheKey = "cache:razorpay_payment_link_plans_v2";
  if (env.SUBSCRIPTIONS_KV) {
    const cached = await env.SUBSCRIPTIONS_KV.get(cacheKey, "json");
    if (cached) {
      return jsonResponse({ plans: cached, payment_mode: "LIVE", renewal_mode: "manual" });
    }
  }

  const fetchLinkPricing = async (planKey) => {
    const cfg = getPlanEnvConfig(env, planKey);
    let amount = cfg.expectedAmountSubunits;
    let currency = cfg.expectedCurrency;

    if (cfg.expectedLinkId && env.RAZORPAY_KEY_ID && env.RAZORPAY_KEY_SECRET) {
      try {
        const plink = await fetchRazorpayJson(
          env,
          `/payment_links/${encodeURIComponent(cfg.expectedLinkId)}`
        );
        if (typeof plink?.amount === "number" && plink.amount > 0) {
          amount = plink.amount;
        }
        if (typeof plink?.currency === "string" && plink.currency.trim()) {
          currency = plink.currency.trim().toUpperCase();
        }
      } catch {
        // Keep configured env pricing if Razorpay metadata lookup transiently fails
      }
    }

    return {
      plan: planKey,
      payment_link_url: cfg.payment_link_url,
      payment_link_id: cfg.expectedLinkId,
      validity_days: cfg.validity_days,
      manual_renewal: true,
      auto_renew: false,
      amount: amount ?? null,
      currency: amount ? currency : null,
    };
  };

  const [monthly, yearly] = await Promise.all([
    fetchLinkPricing("monthly"),
    fetchLinkPricing("yearly"),
  ]);
  const plans = { monthly, yearly };

  if (env.SUBSCRIPTIONS_KV) {
    await env.SUBSCRIPTIONS_KV.put(cacheKey, JSON.stringify(plans), { expirationTtl: 600 });
  }
  return jsonResponse({ plans, payment_mode: "LIVE", renewal_mode: "manual" });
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

  return jsonResponse({
    ...buildEntitlementPayload(verifiedUser.uid, result.record),
    duplicate_ignored: Boolean(result.duplicate),
    extended_from_existing_expiry: Boolean(result.extended),
  });
}

/**
 * 5. GET /api/subscriptions/status (and /api/premium/status)
 * Returns the authenticated user's authoritative entitlement and automatically expires
 * Premium when `expires_at <= now`.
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
  if (!record) {
    return jsonResponse(buildEntitlementPayload(verifiedUser.uid, null));
  }

  const nowMs = Date.now();
  const payload = buildEntitlementPayload(verifiedUser.uid, record, nowMs);

  // Automatically persist expired status once the expiry timestamp has passed
  if (record.status === "active" && payload.status === "expired") {
    record = {
      ...record,
      status: "expired",
      verified: false,
      updated_at: nowMs,
    };
    await env.SUBSCRIPTIONS_KV.put(`user_sub:${verifiedUser.uid}`, JSON.stringify(record));
  }

  return jsonResponse(payload);
}

/**
 * 6. POST /api/webhooks/razorpay
 * Authoritative Razorpay Webhook Handler for regular Payment Links.
 *
 * Safeguards:
 *   - Verifies `X-Razorpay-Signature` HMAC-SHA256 over raw body using `env.RAZORPAY_WEBHOOK_SECRET`.
 *   - Deduplicates webhook deliveries (`webhook_seen:<event_id>`) AND individual payment IDs
 *     (`payment_processed:<payment_id>`) so replayed or overlapping events (`payment_link.paid`
 *     + `payment.captured`) never double-grant Premium days.
 *   - Re-fetches authoritative payment & payment-link state from Razorpay REST API before activation.
 *   - Strictly validates payment status, amount, currency, and Payment Link identity.
 *   - Extends existing active expiry timestamp on early renewals.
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

  if (eventName === "payment_link.paid" || eventName === "payment.captured") {
    const paymentId = String(webhookPayment?.id || "").trim();
    if (PAYMENT_ID_PATTERN.test(paymentId)) {
      // Re-fetch authoritative state from Razorpay API instead of blindly trusting webhook payload fields
      const authoritativePayment = await fetchRazorpayJson(
        env,
        `/payments/${encodeURIComponent(paymentId)}`
      );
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
        // Resolve the authenticated Firebase UID from notes or verified email mapping
        let uid =
          String(
            authoritativePayment?.notes?.firebase_uid ||
              authoritativeLink?.notes?.firebase_uid ||
              ""
          ).trim() || null;

        if (!uid) {
          const email = normalizeEmail(
            authoritativePayment?.email || authoritativeLink?.customer?.email
          );
          if (email) {
            const mapped = await env.SUBSCRIPTIONS_KV.get(`email_to_uid:${email}`, "json");
            uid = mapped?.uid || null;
          }
        }

        if (uid) {
          await applyVerifiedPaymentForUser({
            env,
            uid,
            payment: authoritativePayment,
            validation,
          });
        } else {
          // Hold unmapped verified payment metadata for later manual verification by the authenticated owner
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

  if (eventId) {
    await env.SUBSCRIPTIONS_KV.put(`webhook_seen:${eventId}`, "1", {
      expirationTtl: 86400 * 14,
    });
  }

  return jsonResponse({ received: true, event: eventName });
}

/**
 * Default Cloudflare Worker entrypoint routing all VEYRA Payment Link endpoints.
 */
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";
    const method = request.method.toUpperCase();

    if (method === "GET" && path === "/health") {
      return jsonResponse({
        ok: true,
        service: "veyra-payments-api",
        mode: "payment_links",
        renewal_mode: "manual",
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

    return jsonResponse({ error: "Not found" }, 404);
  },
};
