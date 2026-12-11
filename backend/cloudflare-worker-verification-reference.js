/**
 * VEYRA Browser — Cloudflare Workers Razorpay LIVE Verification, Status, Plans & Webhook Reference
 * Publisher: Aura Community ACT
 * Worker URL: https://veyra-payments-api.auralearning.workers.dev
 * Firebase Project ID: gen-lang-client-0843144820
 *
 * Required Cloudflare Worker Secrets / Bindings (configure via `wrangler secret put` & `wrangler.toml`):
 *   - RAZORPAY_KEY_ID          (public Live Key ID: rzp_live_...)
 *   - RAZORPAY_KEY_SECRET      (SECRET — server-side ONLY, NEVER in Android APK)
 *   - RAZORPAY_WEBHOOK_SECRET  (SECRET — from Razorpay Dashboard -> Webhooks)
 *   - FIREBASE_PROJECT_ID      ("gen-lang-client-0843144820")
 *   - SUBSCRIPTIONS_KV         (Cloudflare KV Namespace binding for UID-bound entitlements & webhook idempotency)
 *
 * Integrate these handlers alongside your existing routes:
 *   - GET  /health
 *   - POST /api/auth/verify
 *   - POST /api/subscriptions/create  (store `sub:<subscription_id>` -> `{ uid, plan }` on creation so webhooks map cleanly!)
 *
 * New routes required before accepting LIVE customer payments:
 *   - GET  /api/subscriptions/plans
 *   - POST /api/subscriptions/verify
 *   - GET  /api/subscriptions/status
 *   - POST /api/webhooks/razorpay
 */

const PLANS = {
  monthly: {
    plan_id: "plan_UAhPh8vJKD9Q12",
    total_count: 12,
  },
  yearly: {
    plan_id: "plan_UAhRPaNcy1lpQh",
    total_count: 1,
  },
};

const ACTIVE_RAZORPAY_STATUSES = new Set(["active", "authenticated"]);

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

function toHex(arrayBuffer) {
  return [...new Uint8Array(arrayBuffer)]
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

/**
 * Constant-time hex string comparison to prevent timing side-channels.
 */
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

function razorpayAuthHeader(env) {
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

function resolvePlanKeyFromPlanId(planId) {
  if (planId === PLANS.monthly.plan_id) return "monthly";
  if (planId === PLANS.yearly.plan_id) return "yearly";
  return null;
}

function mapRazorpayStatusToEntitlement(razorpayStatus) {
  const s = (razorpayStatus || "").toLowerCase();
  if (s === "active" || s === "authenticated") return "active";
  if (s === "created" || s === "pending") return "pending_verification";
  if (s === "halted") return "halted";
  if (s === "cancelled") return "cancelled";
  if (s === "completed" || s === "expired") return "expired";
  return "free";
}

function buildEntitlementPayload(uid, record) {
  const nowSec = Math.floor(Date.now() / 1000);
  const currentEndSec = typeof record?.current_end === "number" ? record.current_end : null;
  let status = mapRazorpayStatusToEntitlement(record?.razorpay_status);
  if (status === "active" && currentEndSec !== null && currentEndSec <= nowSec) {
    status = "expired";
  }
  const verified = Boolean(record?.signature_or_webhook_verified) && status === "active";
  return {
    uid,
    verified,
    is_premium: verified,
    status,
    razorpay_status: record?.razorpay_status || null,
    plan: record?.plan || resolvePlanKeyFromPlanId(record?.plan_id) || null,
    plan_id: record?.plan_id || null,
    subscription_id: record?.subscription_id || null,
    current_period_end: currentEndSec ? currentEndSec * 1000 : null,
    auto_renew: status === "active" && record?.razorpay_status !== "cancelled",
    updated_at: record?.updated_at || Date.now(),
  };
}

/**
 * 1. GET /api/subscriptions/plans
 * Returns authoritative live pricing directly from Razorpay Plans API (cached for 10 minutes)
 * so the Android app never hardcodes or fabricates subscription prices.
 */
export async function handleGetPlans(env) {
  const cacheKey = "cache:razorpay_plans_v1";
  const cached = await env.SUBSCRIPTIONS_KV.get(cacheKey, "json");
  if (cached) {
    return jsonResponse({ plans: cached, payment_mode: "LIVE" });
  }

  const [monthlyPlan, yearlyPlan] = await Promise.all([
    fetchRazorpayJson(env, `/plans/${PLANS.monthly.plan_id}`),
    fetchRazorpayJson(env, `/plans/${PLANS.yearly.plan_id}`),
  ]);

  const plans = {
    monthly: {
      plan_id: PLANS.monthly.plan_id,
      total_count: PLANS.monthly.total_count,
      amount: monthlyPlan?.item?.amount ?? null,
      currency: monthlyPlan?.item?.currency ?? null,
    },
    yearly: {
      plan_id: PLANS.yearly.plan_id,
      total_count: PLANS.yearly.total_count,
      amount: yearlyPlan?.item?.amount ?? null,
      currency: yearlyPlan?.item?.currency ?? null,
    },
  };

  await env.SUBSCRIPTIONS_KV.put(cacheKey, JSON.stringify(plans), { expirationTtl: 600 });
  return jsonResponse({ plans, payment_mode: "LIVE" });
}

/**
 * 2. POST /api/subscriptions/verify
 * Headers: Authorization: Bearer <FIREBASE_ID_TOKEN>
 * Body: { razorpay_payment_id, razorpay_subscription_id, razorpay_signature }
 *
 * Security checks:
 *   a) Verifies Firebase ID token via your existing `verifyFirebaseIdToken(request, env)` helper.
 *   b) Verifies Razorpay subscription HMAC-SHA256 signature:
 *        HMAC_SHA256(RAZORPAY_KEY_SECRET, `${razorpay_payment_id}|${razorpay_subscription_id}`)
 *   c) Verifies subscription ownership against KV mapping or Razorpay `notes.firebase_uid` === `uid`.
 *   d) Queries Razorpay Subscriptions API directly for authoritative status & billing period end.
 */
export async function handleVerifySubscriptionPayment(request, env, verifyFirebaseIdToken) {
  const verifiedUser = await verifyFirebaseIdToken(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  const body = await request.json().catch(() => null);
  const paymentId = body?.razorpay_payment_id?.trim();
  const subscriptionId = body?.razorpay_subscription_id?.trim();
  const signature = body?.razorpay_signature?.trim();

  if (!paymentId || !subscriptionId || !signature) {
    return jsonResponse({ error: "Missing payment verification fields" }, 400);
  }

  // Cryptographic HMAC-SHA256 verification (Razorpay Subscription signature format)
  const expectedSig = await computeHmacSha256Hex(
    env.RAZORPAY_KEY_SECRET,
    `${paymentId}|${subscriptionId}`
  );
  if (!timingSafeEqualHex(expectedSig, signature)) {
    return jsonResponse({ error: "Invalid Razorpay payment signature" }, 403);
  }

  // Confirm live subscription state and UID ownership directly from Razorpay API
  const rzpSub = await fetchRazorpayJson(env, `/subscriptions/${encodeURIComponent(subscriptionId)}`);
  const ownerMap = await env.SUBSCRIPTIONS_KV.get(`sub:${subscriptionId}`, "json");
  const expectedUid = ownerMap?.uid || rzpSub?.notes?.firebase_uid;

  if (expectedUid && expectedUid !== verifiedUser.uid) {
    return jsonResponse({ error: "Subscription does not belong to this account" }, 403);
  }

  const plan = resolvePlanKeyFromPlanId(rzpSub?.plan_id) || ownerMap?.plan || null;
  const record = {
    uid: verifiedUser.uid,
    subscription_id: subscriptionId,
    payment_id: paymentId,
    plan_id: rzpSub?.plan_id || null,
    plan,
    razorpay_status: rzpSub?.status || "pending",
    current_start: rzpSub?.current_start ?? null,
    current_end: rzpSub?.current_end ?? null,
    signature_or_webhook_verified: ACTIVE_RAZORPAY_STATUSES.has((rzpSub?.status || "").toLowerCase()),
    updated_at: Date.now(),
  };

  await Promise.all([
    env.SUBSCRIPTIONS_KV.put(`user_sub:${verifiedUser.uid}`, JSON.stringify(record)),
    env.SUBSCRIPTIONS_KV.put(`sub:${subscriptionId}`, JSON.stringify({ uid: verifiedUser.uid, plan })),
  ]);

  return jsonResponse(buildEntitlementPayload(verifiedUser.uid, record));
}

/**
 * 3. GET /api/subscriptions/status
 * Headers: Authorization: Bearer <FIREBASE_ID_TOKEN>
 * Returns the authenticated user's authoritative server-verified entitlement.
 */
export async function handleGetSubscriptionStatus(request, env, verifyFirebaseIdToken) {
  const verifiedUser = await verifyFirebaseIdToken(request, env);
  if (!verifiedUser?.uid) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }

  let record = await env.SUBSCRIPTIONS_KV.get(`user_sub:${verifiedUser.uid}`, "json");
  if (!record?.subscription_id) {
    return jsonResponse({
      uid: verifiedUser.uid,
      verified: false,
      is_premium: false,
      status: "free",
    });
  }

  // Re-check live Razorpay status if cached entry is older than 5 minutes or pending
  const isStale = Date.now() - (record.updated_at || 0) > 5 * 60 * 1000;
  if (isStale || record.razorpay_status === "created" || record.razorpay_status === "pending") {
    try {
      const rzpSub = await fetchRazorpayJson(
        env,
        `/subscriptions/${encodeURIComponent(record.subscription_id)}`
      );
      record = {
        ...record,
        plan_id: rzpSub?.plan_id || record.plan_id,
        plan: resolvePlanKeyFromPlanId(rzpSub?.plan_id) || record.plan,
        razorpay_status: rzpSub?.status || record.razorpay_status,
        current_start: rzpSub?.current_start ?? record.current_start,
        current_end: rzpSub?.current_end ?? record.current_end,
        signature_or_webhook_verified:
          record.signature_or_webhook_verified ||
          ACTIVE_RAZORPAY_STATUSES.has((rzpSub?.status || "").toLowerCase()),
        updated_at: Date.now(),
      };
      await env.SUBSCRIPTIONS_KV.put(`user_sub:${verifiedUser.uid}`, JSON.stringify(record));
    } catch {
      // Return last known authoritative record on transient Razorpay API hiccup
    }
  }

  return jsonResponse(buildEntitlementPayload(verifiedUser.uid, record));
}

/**
 * 4. POST /api/webhooks/razorpay
 * Authoritative Razorpay Webhook Handler (configure URL in Razorpay Dashboard).
 * Verifies `X-Razorpay-Signature` against raw request body using `env.RAZORPAY_WEBHOOK_SECRET`,
 * enforces event idempotency via `x-razorpay-event-id`, and updates UID-bound entitlements.
 */
export async function handleRazorpayWebhook(request, env) {
  const rawBody = await request.text();
  const signatureHeader = request.headers.get("X-Razorpay-Signature") || "";
  const eventId = request.headers.get("x-razorpay-event-id") || "";

  if (!env.RAZORPAY_WEBHOOK_SECRET || !signatureHeader) {
    return jsonResponse({ error: "Missing webhook signature" }, 401);
  }

  const expectedWebhookSig = await computeHmacSha256Hex(env.RAZORPAY_WEBHOOK_SECRET, rawBody);
  if (!timingSafeEqualHex(expectedWebhookSig, signatureHeader)) {
    return jsonResponse({ error: "Invalid webhook signature" }, 401);
  }

  // Idempotency guard for Razorpay webhook retries
  if (eventId) {
    const seen = await env.SUBSCRIPTIONS_KV.get(`webhook_seen:${eventId}`);
    if (seen) {
      return jsonResponse({ received: true, duplicate: true });
    }
  }

  const payload = JSON.parse(rawBody);
  const eventName = payload?.event || "";
  const subEntity = payload?.payload?.subscription?.entity;

  if (subEntity?.id) {
    const subscriptionId = subEntity.id;
    const ownerMap = await env.SUBSCRIPTIONS_KV.get(`sub:${subscriptionId}`, "json");
    const uid = ownerMap?.uid || subEntity?.notes?.firebase_uid;

    if (uid) {
      const existing = (await env.SUBSCRIPTIONS_KV.get(`user_sub:${uid}`, "json")) || {};
      const nextStatus = (() => {
        switch (eventName) {
          case "subscription.authenticated":
            return "authenticated";
          case "subscription.activated":
          case "subscription.charged":
            return "active";
          case "subscription.pending":
            return "pending";
          case "subscription.halted":
            return "halted";
          case "subscription.cancelled":
            return "cancelled";
          case "subscription.completed":
            return "completed";
          case "subscription.expired":
            return "expired";
          default:
            return subEntity.status || existing.razorpay_status || "free";
        }
      })();

      const updatedRecord = {
        ...existing,
        uid,
        subscription_id: subscriptionId,
        plan_id: subEntity.plan_id || existing.plan_id || null,
        plan: resolvePlanKeyFromPlanId(subEntity.plan_id) || ownerMap?.plan || existing.plan || null,
        razorpay_status: nextStatus,
        current_start: subEntity.current_start ?? existing.current_start ?? null,
        current_end: subEntity.current_end ?? existing.current_end ?? null,
        signature_or_webhook_verified: ACTIVE_RAZORPAY_STATUSES.has(nextStatus),
        last_webhook_event: eventName,
        updated_at: Date.now(),
      };

      await env.SUBSCRIPTIONS_KV.put(`user_sub:${uid}`, JSON.stringify(updatedRecord));
    }
  }

  if (eventId) {
    await env.SUBSCRIPTIONS_KV.put(`webhook_seen:${eventId}`, "1", { expirationTtl: 86400 * 7 });
  }

  return jsonResponse({ received: true, event: eventName });
}
