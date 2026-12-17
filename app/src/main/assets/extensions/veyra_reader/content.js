"use strict";

(() => {
  if (window.__veyraReaderInstalled) return;
  window.__veyraReaderInstalled = true;

  let bgPort = null;

  const UNLIKELY_RE =
    /banner|breadcrumb|combx|comment|community|cookie|disqus|extra|footer|gdpr|header|menu|modal|nav|outbrain|pager|pagination|popup|promo|related|remark|rss|share|shoutbox|sidebar|skyscraper|social|sponsor|subscribe|taboola|tags|toolbar|widget/i;
  const POSITIVE_RE =
    /article|body|content|entry|hentry|main|page|post|prose|read|story|text/i;

  function cleanText(text) {
    return String(text || "")
      .replace(/\u00A0/g, " ")
      .replace(/[ \t\r\n]+/g, " ")
      .trim();
  }

  function getMetaContent(selectors) {
    for (const sel of selectors) {
      const el = document.querySelector(sel);
      if (el) {
        const val = cleanText(el.getAttribute("content") || el.textContent || "");
        if (val) return val;
      }
    }
    return "";
  }

  function resolveSafeHttpUrl(raw) {
    try {
      const u = new URL(raw, window.location.href);
      if (u.protocol === "https:" || u.protocol === "http:") {
        return u.toString();
      }
    } catch (_e) {}
    return "";
  }

  function isElementVisible(el) {
    if (!el || el.nodeType !== 1) return false;
    if (el.hidden || el.getAttribute("aria-hidden") === "true") return false;
    try {
      const style = window.getComputedStyle(el);
      if (style.display === "none" || style.visibility === "hidden") return false;
    } catch (_e) {}
    return true;
  }

  function computeLinkDensity(el) {
    const totalLen = cleanText(el.textContent).length;
    if (totalLen === 0) return 1;
    let linkLen = 0;
    const links = el.querySelectorAll("a");
    for (const a of links) {
      linkLen += cleanText(a.textContent).length;
    }
    return linkLen / totalLen;
  }

  function scoreCandidate(el) {
    if (!el || !isElementVisible(el)) return -1;
    const tag = el.tagName.toLowerCase();
    const hint = `${el.id || ""} ${typeof el.className === "string" ? el.className : ""}`;
    if (UNLIKELY_RE.test(hint) && !POSITIVE_RE.test(hint) && tag !== "article" && tag !== "main") {
      return -50;
    }

    let score = 0;
    if (tag === "article") score += 45;
    else if (tag === "main") score += 32;
    else if (el.getAttribute("role") === "main") score += 28;
    else if (tag === "section") score += 8;

    if (POSITIVE_RE.test(hint)) score += 22;

    const paragraphs = el.querySelectorAll("p, blockquote, pre");
    let textScore = 0;
    for (const p of paragraphs) {
      const t = cleanText(p.textContent);
      if (t.length >= 40) {
        textScore += Math.min(t.length / 40, 12) + (t.split(",").length - 1);
      }
    }
    score += textScore;

    const linkDensity = computeLinkDensity(el);
    score *= Math.max(0.15, 1 - linkDensity);
    return score;
  }

  function findBestArticleRoot() {
    const candidates = new Set();
    document
      .querySelectorAll("article, main, [role='main'], [itemprop='articleBody'], section, div")
      .forEach((el) => {
        if (el.querySelectorAll("p").length >= 2) {
          candidates.add(el);
        }
      });

    let bestEl = null;
    let bestScore = -Infinity;
    for (const el of candidates) {
      const s = scoreCandidate(el);
      if (s > bestScore) {
        bestScore = s;
        bestEl = el;
      }
    }
    return bestEl || document.body;
  }

  function extractArticleFromDom() {
    const pageUrl = window.location.href;
    const title =
      getMetaContent([
        "meta[property='og:title']",
        "meta[name='twitter:title']",
        "article h1",
        "main h1",
        "h1",
      ]) ||
      cleanText(document.title);

    const byline = getMetaContent([
      "meta[name='author']",
      "meta[property='article:author']",
      "[rel='author']",
      "[itemprop='author']",
      ".byline",
      ".author-name",
    ]);

    const publishedDate = getMetaContent([
      "meta[property='article:published_time']",
      "meta[name='pubdate']",
      "meta[name='publish-date']",
      "time[datetime]",
      "time",
    ]);

    const siteName =
      getMetaContent(["meta[property='og:site_name']", "meta[name='application-name']"]) ||
      window.location.hostname.replace(/^www\./i, "");

    const leadImageUrl = resolveSafeHttpUrl(
      getMetaContent(["meta[property='og:image']", "meta[name='twitter:image']"])
    );

    const root = findBestArticleRoot();
    const blocks = [];
    const seenTexts = new Set();

    function shouldSkipNode(node) {
      if (!node || node.nodeType !== 1) return true;
      const tag = node.tagName.toLowerCase();
      if (
        tag === "script" ||
        tag === "style" ||
        tag === "noscript" ||
        tag === "nav" ||
        tag === "footer" ||
        tag === "aside" ||
        tag === "form" ||
        tag === "iframe" ||
        tag === "svg" ||
        tag === "button"
      ) {
        return true;
      }
      const hint = `${node.id || ""} ${typeof node.className === "string" ? node.className : ""}`;
      if (UNLIKELY_RE.test(hint) && !POSITIVE_RE.test(hint) && tag !== "article" && tag !== "main") {
        return true;
      }
      return !isElementVisible(node);
    }

    function pushBlock(block) {
      if (blocks.length >= 260) return;
      const key = `${block.type}:${(block.text || block.url || "").slice(0, 120)}`;
      if (seenTexts.has(key)) return;
      seenTexts.add(key);
      blocks.push(block);
    }

    function walk(node) {
      if (!node || node.nodeType !== 1 || shouldSkipNode(node)) return;
      const tag = node.tagName.toLowerCase();

      if (tag === "h1" || tag === "h2" || tag === "h3" || tag === "h4") {
        const text = cleanText(node.textContent);
        if (text.length >= 2 && text.toLowerCase() !== title.toLowerCase()) {
          pushBlock({ type: "heading", level: Number(tag[1]), text });
        }
        return;
      }

      if (tag === "p") {
        const text = cleanText(node.textContent);
        if (text.length >= 20 && computeLinkDensity(node) < 0.72) {
          pushBlock({ type: "paragraph", text });
        }
        return;
      }

      if (tag === "blockquote") {
        const text = cleanText(node.textContent);
        if (text.length >= 16) {
          pushBlock({ type: "quote", text });
        }
        return;
      }

      if (tag === "pre") {
        const rawCode = String(node.textContent || "").trim();
        if (rawCode.length >= 4) {
          pushBlock({ type: "code", text: rawCode.slice(0, 4000) });
        }
        return;
      }

      if (tag === "ul" || tag === "ol") {
        const ordered = tag === "ol";
        const items = [];
        for (const li of node.children) {
          if (li.tagName && li.tagName.toLowerCase() === "li") {
            const t = cleanText(li.textContent);
            if (t.length >= 3) items.push(t);
          }
        }
        if (items.length > 0 && computeLinkDensity(node) < 0.75) {
          pushBlock({ type: "list", ordered, items: items.slice(0, 40) });
        }
        return;
      }

      if (tag === "figure") {
        const img = node.querySelector("img");
        const caption = cleanText(node.querySelector("figcaption")?.textContent || "");
        const src = resolveSafeHttpUrl(
          img?.currentSrc || img?.getAttribute("src") || img?.getAttribute("data-src") || ""
        );
        if (src) {
          pushBlock({ type: "image", url: src, caption: caption || cleanText(img?.alt || "") });
        }
        return;
      }

      if (tag === "img") {
        const w = node.naturalWidth || Number(node.getAttribute("width")) || 0;
        const h = node.naturalHeight || Number(node.getAttribute("height")) || 0;
        if ((w === 0 || w >= 220) && (h === 0 || h >= 120)) {
          const src = resolveSafeHttpUrl(
            node.currentSrc || node.getAttribute("src") || node.getAttribute("data-src") || ""
          );
          if (src) {
            pushBlock({ type: "image", url: src, caption: cleanText(node.alt || "") });
          }
        }
        return;
      }

      for (const child of node.children) {
        walk(child);
      }
    }

    walk(root);

    let totalWords = 0;
    for (const b of blocks) {
      if (b.text) totalWords += b.text.split(/\s+/).filter(Boolean).length;
      if (Array.isArray(b.items)) {
        for (const item of b.items) totalWords += item.split(/\s+/).filter(Boolean).length;
      }
    }

    return {
      ok: blocks.length > 0 && totalWords >= 25,
      url: pageUrl,
      title,
      byline,
      publishedDate,
      siteName,
      leadImageUrl,
      wordCount: totalWords,
      blocks,
    };
  }

  function extractSelectionFromDom() {
    let text = "";
    try {
      const sel = window.getSelection ? window.getSelection() : null;
      if (sel) {
        text = String(sel.toString() || "");
      }
      if (!text.trim()) {
        const active = document.activeElement;
        if (
          active &&
          (active.tagName === "TEXTAREA" ||
            (active.tagName === "INPUT" &&
              /^(text|search|url|tel|email)$/i.test(active.type || "text"))) &&
          typeof active.selectionStart === "number" &&
          typeof active.selectionEnd === "number" &&
          active.selectionEnd > active.selectionStart
        ) {
          text = String(active.value || "").slice(active.selectionStart, active.selectionEnd);
        }
      }
    } catch (_e) {}
    return {
      ok: true,
      selectedText: cleanText(text).slice(0, 4000),
      url: window.location.href,
      title: cleanText(document.title),
    };
  }

  function connect() {
    try {
      bgPort = browser.runtime.connect({ name: "veyra-reader-content" });
      bgPort.postMessage({ type: "page_ready", url: window.location.href });
      bgPort.onMessage.addListener((msg) => {
        if (!msg) return;
        const requestId = String(msg.requestId || "");
        if (msg.type === "extract_article") {
          try {
            const result = extractArticleFromDom();
            bgPort.postMessage({
              type: "article_extracted",
              requestId,
              ...result,
            });
          } catch (err) {
            bgPort.postMessage({
              type: "article_extracted",
              requestId,
              ok: false,
              reason: String(err && err.message ? err.message : "extract_error"),
            });
          }
        } else if (msg.type === "extract_selection") {
          try {
            const selResult = extractSelectionFromDom();
            bgPort.postMessage({
              type: "selection_extracted",
              requestId,
              ...selResult,
            });
          } catch (err) {
            bgPort.postMessage({
              type: "selection_extracted",
              requestId,
              ok: false,
              selectedText: "",
              reason: String(err && err.message ? err.message : "selection_error"),
            });
          }
        }
      });
      bgPort.onDisconnect.addListener(() => {
        bgPort = null;
      });
    } catch (_e) {
      bgPort = null;
    }
  }

  connect();
})();
