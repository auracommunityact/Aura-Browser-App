"use strict";

const NATIVE_APP = "veyraReader";
let nativePort = null;
const contentPorts = new Map();

function connectNative() {
  try {
    nativePort = browser.runtime.connectNative(NATIVE_APP);
    nativePort.onMessage.addListener((msg) => {
      if (!msg || typeof msg !== "object") return;
      if (msg.type === "extract_article") {
        handleExtractRequest(msg);
      }
    });
    nativePort.onDisconnect.addListener(() => {
      nativePort = null;
      setTimeout(connectNative, 1500);
    });
    nativePort.postMessage({ type: "ready" });
  } catch (_err) {
    nativePort = null;
  }
}

function sendNative(payload) {
  if (!nativePort) return;
  try {
    nativePort.postMessage(payload);
  } catch (_err) {
    // Native side will fall back cleanly if disconnected
  }
}

function normalizeUrlForMatch(raw) {
  try {
    const u = new URL(raw);
    u.hash = "";
    return u.toString().replace(/\/+$/, "");
  } catch (_e) {
    return String(raw || "").trim();
  }
}

function handleExtractRequest(msg) {
  const requestId = String(msg.requestId || "");
  const targetNorm = normalizeUrlForMatch(msg.targetUrl || "");
  let matchedPort = null;
  let fallbackPort = null;

  for (const [, entry] of contentPorts.entries()) {
    fallbackPort = entry.port;
    if (targetNorm && normalizeUrlForMatch(entry.url) === targetNorm) {
      matchedPort = entry.port;
      break;
    }
  }

  const chosen = matchedPort || fallbackPort;
  if (!chosen) {
    sendNative({
      type: "article_extracted",
      requestId,
      ok: false,
      reason: "no_content_script",
    });
    return;
  }

  try {
    chosen.postMessage({
      type: "extract_article",
      requestId,
    });
  } catch (_err) {
    sendNative({
      type: "article_extracted",
      requestId,
      ok: false,
      reason: "port_post_failed",
    });
  }
}

browser.runtime.onConnect.addListener((port) => {
  if (!port || port.name !== "veyra-reader-content") return;
  const tabId = port.sender && port.sender.tab ? port.sender.tab.id : Math.random();
  const pageUrl = (port.sender && port.sender.url) || "";
  contentPorts.set(tabId, { port, url: pageUrl });

  port.onMessage.addListener((msg) => {
    if (!msg || typeof msg !== "object") return;
    if (msg.type === "page_ready" && msg.url) {
      const existing = contentPorts.get(tabId);
      if (existing) existing.url = msg.url;
      return;
    }
    if (msg.type === "article_extracted") {
      sendNative(msg);
    }
  });

  port.onDisconnect.addListener(() => {
    const existing = contentPorts.get(tabId);
    if (existing && existing.port === port) {
      contentPorts.delete(tabId);
    }
  });
});

connectNative();
