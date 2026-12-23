import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import {
  PREMIUM_PLANS,
  extractRazorpayPlanPricing,
  verifySubscriptionSignature,
  mapRazorpaySubscriptionStatus,
  handleGetPlans,
  handleCreateSubscription,
  handleVerifySubscriptionPayment,
  handleCancelSubscription,
  handleGetPaymentHistory,
  handleGetPremiumStatus,
  handleRazorpayWebhook,
} from "./cloudflare-worker-verification-reference.js";

function createMemoryKv() {
  const store = new Map();
  return {
    async get(key, type) {
      if (!store.has(key)) return null;
      const raw = store.get(key);
      return type === "json" ? JSON.parse(raw) : raw;
    },
    async put(key, value) {
      store.set(key, String(value));
    },
    async delete(key) {
      store.delete(key);
    },
    _raw: store,
  };
}

function hmacHex(secret, message) {
  return crypto.createHmac("sha256", secret).update(message).digest("hex");
}

function createEnv(kv = createMemoryKv()) {
  return {
    FIREBASE_PROJECT_ID: "gen-lang-client-0843144820",
    RAZORPAY_KEY_ID: "rzp_live_public_test",
    RAZORPAY_KEY_SECRET: "rzp_secret_never_exposed",
    RAZORPAY_WEBHOOK_SECRET: "whsec_subscriptions_test",
    RAZORPAY_MONTHLY_PLAN_ID: "plan_UAhPh8vJKD9Q12",
    RAZORPAY_YEARLY_PLAN_ID: "plan_UAhRPaNcy1lpQh",
    RAZORPAY_CURRENCY: "INR",
    SUBSCRIPTIONS_KV: kv,
  };
}

const alice = { uid: "uid_alice_sub", email: "alice@example.com" };
const bob = { uid: "uid_bob_sub", email: "bob@example.com" };
const authAs = (user) => async () => user;
const unauth = async () => null;

test("plan constants include exact recurring Razorpay plan IDs", () => {
  assert.equal(PREMIUM_PLANS.monthly.plan_id, "plan_UAhPh8vJKD9Q12");
  assert.equal(PREMIUM_PLANS.yearly.plan_id, "plan_UAhRPaNcy1lpQh");
});

test("verifySubscriptionSignature accepts valid HMAC and rejects tampered or malformed inputs", async () => {
  const secret = "rzp_secret_never_exposed";
  const sig = hmacHex(secret, "pay_SubPay00001|sub_ValidSub00001");
  assert.equal(
    await verifySubscriptionSignature({
      paymentId: "pay_SubPay00001",
      subscriptionId: "sub_ValidSub00001",
      signature: sig,
      keySecret: secret,
    }),
    true
  );
  assert.equal(
    await verifySubscriptionSignature({
      paymentId: "pay_SubPay00001",
      subscriptionId: "sub_ValidSub00001",
      signature: hmacHex("wrong_secret", "pay_SubPay00001|sub_ValidSub00001"),
      keySecret: secret,
    }),
    false
  );
  assert.equal(
    await verifySubscriptionSignature({
      paymentId: "pay_SubPay00001",
      subscriptionId: "sub_OtherSub00002",
      signature: sig,
      keySecret: secret,
    }),
    false
  );
  assert.equal(
    await verifySubscriptionSignature({
      paymentId: "bad_id",
      subscriptionId: "sub_ValidSub00001",
      signature: sig,
      keySecret: secret,
    }),
    false
  );
});

test("mapRazorpaySubscriptionStatus covers all 9 canonical states", () => {
  const nowMs = Date.now();
  assert.equal(mapRazorpaySubscriptionStatus("free", null, nowMs), "free");
  assert.equal(mapRazorpaySubscriptionStatus("created", null, nowMs), "pending");
  assert.equal(mapRazorpaySubscriptionStatus("active", nowMs + 86_400_000, nowMs), "active");
  assert.equal(mapRazorpaySubscriptionStatus("active", nowMs - 1_000, nowMs), "expired");
  assert.equal(mapRazorpaySubscriptionStatus("authenticated", null, nowMs), "authentication_required");
  assert.equal(mapRazorpaySubscriptionStatus("payment_failed", null, nowMs), "payment_failed");
  assert.equal(mapRazorpaySubscriptionStatus("cancelled", null, nowMs), "cancelled");
  assert.equal(mapRazorpaySubscriptionStatus("completed", null, nowMs), "expired");
  assert.equal(mapRazorpaySubscriptionStatus("halted", null, nowMs), "halted");
  assert.equal(mapRazorpaySubscriptionStatus("pending", null, nowMs), "past_due");
});

test("full recurring subscription flow: create -> verify signature -> ownership -> duplicate -> history -> cancel", async () => {
  const env = createEnv();
  const nowSec = Math.floor(Date.now() / 1000);
  const nextCycleSec = nowSec + 30 * 86400;
  let cancelledCalls = 0;

  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (url, init = {}) => {
    const u = String(url);
    const method = (init.method || "GET").toUpperCase();

    if (u.endsWith("/plans/plan_UAhPh8vJKD9Q12")) {
      return new Response(
        JSON.stringify({
          id: "plan_UAhPh8vJKD9Q12",
          period: "monthly",
          item: { amount: 9900, currency: "INR" },
        }),
        { status: 200 }
      );
    }
    if (u.endsWith("/plans/plan_UAhRPaNcy1lpQh")) {
      return new Response(
        JSON.stringify({
          id: "plan_UAhRPaNcy1lpQh",
          period: "yearly",
          item: { amount: 99900, currency: "INR" },
        }),
        { status: 200 }
      );
    }
    if (u.endsWith("/subscriptions") && method === "POST") {
      const body = JSON.parse(init.body);
      const isYearly = body.plan_id === "plan_UAhRPaNcy1lpQh";
      return new Response(
        JSON.stringify({
          id: isYearly ? "sub_YearlyUpgrade02" : "sub_MonthlyLive001",
          plan_id: body.plan_id,
          status: "created",
          short_url: isYearly ? "https://rzp.io/i/yearlytest" : "https://rzp.io/i/monthlytest",
        }),
        { status: 200 }
      );
    }
    if (u.endsWith("/subscriptions/sub_MonthlyLive001") && method === "GET") {
      return new Response(
        JSON.stringify({
          id: "sub_MonthlyLive001",
          plan_id: "plan_UAhPh8vJKD9Q12",
          status: "active",
          current_start: nowSec,
          current_end: nextCycleSec,
          charge_at: nextCycleSec,
          notes: { firebase_uid: alice.uid, email: alice.email },
        }),
        { status: 200 }
      );
    }
    if (u.endsWith("/payments/pay_SubMonthly01")) {
      return new Response(
        JSON.stringify({
          id: "pay_SubMonthly01",
          subscription_id: "sub_MonthlyLive001",
          status: "captured",
          amount: 9900,
          currency: "INR",
          email: alice.email,
          created_at: nowSec,
        }),
        { status: 200 }
      );
    }
    if (u.endsWith("/subscriptions/sub_MonthlyLive001/cancel") && method === "POST") {
      cancelledCalls++;
      return new Response(
        JSON.stringify({
          id: "sub_MonthlyLive001",
          plan_id: "plan_UAhPh8vJKD9Q12",
          status: "cancelled",
          current_end: nextCycleSec,
        }),
        { status: 200 }
      );
    }
    if (u.endsWith("/subscriptions/sub_YearlyUpgrade02") && method === "GET") {
      return new Response(
        JSON.stringify({
          id: "sub_YearlyUpgrade02",
          plan_id: "plan_UAhRPaNcy1lpQh",
          status: "active",
          current_start: nowSec,
          current_end: nowSec + 365 * 86400,
          charge_at: nowSec + 365 * 86400,
          notes: { firebase_uid: alice.uid, email: alice.email },
        }),
        { status: 200 }
      );
    }
    if (u.endsWith("/payments/pay_SubYearly002")) {
      return new Response(
        JSON.stringify({
          id: "pay_SubYearly002",
          subscription_id: "sub_YearlyUpgrade02",
          status: "captured",
          amount: 99900,
          currency: "INR",
          email: alice.email,
          created_at: nowSec,
        }),
        { status: 200 }
      );
    }
    return new Response("Not Found", { status: 404 });
  };

  try {
    // 1. Unauthorized create must return 401
    const unauthRes = await handleCreateSubscription(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/create", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ plan: "monthly" }),
      }),
      env,
      unauth
    );
    assert.equal(unauthRes.status, 401);

    // 2. Create Monthly subscription as Alice (never exposes RAZORPAY_KEY_SECRET)
    const createRes = await handleCreateSubscription(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/create", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ plan: "monthly" }),
      }),
      env,
      authAs(alice)
    );
    assert.equal(createRes.status, 200);
    const createJson = await createRes.json();
    assert.equal(createJson.subscription_id, "sub_MonthlyLive001");
    assert.equal(createJson.plan_id, "plan_UAhPh8vJKD9Q12");
    assert.equal(createJson.key_id, "rzp_live_public_test");
    assert.equal(createJson.amount, 9900);
    assert.equal(JSON.stringify(createJson).includes("rzp_secret_never_exposed"), false);

    // 3. Invalid signature rejected with 403
    const badSigVerify = await handleVerifySubscriptionPayment(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/verify", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          razorpay_payment_id: "pay_SubMonthly01",
          razorpay_subscription_id: "sub_MonthlyLive001",
          razorpay_signature: "0".repeat(64),
        }),
      }),
      env,
      authAs(alice)
    );
    assert.equal(badSigVerify.status, 403);

    // 4. Bob cannot steal Alice's subscription (ownership enforcement)
    const validSig = hmacHex(env.RAZORPAY_KEY_SECRET, "pay_SubMonthly01|sub_MonthlyLive001");
    const wrongOwnerRes = await handleVerifySubscriptionPayment(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/verify", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          razorpay_payment_id: "pay_SubMonthly01",
          razorpay_subscription_id: "sub_MonthlyLive001",
          razorpay_signature: validSig,
        }),
      }),
      env,
      authAs(bob)
    );
    assert.equal(wrongOwnerRes.status, 403);

    // 5. Valid signed verification activates Alice's Premium & records history
    const verifyRes = await handleVerifySubscriptionPayment(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/verify", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          razorpay_payment_id: "pay_SubMonthly01",
          razorpay_subscription_id: "sub_MonthlyLive001",
          razorpay_signature: validSig,
        }),
      }),
      env,
      authAs(alice)
    );
    assert.equal(verifyRes.status, 200);
    const verifyJson = await verifyRes.json();
    assert.equal(verifyJson.verified, true);
    assert.equal(verifyJson.status, "active");
    assert.equal(verifyJson.auto_renew, true);
    assert.equal(verifyJson.subscription_id, "sub_MonthlyLive001");
    assert.equal(verifyJson.signature_verified, true);
    assert.equal(verifyJson.payment_history.length, 1);

    // 6. Duplicate verify callback is ignored idempotently
    const dupVerify = await (
      await handleVerifySubscriptionPayment(
        new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/verify", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            razorpay_payment_id: "pay_SubMonthly01",
            razorpay_subscription_id: "sub_MonthlyLive001",
            razorpay_signature: validSig,
          }),
        }),
        env,
        authAs(alice)
      )
    ).json();
    assert.equal(dupVerify.duplicate_ignored, true);

    // 7. Upgrade to Yearly creates new subscription without wiping active Monthly until verified
    const upgradeCreate = await handleCreateSubscription(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/create", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ plan: "yearly", upgrade: true }),
      }),
      env,
      authAs(alice)
    );
    assert.equal(upgradeCreate.status, 200);
    const statusMidUpgrade = await (
      await handleGetPremiumStatus(
        new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/status"),
        env,
        authAs(alice)
      )
    ).json();
    assert.equal(statusMidUpgrade.status, "active");
    assert.equal(statusMidUpgrade.plan, "monthly");

    // 8. Verifying Yearly upgrade activates Yearly and cancels old Monthly at cycle end
    const yearlySig = hmacHex(env.RAZORPAY_KEY_SECRET, "pay_SubYearly002|sub_YearlyUpgrade02");
    const upgradeVerify = await handleVerifySubscriptionPayment(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/verify", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          razorpay_payment_id: "pay_SubYearly002",
          razorpay_subscription_id: "sub_YearlyUpgrade02",
          razorpay_signature: yearlySig,
        }),
      }),
      env,
      authAs(alice)
    );
    assert.equal(upgradeVerify.status, 200);
    const upgradeJson = await upgradeVerify.json();
    assert.equal(upgradeJson.plan, "yearly");
    assert.equal(upgradeJson.subscription_id, "sub_YearlyUpgrade02");
    assert.equal(cancelledCalls, 1);

    // 9. History endpoint returns both verified payments newest-first
    const historyJson = await (
      await handleGetPaymentHistory(
        new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/history"),
        env,
        authAs(alice)
      )
    ).json();
    assert.equal(historyJson.payment_history.length, 2);
    assert.equal(historyJson.payment_history[0].payment_id, "pay_SubYearly002");

    // 10. Non-owner cannot cancel Alice's subscription
    const bobCancel = await handleCancelSubscription(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/cancel", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ subscription_id: "sub_YearlyUpgrade02" }),
      }),
      env,
      authAs(bob)
    );
    assert.equal(bobCancel.status, 403);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("subscription webhooks handle activated, charged, halted, cancelled, and payment.failed", async () => {
  const env = createEnv();
  const nowSec = Math.floor(Date.now() / 1000);
  const subId = "sub_WebhookCycle01";
  let currentSubStatus = "active";
  let currentEndSec = nowSec + 30 * 86400;

  await env.SUBSCRIPTIONS_KV.put(
    `sub_owner:${subId}`,
    JSON.stringify({ uid: alice.uid, plan: "monthly", plan_id: "plan_UAhPh8vJKD9Q12" })
  );

  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    const u = String(url);
    if (u.endsWith(`/subscriptions/${subId}`)) {
      return new Response(
        JSON.stringify({
          id: subId,
          plan_id: "plan_UAhPh8vJKD9Q12",
          status: currentSubStatus,
          current_start: nowSec,
          current_end: currentEndSec,
          charge_at: currentEndSec,
          notes: { firebase_uid: alice.uid, email: alice.email },
        }),
        { status: 200 }
      );
    }
    if (u.endsWith("/plans/plan_UAhPh8vJKD9Q12")) {
      return new Response(
        JSON.stringify({ id: "plan_UAhPh8vJKD9Q12", item: { amount: 9900, currency: "INR" } }),
        { status: 200 }
      );
    }
    if (u.endsWith("/payments/pay_CycleCharge01")) {
      return new Response(
        JSON.stringify({
          id: "pay_CycleCharge01",
          subscription_id: subId,
          status: "captured",
          amount: 9900,
          currency: "INR",
          email: alice.email,
          created_at: nowSec,
        }),
        { status: 200 }
      );
    }
    return new Response("Not Found", { status: 404 });
  };

  async function sendEvent(eventId, eventName, extra = {}) {
    const body = JSON.stringify({ event: eventName, payload: extra });
    return handleRazorpayWebhook(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/webhooks/razorpay", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-Razorpay-Signature": hmacHex(env.RAZORPAY_WEBHOOK_SECRET, body),
          "x-razorpay-event-id": eventId,
        },
        body,
      }),
      env
    );
  }

  try {
    // Activated
    assert.equal(
      (await sendEvent("evt_sub_act_1", "subscription.activated", { subscription: { entity: { id: subId } }, payment: { entity: { id: "pay_CycleCharge01" } } })).status,
      200
    );
    let status = await (
      await handleGetPremiumStatus(new Request("https://x/api/subscriptions/status"), env, authAs(alice))
    ).json();
    assert.equal(status.status, "active");
    assert.equal(status.verified, true);
    assert.equal(status.auto_renew, true);

    // Renewal charged
    currentEndSec = nowSec + 60 * 86400;
    await sendEvent("evt_sub_chg_2", "subscription.charged", {
      subscription: { entity: { id: subId } },
      payment: { entity: { id: "pay_CycleCharge01" } },
    });
    status = await (
      await handleGetPremiumStatus(new Request("https://x/api/subscriptions/status"), env, authAs(alice))
    ).json();
    assert.equal(status.expires_at, currentEndSec * 1000);

    // Payment failed while active -> past_due
    await sendEvent("evt_sub_fail_3", "payment.failed", {
      payment: { entity: { id: "pay_FailedAttempt01", subscription_id: subId, amount: 9900, currency: "INR" } },
    });
    status = await (
      await handleGetPremiumStatus(new Request("https://x/api/subscriptions/status"), env, authAs(alice))
    ).json();
    assert.equal(status.status, "past_due");
    assert.equal(status.last_payment_status, "failed");

    // Halted
    currentSubStatus = "halted";
    await sendEvent("evt_sub_halt_4", "subscription.halted", {
      subscription: { entity: { id: subId } },
    });
    status = await (
      await handleGetPremiumStatus(new Request("https://x/api/subscriptions/status"), env, authAs(alice))
    ).json();
    assert.equal(status.status, "halted");
    assert.equal(status.verified, false);
    assert.equal(status.auto_renew, false);

    // Cancelled
    currentSubStatus = "cancelled";
    await sendEvent("evt_sub_cancel_5", "subscription.cancelled", {
      subscription: { entity: { id: subId } },
    });
    status = await (
      await handleGetPremiumStatus(new Request("https://x/api/subscriptions/status"), env, authAs(alice))
    ).json();
    assert.equal(status.status, "cancelled");
    assert.equal(status.auto_renew, false);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("extractRazorpayPlanPricing reads strictly from response.item and handles unit_amount/string amounts", () => {
  // Standard Razorpay Plan API response with item.amount and item.currency
  assert.deepEqual(
    extractRazorpayPlanPricing({
      id: "plan_UAhPh8vJKD9Q12",
      period: "monthly",
      amount: 111, // misleading top-level field must be ignored
      currency: "USD",
      item: { amount: 9900, unit_amount: 9900, currency: "inr" },
    }),
    { amount: 9900, currency: "INR", period: "monthly" }
  );

  // Fallback to item.unit_amount and numeric string
  assert.deepEqual(
    extractRazorpayPlanPricing({
      id: "plan_UAhRPaNcy1lpQh",
      period: "yearly",
      item: { unit_amount: "99900", currency: "INR" },
    }),
    { amount: 99900, currency: "INR", period: "yearly" }
  );

  // Rejects top-level-only payload with missing item
  assert.deepEqual(
    extractRazorpayPlanPricing({
      id: "plan_UAhPh8vJKD9Q12",
      amount: 9900,
      currency: "INR",
    }),
    { amount: null, currency: null, period: null }
  );
});

test("handleGetPlans parses both live plan IDs, trims credentials, distinguishes 401 vs 404, logs safely, and never caches null pricing", async () => {
  const kv = createMemoryKv();
  // Seed stale poisoned null entry under v3 to verify v4 bypasses it
  await kv.put(
    "cache:razorpay_plans_v3",
    JSON.stringify({
      monthly: { plan: "monthly", plan_id: "plan_UAhPh8vJKD9Q12", amount: null, currency: null },
      yearly: { plan: "yearly", plan_id: "plan_UAhRPaNcy1lpQh", amount: null, currency: null },
    })
  );

  const env = createEnv(kv);
  env.RAZORPAY_KEY_ID = "  rzp_live_public_test \n";
  env.RAZORPAY_KEY_SECRET = " rzp_secret_never_exposed\n";

  const logs = [];
  const authHeadersSeen = [];
  let mode = "auth_fail";

  const originalFetch = globalThis.fetch;
  const originalConsoleError = console.error;
  console.error = (...args) => logs.push(args.join(" "));
  globalThis.fetch = async (url, init = {}) => {
    const u = String(url);
    authHeadersSeen.push(init?.headers?.Authorization || "");

    if (mode === "auth_fail") {
      return new Response(
        JSON.stringify({ error: { code: "BAD_REQUEST_ERROR", description: "Authentication failed" } }),
        { status: 401 }
      );
    }
    if (mode === "not_found") {
      return new Response(
        JSON.stringify({ error: { code: "BAD_REQUEST_ERROR", description: "Plan does not exist" } }),
        { status: 404 }
      );
    }
    if (mode === "invalid_200") {
      return new Response(JSON.stringify({ id: "bad", period: "monthly" }), { status: 200 });
    }
    if (u.endsWith("/plans/plan_UAhPh8vJKD9Q12")) {
      return new Response(
        JSON.stringify({
          id: "plan_UAhPh8vJKD9Q12",
          entity: "plan",
          period: "monthly",
          item: { amount: 9900, unit_amount: 9900, currency: "INR" },
        }),
        { status: 200 }
      );
    }
    if (u.endsWith("/plans/plan_UAhRPaNcy1lpQh")) {
      return new Response(
        JSON.stringify({
          id: "plan_UAhRPaNcy1lpQh",
          entity: "plan",
          period: "yearly",
          item: { amount: 99900, unit_amount: 99900, currency: "INR" },
        }),
        { status: 200 }
      );
    }
    return new Response("Not Found", { status: 404 });
  };

  try {
    // 1. HTTP 401 authentication failure: distinguished as auth_failed, logged safely, NOT cached
    const authFailJson = await (await handleGetPlans(env)).json();
    assert.equal(authFailJson.plans.monthly.amount, null);
    assert.equal(authFailJson.plans.monthly.pricing_error, "auth_failed");
    assert.equal(authFailJson.plans.yearly.pricing_error, "auth_failed");
    assert.equal(await kv.get("cache:razorpay_plans_v4"), null);

    // Trimmed credentials must be encoded cleanly in Basic Auth header
    const expectedBasic = `Basic ${btoa("rzp_live_public_test:rzp_secret_never_exposed")}`;
    assert.equal(authHeadersSeen[0], expectedBasic);

    // Logs must include HTTP status & category, NEVER credentials
    assert.equal(logs.some((l) => l.includes('"http_status":401') && l.includes('"error_category":"auth_failed"')), true);
    assert.equal(logs.some((l) => l.includes("rzp_secret_never_exposed") || l.includes("rzp_live_public_test")), false);

    // 2. HTTP 404 invalid plan ID: distinguished as not_found, NOT cached
    mode = "not_found";
    const notFoundJson = await (await handleGetPlans(env)).json();
    assert.equal(notFoundJson.plans.monthly.pricing_error, "not_found");
    assert.equal(notFoundJson.plans.yearly.pricing_error, "not_found");
    assert.equal(await kv.get("cache:razorpay_plans_v4"), null);
    assert.equal(logs.some((l) => l.includes('"http_status":404') && l.includes('"error_category":"not_found"')), true);

    // 3. HTTP 200 missing item pricing: distinguished as invalid_plan_response, NOT cached
    mode = "invalid_200";
    const invalidJson = await (await handleGetPlans(env)).json();
    assert.equal(invalidJson.plans.monthly.pricing_error, "invalid_plan_response");
    assert.equal(await kv.get("cache:razorpay_plans_v4"), null);

    // 4. Valid live responses for BOTH monthly & yearly plan IDs immediately succeed and get cached
    mode = "ok";
    const okJson = await (await handleGetPlans(env)).json();
    assert.equal(okJson.plans.monthly.plan_id, "plan_UAhPh8vJKD9Q12");
    assert.equal(okJson.plans.monthly.amount, 9900);
    assert.equal(okJson.plans.monthly.currency, "INR");
    assert.equal(okJson.plans.monthly.pricing_error, undefined);
    assert.equal(okJson.plans.yearly.plan_id, "plan_UAhRPaNcy1lpQh");
    assert.equal(okJson.plans.yearly.amount, 99900);
    assert.equal(okJson.plans.yearly.currency, "INR");
    assert.equal(okJson.plans.yearly.pricing_error, undefined);

    const cachedAfterOk = await kv.get("cache:razorpay_plans_v4", "json");
    assert.equal(cachedAfterOk.monthly.amount, 9900);
    assert.equal(cachedAfterOk.yearly.amount, 99900);
  } finally {
    globalThis.fetch = originalFetch;
    console.error = originalConsoleError;
  }
});
