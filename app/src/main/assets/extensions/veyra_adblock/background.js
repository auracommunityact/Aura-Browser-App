"use strict";

/**
 * VEYRA Browser Built-in Real-Time Request Blocking Extension.
 *
 * Receives live configuration, allowlist entries (permanent & temporary with expiration timestamps),
 * and categorized domain blocklists from Kotlin via GeckoView nativeMessaging, blocks matching
 * requests synchronously before they load via webRequest.onBeforeRequest, and reports genuine
 * blocked events back to Kotlin so protection statistics are always 100% real.
 */
(function () {
  const NATIVE_APP_NAME = "veyraAdblock";

  // Protected authentication & core browser infrastructure domains that must never break sign-ins
  const SAFE_AUTH_SUFFIXES = [
    "accounts.google.com",
    "apis.google.com",
    "gstatic.com",
    "appleid.apple.com",
    "login.microsoftonline.com",
    "login.live.com",
    "github.com",
    "challenges.cloudflare.com"
  ];

  const state = {
    enabled: false,
    blockAds: true,
    blockTrackers: true,
    blockAnalytics: true,
    blockMalicious: true,
    blockPhishing: true,
    ads: new Set(),
    trackers: new Set(),
    analytics: new Set(),
    malicious: new Set(),
    phishing: new Set(),
    // Map<normalizedDomain, expiresAtMsOrZeroForPermanent>
    allowlist: new Map()
  };

  let nativePort = null;

  function normalizeHost(rawUrl) {
    if (!rawUrl || typeof rawUrl !== "string") return "";
    try {
      const parsed = new URL(rawUrl);
      if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
        return "";
      }
      return (parsed.hostname || "").toLowerCase().replace(/\.$/, "");
    } catch (_e) {
      return "";
    }
  }

  function stripWww(host) {
    return host.startsWith("www.") ? host.slice(4) : host;
  }

  function matchesDomainSet(host, domainSet) {
    if (!host || domainSet.size === 0) return null;
    let candidate = host;
    while (candidate.length > 0) {
      if (domainSet.has(candidate)) {
        return candidate;
      }
      const dot = candidate.indexOf(".");
      if (dot === -1) break;
      candidate = candidate.slice(dot + 1);
    }
    return null;
  }

  function isSafeAuthHost(host) {
    for (let i = 0; i < SAFE_AUTH_SUFFIXES.length; i++) {
      const safe = SAFE_AUTH_SUFFIXES[i];
      if (host === safe || host.endsWith("." + safe)) {
        return true;
      }
    }
    return false;
  }

  function isHostAllowlisted(host, nowMs) {
    if (!host || state.allowlist.size === 0) return false;
    let candidate = stripWww(host);
    while (candidate.length > 0) {
      if (state.allowlist.has(candidate)) {
        const expiresAt = state.allowlist.get(candidate);
        if (expiresAt === 0 || nowMs < expiresAt) {
          return true;
        }
        // Automatically expire elapsed temporary pause
        state.allowlist.delete(candidate);
      }
      const dot = candidate.indexOf(".");
      if (dot === -1) break;
      candidate = candidate.slice(dot + 1);
    }
    return false;
  }

  function applyConfigMessage(msg) {
    if (!msg || typeof msg !== "object") return;
    if (msg.type === "config" || msg.type === "full_sync") {
      state.enabled = Boolean(msg.enabled);
      state.blockAds = msg.blockAds !== false;
      state.blockTrackers = msg.blockTrackers !== false;
      state.blockAnalytics = msg.blockAnalytics !== false;
      state.blockMalicious = msg.blockMalicious !== false;
      state.blockPhishing = msg.blockPhishing !== false;

      if (Array.isArray(msg.allowlist)) {
        const nextAllow = new Map();
        for (let i = 0; i < msg.allowlist.length; i++) {
          const entry = msg.allowlist[i];
          if (entry && typeof entry.domain === "string" && entry.domain.length > 0) {
            const domain = stripWww(entry.domain.toLowerCase());
            const exp = typeof entry.expiresAt === "number" && entry.expiresAt > 0 ? entry.expiresAt : 0;
            nextAllow.set(domain, exp);
          }
        }
        state.allowlist = nextAllow;
      }
    }

    if (msg.type === "full_sync" || msg.type === "rules") {
      if (Array.isArray(msg.ads)) state.ads = new Set(msg.ads);
      if (Array.isArray(msg.trackers)) state.trackers = new Set(msg.trackers);
      if (Array.isArray(msg.analytics)) state.analytics = new Set(msg.analytics);
      if (Array.isArray(msg.malicious)) state.malicious = new Set(msg.malicious);
      if (Array.isArray(msg.phishing)) state.phishing = new Set(msg.phishing);
    }
  }

  function notifyBlocked(requestHost, category, matchedDomain, pageHost) {
    if (!nativePort) return;
    try {
      nativePort.postMessage({
        type: "blocked",
        domain: requestHost,
        category: category,
        matchedDomain: matchedDomain,
        pageHost: pageHost || ""
      });
    } catch (_e) {
      // Ignore transient disconnect
    }
  }

  function handleBeforeRequest(details) {
    if (!state.enabled) return {};

    const requestHost = normalizeHost(details.url);
    if (!requestHost || isSafeAuthHost(requestHost)) {
      return {};
    }

    const pageHost = normalizeHost(details.documentUrl || details.originUrl || "");
    const nowMs = Date.now();

    // Respect permanent allowlist and active temporary pauses for both page & target host
    if (isHostAllowlisted(pageHost, nowMs) || isHostAllowlisted(requestHost, nowMs)) {
      return {};
    }

    const isMainFrame = details.type === "main_frame";

    // 1. Always protect against malicious & phishing domains (including top-level navigations & redirects)
    if (state.blockMalicious) {
      const matched = matchesDomainSet(requestHost, state.malicious);
      if (matched) {
        notifyBlocked(requestHost, "MALICIOUS", matched, pageHost);
        return { cancel: true };
      }
    }

    if (state.blockPhishing) {
      const matched = matchesDomainSet(requestHost, state.phishing);
      if (matched) {
        notifyBlocked(requestHost, "PHISHING", matched, pageHost);
        return { cancel: true };
      }
    }

    // 2. For advertising, trackers, and analytics: block subresources, third-party requests, iframes, and ad redirects
    if (state.blockAds) {
      const matched = matchesDomainSet(requestHost, state.ads);
      if (matched) {
        notifyBlocked(requestHost, "ADS", matched, pageHost);
        return { cancel: true };
      }
    }

    if (!isMainFrame && state.blockTrackers) {
      const matched = matchesDomainSet(requestHost, state.trackers);
      if (matched) {
        notifyBlocked(requestHost, "TRACKERS", matched, pageHost);
        return { cancel: true };
      }
    }

    if (!isMainFrame && state.blockAnalytics) {
      const matched = matchesDomainSet(requestHost, state.analytics);
      if (matched) {
        notifyBlocked(requestHost, "ANALYTICS", matched, pageHost);
        return { cancel: true };
      }
    }

    return {};
  }

  function connectNativeBridge() {
    try {
      nativePort = browser.runtime.connectNative(NATIVE_APP_NAME);
      nativePort.onMessage.addListener((message) => {
        applyConfigMessage(message);
      });
      nativePort.onDisconnect.addListener(() => {
        nativePort = null;
        setTimeout(connectNativeBridge, 1500);
      });
      nativePort.postMessage({ type: "ready" });
    } catch (_e) {
      nativePort = null;
    }
  }

  browser.webRequest.onBeforeRequest.addListener(
    handleBeforeRequest,
    { urls: ["http://*/*", "https://*/*"] },
    ["blocking"]
  );

  connectNativeBridge();
})();
