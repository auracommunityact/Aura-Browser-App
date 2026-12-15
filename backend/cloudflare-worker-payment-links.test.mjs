import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import {
  PREMIUM_PLANS,
  computePremiumValidityWindow,
  validatePaymentAgainstPlan,
  handleInitiatePaymentLink,
  handleVerifyPaymentLinkPayment,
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

function signWebhookBody(secret, body) {
  return crypto.createHmac("sha256", secret).update(body).digest("hex");
}

function createEnv(kv = createMemoryKv()) {
  return {
    FIREBASE_PROJECT_ID: "gen-lang-client-0843144820",
    RAZORPAY_KEY_ID: "rzp_live_worker_only",
    RAZORPAY_KEY_SECRET: "super_secret_worker_only",
    RAZORPAY_WEBHOOK_SECRET: "whsec_veyra_test_secret",
    RAZORPAY_CURRENCY: "INR",
    RAZORPAY_MONTHLY_PAYMENT_LINK_ID: "plink_monthly_001",
    RAZORPAY_YEARLY_PAYMENT_LINK_ID: "plink_yearly_001",
    RAZORPAY_MONTHLY_AMOUNT_SUBUNITS: "9900",
    RAZORPAY_YEARLY_AMOUNT_SUBUNITS: "99900",
    SUBSCRIPTIONS_KV: kv,
  };
}

const mockUser = { uid: "uid_alice_1", email: "alice@example.com" };
const fakeAuth = async () => mockUser;

test("plan constants match exact Razorpay Payment Links and manual-renewal validity", () => {
  assert.equal(PREMIUM_PLANS.monthly.payment_link_url, "https://rzp.io/rzp/r4S9hTKY");
  assert.equal(PREMIUM_PLANS.monthly.validity_days, 30);
  assert.equal(PREMIUM_PLANS.monthly.manual_renewal, true);
  assert.equal(PREMIUM_PLANS.monthly.auto_renew, false);

  assert.equal(PREMIUM_PLANS.yearly.payment_link_url, "https://rzp.io/rzp/dQdoEXA");
  assert.equal(PREMIUM_PLANS.yearly.validity_days, 365);
  assert.equal(PREMIUM_PLANS.yearly.manual_renewal, true);
  assert.equal(PREMIUM_PLANS.yearly.auto_renew, false);
});

test("computePremiumValidityWindow extends existing active expiry on early renewal", () => {
  const nowMs = 1_750_000_000_000;
  const firstWindow = computePremiumValidityWindow(null, "monthly", nowMs);
  assert.equal(firstWindow.activated_at, nowMs);
  assert.equal(firstWindow.expires_at, nowMs + 30 * 86_400_000);
  assert.equal(firstWindow.extended_from_existing_expiry, false);

  // Renew 10 days later with Yearly while Monthly is still active (20 days left)
  const earlyRenewAt = nowMs + 10 * 86_400_000;
  const secondWindow = computePremiumValidityWindow(
    {
      status: "active",
      verified: true,
      activated_at: firstWindow.activated_at,
      expires_at: firstWindow.expires_at,
    },
    "yearly",
    earlyRenewAt
  );
  assert.equal(secondWindow.activated_at, firstWindow.activated_at);
  assert.equal(secondWindow.expires_at, firstWindow.expires_at + 365 * 86_400_000);
  assert.equal(secondWindow.extended_from_existing_expiry, true);
});

test("validatePaymentAgainstPlan rejects wrong status, wrong amount, wrong currency, or wrong link", () => {
  const env = createEnv();
  const validPayment = {
    id: "pay_ValidMonthly01",
    status: "captured",
    amount: 9900,
    currency: "INR",
    payment_link_id: "plink_monthly_001",
  };
  const validLink = {
    id: "plink_monthly_001",
    short_url: "https://rzp.io/rzp/r4S9hTKY",
  };

  assert.equal(validatePaymentAgainstPlan({ payment: validPayment, paymentLink: validLink, env }).ok, true);

  assert.equal(
    validatePaymentAgainstPlan({
      payment: { ...validPayment, status: "authorized" },
      paymentLink: validLink,
      env,
    }).ok,
    false
  );
  assert.equal(
    validatePaymentAgainstPlan({
      payment: { ...validPayment, amount: 100 },
      paymentLink: validLink,
      env,
    }).ok,
    false
  );
  assert.equal(
    validatePaymentAgainstPlan({
      payment: { ...validPayment, currency: "USD" },
      paymentLink: validLink,
      env,
    }).ok,
    false
  );
  assert.equal(
    validatePaymentAgainstPlan({
      payment: { ...validPayment, payment_link_id: "plink_unknown_999" },
      paymentLink: { id: "plink_unknown_999", short_url: "https://rzp.io/rzp/other123" },
      env,
    }).ok,
    false
  );
});

test("webhook rejects invalid signature, activates on valid signed event, deduplicates replays, and auto-expires", async () => {
  const env = createEnv();

  // 1. User initiates Monthly payment link so email->uid mapping is saved
  const initRes = await handleInitiatePaymentLink(
    new Request("https://veyra-payments-api.auralearning.workers.dev/api/payment-links/initiate", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ plan: "monthly" }),
    }),
    env,
    fakeAuth
  );
  assert.equal(initRes.status, 200);
  const initJson = await initRes.json();
  assert.equal(initJson.payment_link_url, "https://rzp.io/rzp/r4S9hTKY");

  // 2. Tampered webhook signature MUST return 401
  const webhookPayload = JSON.stringify({
    event: "payment_link.paid",
    payload: {
      payment: { entity: { id: "pay_WebhookMon001" } },
      payment_link: { entity: { id: "plink_monthly_001", short_url: "https://rzp.io/rzp/r4S9hTKY" } },
    },
  });
  const badSigRes = await handleRazorpayWebhook(
    new Request("https://veyra-payments-api.auralearning.workers.dev/api/webhooks/razorpay", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Razorpay-Signature": "deadbeef",
        "x-razorpay-event-id": "evt_001",
      },
      body: webhookPayload,
    }),
    env
  );
  assert.equal(badSigRes.status, 401);

  // Stub global fetch for Razorpay REST API lookups
  const originalFetch = globalThis.fetch;
  globalThis.fetch = async (url) => {
    const u = String(url);
    if (u.includes("/payments/pay_WebhookMon001")) {
      return new Response(
        JSON.stringify({
          id: "pay_WebhookMon001",
          status: "captured",
          amount: 9900,
          currency: "INR",
          email: "alice@example.com",
          payment_link_id: "plink_monthly_001",
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    if (u.includes("/payment_links/plink_monthly_001")) {
      return new Response(
        JSON.stringify({
          id: "plink_monthly_001",
          short_url: "https://rzp.io/rzp/r4S9hTKY",
          customer: { email: "alice@example.com" },
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    if (u.includes("/payments/pay_VerifyYear002")) {
      return new Response(
        JSON.stringify({
          id: "pay_VerifyYear002",
          status: "captured",
          amount: 99900,
          currency: "INR",
          email: "alice@example.com",
          payment_link_id: "plink_yearly_001",
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    if (u.includes("/payment_links/plink_yearly_001")) {
      return new Response(
        JSON.stringify({
          id: "plink_yearly_001",
          short_url: "https://rzp.io/rzp/dQdoEXA",
          customer: { email: "alice@example.com" },
        }),
        { status: 200, headers: { "Content-Type": "application/json" } }
      );
    }
    return new Response("Not Found", { status: 404 });
  };

  try {
    // 3. Valid signed webhook activates 30-day Monthly Premium
    const validSig = signWebhookBody(env.RAZORPAY_WEBHOOK_SECRET, webhookPayload);
    const okWebhookRes = await handleRazorpayWebhook(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/webhooks/razorpay", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-Razorpay-Signature": validSig,
          "x-razorpay-event-id": "evt_001",
        },
        body: webhookPayload,
      }),
      env
    );
    assert.equal(okWebhookRes.status, 200);

    const status1 = await (
      await handleGetPremiumStatus(
        new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/status"),
        env,
        fakeAuth
      )
    ).json();
    assert.equal(status1.status, "active");
    assert.equal(status1.verified, true);
    assert.equal(status1.plan, "monthly");
    assert.equal(status1.auto_renew, false);
    const firstExpiry = status1.expires_at;
    assert.ok(firstExpiry > Date.now() + 29 * 86_400_000);

    // 4. Replay of same payment via `payment.captured` with new event ID MUST NOT extend expiry!
    const duplicatePayload = JSON.stringify({
      event: "payment.captured",
      payload: {
        payment: { entity: { id: "pay_WebhookMon001" } },
      },
    });
    const dupRes = await handleRazorpayWebhook(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/webhooks/razorpay", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-Razorpay-Signature": signWebhookBody(env.RAZORPAY_WEBHOOK_SECRET, duplicatePayload),
          "x-razorpay-event-id": "evt_002_overlap",
        },
        body: duplicatePayload,
      }),
      env
    );
    assert.equal(dupRes.status, 200);
    const statusAfterDup = await (
      await handleGetPremiumStatus(
        new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/status"),
        env,
        fakeAuth
      )
    ).json();
    assert.equal(statusAfterDup.expires_at, firstExpiry);

    // 5. Early Yearly renewal via /api/payment-links/verify extends existing expiry by +365 days!
    const verifyRes = await handleVerifyPaymentLinkPayment(
      new Request("https://veyra-payments-api.auralearning.workers.dev/api/payment-links/verify", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ payment_id: "pay_VerifyYear002", plan: "yearly" }),
      }),
      env,
      fakeAuth
    );
    assert.equal(verifyRes.status, 200);
    const verifyJson = await verifyRes.json();
    assert.equal(verifyJson.extended_from_existing_expiry, true);
    assert.equal(verifyJson.expires_at, firstExpiry + 365 * 86_400_000);
    assert.equal(verifyJson.plan, "yearly");

    // 6. Simulate expired record and confirm automatic expiration on status fetch
    const stored = await env.SUBSCRIPTIONS_KV.get(`user_sub:${mockUser.uid}`, "json");
    stored.expires_at = Date.now() - 10_000;
    await env.SUBSCRIPTIONS_KV.put(`user_sub:${mockUser.uid}`, JSON.stringify(stored));

    const expiredStatus = await (
      await handleGetPremiumStatus(
        new Request("https://veyra-payments-api.auralearning.workers.dev/api/subscriptions/status"),
        env,
        fakeAuth
      )
    ).json();
    assert.equal(expiredStatus.status, "expired");
    assert.equal(expiredStatus.verified, false);
  } finally {
    globalThis.fetch = originalFetch;
  }
});
