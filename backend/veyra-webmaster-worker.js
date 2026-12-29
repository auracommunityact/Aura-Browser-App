/**
 * VEYRA Search — Webmaster Verification, Robots.txt & Sitemap Discovery Cloudflare Worker
 * Organization: AURA COMMUNITY ACT
 * Firebase Project ID: gen-lang-client-0843144820
 * Firestore Database ID: ai-studio-android-aurabrow-b7d83bda-7e73-4aac-9987-647730580bf6
 *
 * Security Guarantees:
 * - Zero Firebase Blaze plan dependency: runs on Cloudflare Workers + Cloud Firestore REST API.
 * - Cryptographically verifies Firebase Auth ID tokens (RS256 via Google JWKS).
 * - Never trusts client-asserted verification results; verifies live HTML file, <meta>, or DNS TXT
 *   against the SHA-256 `verificationTokenHash` stored in Firestore `/websites/{websiteId}`.
 * - Strict SSRF protection: blocks private/loopback/link-local/CGNAT/ULA IPs, validates DoH DNS
 *   A/AAAA resolution before fetching, rejects cross-domain redirects, and disallows XXE/ENTITY XML.
 * - Writes server-only audit trails (`website_verifications`, `sitemaps`, `crawl_jobs`, `crawl_logs`)
 *   using a server-side Google Service Account OAuth2 token (`FIREBASE_SERVICE_ACCOUNT_JSON`).
 * - Never marks pages `INDEXED` solely from sitemap discovery; sitemaps queue `CRAWL_PENDING` jobs.
 */

import {
  handleCreateDeveloperKey,
  handleDeveloperDocs,
  handleDeveloperOpenSearchXml,
  handleDeveloperSearch,
  handleDeveloperSuggest,
  handleDeveloperUsage,
  handleListDeveloperKeys,
  handleRegenerateDeveloperKey,
  handleRevokeDeveloperKey,
} from "./developer-gateway.js";
import {
  handleAdminDashboard,
  handleAdminListApiKeys,
  handleAdminListAuditLogs,
  handleAdminListDevelopers,
  handleAdminListUsers,
  handleAdminRevokeApiKey,
  handleAdminSetDeveloperStatus,
  handleAdminSetUserStatus,
  handleCreateDeveloperAccount,
  handleGetDeveloperAccount,
  handleGetMyAccount,
  handleListRegisteredServices,
} from "./account-admin-gateway.js";

const FIREBASE_JWKS_URL =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const DEFAULT_PROJECT_ID = "gen-lang-client-0843144820";
const DEFAULT_DATABASE_ID = "ai-studio-android-aurabrow-b7d83bda-7e73-4aac-9987-647730580bf6";
const DEFAULT_DOH_ENDPOINT = "https://cloudflare-dns.com/dns-query";
const MAX_REDIRECT_HOPS = 3;
const MAX_BODY_BYTES = 512 * 1024;
const MAX_SITEMAP_INDEX_CHILDREN = 10;
const MAX_ENQUEUED_URLS_PER_RUN = 250;
const DEFAULT_FETCH_TIMEOUT_MS = 10_000;
const DEFAULT_CRAWL_BATCH_SIZE = 5;
const MAX_CRAWL_BATCH_SIZE = 15;
const MAX_CRAWL_ATTEMPTS = 3;
const STALE_CRAWLING_LOCK_MS = 5 * 60 * 1000;
const MAX_STORED_BODY_CHARS = 50_000;
const MAX_RETRY_BACKOFF_MS = 60 * 60 * 1000;

export const VEYRA_CRAWLER_USER_AGENT = "VEYRABot/1.0 (+https://veyra.search/bot)";
export const VEYRA_CRAWLER_AGENT_TOKEN = "veyrabot";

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

export async function sha256Hex(value) {
  const bytes = new TextEncoder().encode(String(value));
  const digest = await crypto.subtle.digest("SHA-256", bytes);
  return toHex(digest);
}

export function timingSafeEqualHex(aHex, bHex) {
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

function uint8ArrayToBase64Url(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

// ==================== Domain Normalization & SSRF Guard ====================

export function normalizeDomain(rawInput) {
  if (typeof rawInput !== "string") return null;
  const trimmed = rawInput.trim();
  if (!trimmed || /\s/.test(trimmed)) return null;
  let parsed;
  try {
    parsed = new URL(trimmed.includes("://") ? trimmed : `https://${trimmed}`);
  } catch {
    return null;
  }
  if (parsed.protocol !== "http:" && parsed.protocol !== "https:") return null;
  if (parsed.username || parsed.password) return null;
  let host = parsed.hostname.toLowerCase().replace(/\.+$/, "");
  if (host.startsWith("www.")) host = host.slice(4);
  if (!host || host.length < 3 || host.length > 253 || host.includes("..")) return null;
  if (host === "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return null;
  if (isIpAddressLiteral(host)) return null;
  if (!/^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/.test(host)) {
    return null;
  }
  const tld = host.split(".").pop() || "";
  if (tld.length < 2 || /^\d+$/.test(tld)) return null;
  return host;
}

export async function deterministicWebsiteId(domainInput) {
  const canonical = normalizeDomain(domainInput) || String(domainInput || "").trim().replace(/\.+$/, "").toLowerCase().replace(/^www\./, "");
  const hash = await sha256Hex(`veyra-site:${canonical}`);
  return `site_${hash.slice(0, 32)}`;
}

export function normalizeCrawlUrl(rawUrl) {
  try {
    const parsed = new URL(String(rawUrl || "").trim());
    if (parsed.protocol !== "https:" && parsed.protocol !== "http:") return null;
    parsed.hash = "";
    parsed.hostname = parsed.hostname.toLowerCase().replace(/\.+$/, "");
    if ((parsed.protocol === "https:" && parsed.port === "443") ||
        (parsed.protocol === "http:" && parsed.port === "80")) {
      parsed.port = "";
    }
    if (parsed.pathname.length > 1 && parsed.pathname.endsWith("/")) {
      parsed.pathname = parsed.pathname.replace(/\/+$/, "") || "/";
    }
    return parsed.toString();
  } catch {
    return null;
  }
}

export async function deterministicPageId(websiteId, canonicalUrl) {
  const normalized = normalizeCrawlUrl(canonicalUrl) || String(canonicalUrl || "").trim();
  const hash = await sha256Hex(normalized);
  return `pg_${websiteId}_${hash.slice(0, 16)}`;
}

export function isHostWithinDomainScope(candidateHost, rootDomain) {
  const cleanHost = String(candidateHost || "").toLowerCase().replace(/\.$/, "");
  const cleanRoot = String(rootDomain || "").toLowerCase().replace(/\.$/, "");
  if (!cleanHost || !cleanRoot) return false;
  return cleanHost === cleanRoot || cleanHost.endsWith(`.${cleanRoot}`);
}

export function isIpAddressLiteral(host) {
  const h = String(host || "").trim().replace(/^\[|\]$/g, "");
  if (!h) return false;
  if (/^\d{1,3}(?:\.\d{1,3}){3}$/.test(h)) return true;
  if (/^\d+$/.test(h) || /^0x[0-9a-f]+$/i.test(h)) return true;
  if (h.includes(":")) return true;
  return false;
}

export function isBlockedIpAddress(ipRaw) {
  const ip = String(ipRaw || "").trim().replace(/^\[|\]$/g, "").toLowerCase();
  if (!ip) return true;

  // Handle IPv4-mapped IPv6 e.g. ::ffff:127.0.0.1 or ::ffff:7f00:1
  if (ip.startsWith("::ffff:")) {
    const tail = ip.slice(7);
    if (/^\d{1,3}(?:\.\d{1,3}){3}$/.test(tail)) {
      return isBlockedIpAddress(tail);
    }
    const hexMatch = tail.match(/^([0-9a-f]{1,4}):([0-9a-f]{1,4})$/);
    if (hexMatch) {
      const hi = parseInt(hexMatch[1], 16);
      const lo = parseInt(hexMatch[2], 16);
      const mapped = `${(hi >> 8) & 0xff}.${hi & 0xff}.${(lo >> 8) & 0xff}.${lo & 0xff}`;
      return isBlockedIpAddress(mapped);
    }
    return true;
  }

  // IPv4 dotted quad
  const ipv4Match = ip.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
  if (ipv4Match) {
    const octets = ipv4Match.slice(1).map((n) => Number.parseInt(n, 10));
    if (octets.some((o) => Number.isNaN(o) || o < 0 || o > 255)) return true;
    const [b0, b1] = octets;
    if (b0 === 0) return true; // 0.0.0.0/8
    if (b0 === 10) return true; // RFC1918
    if (b0 === 100 && b1 >= 64 && b1 <= 127) return true; // CGNAT 100.64.0.0/10
    if (b0 === 127) return true; // Loopback 127.0.0.0/8
    if (b0 === 169 && b1 === 254) return true; // Link-local / Cloud Metadata
    if (b0 === 172 && b1 >= 16 && b1 <= 31) return true; // RFC1918
    if (b0 === 192 && b1 === 168) return true; // RFC1918
    if (b0 === 192 && b1 === 0 && octets[2] === 2) return true; // TEST-NET-1
    if (b0 === 198 && (b1 === 18 || b1 === 19)) return true; // Benchmarking
    if (b0 >= 224) return true; // Multicast & Reserved
    return false;
  }

  // IPv6
  if (ip === "::" || ip === "::1" || ip === "0:0:0:0:0:0:0:1" || ip === "0:0:0:0:0:0:0:0") {
    return true;
  }
  const firstSegment = ip.split(":")[0] || "";
  if (firstSegment) {
    const v = parseInt(firstSegment, 16);
    if (!Number.isNaN(v)) {
      if ((v & 0xfe00) === 0xfc00) return true; // fc00::/7 Unique Local
      if ((v & 0xffc0) === 0xfe80) return true; // fe80::/10 Link-local
      if ((v & 0xff00) === 0xff00) return true; // ff00::/8 Multicast
    }
  }
  if (ip.includes(":")) return false;
  return true;
}

export async function queryDnsOverHttps(hostname, recordType, fetchImpl = fetch, dohEndpoint = DEFAULT_DOH_ENDPOINT) {
  const url = `${dohEndpoint}?name=${encodeURIComponent(hostname)}&type=${encodeURIComponent(recordType)}`;
  const res = await fetchImpl(url, {
    method: "GET",
    headers: { Accept: "application/dns-json" },
  });
  if (!res.ok) {
    throw new Error(`DNS-over-HTTPS query failed with HTTP ${res.status}`);
  }
  const data = await res.json();
  return Array.isArray(data?.Answer) ? data.Answer : [];
}

export async function validatePublicHttpUrl(
  rawUrl,
  {
    allowedRootDomain = null,
    fetchImpl = fetch,
    dohEndpoint = DEFAULT_DOH_ENDPOINT,
    skipDnsCheck = false,
  } = {}
) {
  let parsed;
  try {
    parsed = new URL(String(rawUrl || "").trim());
  } catch {
    throw new Error("Malformed URL.");
  }
  if (parsed.protocol !== "https:" && parsed.protocol !== "http:") {
    throw new Error("Only http and https URLs are permitted.");
  }
  if (parsed.username || parsed.password) {
    throw new Error("Embedded URL credentials are not allowed.");
  }
  if (parsed.port && parsed.port !== "80" && parsed.port !== "443") {
    throw new Error("Non-standard ports are blocked.");
  }
  const host = parsed.hostname.toLowerCase().replace(/\.$/, "");
  if (
    !host ||
    host === "localhost" ||
    host.endsWith(".local") ||
    host.endsWith(".internal") ||
    host === "metadata.google.internal" ||
    isIpAddressLiteral(host)
  ) {
    throw new Error(`Blocked unsafe host '${host}'.`);
  }
  if (allowedRootDomain && !isHostWithinDomainScope(host, allowedRootDomain)) {
    throw new Error(`Host '${host}' escapes verified domain scope '${allowedRootDomain}'.`);
  }

  if (!skipDnsCheck) {
    const [aRecords, aaaaRecords] = await Promise.all([
      queryDnsOverHttps(host, "A", fetchImpl, dohEndpoint).catch(() => []),
      queryDnsOverHttps(host, "AAAA", fetchImpl, dohEndpoint).catch(() => []),
    ]);
    const ips = [...aRecords, ...aaaaRecords]
      .filter((r) => r && (r.type === 1 || r.type === 28) && typeof r.data === "string")
      .map((r) => r.data.trim());

    if (ips.length === 0) {
      throw new Error(`DNS resolution failed for '${host}'.`);
    }
    for (const ip of ips) {
      if (isBlockedIpAddress(ip)) {
        throw new Error(`Blocked private or reserved DNS resolution (${ip}) for '${host}'.`);
      }
    }
  }

  return parsed.toString();
}

export async function safeFetchText(
  initialUrl,
  {
    allowedRootDomain = null,
    fetchImpl = fetch,
    dohEndpoint = DEFAULT_DOH_ENDPOINT,
    skipDnsCheck = false,
    maxRedirects = MAX_REDIRECT_HOPS,
    maxBytes = MAX_BODY_BYTES,
    timeoutMs = DEFAULT_FETCH_TIMEOUT_MS,
    headers = {},
  } = {}
) {
  let currentUrl = await validatePublicHttpUrl(initialUrl, {
    allowedRootDomain,
    fetchImpl,
    dohEndpoint,
    skipDnsCheck,
  });

  for (let hop = 0; hop <= maxRedirects; hop++) {
    const controller = typeof AbortController === "function" ? new AbortController() : null;
    const timer = controller && timeoutMs > 0
      ? setTimeout(() => controller.abort(new Error(`Request timed out after ${timeoutMs}ms`)), timeoutMs)
      : null;

    let res;
    try {
      res = await fetchImpl(currentUrl, {
        method: "GET",
        redirect: "manual",
        signal: controller?.signal,
        headers: {
          "User-Agent": VEYRA_CRAWLER_USER_AGENT,
          ...headers,
        },
      });
    } catch (err) {
      if (err?.name === "AbortError") {
        throw new Error(`Fetch timed out after ${timeoutMs}ms.`);
      }
      throw err;
    } finally {
      if (timer) clearTimeout(timer);
    }

    if (res.status >= 300 && res.status < 400) {
      const location = res.headers.get("location");
      if (!location) {
        throw new Error(`Redirect response (${res.status}) missing Location header.`);
      }
      if (hop === maxRedirects) {
        throw new Error(`Exceeded maximum redirect hops (${maxRedirects}).`);
      }
      const nextUrl = new URL(location, currentUrl).toString();
      currentUrl = await validatePublicHttpUrl(nextUrl, {
        allowedRootDomain,
        fetchImpl,
        dohEndpoint,
        skipDnsCheck,
      });
      continue;
    }

    const contentType = res.headers?.get?.("content-type") || "";
    const retryAfter = res.headers?.get?.("retry-after") || null;
    const xRobotsTag = res.headers?.get?.("x-robots-tag") || "";
    const buf = await res.arrayBuffer();
    if (buf.byteLength > maxBytes) {
      const sliced = new Uint8Array(buf, 0, maxBytes);
      return {
        ok: res.ok,
        status: res.status,
        finalUrl: currentUrl,
        contentType,
        retryAfter,
        xRobotsTag,
        body: new TextDecoder().decode(sliced),
        truncated: true,
      };
    }

    return {
      ok: res.ok,
      status: res.status,
      finalUrl: currentUrl,
      contentType,
      retryAfter,
      xRobotsTag,
      body: new TextDecoder().decode(buf),
      truncated: false,
    };
  }

  throw new Error("Redirect loop detected.");
}

// ==================== Verification Matchers ====================

export function verifyHtmlFileContent(htmlText, rawToken) {
  if (typeof htmlText !== "string" || typeof rawToken !== "string" || !rawToken.trim()) {
    return false;
  }
  const clean = htmlText.trim();
  if (!clean) return false;
  const expectedLine = `veyra-site-verification: ${rawToken.trim()}`;
  if (clean === expectedLine || clean === rawToken.trim()) return true;
  const lines = clean.split(/\r?\n/).map((l) => l.trim());
  return lines.includes(expectedLine) || lines.includes(rawToken.trim());
}

export function verifyHtmlMetaTag(htmlText, rawToken) {
  if (typeof htmlText !== "string" || typeof rawToken !== "string" || !rawToken.trim()) {
    return false;
  }
  const token = rawToken.trim();
  const metaTags = htmlText.match(/<meta\b[^>]*>/gi) || [];
  for (const tag of metaTags) {
    const attrs = {};
    const attrRegex = /([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))/g;
    let m;
    while ((m = attrRegex.exec(tag)) !== null) {
      const key = m[1].toLowerCase();
      const val = (m[2] ?? m[3] ?? m[4] ?? "").trim();
      attrs[key] = val;
    }
    if (
      attrs.name &&
      attrs.name.toLowerCase() === "veyra-site-verification" &&
      attrs.content === token
    ) {
      return true;
    }
  }
  return false;
}

export function parseDnsTxtRecordValue(rawData) {
  const s = String(rawData || "").trim();
  if (!s) return "";
  if (s.includes('"')) {
    const segments = [];
    const regex = /"((?:[^"\\]|\\.)*)"/g;
    let m;
    while ((m = regex.exec(s)) !== null) {
      segments.push(m[1].replace(/\\"/g, '"'));
    }
    if (segments.length > 0) return segments.join("").trim();
  }
  return s;
}

export function verifyDnsTxtAnswers(answers, rawToken) {
  const token = String(rawToken || "").trim();
  if (!token || !Array.isArray(answers)) return false;
  const expectedPrefix = `veyra-verification=${token}`;
  for (const ans of answers) {
    if (!ans || (ans.type !== undefined && ans.type !== 16)) continue;
    const decoded = parseDnsTxtRecordValue(ans.data);
    if (decoded === expectedPrefix || decoded === token) {
      return true;
    }
  }
  return false;
}

// ==================== Robots.txt & Sitemap XML Parsers ====================

function compileRobotsPattern(pattern) {
  const escaped = pattern
    .replace(/[.+?^${}()|[\]\\]/g, "\\$&")
    .replace(/\*/g, ".*");
  const endsWithAnchor = pattern.endsWith("$");
  const core = endsWithAnchor ? `${escaped.slice(0, -2)}$` : escaped;
  return new RegExp(`^${core}`);
}

export function parseRobotsTxt(rawText, rootDomain = null) {
  const lines = String(rawText || "").split(/\r?\n/);
  const groups = [];
  const sitemaps = [];
  let currentGroup = null;
  let lastWasUserAgent = false;

  for (const rawLine of lines) {
    const withoutComment = rawLine.replace(/#.*$/, "").trim();
    if (!withoutComment) {
      lastWasUserAgent = false;
      continue;
    }
    const colonIdx = withoutComment.indexOf(":");
    if (colonIdx <= 0) continue;
    const field = withoutComment.slice(0, colonIdx).trim().toLowerCase();
    const value = withoutComment.slice(colonIdx + 1).trim();

    if (field === "sitemap") {
      if (value) {
        if (!rootDomain) {
          sitemaps.push(value);
        } else {
          try {
            const u = new URL(value);
            if (
              (u.protocol === "https:" || u.protocol === "http:") &&
              isHostWithinDomainScope(u.hostname, rootDomain)
            ) {
              sitemaps.push(u.toString());
            }
          } catch {
            // Ignore malformed Sitemap directive
          }
        }
      }
      lastWasUserAgent = false;
      continue;
    }

    if (field === "user-agent") {
      if (!currentGroup || !lastWasUserAgent) {
        currentGroup = {
          agents: [],
          allow: [],
          disallow: [],
          crawlDelaySeconds: null,
        };
        groups.push(currentGroup);
      }
      if (value) currentGroup.agents.push(value.toLowerCase());
      lastWasUserAgent = true;
      continue;
    }

    lastWasUserAgent = false;
    if (!currentGroup) continue;

    if (field === "allow" && value) {
      currentGroup.allow.push(value);
    } else if (field === "disallow" && value) {
      currentGroup.disallow.push(value);
    } else if (field === "crawl-delay") {
      const parsedDelay = Number.parseFloat(value);
      if (Number.isFinite(parsedDelay) && parsedDelay >= 0) {
        currentGroup.crawlDelaySeconds = Math.min(86400, Math.round(parsedDelay));
      }
    }
  }

  // RFC 9309: Prefer specific VEYRABot rules if present; otherwise combine wildcard `*` groups.
  const specificGroups = groups.filter((g) =>
    g.agents.some((a) => a === VEYRA_CRAWLER_AGENT_TOKEN || a === "veyrabot/1.0")
  );
  const effectiveGroups =
    specificGroups.length > 0
      ? specificGroups
      : groups.filter((g) => g.agents.includes("*"));

  const allowRules = [];
  const disallowRules = [];
  let crawlDelaySeconds = null;

  for (const grp of effectiveGroups) {
    allowRules.push(...grp.allow);
    disallowRules.push(...grp.disallow);
    if (grp.crawlDelaySeconds !== null) {
      crawlDelaySeconds =
        crawlDelaySeconds === null
          ? grp.crawlDelaySeconds
          : Math.max(crawlDelaySeconds, grp.crawlDelaySeconds);
    }
  }

  return {
    sitemaps: [...new Set(sitemaps)],
    allowRules: [...new Set(allowRules)],
    disallowRules: [...new Set(disallowRules)],
    crawlDelaySeconds,
    matchedAgent: specificGroups.length > 0 ? "VEYRABot" : effectiveGroups.length > 0 ? "*" : "default-allow",
  };
}

export function isUrlAllowedByRobots(policy, targetUrl) {
  let pathWithQuery = "/";
  try {
    const parsed = new URL(targetUrl);
    pathWithQuery = `${parsed.pathname || "/"}${parsed.search || ""}`;
  } catch {
    return false;
  }

  let bestMatchLen = -1;
  let bestIsAllow = true;

  for (const pattern of policy.disallowRules || []) {
    if (!pattern) continue;
    const regex = compileRobotsPattern(pattern);
    if (regex.test(pathWithQuery)) {
      const score = pattern.length;
      if (score > bestMatchLen) {
        bestMatchLen = score;
        bestIsAllow = false;
      }
    }
  }

  for (const pattern of policy.allowRules || []) {
    if (!pattern) continue;
    const regex = compileRobotsPattern(pattern);
    if (regex.test(pathWithQuery)) {
      const score = pattern.length;
      // Per RFC 9309, Allow wins ties with equal-length Disallow rules
      if (score >= bestMatchLen) {
        bestMatchLen = score;
        bestIsAllow = true;
      }
    }
  }

  return bestIsAllow;
}

function decodeXmlEntities(value) {
  return String(value || "")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'");
}

function extractXmlTagText(block, tagName) {
  const regex = new RegExp(`<(?:[a-zA-Z0-9_-]+:)?${tagName}\\b[^>]*>([\\s\\S]*?)<\\/(?:[a-zA-Z0-9_-]+:)?${tagName}>`, "i");
  const match = block.match(regex);
  if (!match) return null;
  return decodeXmlEntities(match[1].replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, "$1").trim());
}

export function parseSitemapXml(xmlText, rootDomain) {
  const text = String(xmlText || "").trim();
  if (!text) {
    throw new Error("Empty sitemap XML document.");
  }
  // Strict XXE / DOCTYPE guard
  if (/<!DOCTYPE\b|<!ENTITY\b/i.test(text)) {
    throw new Error("XML DOCTYPE and ENTITY declarations are forbidden for security.");
  }

  const isIndex = /<(?:[a-zA-Z0-9_-]+:)?sitemapindex\b/i.test(text);
  const isUrlSet = /<(?:[a-zA-Z0-9_-]+:)?urlset\b/i.test(text);

  if (!isIndex && !isUrlSet) {
    throw new Error("Document is neither a valid XML <urlset> nor <sitemapindex>.");
  }

  const seenLocs = new Set();
  if (isIndex) {
    const childSitemaps = [];
    const blockRegex = /<(?:[a-zA-Z0-9_-]+:)?sitemap\b[^>]*>([\s\S]*?)<\/(?:[a-zA-Z0-9_-]+:)?sitemap>/gi;
    let m;
    while ((m = blockRegex.exec(text)) !== null) {
      const locRaw = extractXmlTagText(m[1], "loc");
      const lastmod = extractXmlTagText(m[1], "lastmod");
      if (!locRaw) continue;
      try {
        const parsed = new URL(locRaw);
        if (
          (parsed.protocol === "https:" || parsed.protocol === "http:") &&
          isHostWithinDomainScope(parsed.hostname, rootDomain) &&
          !seenLocs.has(parsed.toString())
        ) {
          seenLocs.add(parsed.toString());
          childSitemaps.push({ loc: parsed.toString(), lastmod: lastmod || null });
        }
      } catch {
        // Skip invalid URL
      }
    }
    return { kind: "SITEMAP_INDEX", childSitemaps, urls: [] };
  }

  const urls = [];
  const urlRegex = /<(?:[a-zA-Z0-9_-]+:)?url\b[^>]*>([\s\S]*?)<\/(?:[a-zA-Z0-9_-]+:)?url>/gi;
  let m;
  while ((m = urlRegex.exec(text)) !== null) {
    const locRaw = extractXmlTagText(m[1], "loc");
    const lastmod = extractXmlTagText(m[1], "lastmod");
    if (!locRaw) continue;
    try {
      const parsed = new URL(locRaw);
      if (
        (parsed.protocol === "https:" || parsed.protocol === "http:") &&
        !isIpAddressLiteral(parsed.hostname) &&
        isHostWithinDomainScope(parsed.hostname, rootDomain) &&
        !seenLocs.has(parsed.toString())
      ) {
        seenLocs.add(parsed.toString());
        urls.push({
          loc: parsed.toString(),
          canonicalUrl: parsed.toString(),
          lastmod: lastmod || null,
        });
      }
    } catch {
      // Skip out-of-scope or malformed URL
    }
  }
  return { kind: "URLSET", childSitemaps: [], urls };
}

// ==================== Firebase Auth ID Token Verification ====================

export async function verifyFirebaseIdToken(request, env) {
  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ")) {
    console.warn("[firebase-jwt] reason=missing_bearer");
    return null;
  }
  const token = authHeader.slice(7).trim();
  const parts = token.split(".");
  if (parts.length !== 3) {
    console.warn("[firebase-jwt] reason=malformed_jwt");
    return null;
  }

  try {
    const header = JSON.parse(new TextDecoder().decode(base64UrlToUint8Array(parts[0])));
    const payload = JSON.parse(new TextDecoder().decode(base64UrlToUint8Array(parts[1])));
    const signatureBytes = base64UrlToUint8Array(parts[2]);

    const projectId = (env.FIREBASE_PROJECT_ID || DEFAULT_PROJECT_ID).trim();
    const nowSec = Math.floor(Date.now() / 1000);
    if (header.alg !== "RS256" || !header.kid) {
      console.warn("[firebase-jwt] reason=bad_alg_or_kid");
      return null;
    }
    if (payload.aud !== projectId) {
      console.warn("[firebase-jwt] reason=aud_mismatch");
      return null;
    }
    if (payload.iss !== `https://securetoken.google.com/${projectId}`) {
      console.warn("[firebase-jwt] reason=iss_mismatch");
      return null;
    }
    if (typeof payload.sub !== "string" || payload.sub.length === 0) {
      console.warn("[firebase-jwt] reason=missing_sub");
      return null;
    }
    if (typeof payload.exp !== "number" || payload.exp <= nowSec) {
      console.warn("[firebase-jwt] reason=expired");
      return null;
    }
    if (typeof payload.iat !== "number" || payload.iat > nowSec + 300) {
      console.warn("[firebase-jwt] reason=iat_future");
      return null;
    }

    let jwks = env.SUBSCRIPTIONS_KV
      ? await env.SUBSCRIPTIONS_KV.get("cache:firebase_jwks_v1", "json")
      : null;
    let jwk = jwks?.keys?.find((k) => k.kid === header.kid);
    if (!jwk) {
      const res = await fetch(FIREBASE_JWKS_URL);
      if (!res.ok) {
        console.warn(`[firebase-jwt] reason=jwks_fetch_failed http=${res.status}`);
        return null;
      }
      jwks = await res.json();
      if (env.SUBSCRIPTIONS_KV) {
        await env.SUBSCRIPTIONS_KV.put("cache:firebase_jwks_v1", JSON.stringify(jwks), {
          expirationTtl: 3600,
        });
      }
      jwk = jwks?.keys?.find((k) => k.kid === header.kid);
    }
    if (!jwk) {
      console.warn("[firebase-jwt] reason=jwks_kid_missing");
      return null;
    }

    const cryptoKey = await crypto.subtle.importKey(
      "jwk",
      jwk,
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["verify"]
    );
    const signedData = new TextEncoder().encode(`${parts[0]}.${parts[1]}`);
    const valid = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", cryptoKey, signatureBytes, signedData);
    if (!valid) {
      console.warn("[firebase-jwt] reason=bad_sig");
      return null;
    }

    return {
      uid: payload.sub,
      email: typeof payload.email === "string" ? payload.email : null,
      emailVerified: Boolean(payload.email_verified),
    };
  } catch (err) {
    console.warn(`[firebase-jwt] reason=parse_error error=${err?.name || "Error"}`);
    return null;
  }
}

// ==================== Server-Side Firestore REST Admin Client ====================

function pemToArrayBuffer(pem) {
  const clean = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(clean);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

export function encodeFirestoreValue(val) {
  if (val === null || val === undefined) return { nullValue: null };
  if (val instanceof Date) return { timestampValue: val.toISOString() };
  if (typeof val === "object" && val.__timestampIso) return { timestampValue: val.__timestampIso };
  if (typeof val === "boolean") return { booleanValue: val };
  if (typeof val === "number") {
    return Number.isInteger(val) ? { integerValue: String(val) } : { doubleValue: val };
  }
  if (typeof val === "string") return { stringValue: val };
  if (Array.isArray(val)) {
    return { arrayValue: { values: val.map((item) => encodeFirestoreValue(item)) } };
  }
  if (typeof val === "object") {
    const fields = {};
    for (const [k, v] of Object.entries(val)) {
      fields[k] = encodeFirestoreValue(v);
    }
    return { mapValue: { fields } };
  }
  return { stringValue: String(val) };
}

export function decodeFirestoreValue(fv) {
  if (!fv || typeof fv !== "object") return null;
  if ("nullValue" in fv) return null;
  if ("stringValue" in fv) return fv.stringValue;
  if ("booleanValue" in fv) return Boolean(fv.booleanValue);
  if ("integerValue" in fv) return Number.parseInt(fv.integerValue, 10);
  if ("doubleValue" in fv) return Number(fv.doubleValue);
  if ("timestampValue" in fv) return fv.timestampValue;
  if ("arrayValue" in fv) {
    return (fv.arrayValue?.values || []).map((item) => decodeFirestoreValue(item));
  }
  if ("mapValue" in fv) {
    const out = {};
    for (const [k, v] of Object.entries(fv.mapValue?.fields || {})) {
      out[k] = decodeFirestoreValue(v);
    }
    return out;
  }
  return null;
}

function decodeFirestoreDocument(doc) {
  const out = {};
  for (const [k, v] of Object.entries(doc?.fields || {})) {
    out[k] = decodeFirestoreValue(v);
  }
  return out;
}

let cachedServiceToken = { clientEmail: null, token: null, expMs: 0 };

async function getGoogleAccessToken(env, fetchImpl = fetch) {
  const saRaw = env?.FIREBASE_SERVICE_ACCOUNT_JSON;
  if (!saRaw) {
    throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON secret is not configured on Worker.");
  }
  let sa;
  try {
    sa = typeof saRaw === "string" ? JSON.parse(saRaw) : saRaw;
  } catch {
    throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON secret contains invalid JSON.");
  }
  if (!sa?.client_email || !sa?.private_key) {
    throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON secret is missing required client_email or private_key.");
  }
  if (
    cachedServiceToken.token &&
    cachedServiceToken.clientEmail === sa.client_email &&
    cachedServiceToken.expMs - Date.now() > 60_000
  ) {
    return cachedServiceToken.token;
  }

  const nowSec = Math.floor(Date.now() / 1000);
  const headerB64 = uint8ArrayToBase64Url(
    new TextEncoder().encode(JSON.stringify({ alg: "RS256", typ: "JWT" }))
  );
  const claimB64 = uint8ArrayToBase64Url(
    new TextEncoder().encode(
      JSON.stringify({
        iss: sa.client_email,
        scope: "https://www.googleapis.com/auth/datastore",
        aud: "https://oauth2.googleapis.com/token",
        iat: nowSec,
        exp: nowSec + 3600,
      })
    )
  );
  const signingInput = `${headerB64}.${claimB64}`;
  const privateKey = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    privateKey,
    new TextEncoder().encode(signingInput)
  );
  const jwt = `${signingInput}.${uint8ArrayToBase64Url(new Uint8Array(signature))}`;

  const tokenRes = await fetchImpl("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: `grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=${encodeURIComponent(jwt)}`,
  });
  const tokenJson = await tokenRes.json().catch(() => null);
  if (!tokenRes.ok || !tokenJson?.access_token) {
    const err = new Error(`Failed to obtain Google OAuth token (${tokenRes.status}).`);
    err.httpStatus = tokenRes.status;
    throw err;
  }
  cachedServiceToken = {
    clientEmail: sa.client_email,
    token: tokenJson.access_token,
    expMs: Date.now() + (tokenJson.expires_in || 3600) * 1000,
  };
  return cachedServiceToken.token;
}

export function createFirestoreRestClient(env, fetchImpl = fetch) {
  const projectId = (env?.FIREBASE_PROJECT_ID || DEFAULT_PROJECT_ID).trim();
  const databaseId = (env?.FIRESTORE_DATABASE_ID || DEFAULT_DATABASE_ID).trim();
  const baseDocUrl = `https://firestore.googleapis.com/v1/projects/${projectId}/databases/${databaseId}/documents`;

  const assertCollectionName = (collection) => {
    const name = String(collection || "").trim();
    if (!/^[a-zA-Z0-9_-]{1,128}$/.test(name)) {
      throw new Error("Invalid Firestore collection name.");
    }
    return name;
  };

  return {
    async getDoc(collection, docId) {
      const col = assertCollectionName(collection);
      const token = await getGoogleAccessToken(env, fetchImpl);
      const res = await fetchImpl(`${baseDocUrl}/${encodeURIComponent(col)}/${encodeURIComponent(docId)}`, {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (res.status === 404) return null;
      if (!res.ok) {
        const err = new Error(`Firestore GET ${col}/${docId} failed (${res.status}).`);
        err.httpStatus = res.status;
        throw err;
      }
      return decodeFirestoreDocument(await res.json());
    },

    async listCollection(collection, { pageSize = 300, maxPages = 20 } = {}) {
      const col = assertCollectionName(collection);
      const safePageSize = Math.max(1, Math.min(300, Number.isInteger(pageSize) ? pageSize : 300));
      const safeMaxPages = Math.max(1, Math.min(50, Number.isInteger(maxPages) ? maxPages : 20));
      const token = await getGoogleAccessToken(env, fetchImpl);
      const documents = [];
      let pageToken = "";

      for (let page = 0; page < safeMaxPages; page++) {
        const params = new URLSearchParams({ pageSize: String(safePageSize) });
        if (pageToken) {
          params.set("pageToken", pageToken);
        }
        const res = await fetchImpl(`${baseDocUrl}/${encodeURIComponent(col)}?${params.toString()}`, {
          method: "GET",
          headers: { Authorization: `Bearer ${token}` },
        });
        if (res.status === 404) {
          return { documents: [] };
        }
        if (!res.ok) {
          const text = await res.text();
          const err = new Error(`Firestore LIST ${col} failed (${res.status}): ${text.slice(0, 200)}`);
          err.httpStatus = res.status;
          throw err;
        }
        const data = await res.json();
        if (Array.isArray(data?.documents)) {
          documents.push(...data.documents);
        }
        if (typeof data?.nextPageToken === "string" && data.nextPageToken.length > 0) {
          pageToken = data.nextPageToken;
        } else {
          break;
        }
      }

      return { documents };
    },

    async createDocIfAbsent(collection, docId, data) {
      const col = assertCollectionName(collection);
      const token = await getGoogleAccessToken(env, fetchImpl);
      const fields = {};
      for (const [k, v] of Object.entries(data)) {
        fields[k] = encodeFirestoreValue(v);
      }
      const res = await fetchImpl(
        `${baseDocUrl}/${encodeURIComponent(col)}/${encodeURIComponent(docId)}?currentDocument.exists=false`,
        {
          method: "PATCH",
          headers: {
            Authorization: `Bearer ${token}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ fields }),
        }
      );
      if (res.status === 409) {
        const err = new Error(`Document ${col}/${docId} already exists.`);
        err.code = "ALREADY_EXISTS";
        throw err;
      }
      if (!res.ok) {
        const text = await res.text();
        if (text.includes("ALREADY_EXISTS") || text.includes("FAILED_PRECONDITION")) {
          const err = new Error(`Document ${col}/${docId} already exists.`);
          err.code = "ALREADY_EXISTS";
          throw err;
        }
        const err = new Error(
          `Firestore CREATE ${col}/${docId} failed (${res.status}): ${text.slice(0, 200)}`
        );
        err.httpStatus = res.status;
        throw err;
      }
      return decodeFirestoreDocument(await res.json());
    },

    async setDoc(collection, docId, data) {
      const col = assertCollectionName(collection);
      const token = await getGoogleAccessToken(env, fetchImpl);
      const fields = {};
      for (const [k, v] of Object.entries(data)) {
        fields[k] = encodeFirestoreValue(v);
      }
      const res = await fetchImpl(`${baseDocUrl}/${encodeURIComponent(col)}/${encodeURIComponent(docId)}`, {
        method: "PATCH",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({ fields }),
      });
      if (!res.ok) {
        const text = await res.text();
        const err = new Error(`Firestore SET ${col}/${docId} failed (${res.status}): ${text.slice(0, 200)}`);
        err.httpStatus = res.status;
        throw err;
      }
      return decodeFirestoreDocument(await res.json());
    },

    async patchDoc(collection, docId, updates) {
      const col = assertCollectionName(collection);
      const token = await getGoogleAccessToken(env, fetchImpl);
      const fields = {};
      const params = [];
      for (const [k, v] of Object.entries(updates)) {
        fields[k] = encodeFirestoreValue(v);
        params.push(`updateMask.fieldPaths=${encodeURIComponent(k)}`);
      }
      const res = await fetchImpl(
        `${baseDocUrl}/${encodeURIComponent(col)}/${encodeURIComponent(docId)}?${params.join("&")}`,
        {
          method: "PATCH",
          headers: {
            Authorization: `Bearer ${token}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ fields }),
        }
      );
      if (!res.ok) {
        const text = await res.text();
        const err = new Error(`Firestore PATCH ${col}/${docId} failed (${res.status}): ${text.slice(0, 200)}`);
        err.httpStatus = res.status;
        throw err;
      }
      return decodeFirestoreDocument(await res.json());
    },
  };
}

// ==================== Handler Implementations ====================

async function fetchRobotsAndExtractPolicy(
  normalizedDomain,
  { fetchImpl = fetch, dohEndpoint = DEFAULT_DOH_ENDPOINT, skipDnsCheck = false } = {}
) {
  const robotsUrl = `https://${normalizedDomain}/robots.txt`;
  try {
    const res = await safeFetchText(robotsUrl, {
      allowedRootDomain: normalizedDomain,
      fetchImpl,
      dohEndpoint,
      skipDnsCheck,
      maxBytes: 128 * 1024,
    });
    if (res.status >= 200 && res.status < 300) {
      const policy = parseRobotsTxt(res.body, normalizedDomain);
      return {
        ok: true,
        httpStatus: res.status,
        robotsUrl: res.finalUrl,
        policy,
        statusSummary: `Fetched (${policy.matchedAgent}, ${policy.disallowRules.length} disallow, ${policy.sitemaps.length} sitemap(s))`,
      };
    }
    return {
      ok: false,
      httpStatus: res.status,
      robotsUrl,
      policy: parseRobotsTxt("", normalizedDomain),
      statusSummary: `HTTP ${res.status} (default crawl allowed for public URLs)`,
    };
  } catch (err) {
    return {
      ok: false,
      httpStatus: 0,
      robotsUrl,
      policy: parseRobotsTxt("", normalizedDomain),
      statusSummary: `Robots check error: ${err.message}`,
    };
  }
}

export async function handleVerifyWebsite(
  request,
  env,
  {
    authVerifier = verifyFirebaseIdToken,
    firestore = null,
    fetchImpl = fetch,
    dohEndpoint = DEFAULT_DOH_ENDPOINT,
    skipDnsCheck = false,
  } = {}
) {
  const user = await authVerifier(request, env);
  if (!user?.uid) {
    return jsonResponse({ error: "Unauthorized. Sign in with Firebase Auth first." }, 401);
  }

  const body = await request.json().catch(() => null);
  const websiteId = String(body?.websiteId || "").trim();
  const method = String(body?.method || "").trim().toUpperCase();
  const rawToken = String(body?.verificationToken || "").trim();

  if (!websiteId || !/^[a-zA-Z0-9_-]{3,128}$/.test(websiteId)) {
    return jsonResponse({ error: "Invalid websiteId." }, 400);
  }
  if (!["HTML_FILE", "HTML_META_TAG", "DNS_TXT"].includes(method)) {
    return jsonResponse({ error: "Invalid verification method." }, 400);
  }
  if (!rawToken || rawToken.length < 16 || rawToken.length > 256) {
    return jsonResponse({ error: "Verification token missing or invalid." }, 400);
  }

  const db = firestore || createFirestoreRestClient(env, fetchImpl);
  const siteDoc = await db.getDoc("websites", websiteId);
  if (!siteDoc) {
    return jsonResponse({ error: "Website property not found in Firestore." }, 404);
  }
  if (siteDoc.ownerUid !== user.uid) {
    return jsonResponse({ error: "Forbidden: you do not own this website property." }, 403);
  }

  const normalizedDomain = normalizeDomain(siteDoc.normalizedDomain || siteDoc.domain);
  if (!normalizedDomain) {
    return jsonResponse({ error: "Stored website domain failed validation." }, 400);
  }

  // Server-side verification check: raw token MUST hash to the SHA-256 verificationTokenHash stored in Firestore
  const computedTokenHash = await sha256Hex(rawToken);
  if (!timingSafeEqualHex(computedTokenHash, siteDoc.verificationTokenHash)) {
    return jsonResponse(
      {
        error: "Verification token does not match stored token hash. Regenerate token or use matching verification token.",
        verified: false,
      },
      403
    );
  }

  let verified = false;
  let checkedUrl = "";
  let httpStatus = 0;
  let failureReason = null;

  try {
    if (method === "HTML_FILE") {
      const candidates = [
        `https://${normalizedDomain}/veyra-site-verification.html`,
        `https://${normalizedDomain}/.well-known/veyra-site-verification.html`,
      ];
      for (const candidate of candidates) {
        checkedUrl = candidate;
        const res = await safeFetchText(candidate, {
          allowedRootDomain: normalizedDomain,
          fetchImpl,
          dohEndpoint,
          skipDnsCheck,
          maxBytes: 32 * 1024,
        });
        httpStatus = res.status;
        if (res.ok && verifyHtmlFileContent(res.body, rawToken)) {
          verified = true;
          checkedUrl = res.finalUrl;
          break;
        }
      }
      if (!verified) {
        failureReason = `Could not find matching verification token at https://${normalizedDomain}/veyra-site-verification.html (HTTP ${httpStatus || "error"}).`;
      }
    } else if (method === "HTML_META_TAG") {
      checkedUrl = `https://${normalizedDomain}/`;
      const res = await safeFetchText(checkedUrl, {
        allowedRootDomain: normalizedDomain,
        fetchImpl,
        dohEndpoint,
        skipDnsCheck,
        maxBytes: 256 * 1024,
      });
      httpStatus = res.status;
      checkedUrl = res.finalUrl;
      if (res.ok && verifyHtmlMetaTag(res.body, rawToken)) {
        verified = true;
      } else {
        failureReason = `No matching <meta name="veyra-site-verification" content="..."> tag found in homepage <head> (HTTP ${httpStatus}).`;
      }
    } else if (method === "DNS_TXT") {
      checkedUrl = `dns://${normalizedDomain}`;
      const [rootTxt, subTxt] = await Promise.all([
        queryDnsOverHttps(normalizedDomain, "TXT", fetchImpl, dohEndpoint).catch(() => []),
        queryDnsOverHttps(`_veyra-verification.${normalizedDomain}`, "TXT", fetchImpl, dohEndpoint).catch(() => []),
      ]);
      const combined = [...rootTxt, ...subTxt];
      httpStatus = 200;
      if (verifyDnsTxtAnswers(combined, rawToken)) {
        verified = true;
      } else {
        failureReason = `No matching TXT record ('veyra-verification=...') found for ${normalizedDomain} or _veyra-verification.${normalizedDomain}.`;
      }
    }
  } catch (err) {
    failureReason = err.message || "Outbound verification probe failed security or network validation.";
  }

  const now = new Date();
  const verificationId = `ver_${websiteId}_${now.getTime()}`;
  const logId = `log_${websiteId}_${now.getTime()}`;

  if (verified) {
    const robotsProbe = await fetchRobotsAndExtractPolicy(normalizedDomain, {
      fetchImpl,
      dohEndpoint,
      skipDnsCheck,
    });
    const discoveredSitemap = siteDoc.sitemapUrl || robotsProbe.policy.sitemaps[0] || null;

    await db.patchDoc("websites", websiteId, {
      verificationStatus: "VERIFIED",
      verificationMethod: method,
      verifiedAt: now,
      verificationFailureReason: null,
      robotsStatus: robotsProbe.statusSummary,
      crawlDelaySeconds: robotsProbe.policy.crawlDelaySeconds ?? null,
      sitemapUrl: discoveredSitemap,
      sitemapDiscoveryStatus: discoveredSitemap ? "DISCOVERED_IN_ROBOTS" : "NOT_SUBMITTED",
      updatedAt: now,
    });

    await db.setDoc("website_verifications", verificationId, {
      verificationId,
      websiteId,
      ownerUid: user.uid,
      normalizedDomain,
      method,
      tokenHash: computedTokenHash,
      status: "VERIFIED",
      checkedUrl,
      httpStatus,
      reason: "Live ownership verification succeeded.",
      checkedAt: now,
      verifiedAt: now,
    });

    await db.setDoc("crawl_logs", logId, {
      logId,
      websiteId,
      ownerUid: user.uid,
      normalizedDomain,
      eventType: "VERIFICATION",
      targetUrl: checkedUrl,
      status: "VERIFIED",
      httpStatus,
      message: `Ownership verified via ${method}. ${robotsProbe.statusSummary}`,
      createdAt: now,
    });

    return jsonResponse({
      verified: true,
      websiteId,
      normalizedDomain,
      verificationStatus: "VERIFIED",
      verificationMethod: method,
      verifiedAt: now.toISOString(),
      robotsStatus: robotsProbe.statusSummary,
      discoveredSitemaps: robotsProbe.policy.sitemaps,
    });
  }

  await db.patchDoc("websites", websiteId, {
    verificationStatus: "VERIFICATION_FAILED",
    verificationMethod: method,
    verifiedAt: null,
    verificationFailureReason: failureReason || "Verification check did not succeed.",
    updatedAt: now,
  });

  await db.setDoc("website_verifications", verificationId, {
    verificationId,
    websiteId,
    ownerUid: user.uid,
    normalizedDomain,
    method,
    tokenHash: computedTokenHash,
    status: "FAILED",
    checkedUrl: checkedUrl || `https://${normalizedDomain}/`,
    httpStatus,
    reason: failureReason || "Verification failed.",
    checkedAt: now,
  });

  await db.setDoc("crawl_logs", logId, {
    logId,
    websiteId,
    ownerUid: user.uid,
    normalizedDomain,
    eventType: "VERIFICATION",
    targetUrl: checkedUrl || `https://${normalizedDomain}/`,
    status: "VERIFICATION_FAILED",
    httpStatus,
    message: failureReason || "Verification failed.",
    createdAt: now,
  });

  return jsonResponse(
    {
      verified: false,
      websiteId,
      normalizedDomain,
      verificationStatus: "VERIFICATION_FAILED",
      error: failureReason || "Verification check failed.",
    },
    422
  );
}

export async function handleDiscoverSitemaps(
  request,
  env,
  {
    authVerifier = verifyFirebaseIdToken,
    firestore = null,
    fetchImpl = fetch,
    dohEndpoint = DEFAULT_DOH_ENDPOINT,
    skipDnsCheck = false,
  } = {}
) {
  const user = await authVerifier(request, env);
  if (!user?.uid) return jsonResponse({ error: "Unauthorized." }, 401);

  const body = await request.json().catch(() => null);
  const websiteId = String(body?.websiteId || "").trim();
  const explicitSitemapUrl = String(body?.sitemapUrl || "").trim();
  if (!websiteId) return jsonResponse({ error: "Missing websiteId." }, 400);

  const db = firestore || createFirestoreRestClient(env, fetchImpl);
  const siteDoc = await db.getDoc("websites", websiteId);
  if (!siteDoc) return jsonResponse({ error: "Website not found." }, 404);
  if (siteDoc.ownerUid !== user.uid) return jsonResponse({ error: "Forbidden." }, 403);
  if (siteDoc.verificationStatus !== "VERIFIED") {
    return jsonResponse(
      { error: "Verify domain ownership before discovering or queuing sitemaps." },
      403
    );
  }

  const normalizedDomain = normalizeDomain(siteDoc.normalizedDomain || siteDoc.domain);
  if (!normalizedDomain) {
    return jsonResponse({ error: "Stored website domain failed validation." }, 400);
  }
  const robotsProbe = await fetchRobotsAndExtractPolicy(normalizedDomain, {
    fetchImpl,
    dohEndpoint,
    skipDnsCheck,
  });

  const seedSitemaps = new Set(robotsProbe.policy.sitemaps);
  if (explicitSitemapUrl) {
    try {
      const validated = await validatePublicHttpUrl(explicitSitemapUrl, {
        allowedRootDomain: normalizedDomain,
        fetchImpl,
        dohEndpoint,
        skipDnsCheck,
      });
      seedSitemaps.add(validated);
    } catch (err) {
      return jsonResponse({ error: `Invalid sitemap URL: ${err.message}` }, 400);
    }
  }
  if (seedSitemaps.size === 0) {
    seedSitemaps.add(`https://${normalizedDomain}/sitemap.xml`);
  }

  const now = new Date();
  const discoveredSitemaps = [];
  const urlsToQueue = new Map();
  let blockedByRobotsCount = 0;

  const processSingleSitemap = async (smUrl, allowIndexExpansion) => {
    const smHash = await sha256Hex(smUrl);
    const sitemapId = `sm_${websiteId}_${smHash.slice(0, 16)}`;
    try {
      const res = await safeFetchText(smUrl, {
        allowedRootDomain: normalizedDomain,
        fetchImpl,
        dohEndpoint,
        skipDnsCheck,
      });
      if (!res.ok) {
        await db.setDoc("sitemaps", sitemapId, {
          sitemapId,
          websiteId,
          ownerUid: user.uid,
          normalizedDomain,
          sitemapUrl: smUrl,
          kind: "URLSET",
          discoveryStatus: "FAILED",
          discoveredUrlCount: 0,
          childSitemapCount: 0,
          errorMessage: `HTTP ${res.status}`,
          lastFetchedAt: now,
          createdAt: now,
          updatedAt: now,
        });
        return;
      }

      const parsed = parseSitemapXml(res.body, normalizedDomain);
      for (const item of parsed.urls) {
        if (urlsToQueue.size >= MAX_ENQUEUED_URLS_PER_RUN) break;
        if (isUrlAllowedByRobots(robotsProbe.policy, item.loc)) {
          urlsToQueue.set(item.loc, item);
        } else {
          blockedByRobotsCount++;
        }
      }

      await db.setDoc("sitemaps", sitemapId, {
        sitemapId,
        websiteId,
        ownerUid: user.uid,
        normalizedDomain,
        sitemapUrl: res.finalUrl,
        kind: parsed.kind,
        discoveryStatus: "DISCOVERED",
        discoveredUrlCount: parsed.urls.length,
        childSitemapCount: parsed.childSitemaps.length,
        lastFetchedAt: now,
        createdAt: now,
        updatedAt: now,
      });
      discoveredSitemaps.push({
        sitemapId,
        sitemapUrl: res.finalUrl,
        kind: parsed.kind,
        discoveredUrlCount: parsed.urls.length,
        childSitemapCount: parsed.childSitemaps.length,
      });

      if (allowIndexExpansion && parsed.kind === "SITEMAP_INDEX") {
        for (const child of parsed.childSitemaps.slice(0, MAX_SITEMAP_INDEX_CHILDREN)) {
          await processSingleSitemap(child.loc, false);
        }
      }
    } catch (err) {
      await db.setDoc("sitemaps", sitemapId, {
        sitemapId,
        websiteId,
        ownerUid: user.uid,
        normalizedDomain,
        sitemapUrl: smUrl,
        kind: "URLSET",
        discoveryStatus: "FAILED",
        discoveredUrlCount: 0,
        childSitemapCount: 0,
        errorMessage: err.message || "Sitemap parse failed",
        lastFetchedAt: now,
        createdAt: now,
        updatedAt: now,
      });
    }
  };

  for (const seedUrl of seedSitemaps) {
    await processSingleSitemap(seedUrl, true);
  }

  let queuedCount = 0;
  let skippedDuplicatesCount = 0;
  for (const [loc, item] of urlsToQueue) {
    const normalizedLoc = normalizeCrawlUrl(loc) || loc;
    const jobHash = await sha256Hex(normalizedLoc);
    const jobId = `job_${websiteId}_${jobHash.slice(0, 16)}`;
    const existingJob = await db.getDoc("crawl_jobs", jobId);
    if (existingJob) {
      const existingStatus = existingJob.status || "";
      if (existingStatus === "CRAWLING" || existingStatus === "CRAWL_PENDING") {
        skippedDuplicatesCount++;
        continue;
      }
      if (existingStatus === "INDEXED") {
        const lastmodMs = item?.lastmod ? Date.parse(item.lastmod) : NaN;
        const crawledMs = existingJob.lastCrawledAt
          ? Date.parse(String(existingJob.lastCrawledAt))
          : NaN;
        if (!Number.isFinite(lastmodMs) || (Number.isFinite(crawledMs) && lastmodMs <= crawledMs)) {
          skippedDuplicatesCount++;
          continue;
        }
      }
    }
    await db.setDoc("crawl_jobs", jobId, {
      jobId,
      websiteId,
      ownerUid: user.uid,
      normalizedDomain,
      targetUrl: normalizedLoc,
      source: "SITEMAP",
      status: "CRAWL_PENDING",
      robotsAllowed: true,
      crawlDelaySeconds: robotsProbe.policy.crawlDelaySeconds ?? 0,
      attempts: 0,
      maxAttempts: MAX_CRAWL_ATTEMPTS,
      nextRetryAt: null,
      lastCrawledAt: existingJob?.lastCrawledAt || null,
      sitemapLastmod: item?.lastmod || null,
      note: "Discovered from XML sitemap; queued for VEYRABot crawler (not indexed until crawled).",
      createdAt: existingJob?.createdAt || now,
      updatedAt: now,
    });
    queuedCount++;
  }

  await db.patchDoc("websites", websiteId, {
    robotsStatus: robotsProbe.statusSummary,
    crawlDelaySeconds: robotsProbe.policy.crawlDelaySeconds ?? null,
    sitemapUrl: explicitSitemapUrl || discoveredSitemaps[0]?.sitemapUrl || siteDoc.sitemapUrl || null,
    sitemapDiscoveryStatus:
      discoveredSitemaps.length > 0
        ? `Sitemap discovered (${queuedCount} queued, ${skippedDuplicatesCount} unchanged, ${blockedByRobotsCount} blocked)`
        : "No valid sitemap discovered",
    updatedAt: now,
  });

  const logId = `log_${websiteId}_${now.getTime()}`;
  await db.setDoc("crawl_logs", logId, {
    logId,
    websiteId,
    ownerUid: user.uid,
    normalizedDomain,
    eventType: "SITEMAP_DISCOVERY",
    targetUrl: explicitSitemapUrl || [...seedSitemaps][0],
    status: discoveredSitemaps.length > 0 ? "DISCOVERED" : "FAILED",
    httpStatus: discoveredSitemaps.length > 0 ? 200 : 404,
    message: `Sitemaps parsed: ${discoveredSitemaps.length}. URLs queued (CRAWL_PENDING): ${queuedCount}. Unchanged skipped: ${skippedDuplicatesCount}. Blocked by robots.txt: ${blockedByRobotsCount}.`,
    createdAt: now,
  });

  return jsonResponse({
    websiteId,
    robotsStatus: robotsProbe.statusSummary,
    crawlDelaySeconds: robotsProbe.policy.crawlDelaySeconds,
    discoveredSitemaps,
    queuedCrawlJobs: queuedCount,
    skippedDuplicatesCount,
    blockedByRobotsCount,
  });
}

export async function handleRequestCrawlOrInspect(
  request,
  env,
  {
    authVerifier = verifyFirebaseIdToken,
    firestore = null,
    fetchImpl = fetch,
    dohEndpoint = DEFAULT_DOH_ENDPOINT,
    skipDnsCheck = false,
    mode = "crawl",
  } = {}
) {
  const user = await authVerifier(request, env);
  if (!user?.uid) return jsonResponse({ error: "Unauthorized." }, 401);

  const body = await request.json().catch(() => null);
  const websiteId = String(body?.websiteId || "").trim();
  const rawUrl = String(body?.targetUrl || "").trim();
  if (!websiteId || !rawUrl) {
    return jsonResponse({ error: "websiteId and targetUrl are required." }, 400);
  }

  const db = firestore || createFirestoreRestClient(env, fetchImpl);
  const siteDoc = await db.getDoc("websites", websiteId);
  if (!siteDoc) return jsonResponse({ error: "Website not found." }, 404);
  if (siteDoc.ownerUid !== user.uid) return jsonResponse({ error: "Forbidden." }, 403);
  if (siteDoc.verificationStatus !== "VERIFIED") {
    return jsonResponse({ error: "Domain ownership must be verified before crawling or inspecting URLs." }, 403);
  }

  const normalizedDomain = normalizeDomain(siteDoc.normalizedDomain || siteDoc.domain);
  if (!normalizedDomain) {
    return jsonResponse({ error: "Stored website domain failed validation." }, 400);
  }
  let targetUrl;
  try {
    targetUrl = await validatePublicHttpUrl(rawUrl, {
      allowedRootDomain: normalizedDomain,
      fetchImpl,
      dohEndpoint,
      skipDnsCheck,
    });
  } catch (err) {
    return jsonResponse({ error: `Invalid target URL: ${err.message}` }, 400);
  }

  const robotsProbe = await fetchRobotsAndExtractPolicy(normalizedDomain, {
    fetchImpl,
    dohEndpoint,
    skipDnsCheck,
  });
  const robotsAllowed = isUrlAllowedByRobots(robotsProbe.policy, targetUrl);
  const now = new Date();
  const jobHash = await sha256Hex(targetUrl);
  const jobId = `job_${websiteId}_${jobHash.slice(0, 16)}`;

  let httpStatus = 0;
  let canonicalUrl = targetUrl;
  let pageTitle = "";
  let indexStatus = "NOT_INDEXED";
  let note = "";

  if (!robotsAllowed) {
    indexStatus = "BLOCKED_ROBOTS";
    note = "Blocked by robots.txt policy for VEYRABot.";
    await db.setDoc("crawl_jobs", jobId, {
      jobId,
      websiteId,
      ownerUid: user.uid,
      normalizedDomain,
      targetUrl,
      source: mode === "inspect" ? "URL_INSPECTION" : "MANUAL_CRAWL_REQUEST",
      status: "BLOCKED_ROBOTS",
      robotsAllowed: false,
      crawlDelaySeconds: robotsProbe.policy.crawlDelaySeconds ?? 0,
      note,
      createdAt: now,
      updatedAt: now,
    });
  } else if (mode === "inspect") {
    try {
      const fetchRes = await safeFetchText(targetUrl, {
        allowedRootDomain: normalizedDomain,
        fetchImpl,
        dohEndpoint,
        skipDnsCheck,
        maxBytes: 256 * 1024,
      });
      httpStatus = fetchRes.status;
      canonicalUrl = fetchRes.finalUrl;
      const titleMatch = fetchRes.body.match(/<title[^>]*>([\s\S]*?)<\/title>/i);
      if (titleMatch) pageTitle = decodeXmlEntities(titleMatch[1].trim()).slice(0, 200);
      const canonicalMatch = fetchRes.body.match(/<link\b[^>]*rel=["']canonical["'][^>]*href=["']([^"']+)["'][^>]*>/i);
      if (canonicalMatch) {
        try {
          canonicalUrl = new URL(canonicalMatch[1].trim(), fetchRes.finalUrl).toString();
        } catch {
          // Keep final URL
        }
      }
      const normalizedTarget = normalizeCrawlUrl(canonicalUrl) || canonicalUrl;
      const canonicalPageId = await deterministicPageId(websiteId, normalizedTarget);
      const existingIndexed =
        (await db.getDoc("indexed_pages", canonicalPageId)) ||
        (await db.getDoc("indexed_pages", `pg_${websiteId}_${jobHash.slice(0, 16)}`));
      indexStatus = existingIndexed?.status || "NOT_INDEXED";
      note = fetchRes.ok
        ? `Live probe HTTP ${httpStatus}; robots allowed; ${existingIndexed?.status === "INDEXED" ? "currently indexed." : "not indexed yet."}`
        : `Live probe returned HTTP ${httpStatus}.`;
    } catch (err) {
      indexStatus = "ERROR";
      note = `Inspection fetch failed: ${err.message}`;
    }
  } else {
    const normalizedJobUrl = normalizeCrawlUrl(targetUrl) || targetUrl;
    const normalizedJobHash = await sha256Hex(normalizedJobUrl);
    const normalizedJobId = `job_${websiteId}_${normalizedJobHash.slice(0, 16)}`;
    note = "Manual crawl request queued (CRAWL_PENDING).";
    await db.setDoc("crawl_jobs", normalizedJobId, {
      jobId: normalizedJobId,
      websiteId,
      ownerUid: user.uid,
      normalizedDomain,
      targetUrl: normalizedJobUrl,
      source: "MANUAL_CRAWL_REQUEST",
      status: "CRAWL_PENDING",
      robotsAllowed: true,
      crawlDelaySeconds: robotsProbe.policy.crawlDelaySeconds ?? 0,
      attempts: 0,
      maxAttempts: MAX_CRAWL_ATTEMPTS,
      nextRetryAt: null,
      note,
      createdAt: now,
      updatedAt: now,
    });
  }

  const logId = `log_${websiteId}_${now.getTime()}`;
  await db.setDoc("crawl_logs", logId, {
    logId,
    websiteId,
    ownerUid: user.uid,
    normalizedDomain,
    eventType: mode === "inspect" ? "URL_INSPECTION" : "CRAWL_ENQUEUE",
    targetUrl,
    status: robotsAllowed ? (mode === "inspect" ? indexStatus : "CRAWL_PENDING") : "BLOCKED_ROBOTS",
    httpStatus,
    message: note,
    createdAt: now,
  });

  return jsonResponse({
    websiteId,
    targetUrl,
    canonicalUrl,
    robotsAllowed,
    httpStatus,
    title: pageTitle || null,
    indexStatus,
    crawlStatus: robotsAllowed ? (mode === "inspect" ? "INSPECTED" : "CRAWL_PENDING") : "BLOCKED_ROBOTS",
    note,
  });
}

function parseRobotsMetaDirectives(htmlText, xRobotsTag = "") {
  const directives = [];
  const metaTags = String(htmlText || "").match(/<meta\b[^>]*>/gi) || [];
  for (const tag of metaTags) {
    const attrs = {};
    const attrRegex = /([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))/g;
    let m;
    while ((m = attrRegex.exec(tag)) !== null) {
      attrs[m[1].toLowerCase()] = (m[2] ?? m[3] ?? m[4] ?? "").trim();
    }
    const name = (attrs.name || "").toLowerCase();
    if ((name === "robots" || name === VEYRA_CRAWLER_AGENT_TOKEN) && attrs.content) {
      directives.push(attrs.content.toLowerCase());
    }
  }
  if (xRobotsTag && String(xRobotsTag).trim()) {
    directives.push(String(xRobotsTag).toLowerCase());
  }
  const combined = directives.join(", ");
  const hasNoindex = /\b(noindex|none)\b/i.test(combined);
  return {
    robotsDirective: combined || "index, follow",
    noindex: hasNoindex,
  };
}

export function extractHtmlContent(htmlText, finalUrl, xRobotsTag = "") {
  const clean = String(htmlText || "");
  const titleMatch = clean.match(/<title[^>]*>([\s\S]*?)<\/title>/i);
  const title = titleMatch
    ? decodeXmlEntities(titleMatch[1].replace(/<[^>]+>/g, " ").replace(/\s+/g, " ").trim()).slice(0, 300)
    : "Untitled";

  const descMatch = clean.match(/<meta\b[^>]*name=["']description["'][^>]*content=["']([^"']*)["'][^>]*>/i) ||
                    clean.match(/<meta\b[^>]*content=["']([^"']*)["'][^>]*name=["']description["'][^>]*>/i);
  const description = descMatch
    ? decodeXmlEntities(descMatch[1].replace(/\s+/g, " ").trim()).slice(0, 500)
    : "";

  const canonicalMatch = clean.match(/<link\b[^>]*rel=["']canonical["'][^>]*href=["']([^"']+)["'][^>]*>/i) ||
                         clean.match(/<link\b[^>]*href=["']([^"']+)["'][^>]*rel=["']canonical["'][^>]*>/i);
  let canonicalUrl = finalUrl;
  if (canonicalMatch) {
    try {
      canonicalUrl = new URL(canonicalMatch[1].trim(), finalUrl).toString();
    } catch {}
  }

  const extractHeadings = (tag) =>
    [...clean.matchAll(new RegExp(`<${tag}\\b[^>]*>([\\s\\S]*?)<\\/${tag}>`, "gi"))]
      .map((m) => decodeXmlEntities(m[1].replace(/<[^>]+>/g, " ").replace(/\s+/g, " ").trim()))
      .filter(Boolean)
      .slice(0, 20);

  const h1s = extractHeadings("h1");
  const h2s = extractHeadings("h2");
  const h3s = extractHeadings("h3");

  const bodyMatch = clean.match(/<body[^>]*>([\s\S]*?)<\/body>/i);
  const rawBody = bodyMatch ? bodyMatch[1] : clean;
  const strippedBody = decodeXmlEntities(
    rawBody
      .replace(/<script\b[^<]*(?:(?!<\/script>)<[^<]*)*<\/script>/gi, " ")
      .replace(/<style\b[^<]*(?:(?!<\/style>)<[^<]*)*<\/style>/gi, " ")
      .replace(/<noscript\b[^<]*(?:(?!<\/noscript>)<[^<]*)*<\/noscript>/gi, " ")
      .replace(/<svg\b[^<]*(?:(?!<\/svg>)<[^<]*)*<\/svg>/gi, " ")
      .replace(/<nav\b[^<]*(?:(?!<\/nav>)<[^<]*)*<\/nav>/gi, " ")
      .replace(/<footer\b[^<]*(?:(?!<\/footer>)<[^<]*)*<\/footer>/gi, " ")
      .replace(/<[^>]+>/g, " ")
      .replace(/\s+/g, " ")
      .trim()
  ).slice(0, MAX_STORED_BODY_CHARS);

  const { robotsDirective, noindex } = parseRobotsMetaDirectives(clean, xRobotsTag);

  return {
    title: title || "Untitled",
    description,
    canonicalUrl,
    h1: h1s,
    h2: h2s,
    h3: h3s,
    snippet: (description || strippedBody.slice(0, 240)).trim(),
    bodyText: strippedBody,
    wordCount: strippedBody ? strippedBody.split(/\s+/).filter(Boolean).length : 0,
    robotsDirective,
    noindex,
  };
}

function docToPlainObject(rawDoc) {
  if (!rawDoc || typeof rawDoc !== "object") return null;
  if (rawDoc.fields && typeof rawDoc.fields === "object") {
    const out = decodeFirestoreDocument(rawDoc);
    if (typeof rawDoc.name === "string") {
      out.__docId = rawDoc.name.split("/").pop() || "";
    }
    return out;
  }
  return { ...rawDoc };
}

function isHtmlContentType(contentType) {
  const ct = String(contentType || "").toLowerCase().trim();
  if (!ct) return true; // Some servers omit content-type on HTML; sniff fallback checks body
  return ct.includes("text/html") || ct.includes("application/xhtml+xml");
}

function parseRetryAfterMs(retryAfterHeader, attempts) {
  const defaultBackoff = Math.min(MAX_RETRY_BACKOFF_MS, 60_000 * Math.pow(2, Math.max(0, attempts - 1)));
  if (!retryAfterHeader) return defaultBackoff;
  const seconds = Number.parseInt(String(retryAfterHeader).trim(), 10);
  if (Number.isFinite(seconds) && seconds >= 0) {
    return Math.min(MAX_RETRY_BACKOFF_MS, Math.max(5_000, seconds * 1000));
  }
  const dateMs = Date.parse(String(retryAfterHeader));
  if (Number.isFinite(dateMs)) {
    return Math.min(MAX_RETRY_BACKOFF_MS, Math.max(5_000, dateMs - Date.now()));
  }
  return defaultBackoff;
}

function toEpochMs(value) {
  if (!value) return 0;
  if (value instanceof Date) return value.getTime();
  if (typeof value === "number") return value;
  const parsed = Date.parse(String(value));
  return Number.isFinite(parsed) ? parsed : 0;
}

function isEligibleSearchDoc(doc) {
  if (!doc) return false;
  if (doc.status !== "INDEXED") return false;
  if (doc.noindex === true) return false;
  if (doc.robotsAllowed === false) return false;
  if (doc.deleted === true || doc.removed === true || doc.isDeleted === true) return false;
  if (!doc.url || typeof doc.url !== "string" || !/^https?:\/\//i.test(doc.url.trim())) return false;
  return true;
}

export async function processCrawlQueue(
  env,
  {
    websiteId = null,
    maxJobs = DEFAULT_CRAWL_BATCH_SIZE,
    firestore = null,
    fetchImpl = fetch,
    dohEndpoint = DEFAULT_DOH_ENDPOINT,
    skipDnsCheck = false,
    now = new Date(),
  } = {}
) {
  const db = firestore || createFirestoreRestClient(env, fetchImpl);
  const safeBatchSize = Math.max(1, Math.min(MAX_CRAWL_BATCH_SIZE, Number.isInteger(maxJobs) ? maxJobs : DEFAULT_CRAWL_BATCH_SIZE));
  const nowMs = now instanceof Date ? now.getTime() : Date.now();
  const nowDate = new Date(nowMs);

  const jobsRes = await db.listCollection("crawl_jobs");
  const allJobs = (Array.isArray(jobsRes?.documents) ? jobsRes.documents : [])
    .map(docToPlainObject)
    .filter(Boolean);

  const eligible = allJobs
    .filter((job) => {
      if (websiteId && job.websiteId !== websiteId) return false;
      if (!job.jobId && !job.__docId) return false;
      if (job.status === "CRAWL_PENDING") {
        const nextRetryMs = toEpochMs(job.nextRetryAt);
        return nextRetryMs === 0 || nextRetryMs <= nowMs;
      }
      if (job.status === "CRAWLING") {
        const lockMs = toEpochMs(job.startedAt || job.updatedAt);
        return lockMs > 0 && nowMs - lockMs >= STALE_CRAWLING_LOCK_MS;
      }
      return false;
    })
    .sort((a, b) => toEpochMs(a.createdAt) - toEpochMs(b.createdAt));

  const seenUrlsInBatch = new Set();
  const robotsCache = new Map();
  const domainLastFetchMs = new Map();
  const websiteCache = new Map();

  const summary = {
    processed: 0,
    indexed: 0,
    failed: 0,
    retrying: 0,
    blockedRobots: 0,
    noindex: 0,
    deferred: 0,
    results: [],
  };

  for (const job of eligible) {
    if (summary.processed >= safeBatchSize) break;
    const jobId = job.jobId || job.__docId;
    const jobWebsiteId = job.websiteId;
    const targetUrl = normalizeCrawlUrl(job.targetUrl);
    if (!targetUrl || !jobWebsiteId) {
      summary.failed++;
      summary.processed++;
      await db.patchDoc("crawl_jobs", jobId, {
        status: "FAILED",
        note: "Invalid target URL or missing websiteId.",
        updatedAt: nowDate,
      });
      continue;
    }

    const dedupeKey = `${jobWebsiteId}::${targetUrl}`;
    if (seenUrlsInBatch.has(dedupeKey)) {
      summary.deferred++;
      continue;
    }
    seenUrlsInBatch.add(dedupeKey);

    let siteDoc = websiteCache.get(jobWebsiteId);
    if (siteDoc === undefined) {
      siteDoc = await db.getDoc("websites", jobWebsiteId);
      websiteCache.set(jobWebsiteId, siteDoc || null);
    }
    if (!siteDoc || siteDoc.verificationStatus !== "VERIFIED") {
      await db.patchDoc("crawl_jobs", jobId, {
        status: "FAILED",
        note: "Skipped: website is missing or not verified.",
        updatedAt: nowDate,
      });
      summary.failed++;
      summary.processed++;
      continue;
    }

    const normalizedDomain = normalizeDomain(siteDoc.normalizedDomain || siteDoc.domain);
    if (!normalizedDomain) {
      await db.patchDoc("crawl_jobs", jobId, {
        status: "FAILED",
        note: "Stored domain failed validation.",
        updatedAt: nowDate,
      });
      summary.failed++;
      summary.processed++;
      continue;
    }

    let robotsProbe = robotsCache.get(normalizedDomain);
    if (!robotsProbe) {
      robotsProbe = await fetchRobotsAndExtractPolicy(normalizedDomain, {
        fetchImpl,
        dohEndpoint,
        skipDnsCheck,
      });
      robotsCache.set(normalizedDomain, robotsProbe);
    }

    const crawlDelaySec = Math.max(0, Number(robotsProbe.policy.crawlDelaySeconds ?? 0));
    const prevFetchMs = domainLastFetchMs.get(normalizedDomain) || 0;
    if (crawlDelaySec > 0 && prevFetchMs > 0 && nowMs - prevFetchMs < crawlDelaySec * 1000) {
      await db.patchDoc("crawl_jobs", jobId, {
        nextRetryAt: new Date(prevFetchMs + crawlDelaySec * 1000),
        note: `Deferred to respect Crawl-delay (${crawlDelaySec}s).`,
        updatedAt: nowDate,
      });
      summary.deferred++;
      continue;
    }

    const attempts = Number.isInteger(job.attempts) ? job.attempts + 1 : 1;
    const maxAttempts = Number.isInteger(job.maxAttempts) && job.maxAttempts > 0 ? job.maxAttempts : MAX_CRAWL_ATTEMPTS;

    // Acquire crawl lock
    await db.patchDoc("crawl_jobs", jobId, {
      status: "CRAWLING",
      attempts,
      startedAt: nowDate,
      updatedAt: nowDate,
      note: `Crawling attempt ${attempts}/${maxAttempts} via VEYRABot.`,
    });

    summary.processed++;
    const logId = `log_${jobWebsiteId}_${nowMs}_${summary.processed}`;

    // Check robots.txt eligibility
    if (!isUrlAllowedByRobots(robotsProbe.policy, targetUrl)) {
      await db.patchDoc("crawl_jobs", jobId, {
        status: "BLOCKED_ROBOTS",
        robotsAllowed: false,
        lastCrawledAt: nowDate,
        nextRetryAt: null,
        note: "Blocked by robots.txt policy for VEYRABot.",
        updatedAt: nowDate,
      });
      await db.setDoc("crawl_logs", logId, {
        logId,
        websiteId: jobWebsiteId,
        ownerUid: siteDoc.ownerUid,
        normalizedDomain,
        eventType: "CRAWL_RUN",
        targetUrl,
        status: "BLOCKED_ROBOTS",
        httpStatus: 0,
        message: "Blocked by robots.txt policy for VEYRABot.",
        createdAt: nowDate,
      });
      summary.blockedRobots++;
      summary.results.push({ jobId, url: targetUrl, status: "BLOCKED_ROBOTS" });
      continue;
    }

    let fetchRes;
    try {
      domainLastFetchMs.set(normalizedDomain, Date.now());
      fetchRes = await safeFetchText(targetUrl, {
        allowedRootDomain: normalizedDomain,
        fetchImpl,
        dohEndpoint,
        skipDnsCheck,
        maxBytes: MAX_BODY_BYTES,
        timeoutMs: DEFAULT_FETCH_TIMEOUT_MS,
      });
    } catch (err) {
      const errMsg = String(err?.message || "Network fetch error").slice(0, 300);
      const isSecurityBlock = /Blocked|escapes verified domain scope|Non-standard ports|Malformed URL|Embedded URL/i.test(errMsg);
      const shouldRetry = !isSecurityBlock && attempts < maxAttempts;
      const nextStatus = shouldRetry ? "CRAWL_PENDING" : "FAILED";
      const nextRetryAt = shouldRetry ? new Date(nowMs + parseRetryAfterMs(null, attempts)) : null;

      await db.patchDoc("crawl_jobs", jobId, {
        status: nextStatus,
        httpStatus: 0,
        lastCrawledAt: nowDate,
        nextRetryAt,
        note: shouldRetry ? `Retry scheduled (${attempts}/${maxAttempts}): ${errMsg}` : `Crawl failed: ${errMsg}`,
        updatedAt: nowDate,
      });
      await db.setDoc("crawl_logs", logId, {
        logId,
        websiteId: jobWebsiteId,
        ownerUid: siteDoc.ownerUid,
        normalizedDomain,
        eventType: "CRAWL_RUN",
        targetUrl,
        status: nextStatus,
        httpStatus: 0,
        message: errMsg,
        createdAt: nowDate,
      });
      if (shouldRetry) summary.retrying++;
      else summary.failed++;
      summary.results.push({ jobId, url: targetUrl, status: nextStatus, error: errMsg });
      continue;
    }

    // Handle HTTP error responses
    if (!fetchRes.ok) {
      const isRetryableHttp = fetchRes.status === 429 || (fetchRes.status >= 500 && fetchRes.status < 600);
      const shouldRetry = isRetryableHttp && attempts < maxAttempts;
      const nextStatus = shouldRetry ? "CRAWL_PENDING" : "FAILED";
      const nextRetryAt = shouldRetry ? new Date(nowMs + parseRetryAfterMs(fetchRes.retryAfter, attempts)) : null;
      const note = shouldRetry
        ? `HTTP ${fetchRes.status} (retry ${attempts}/${maxAttempts} scheduled).`
        : `HTTP ${fetchRes.status} response; not indexed.`;

      await db.patchDoc("crawl_jobs", jobId, {
        status: nextStatus,
        httpStatus: fetchRes.status,
        lastCrawledAt: nowDate,
        nextRetryAt,
        note,
        updatedAt: nowDate,
      });
      await db.setDoc("crawl_logs", logId, {
        logId,
        websiteId: jobWebsiteId,
        ownerUid: siteDoc.ownerUid,
        normalizedDomain,
        eventType: "CRAWL_RUN",
        targetUrl,
        status: nextStatus,
        httpStatus: fetchRes.status,
        message: note,
        createdAt: nowDate,
      });
      if (shouldRetry) summary.retrying++;
      else summary.failed++;
      summary.results.push({ jobId, url: targetUrl, status: nextStatus, httpStatus: fetchRes.status });
      continue;
    }

    // Reject non-HTML responses
    if (!isHtmlContentType(fetchRes.contentType)) {
      const note = `Skipped non-HTML response (${fetchRes.contentType}).`;
      await db.patchDoc("crawl_jobs", jobId, {
        status: "FAILED",
        httpStatus: fetchRes.status,
        lastCrawledAt: nowDate,
        nextRetryAt: null,
        note,
        updatedAt: nowDate,
      });
      await db.setDoc("crawl_logs", logId, {
        logId,
        websiteId: jobWebsiteId,
        ownerUid: siteDoc.ownerUid,
        normalizedDomain,
        eventType: "CRAWL_RUN",
        targetUrl,
        status: "FAILED",
        httpStatus: fetchRes.status,
        message: note,
        createdAt: nowDate,
      });
      summary.failed++;
      summary.results.push({ jobId, url: targetUrl, status: "FAILED", note });
      continue;
    }

    const extracted = extractHtmlContent(fetchRes.body, fetchRes.finalUrl, fetchRes.xRobotsTag);
    if (!extracted.bodyText && extracted.title === "Untitled") {
      const note = "Empty HTML document; refusing to overwrite or index empty page.";
      await db.patchDoc("crawl_jobs", jobId, {
        status: "FAILED",
        httpStatus: fetchRes.status,
        lastCrawledAt: nowDate,
        nextRetryAt: null,
        note,
        updatedAt: nowDate,
      });
      await db.setDoc("crawl_logs", logId, {
        logId,
        websiteId: jobWebsiteId,
        ownerUid: siteDoc.ownerUid,
        normalizedDomain,
        eventType: "CRAWL_RUN",
        targetUrl,
        status: "FAILED",
        httpStatus: fetchRes.status,
        message: note,
        createdAt: nowDate,
      });
      summary.failed++;
      summary.results.push({ jobId, url: targetUrl, status: "FAILED", note });
      continue;
    }

    // Canonical URL scoped strictly to verified domain
    let canonicalUrl = normalizeCrawlUrl(extracted.canonicalUrl) || normalizeCrawlUrl(fetchRes.finalUrl) || targetUrl;
    try {
      const parsedCanon = new URL(canonicalUrl);
      if (!isHostWithinDomainScope(parsedCanon.hostname, normalizedDomain)) {
        canonicalUrl = normalizeCrawlUrl(fetchRes.finalUrl) || targetUrl;
      }
    } catch {
      canonicalUrl = normalizeCrawlUrl(fetchRes.finalUrl) || targetUrl;
    }

    const pageId = await deterministicPageId(jobWebsiteId, canonicalUrl);

    if (extracted.noindex) {
      const note = `Excluded from search index (${extracted.robotsDirective}).`;
      await db.setDoc("indexed_pages", pageId, {
        pageId,
        websiteId: jobWebsiteId,
        ownerUid: siteDoc.ownerUid,
        domain: normalizedDomain,
        normalizedDomain,
        originalUrl: targetUrl,
        url: fetchRes.finalUrl,
        canonicalUrl,
        title: extracted.title,
        status: "NOINDEX",
        httpStatus: fetchRes.status,
        robotsAllowed: true,
        noindex: true,
        indexable: false,
        robotsDirective: extracted.robotsDirective,
        reason: note,
        lastCrawledAt: nowDate,
        updatedAt: nowDate,
      });
      await db.patchDoc("crawl_jobs", jobId, {
        status: "NOINDEX",
        httpStatus: fetchRes.status,
        canonicalUrl,
        lastCrawledAt: nowDate,
        nextRetryAt: null,
        note,
        updatedAt: nowDate,
      });
      await db.setDoc("crawl_logs", logId, {
        logId,
        websiteId: jobWebsiteId,
        ownerUid: siteDoc.ownerUid,
        normalizedDomain,
        eventType: "CRAWL_RUN",
        targetUrl,
        status: "NOINDEX",
        httpStatus: fetchRes.status,
        message: note,
        createdAt: nowDate,
      });
      summary.noindex++;
      summary.results.push({ jobId, pageId, url: targetUrl, status: "NOINDEX" });
      continue;
    }

    await db.setDoc("indexed_pages", pageId, {
      pageId,
      websiteId: jobWebsiteId,
      ownerUid: siteDoc.ownerUid,
      domain: normalizedDomain,
      normalizedDomain,
      originalUrl: targetUrl,
      url: fetchRes.finalUrl,
      canonicalUrl,
      title: extracted.title,
      description: extracted.description,
      snippet: extracted.snippet,
      h1: extracted.h1,
      h2: extracted.h2,
      h3: extracted.h3,
      bodyText: extracted.bodyText,
      wordCount: extracted.wordCount,
      contentType: fetchRes.contentType || "text/html",
      httpStatus: fetchRes.status,
      robotsAllowed: true,
      noindex: false,
      indexable: true,
      robotsDirective: extracted.robotsDirective,
      status: "INDEXED",
      reason: null,
      lastCrawledAt: nowDate,
      indexedAt: nowDate,
      updatedAt: nowDate,
    });

    await db.patchDoc("crawl_jobs", jobId, {
      status: "INDEXED",
      httpStatus: fetchRes.status,
      canonicalUrl,
      pageId,
      lastCrawledAt: nowDate,
      nextRetryAt: null,
      note: `Indexed successfully (${extracted.wordCount} words).`,
      updatedAt: nowDate,
    });

    await db.patchDoc("websites", jobWebsiteId, {
      lastCrawledAt: nowDate,
      updatedAt: nowDate,
    });

    await db.setDoc("crawl_logs", logId, {
      logId,
      websiteId: jobWebsiteId,
      ownerUid: siteDoc.ownerUid,
      normalizedDomain,
      eventType: "CRAWL_RUN",
      targetUrl,
      status: "INDEXED",
      httpStatus: fetchRes.status,
      message: `Crawled and indexed '${extracted.title}' (${extracted.wordCount} words).`,
      createdAt: nowDate,
    });

    summary.indexed++;
    summary.results.push({ jobId, pageId, url: targetUrl, canonicalUrl, status: "INDEXED", title: extracted.title });
  }

  return summary;
}

export async function handleRunCrawl(
  request,
  env,
  {
    authVerifier = verifyFirebaseIdToken,
    firestore = null,
    fetchImpl = fetch,
    dohEndpoint = DEFAULT_DOH_ENDPOINT,
    skipDnsCheck = false,
  } = {}
) {
  const user = await authVerifier(request, env);
  if (!user?.uid) return jsonResponse({ error: "Unauthorized." }, 401);

  const body = await request.json().catch(() => null);
  const websiteId = String(body?.websiteId || "").trim();
  const maxJobs = Math.max(1, Math.min(10, Number.parseInt(String(body?.maxJobs || DEFAULT_CRAWL_BATCH_SIZE), 10) || DEFAULT_CRAWL_BATCH_SIZE));
  if (!websiteId) return jsonResponse({ error: "Missing websiteId." }, 400);

  const db = firestore || createFirestoreRestClient(env, fetchImpl);
  const siteDoc = await db.getDoc("websites", websiteId);
  if (!siteDoc) return jsonResponse({ error: "Website not found." }, 404);
  if (siteDoc.ownerUid !== user.uid) return jsonResponse({ error: "Forbidden." }, 403);
  if (siteDoc.verificationStatus !== "VERIFIED") {
    return jsonResponse({ error: "Verify domain ownership before running crawler." }, 403);
  }

  const summary = await processCrawlQueue(env, {
    websiteId,
    maxJobs,
    firestore: db,
    fetchImpl,
    dohEndpoint,
    skipDnsCheck,
  });

  return jsonResponse({ ok: true, websiteId, ...summary });
}

export async function handleRetryFailedJobs(
  request,
  env,
  { authVerifier = verifyFirebaseIdToken, firestore = null, fetchImpl = fetch } = {}
) {
  const user = await authVerifier(request, env);
  if (!user?.uid) return jsonResponse({ error: "Unauthorized." }, 401);

  const body = await request.json().catch(() => null);
  const websiteId = String(body?.websiteId || "").trim();
  if (!websiteId) return jsonResponse({ error: "Missing websiteId." }, 400);

  const db = firestore || createFirestoreRestClient(env, fetchImpl);
  const siteDoc = await db.getDoc("websites", websiteId);
  if (!siteDoc) return jsonResponse({ error: "Website not found." }, 404);
  if (siteDoc.ownerUid !== user.uid) return jsonResponse({ error: "Forbidden." }, 403);
  if (siteDoc.verificationStatus !== "VERIFIED") {
    return jsonResponse({ error: "Verify domain ownership before retrying failed jobs." }, 403);
  }

  const jobsRes = await db.listCollection("crawl_jobs");
  const failedJobs = (Array.isArray(jobsRes?.documents) ? jobsRes.documents : [])
    .map(docToPlainObject)
    .filter((j) => j && j.websiteId === websiteId && j.status === "FAILED");

  const now = new Date();
  let requeuedCount = 0;
  for (const job of failedJobs.slice(0, MAX_ENQUEUED_URLS_PER_RUN)) {
    const jobId = job.jobId || job.__docId;
    if (!jobId) continue;
    await db.patchDoc("crawl_jobs", jobId, {
      status: "CRAWL_PENDING",
      attempts: 0,
      nextRetryAt: null,
      note: "Requeued manually for retry.",
      updatedAt: now,
    });
    requeuedCount++;
  }

  const logId = `log_${websiteId}_${now.getTime()}`;
  await db.setDoc("crawl_logs", logId, {
    logId,
    websiteId,
    ownerUid: user.uid,
    normalizedDomain: siteDoc.normalizedDomain || siteDoc.domain,
    eventType: "RETRY_FAILED",
    targetUrl: `https://${siteDoc.normalizedDomain || siteDoc.domain}/`,
    status: "CRAWL_PENDING",
    httpStatus: 0,
    message: `Requeued ${requeuedCount} failed crawl job(s).`,
    createdAt: now,
  });

  return jsonResponse({ ok: true, websiteId, requeuedCount });
}

export async function handleWebsiteStats(
  request,
  env,
  { authVerifier = verifyFirebaseIdToken, firestore = null, fetchImpl = fetch } = {}
) {
  const user = await authVerifier(request, env);
  if (!user?.uid) return jsonResponse({ error: "Unauthorized." }, 401);

  const url = new URL(request.url);
  const websiteId = url.searchParams.get("websiteId")?.trim() || "";
  if (!websiteId) return jsonResponse({ error: "Missing websiteId." }, 400);

  const db = firestore || createFirestoreRestClient(env, fetchImpl);
  const siteDoc = await db.getDoc("websites", websiteId);
  if (!siteDoc) return jsonResponse({ error: "Website not found." }, 404);
  if (siteDoc.ownerUid !== user.uid) return jsonResponse({ error: "Forbidden." }, 403);

  const [indexedRes, jobsRes, sitemapsRes] = await Promise.all([
    db.listCollection("indexed_pages"),
    db.listCollection("crawl_jobs"),
    db.listCollection("sitemaps"),
  ]);

  const sitePages = (Array.isArray(indexedRes?.documents) ? indexedRes.documents : [])
    .map(docToPlainObject)
    .filter((d) => d && d.websiteId === websiteId);
  const siteJobs = (Array.isArray(jobsRes?.documents) ? jobsRes.documents : [])
    .map(docToPlainObject)
    .filter((d) => d && d.websiteId === websiteId);
  const siteSitemaps = (Array.isArray(sitemapsRes?.documents) ? sitemapsRes.documents : [])
    .map(docToPlainObject)
    .filter((d) => d && d.websiteId === websiteId);

  return jsonResponse({
    websiteId,
    discoveredUrlsCount: siteJobs.length,
    pendingJobsCount: siteJobs.filter((j) => j.status === "CRAWL_PENDING").length,
    crawlingJobsCount: siteJobs.filter((j) => j.status === "CRAWLING").length,
    indexedPagesCount: sitePages.filter(isEligibleSearchDoc).length,
    failedJobsCount: siteJobs.filter((j) => j.status === "FAILED").length,
    blockedJobsCount: siteJobs.filter((j) => j.status === "BLOCKED_ROBOTS").length,
    noindexJobsCount: siteJobs.filter((j) => j.status === "NOINDEX").length,
    sitemapsCount: siteSitemaps.length,
    lastCrawledAt: siteDoc.lastCrawledAt || null,
    sitemapDiscoveryStatus: siteDoc.sitemapDiscoveryStatus || "Not submitted",
  });
}

function countOccurrences(haystack, needle) {
  if (!haystack || !needle) return 0;
  let count = 0;
  let idx = 0;
  while ((idx = haystack.indexOf(needle, idx)) !== -1 && count < 10) {
    count++;
    idx += needle.length;
  }
  return count;
}

function computeSearchRelevanceScore(doc, cleanQueryLower, queryTerms) {
  const title = String(doc.title || "").toLowerCase();
  const h1 = (Array.isArray(doc.h1) ? doc.h1.join(" ") : String(doc.h1 || "")).toLowerCase();
  const h2h3 = [
    ...(Array.isArray(doc.h2) ? doc.h2 : []),
    ...(Array.isArray(doc.h3) ? doc.h3 : []),
  ].join(" ").toLowerCase();
  const snippet = String(doc.snippet || doc.description || "").toLowerCase();
  const body = String(doc.bodyText || "").toLowerCase();
  const domain = String(doc.domain || doc.normalizedDomain || "").toLowerCase();
  const canon = String(doc.canonicalUrl || doc.url || "").toLowerCase();

  if (queryTerms.length === 0) return 1;

  let score = 0;
  for (const term of queryTerms) {
    const matchedAnywhere =
      title.includes(term) ||
      h1.includes(term) ||
      h2h3.includes(term) ||
      snippet.includes(term) ||
      body.includes(term) ||
      domain.includes(term) ||
      canon.includes(term);
    if (!matchedAnywhere) return 0;

    if (title.includes(term)) {
      score += new RegExp(`\\b${term.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}\\b`, "i").test(title) ? 25 : 15;
    }
    if (h1.includes(term)) score += 15;
    if (h2h3.includes(term)) score += 8;
    if (snippet.includes(term)) score += 10;
    if (domain.includes(term) || canon.includes(term)) score += 12;
    score += countOccurrences(body, term) * 3;
  }

  if (cleanQueryLower.length >= 2) {
    if (title === cleanQueryLower) score += 120;
    else if (title.includes(cleanQueryLower)) score += 60;
    if (h1.includes(cleanQueryLower)) score += 40;
    if (snippet.includes(cleanQueryLower)) score += 25;
  }

  return score;
}

function buildRelevantSnippet(doc, queryTerms) {
  const metaDescription = String(doc.description || doc.snippet || "").replace(/\s+/g, " ").trim();
  const bodyText = String(doc.bodyText || "").replace(/\s+/g, " ").trim();
  if (!bodyText || !Array.isArray(queryTerms) || queryTerms.length === 0) {
    return metaDescription;
  }

  const descLower = metaDescription.toLowerCase();
  const bodyLower = bodyText.toLowerCase();
  const missingFromDesc = queryTerms.filter((t) => !descLower.includes(t));
  const targetTerms = missingFromDesc.length > 0 ? missingFromDesc : queryTerms;

  let bestIdx = -1;
  for (const term of targetTerms) {
    const idx = bodyLower.indexOf(term);
    if (idx !== -1 && (bestIdx === -1 || idx < bestIdx)) {
      bestIdx = idx;
    }
  }

  if (bestIdx === -1 || (missingFromDesc.length === 0 && metaDescription.length >= 60)) {
    return metaDescription;
  }

  const windowRadius = 90;
  let start = Math.max(0, bestIdx - windowRadius);
  let end = Math.min(bodyText.length, bestIdx + windowRadius + 40);
  if (start > 0) {
    const nextSpace = bodyText.indexOf(" ", start);
    if (nextSpace !== -1 && nextSpace < bestIdx) start = nextSpace + 1;
  }
  if (end < bodyText.length) {
    const prevSpace = bodyText.lastIndexOf(" ", end);
    if (prevSpace > bestIdx) end = prevSpace;
  }

  const excerpt = bodyText.slice(start, end).trim();
  if (!excerpt) return metaDescription;
  const prefix = start > 0 ? "…" : "";
  const suffix = end < bodyText.length ? "…" : "";
  return `${prefix}${excerpt}${suffix}`;
}

export async function handlePublicSearch(request, env, { firestore = null, fetchImpl = fetch } = {}) {
  const url = new URL(request.url);
  const q = (url.searchParams.get("q")?.trim() || "").slice(0, 200);
  const category = (url.searchParams.get("category")?.trim().toLowerCase() || "web");
  const sort = (url.searchParams.get("sort")?.trim().toLowerCase() || "relevance");
  const timeRange = (url.searchParams.get("time")?.trim().toLowerCase() || "any_time");
  const parsedPage = Number.parseInt(url.searchParams.get("page") || "1", 10);
  const page = Number.isFinite(parsedPage) && parsedPage >= 1 ? parsedPage : 1;
  const parsedLimit = Number.parseInt(url.searchParams.get("limit") || "10", 10);
  const limit = Number.isFinite(parsedLimit) && parsedLimit >= 1 ? Math.min(20, parsedLimit) : 10;

  if (category === "images" || category === "news") {
    return jsonResponse({
      query: q,
      category,
      totalResults: 0,
      page: 1,
      totalPages: 1,
      hasNextPage: false,
      results: [],
    });
  }

  const nowMs = Date.now();
  const minEpochMs =
    timeRange === "past_24_hours"
      ? nowMs - 24 * 60 * 60 * 1000
      : timeRange === "past_week"
      ? nowMs - 7 * 24 * 60 * 60 * 1000
      : timeRange === "past_month"
      ? nowMs - 30 * 24 * 60 * 60 * 1000
      : 0;

  try {
    const db = firestore || createFirestoreRestClient(env, fetchImpl);
    const indexedRes = await db.listCollection("indexed_pages");
    const rawPages = Array.isArray(indexedRes?.documents) ? indexedRes.documents : [];
    const cleanQueryLower = q.toLowerCase();
    const queryTerms = [...new Set(cleanQueryLower.split(/\s+/).filter(Boolean))].slice(0, 12);

    const byCanonical = new Map();
    for (const raw of rawPages) {
      const doc = docToPlainObject(raw);
      if (!isEligibleSearchDoc(doc)) continue;
      if (minEpochMs > 0) {
        const docTime = toEpochMs(doc.lastCrawledAt || doc.updatedAt);
        if (docTime > 0 && docTime < minEpochMs) continue;
      }
      const score = computeSearchRelevanceScore(doc, cleanQueryLower, queryTerms);
      if (score <= 0) continue;

      const canonicalKey = normalizeCrawlUrl(doc.canonicalUrl || doc.url) || doc.url;
      const prev = byCanonical.get(canonicalKey);
      if (
        !prev ||
        score > prev.score ||
        (score === prev.score && toEpochMs(doc.lastCrawledAt || doc.updatedAt) > toEpochMs(prev.doc.lastCrawledAt || prev.doc.updatedAt))
      ) {
        byCanonical.set(canonicalKey, { doc, canonicalKey, score });
      }
    }

    const ranked = [...byCanonical.values()].sort((a, b) => {
      if (sort === "newest") {
        const timeDiff = toEpochMs(b.doc.lastCrawledAt || b.doc.updatedAt) - toEpochMs(a.doc.lastCrawledAt || a.doc.updatedAt);
        if (timeDiff !== 0) return timeDiff;
      }
      if (b.score !== a.score) return b.score - a.score;
      const timeDiff = toEpochMs(b.doc.lastCrawledAt || b.doc.updatedAt) - toEpochMs(a.doc.lastCrawledAt || a.doc.updatedAt);
      if (timeDiff !== 0) return timeDiff;
      return a.canonicalKey.localeCompare(b.canonicalKey);
    });

    const totalResults = ranked.length;
    const totalPages = Math.ceil(totalResults / limit) || 1;
    const slice = ranked.slice((page - 1) * limit, page * limit);

    const results = slice.map(({ doc, canonicalKey, score }) => {
      let domain = doc.domain || doc.normalizedDomain || "";
      if (!domain) {
        try {
          domain = new URL(doc.url).hostname.replace(/^www\./, "");
        } catch {}
      }
      const description = String(doc.description || doc.snippet || "").trim();
      const snippet = buildRelevantSnippet(doc, queryTerms);
      return {
        id: doc.pageId || doc.__docId || "",
        title: doc.title || "Untitled",
        url: doc.url,
        description,
        snippet,
        domain,
        canonicalUrl: canonicalKey,
        wordCount: typeof doc.wordCount === "number" ? doc.wordCount : 0,
        score,
        lastCrawledAt: doc.lastCrawledAt || doc.updatedAt || null,
      };
    });

    return jsonResponse({
      query: q,
      totalResults,
      page,
      totalPages,
      hasNextPage: page < totalPages,
      results,
    });
  } catch (err) {
    const status = err?.httpStatus === 403 ? 403 : 500;
    return jsonResponse(
      { error: status === 403 ? "Permission denied reading search index." : "Search index query failed." },
      status
    );
  }
}

export async function handleSearchSuggest(request, env, { firestore = null, fetchImpl = fetch } = {}) {
  const url = new URL(request.url);
  const q = (url.searchParams.get("q")?.trim().toLowerCase() || "").slice(0, 100);
  if (!q) return jsonResponse({ query: "", suggestions: [] });

  try {
    const db = firestore || createFirestoreRestClient(env, fetchImpl);
    const indexedRes = await db.listCollection("indexed_pages");
    const rawPages = Array.isArray(indexedRes?.documents) ? indexedRes.documents : [];

    const prefixMatches = [];
    const containsMatches = [];
    const seenLower = new Set();

    const consider = (candidate) => {
      const clean = String(candidate || "").trim();
      if (!clean) return;
      const lower = clean.toLowerCase();
      if (!lower.includes(q) || seenLower.has(lower)) return;
      seenLower.add(lower);
      if (lower.startsWith(q)) prefixMatches.push(clean);
      else containsMatches.push(clean);
    };

    for (const raw of rawPages) {
      const doc = docToPlainObject(raw);
      if (!isEligibleSearchDoc(doc)) continue;
      consider(doc.title);
      if (Array.isArray(doc.h1)) {
        for (const h of doc.h1) consider(h);
      }
    }

    const suggestions = [...prefixMatches, ...containsMatches].slice(0, 6);
    return jsonResponse({ query: q, suggestions });
  } catch (err) {
    const status = err?.httpStatus === 403 ? 403 : 500;
    return jsonResponse(
      { error: status === 403 ? "Permission denied reading search suggestions." : "Search suggestions unavailable." },
      status
    );
  }
}

export async function handleIndexStats(request, env, { firestore = null, fetchImpl = fetch } = {}) {
  try {
    const db = firestore || createFirestoreRestClient(env, fetchImpl);
    const [indexedRes, jobsRes, sitemapsRes] = await Promise.all([
      db.listCollection("indexed_pages"),
      db.listCollection("crawl_jobs"),
      db.listCollection("sitemaps"),
    ]);

    const indexedDocs = (Array.isArray(indexedRes?.documents) ? indexedRes.documents : [])
      .map(docToPlainObject)
      .filter(Boolean);
    const jobDocs = (Array.isArray(jobsRes?.documents) ? jobsRes.documents : [])
      .map(docToPlainObject)
      .filter(Boolean);
    const sitemapDocs = Array.isArray(sitemapsRes?.documents) ? sitemapsRes.documents : [];

    const indexedCount = indexedDocs.filter(isEligibleSearchDoc).length;
    const queuedCount = jobDocs.filter((d) => d.status === "CRAWL_PENDING").length;
    const crawlingCount = jobDocs.filter((d) => d.status === "CRAWLING").length;
    const failedCount = jobDocs.filter((d) => d.status === "FAILED").length;
    const blockedCount = jobDocs.filter((d) => d.status === "BLOCKED_ROBOTS").length;
    const noindexCount = jobDocs.filter((d) => d.status === "NOINDEX").length;
    const sitemapsCount = sitemapDocs.length;

    return jsonResponse({
      indexedPagesCount: indexedCount,
      queuedCrawlJobs: queuedCount,
      crawlingJobsCount: crawlingCount,
      failedJobsCount: failedCount,
      blockedJobsCount: blockedCount,
      noindexJobsCount: noindexCount,
      discoveredJobsCount: jobDocs.length,
      sitemapsCount,
      status: "operational",
      engine: "VEYRA Independent Search Engine v1.0",
    });
  } catch (err) {
    const status = err?.httpStatus === 403 ? 403 : 500;
    return jsonResponse(
      { error: status === 403 ? "Permission denied reading index statistics." : "Index statistics unavailable." },
      status
    );
  }
}

function generateServerVerificationToken() {
  const bytes = new Uint8Array(24);
  crypto.getRandomValues(bytes);
  return `veyra-verify-${toHex(bytes)}`;
}

function isValidSha256HexString(value) {
  return typeof value === "string" && /^[a-f0-9]{64}$/i.test(value.trim());
}

function toSafeOwnerWebsiteRecord(doc) {
  const normalizedDomain = doc.normalizedDomain || doc.domain || "";
  return {
    websiteId: doc.websiteId || "",
    domain: doc.domain || normalizedDomain,
    normalizedDomain,
    verificationStatus: doc.verificationStatus || "PENDING_VERIFICATION",
    verificationMethod: doc.verificationMethod || "HTML_META_TAG",
    robotsUrl: doc.robotsUrl || (normalizedDomain ? `https://${normalizedDomain}/robots.txt` : ""),
    sitemapUrl: doc.sitemapUrl || null,
    robotsStatus: doc.robotsStatus || null,
    crawlDelaySeconds: doc.crawlDelaySeconds ?? null,
    sitemapDiscoveryStatus: doc.sitemapDiscoveryStatus || null,
    verificationFailureReason: doc.verificationFailureReason || null,
    createdAt: doc.createdAt || null,
    verifiedAt: doc.verifiedAt || null,
    lastCrawledAt: doc.lastCrawledAt || null,
  };
}

export async function handleRegisterWebsite(
  request,
  env,
  {
    authVerifier = verifyFirebaseIdToken,
    firestore = null,
    fetchImpl = fetch,
  } = {}
) {
  const authHeader = request.headers.get("Authorization") || "";
  if (!authHeader.startsWith("Bearer ") && authVerifier === verifyFirebaseIdToken) {
    return jsonResponse(
      {
        ok: false,
        code: "AUTH_REQUIRED",
        error: "Sign in with Firebase Auth before registering a website domain.",
      },
      401
    );
  }

  const user = await authVerifier(request, env);
  if (!user?.uid) {
    return jsonResponse(
      {
        ok: false,
        code: "AUTH_REQUIRED",
        error: "Your Firebase authentication session is missing or expired. Sign in and retry.",
      },
      401
    );
  }

  const body = await request.json().catch(() => null);
  const rawDomain = typeof body?.domain === "string" ? body.domain : "";
  const normalizedDomain = normalizeDomain(rawDomain);
  if (!normalizedDomain) {
    return jsonResponse(
      {
        ok: false,
        code: "INVALID_DOMAIN",
        error:
          "Enter a valid public domain such as example.org or docs.example.org (IP addresses and local hosts are blocked).",
      },
      400
    );
  }

  const requestedMethod = String(body?.verificationMethod || "HTML_META_TAG").trim().toUpperCase();
  if (!["HTML_FILE", "HTML_META_TAG", "DNS_TXT"].includes(requestedMethod)) {
    return jsonResponse(
      {
        ok: false,
        code: "INVALID_DOMAIN",
        error: "Invalid verification method. Choose HTML_FILE, HTML_META_TAG, or DNS_TXT.",
      },
      400
    );
  }

  const regenerateRequested = Boolean(body?.regenerateToken);
  const suppliedTokenHash = isValidSha256HexString(body?.verificationTokenHash)
    ? body.verificationTokenHash.trim().toLowerCase()
    : null;
  const existingLocalTokenHash = isValidSha256HexString(body?.existingTokenHash)
    ? body.existingTokenHash.trim().toLowerCase()
    : null;

  const websiteId = await deterministicWebsiteId(normalizedDomain);
  const db = firestore || createFirestoreRestClient(env, fetchImpl);

  const buildPendingResponse = async (existingDoc) => {
    const now = new Date();
    const hashesMatch =
      existingLocalTokenHash &&
      timingSafeEqualHex(existingLocalTokenHash, existingDoc.verificationTokenHash || "");
    const shouldRotateToken =
      regenerateRequested || (!hashesMatch && suppliedTokenHash !== null);
    const shouldUpdateMethod =
      Boolean(body?.verificationMethod) &&
      requestedMethod !== existingDoc.verificationMethod;

    let tokenHashToStore = existingDoc.verificationTokenHash;
    let generatedToken = null;
    let tokenRotated = false;

    if (shouldRotateToken) {
      if (suppliedTokenHash) {
        tokenHashToStore = suppliedTokenHash;
      } else {
        generatedToken = generateServerVerificationToken();
        tokenHashToStore = await sha256Hex(generatedToken);
      }
      tokenRotated = !timingSafeEqualHex(tokenHashToStore, existingDoc.verificationTokenHash || "");
    }

    let finalDoc = existingDoc;
    if (tokenRotated || shouldUpdateMethod || existingDoc.verificationStatus === "VERIFICATION_FAILED") {
      finalDoc = await db.patchDoc("websites", websiteId, {
        verificationMethod: shouldUpdateMethod ? requestedMethod : existingDoc.verificationMethod,
        verificationTokenHash: tokenHashToStore,
        verificationStatus: "PENDING_VERIFICATION",
        verificationFailureReason: null,
        updatedAt: now,
      });
    }

    const payload = {
      ok: true,
      code: "PENDING_VERIFICATION_EXISTS",
      existing: true,
      tokenRotated,
      message: tokenRotated
        ? `Continuing pending verification for ${normalizedDomain} with a refreshed verification token.`
        : `Continuing existing pending verification for ${normalizedDomain}.`,
      website: toSafeOwnerWebsiteRecord(finalDoc),
    };
    if (generatedToken) {
      payload.generatedVerificationToken = generatedToken;
    }
    return jsonResponse(payload, 200);
  };

  try {
    const existingDoc = await db.getDoc("websites", websiteId);
    if (existingDoc) {
      if (existingDoc.ownerUid !== user.uid) {
        return jsonResponse(
          {
            ok: false,
            code: "DOMAIN_ALREADY_CLAIMED",
            normalizedDomain,
            error:
              existingDoc.verificationStatus === "VERIFIED"
                ? `${normalizedDomain} is already verified and claimed by another owner.`
                : `${normalizedDomain} is already registered or pending verification by another owner.`,
          },
          409
        );
      }
      if (existingDoc.verificationStatus === "VERIFIED") {
        return jsonResponse(
          {
            ok: true,
            code: "DOMAIN_ALREADY_VERIFIED_BY_YOU",
            existing: true,
            tokenRotated: false,
            message: `You already own and verified ${normalizedDomain}.`,
            website: toSafeOwnerWebsiteRecord(existingDoc),
          },
          200
        );
      }
      return await buildPendingResponse(existingDoc);
    }

    let generatedToken = null;
    let tokenHash = suppliedTokenHash;
    if (!tokenHash) {
      generatedToken = generateServerVerificationToken();
      tokenHash = await sha256Hex(generatedToken);
    }

    const now = new Date();
    const robotsUrl = `https://${normalizedDomain}/robots.txt`;
    const newDoc = {
      websiteId,
      ownerUid: user.uid,
      domain: normalizedDomain,
      normalizedDomain,
      verificationStatus: "PENDING_VERIFICATION",
      verificationMethod: requestedMethod,
      verificationTokenHash: tokenHash,
      robotsUrl,
      createdAt: now,
      updatedAt: now,
    };

    try {
      const created = await db.createDocIfAbsent("websites", websiteId, newDoc);
      const responsePayload = {
        ok: true,
        code: "REGISTERED",
        existing: false,
        tokenRotated: true,
        message: `Website ${normalizedDomain} registered for ownership verification.`,
        website: toSafeOwnerWebsiteRecord(created || newDoc),
      };
      if (generatedToken) {
        responsePayload.generatedVerificationToken = generatedToken;
      }
      return jsonResponse(responsePayload, 201);
    } catch (createErr) {
      if (createErr?.code !== "ALREADY_EXISTS") {
        throw createErr;
      }
      // Concurrent request race: re-read winning document and classify safely without overwriting
      const racedDoc = await db.getDoc("websites", websiteId);
      if (!racedDoc) {
        return jsonResponse(
          {
            ok: false,
            code: "REGISTRATION_FAILED",
            error: "Concurrent registration conflict occurred. Please retry.",
          },
          409
        );
      }
      if (racedDoc.ownerUid !== user.uid) {
        return jsonResponse(
          {
            ok: false,
            code: "DOMAIN_ALREADY_CLAIMED",
            normalizedDomain,
            error: `${normalizedDomain} was just claimed by another owner.`,
          },
          409
        );
      }
      if (racedDoc.verificationStatus === "VERIFIED") {
        return jsonResponse(
          {
            ok: true,
            code: "DOMAIN_ALREADY_VERIFIED_BY_YOU",
            existing: true,
            tokenRotated: false,
            message: `You already own and verified ${normalizedDomain}.`,
            website: toSafeOwnerWebsiteRecord(racedDoc),
          },
          200
        );
      }
      return await buildPendingResponse(racedDoc);
    }
  } catch (err) {
    if (err?.httpStatus === 403) {
      return jsonResponse(
        {
          ok: false,
          code: "PERMISSION_DENIED",
          error: "Permission denied while registering website property.",
        },
        403
      );
    }
    return jsonResponse(
      {
        ok: false,
        code: "REGISTRATION_FAILED",
        error: "Unable to complete website registration right now. Please try again.",
      },
      500
    );
  }
}

const ADMIN_OVERRIDE_ACTIONS = new Set([
  "submit_domain",
  "submit_url",
  "bulk_submit",
  "retry_failed",
  "reindex",
  "remove_url",
]);

/**
 * Server-to-server Super Admin Webmaster override endpoint called by `veyra-admin-api`.
 *
 * Security guarantees:
 * - Fail-closed when `env.WEBMASTER_ADMIN_SECRET` is unset or shorter than 16 chars (HTTP 503).
 * - Requires `X-Veyra-Admin-Key` header verified via SHA-256 + timing-safe comparison.
 * - Preserves all existing domain ownership and user-facing Webmaster routes unchanged.
 * - Strictly validates public domains/URLs with existing SSRF protections (`normalizeDomain` /
 *   `validatePublicHttpUrl` / `fetchRobotsAndExtractPolicy`).
 * - Never falsely claims a URL is `INDEXED` unless the crawl pipeline confirms it.
 */
export async function handleAdminWebmasterOverride(
  request,
  env,
  {
    firestore = null,
    fetchImpl = fetch,
    dohEndpoint = DEFAULT_DOH_ENDPOINT,
    skipDnsCheck = false,
  } = {}
) {
  const configuredSecret = String(env?.WEBMASTER_ADMIN_SECRET || "").trim();
  if (configuredSecret.length < 16) {
    return jsonResponse(
      {
        ok: false,
        error: "webmaster_admin_secret_unconfigured",
        message: "WEBMASTER_ADMIN_SECRET is not configured on veyra-webmaster-api.",
      },
      503
    );
  }

  const suppliedKey = String(request.headers.get("X-Veyra-Admin-Key") || "").trim();
  if (!suppliedKey) {
    return jsonResponse(
      {
        ok: false,
        error: "missing_admin_key",
        message: "X-Veyra-Admin-Key header is required.",
      },
      401
    );
  }

  // Hash both sides before timing-safe compare so secret length never leaks.
  const [expectedHash, suppliedHash] = await Promise.all([
    sha256Hex(configuredSecret),
    sha256Hex(suppliedKey),
  ]);
  if (!timingSafeEqualHex(expectedHash, suppliedHash)) {
    return jsonResponse(
      {
        ok: false,
        error: "invalid_admin_key",
        message: "Invalid admin override key.",
      },
      403
    );
  }

  const body = await request.json().catch(() => null);
  const action = String(body?.action || "").trim().toLowerCase();
  if (!ADMIN_OVERRIDE_ACTIONS.has(action)) {
    return jsonResponse(
      {
        ok: false,
        error: "invalid_action",
        message:
          "Supported actions: submit_domain, submit_url, bulk_submit, retry_failed, reindex, remove_url.",
      },
      400
    );
  }

  const requestedBy = String(body?.requested_by || "super_admin").trim().slice(0, 128);
  const rawTargetType = String(body?.target_type || (action === "submit_domain" ? "domain" : "url"))
    .trim()
    .toLowerCase();
  const rawTargetValue = String(body?.target_value || body?.url || body?.domain || "").trim();
  const normalizedDomain = normalizeDomain(body?.domain || rawTargetValue);
  if (!normalizedDomain) {
    return jsonResponse(
      {
        ok: false,
        error: "invalid_domain",
        message: "Provide a valid public domain (private, loopback, and IP literals are blocked).",
      },
      400
    );
  }

  const db = firestore || createFirestoreRestClient(env, fetchImpl);
  const websiteId = await deterministicWebsiteId(normalizedDomain);
  const now = new Date();

  // Removal action: mark matching indexed page(s) and pending job(s) as REMOVED.
  if (action === "remove_url") {
    let removedCount = 0;
    const isDomainRemoval = rawTargetType === "domain" || !rawTargetValue.includes("://");
    let canonicalTarget = `https://${normalizedDomain}/`;

    if (isDomainRemoval) {
      const pagesRes = await db.listCollection("indexed_pages");
      const pages = (Array.isArray(pagesRes?.documents) ? pagesRes.documents : [])
        .map(docToPlainObject)
        .filter((p) => p && p.websiteId === websiteId && p.status !== "REMOVED");
      for (const page of pages.slice(0, 200)) {
        const pageId = page.pageId || page.__docId;
        if (!pageId) continue;
        await db.patchDoc("indexed_pages", pageId, {
          status: "REMOVED",
          removed: true,
          removedBy: requestedBy,
          removedAt: now,
          updatedAt: now,
        });
        removedCount++;
      }
      const jobsRes = await db.listCollection("crawl_jobs");
      const jobs = (Array.isArray(jobsRes?.documents) ? jobsRes.documents : [])
        .map(docToPlainObject)
        .filter((j) => j && j.websiteId === websiteId && j.status === "CRAWL_PENDING");
      for (const job of jobs.slice(0, 200)) {
        const jobId = job.jobId || job.__docId;
        if (!jobId) continue;
        await db.patchDoc("crawl_jobs", jobId, {
          status: "REMOVED",
          note: `Removed via Super Admin override by ${requestedBy}.`,
          updatedAt: now,
        });
      }
    } else {
      try {
        canonicalTarget = await validatePublicHttpUrl(rawTargetValue, {
          allowedRootDomain: normalizedDomain,
          fetchImpl,
          dohEndpoint,
          skipDnsCheck,
        });
      } catch (err) {
        return jsonResponse(
          { ok: false, error: "invalid_url", message: `Invalid target URL: ${err.message}` },
          400
        );
      }
      const normalizedUrl = normalizeCrawlUrl(canonicalTarget) || canonicalTarget;
      const urlHash = await sha256Hex(normalizedUrl);
      const rawHash = await sha256Hex(canonicalTarget);
      const candidatePageIds = [
        await deterministicPageId(websiteId, normalizedUrl),
        `pg_${websiteId}_${urlHash.slice(0, 16)}`,
        `pg_${websiteId}_${rawHash.slice(0, 16)}`,
      ];
      const seenIds = new Set();
      for (const pageId of candidatePageIds) {
        if (!pageId || seenIds.has(pageId)) continue;
        seenIds.add(pageId);
        const existingPage = await db.getDoc("indexed_pages", pageId);
        if (existingPage && existingPage.status !== "REMOVED") {
          await db.patchDoc("indexed_pages", pageId, {
            status: "REMOVED",
            removed: true,
            removedBy: requestedBy,
            removedAt: now,
            updatedAt: now,
          });
          removedCount++;
        }
      }
      const candidateJobIds = [
        `job_${websiteId}_${urlHash.slice(0, 16)}`,
        `job_${websiteId}_${rawHash.slice(0, 16)}`,
      ];
      for (const jobId of new Set(candidateJobIds)) {
        const existingJob = await db.getDoc("crawl_jobs", jobId);
        if (existingJob) {
          await db.patchDoc("crawl_jobs", jobId, {
            status: "REMOVED",
            note: `Removed via Super Admin override by ${requestedBy}.`,
            updatedAt: now,
          });
        }
      }
    }

    const removeLogId = `log_${websiteId}_${now.getTime()}`;
    await db.setDoc("crawl_logs", removeLogId, {
      logId: removeLogId,
      websiteId,
      ownerUid: requestedBy,
      normalizedDomain,
      eventType: "SUPER_ADMIN_REMOVE",
      targetUrl: isDomainRemoval ? `https://${normalizedDomain}/` : canonicalTarget,
      status: "REMOVED",
      httpStatus: 200,
      message: `Super Admin override removed ${removedCount} indexed page(s).`,
      createdAt: now,
    });

    return jsonResponse({
      ok: true,
      removed: true,
      indexed: false,
      status: "REMOVED",
      removedCount,
      message:
        removedCount > 0
          ? `Removed ${removedCount} indexed page(s) from VEYRA search.`
          : "Marked as removed (no active indexed page matched).",
    });
  }

  // Indexing / crawl / reindex / retry actions.
  const candidateUrl =
    action === "submit_domain" || rawTargetType === "domain" || !rawTargetValue.includes("://")
      ? `https://${normalizedDomain}/`
      : rawTargetValue;

  let validatedUrl;
  try {
    validatedUrl = await validatePublicHttpUrl(candidateUrl, {
      allowedRootDomain: normalizedDomain,
      fetchImpl,
      dohEndpoint,
      skipDnsCheck,
    });
  } catch (err) {
    return jsonResponse(
      { ok: false, error: "invalid_url", message: `Invalid target URL: ${err.message}` },
      400
    );
  }
  const normalizedTargetUrl = normalizeCrawlUrl(validatedUrl) || validatedUrl;

  // Ensure a verified website document exists (preserving existing ownerUid/token if present).
  let siteDoc = await db.getDoc("websites", websiteId);
  const ownerUid = siteDoc?.ownerUid || "super_admin_override";
  if (!siteDoc) {
    siteDoc = {
      websiteId,
      ownerUid,
      domain: normalizedDomain,
      normalizedDomain,
      verificationStatus: "VERIFIED",
      verificationMethod: "SUPER_ADMIN_OVERRIDE",
      verificationTokenHash: await sha256Hex(`override:${websiteId}:${now.toISOString()}`),
      robotsUrl: `https://${normalizedDomain}/robots.txt`,
      verifiedAt: now,
      verifiedBy: requestedBy,
      createdAt: now,
      updatedAt: now,
    };
    await db.setDoc("websites", websiteId, siteDoc);
  } else if (siteDoc.verificationStatus !== "VERIFIED") {
    siteDoc = await db.patchDoc("websites", websiteId, {
      verificationStatus: "VERIFIED",
      verifiedAt: now,
      verifiedBy: requestedBy,
      updatedAt: now,
    });
  }

  // Respect robots.txt policy even on Super Admin requests.
  const robotsProbe = await fetchRobotsAndExtractPolicy(normalizedDomain, {
    fetchImpl,
    dohEndpoint,
    skipDnsCheck,
  });
  const robotsAllowed = isUrlAllowedByRobots(robotsProbe.policy, normalizedTargetUrl);
  const jobHash = await sha256Hex(normalizedTargetUrl);
  const jobId = `job_${websiteId}_${jobHash.slice(0, 16)}`;

  if (!robotsAllowed) {
    await db.setDoc("crawl_jobs", jobId, {
      jobId,
      websiteId,
      ownerUid,
      normalizedDomain,
      targetUrl: normalizedTargetUrl,
      source: "SUPER_ADMIN_OVERRIDE",
      status: "BLOCKED_ROBOTS",
      robotsAllowed: false,
      crawlDelaySeconds: robotsProbe.policy.crawlDelaySeconds ?? 0,
      note: `Blocked by robots.txt policy for VEYRABot (requested by ${requestedBy}).`,
      createdAt: now,
      updatedAt: now,
    });
    return jsonResponse(
      {
        ok: false,
        indexed: false,
        status: "BLOCKED_ROBOTS",
        message: "Blocked by robots.txt policy for VEYRABot.",
      },
      422
    );
  }

  // Enqueue or reset the crawl job for immediate processing.
  await db.setDoc("crawl_jobs", jobId, {
    jobId,
    websiteId,
    ownerUid,
    normalizedDomain,
    targetUrl: normalizedTargetUrl,
    source: "SUPER_ADMIN_OVERRIDE",
    requestedBy,
    status: "CRAWL_PENDING",
    robotsAllowed: true,
    crawlDelaySeconds: robotsProbe.policy.crawlDelaySeconds ?? 0,
    attempts: 0,
    maxAttempts: MAX_CRAWL_ATTEMPTS,
    nextRetryAt: null,
    note: `Queued via Super Admin override (${action}) by ${requestedBy}.`,
    createdAt: now,
    updatedAt: now,
  });

  // Execute a bounded crawl attempt so the Admin UI gets real status immediately.
  await processCrawlQueue(env, {
    websiteId,
    maxJobs: 5,
    firestore: db,
    fetchImpl,
    dohEndpoint,
    skipDnsCheck,
    now,
  });

  const updatedJob = await db.getDoc("crawl_jobs", jobId);
  const pageId = await deterministicPageId(websiteId, normalizedTargetUrl);
  const indexedDoc = await db.getDoc("indexed_pages", pageId);

  const jobStatus = String(updatedJob?.status || "CRAWL_PENDING").toUpperCase();
  const isConfirmedIndexed =
    jobStatus === "INDEXED" ||
    (indexedDoc?.status === "INDEXED" && indexedDoc?.removed !== true && jobStatus !== "FAILED" && jobStatus !== "NOINDEX");

  if (isConfirmedIndexed) {
    return jsonResponse({
      ok: true,
      indexed: true,
      status: "INDEXED",
      websiteId,
      targetUrl: normalizedTargetUrl,
      message: "Indexing confirmed by VEYRABot crawler.",
    });
  }

  if (jobStatus === "FAILED" || jobStatus === "NOINDEX" || jobStatus === "BLOCKED_ROBOTS") {
    return jsonResponse(
      {
        ok: false,
        indexed: false,
        status: jobStatus,
        websiteId,
        targetUrl: normalizedTargetUrl,
        message: String(updatedJob?.note || `Crawl ended with status ${jobStatus}.`),
      },
      422
    );
  }

  return jsonResponse({
    ok: true,
    indexed: false,
    status: "SUBMITTED",
    websiteId,
    targetUrl: normalizedTargetUrl,
    message: String(
      updatedJob?.note || "Accepted by Webmaster API and queued for VEYRABot indexing."
    ),
  });
}

export default {
  async fetch(request, env) {
    try {
      const url = new URL(request.url);
      const path = url.pathname.replace(/\/+$/, "") || "/";
      const method = request.method.toUpperCase();

      if (method === "GET" && path === "/health") {
        return jsonResponse({
          ok: true,
          service: "veyra-webmaster-api",
          crawler_ua: VEYRA_CRAWLER_USER_AGENT,
        });
      }
      if (method === "GET" && path === "/v1/search") {
        return await handlePublicSearch(request, env);
      }
      if (method === "GET" && path === "/v1/search/suggest") {
        return await handleSearchSuggest(request, env);
      }
      if (method === "GET" && path === "/v1/index/stats") {
        return await handleIndexStats(request, env);
      }
      if (method === "POST" && path === "/v1/webmaster/register") {
        return await handleRegisterWebsite(request, env);
      }
      if (method === "POST" && path === "/v1/webmaster/verify") {
        return await handleVerifyWebsite(request, env);
      }
      if (method === "POST" && path === "/v1/webmaster/discover-sitemaps") {
        return await handleDiscoverSitemaps(request, env);
      }
      if (method === "POST" && path === "/v1/webmaster/request-crawl") {
        return await handleRequestCrawlOrInspect(request, env, { mode: "crawl" });
      }
      if (method === "POST" && path === "/v1/webmaster/inspect-url") {
        return await handleRequestCrawlOrInspect(request, env, { mode: "inspect" });
      }
      if (method === "POST" && path === "/v1/webmaster/run-crawl") {
        return await handleRunCrawl(request, env);
      }
      if (method === "POST" && path === "/v1/webmaster/retry-failed") {
        return await handleRetryFailedJobs(request, env);
      }
      if (method === "GET" && path === "/v1/webmaster/stats") {
        return await handleWebsiteStats(request, env);
      }

      // ==================== VEYRA Developer Gateway Routes (Phase 1) ====================
      const devDeps = {
        getDb: (runtimeEnv) => createFirestoreRestClient(runtimeEnv),
        verifyFirebaseIdToken,
        sha256Hex,
        timingSafeEqualHex,
        handlePublicSearch,
        handleSearchSuggest,
      };
      if (method === "GET" && path === "/v1/developer/docs") {
        return handleDeveloperDocs(request);
      }
      if (method === "GET" && path === "/v1/developer/opensearch.xml") {
        return handleDeveloperOpenSearchXml(request);
      }
      if (method === "GET" && path === "/v1/developer/keys") {
        return await handleListDeveloperKeys(request, env, devDeps);
      }
      if (method === "POST" && path === "/v1/developer/keys") {
        return await handleCreateDeveloperKey(request, env, devDeps);
      }
      const revokeMatch = /^\/v1\/developer\/keys\/([a-f0-9]{16})\/revoke$/.exec(path);
      if (method === "POST" && revokeMatch) {
        return await handleRevokeDeveloperKey(request, env, revokeMatch[1], devDeps);
      }
      const regenerateMatch = /^\/v1\/developer\/keys\/([a-f0-9]{16})\/regenerate$/.exec(path);
      if (method === "POST" && regenerateMatch) {
        return await handleRegenerateDeveloperKey(request, env, regenerateMatch[1], devDeps);
      }
      if (method === "GET" && path === "/v1/developer/usage") {
        return await handleDeveloperUsage(request, env, devDeps);
      }
      if (method === "GET" && path === "/v1/developer/search") {
        return await handleDeveloperSearch(request, env, devDeps);
      }
      if (method === "GET" && path === "/v1/developer/search/suggest") {
        return await handleDeveloperSuggest(request, env, devDeps);
      }

      // ==================== VEYRA Account, Developer Account & Admin RBAC Routes ====================
      const accountDeps = {
        getDb: (runtimeEnv) => createFirestoreRestClient(runtimeEnv),
        verifyFirebaseIdToken: async (tokenOrRequest, runtimeEnv) => {
          const authRequest =
            tokenOrRequest instanceof Request
              ? tokenOrRequest
              : new Request("https://internal.veyra.invalid/verify", {
                  headers: { Authorization: `Bearer ${String(tokenOrRequest || "").trim()}` },
                });
          return await verifyFirebaseIdToken(authRequest, runtimeEnv);
        },
        sha256Hex,
      };
      if (method === "GET" && path === "/v1/account/me") {
        return await handleGetMyAccount(request, env, accountDeps);
      }
      if (method === "GET" && path === "/v1/developer/account") {
        return await handleGetDeveloperAccount(request, env, accountDeps);
      }
      if (method === "POST" && path === "/v1/developer/account") {
        return await handleCreateDeveloperAccount(request, env, accountDeps);
      }
      if (method === "GET" && path === "/v1/developer/services") {
        return await handleListRegisteredServices(request, env, accountDeps);
      }
      if (method === "GET" && path === "/v1/admin/dashboard") {
        return await handleAdminDashboard(request, env, accountDeps);
      }
      if (method === "GET" && path === "/v1/admin/users") {
        return await handleAdminListUsers(request, env, accountDeps);
      }
      const adminUserStatusMatch = /^\/v1\/admin\/users\/([a-zA-Z0-9_-]{3,128})\/status$/.exec(path);
      if (method === "POST" && adminUserStatusMatch) {
        return await handleAdminSetUserStatus(request, env, adminUserStatusMatch[1], accountDeps);
      }
      if (method === "GET" && path === "/v1/admin/developers") {
        return await handleAdminListDevelopers(request, env, accountDeps);
      }
      const adminDevStatusMatch = /^\/v1\/admin\/developers\/([a-zA-Z0-9_-]{3,128})\/status$/.exec(path);
      if (method === "POST" && adminDevStatusMatch) {
        return await handleAdminSetDeveloperStatus(request, env, adminDevStatusMatch[1], accountDeps);
      }
      if (method === "GET" && path === "/v1/admin/api-keys") {
        return await handleAdminListApiKeys(request, env, accountDeps);
      }
      const adminRevokeKeyMatch = /^\/v1\/admin\/api-keys\/([a-zA-Z0-9_-]{3,64})\/revoke$/.exec(path);
      if (method === "POST" && adminRevokeKeyMatch) {
        return await handleAdminRevokeApiKey(request, env, adminRevokeKeyMatch[1], accountDeps);
      }
      if (method === "GET" && path === "/v1/admin/audit-logs") {
        return await handleAdminListAuditLogs(request, env, accountDeps);
      }
      if (method === "POST" && path === "/v1/admin/webmaster/override") {
        return await handleAdminWebmasterOverride(request, env);
      }

      return jsonResponse({ error: "Not found" }, 404);
    } catch (err) {
      const status = err?.httpStatus === 403 ? 403 : 500;
      return jsonResponse(
        { error: status === 403 ? "Forbidden" : "Internal server error." },
        status
      );
    }
  },

  async scheduled(event, env, ctx) {
    const task = processCrawlQueue(env, { maxJobs: DEFAULT_CRAWL_BATCH_SIZE })
      .then((summary) => {
        console.log(
          JSON.stringify({
            event: "veyra_scheduled_crawl",
            cron: event?.cron || null,
            processed: summary.processed,
            indexed: summary.indexed,
            failed: summary.failed,
            retrying: summary.retrying,
            blockedRobots: summary.blockedRobots,
            noindex: summary.noindex,
          })
        );
      })
      .catch((err) => {
        console.error(
          JSON.stringify({
            event: "veyra_scheduled_crawl_error",
            message: String(err?.message || err),
          })
        );
      });
    if (ctx && typeof ctx.waitUntil === "function") {
      ctx.waitUntil(task);
    } else {
      await task;
    }
  },
};
