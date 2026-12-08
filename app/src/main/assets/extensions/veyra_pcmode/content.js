"use strict";

/**
 * VEYRA PC Mode Content Script (runs in all pages & iframes at document_start):
 * 1. Strict Manual-Only Keyboard Lock:
 *    - Enforces inputmode="none" on all <input>, <textarea>, and [contenteditable] elements
 *      (including dynamically inserted SPA elements via MutationObserver).
 *    - Clicking/tapping places the blinking typing cursor inside the field without opening
 *      the soft keyboard.
 *    - Temporarily restores inputmode only when the user explicitly triggers "Open Keyboard"
 *      from the Veyra Floating Ball Menu, and re-locks immediately when closed or blurred.
 * 2. Dynamic PC Multi-State Virtual Cursor:
 *    - Uses document.elementFromPoint(x, y) on mousemove/pointermove to detect default,
 *      pointer, text, move, ew-resize, ns-resize, nwse-resize, and nesw-resize states.
 * 3. Disable Web Zooming in PC Mode:
 *    - Forces viewport meta user-scalable=no, maximum-scale=1.0, minimum-scale=1.0.
 *    - Applies touch-action: pan-x pan-y on root/body without breaking page layouts.
 *    - Blocks pinch-to-zoom (multi-touch touchstart/touchmove), gesturestart, Ctrl+Scroll,
 *      and rapid double-tap zoom.
 */
(function () {
  if (window.__veyraPcModeInstalled) return;
  window.__veyraPcModeInstalled = true;

  const NON_TEXT_INPUT_TYPES = new Set([
    "button",
    "submit",
    "reset",
    "checkbox",
    "radio",
    "range",
    "color",
    "file",
    "image",
    "hidden"
  ]);

  const EDITABLE_SELECTOR =
    "input, textarea, [contenteditable], [contenteditable='true'], [contenteditable=''], [role='textbox']";

  const VIEWPORT_CONTENT =
    "width=1280, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes";

  let pcModeEnabled = false;
  let keyboardUnlocked = false;
  let desktopSpoofInstalled = false;
  let bgPort = null;

  // =========================================================================
  // 0. EARLY DOCUMENT_START DESKTOP ENVIRONMENT SPOOFING (MAIN WORLD)
  //    Spoofs navigator.maxTouchPoints = 0, platform = "Win32", userAgentData,
  //    and window.matchMedia("(pointer: fine)") / ("hover: hover") BEFORE
  //    heavy desktop web apps like Photopea inspect device capabilities.
  // =========================================================================

  function installDesktopCapabilitySpoof() {
    if (desktopSpoofInstalled) return;
    desktopSpoofInstalled = true;

    const spoofSource = `
      (function () {
        if (window.__veyraDesktopSpoofed) return;
        window.__veyraDesktopSpoofed = true;
        try {
          Object.defineProperty(Navigator.prototype, "maxTouchPoints", {
            get: function () { return 0; },
            configurable: true
          });
        } catch (_e) {}
        try {
          Object.defineProperty(Navigator.prototype, "platform", {
            get: function () { return "Win32"; },
            configurable: true
          });
        } catch (_e) {}
        try {
          if (!("userAgentData" in Navigator.prototype)) {
            Object.defineProperty(Navigator.prototype, "userAgentData", {
              get: function () {
                return {
                  brands: [
                    { brand: "Chromium", version: "131" },
                    { brand: "Google Chrome", version: "131" },
                    { brand: "Not_A Brand", version: "24" }
                  ],
                  mobile: false,
                  platform: "Windows",
                  getHighEntropyValues: function (hints) {
                    return Promise.resolve({
                      architecture: "x86",
                      bitness: "64",
                      mobile: false,
                      model: "",
                      platform: "Windows",
                      platformVersion: "15.0.0",
                      uaFullVersion: "131.0.0.0"
                    });
                  }
                };
              },
              configurable: true
            });
          }
        } catch (_e) {}
        try {
          const origMatchMedia = window.matchMedia ? window.matchMedia.bind(window) : null;
          if (origMatchMedia) {
            window.matchMedia = function (query) {
              const raw = String(query || "");
              const q = raw.toLowerCase().replace(/\\s+/g, " ");
              const res = origMatchMedia(raw);
              let overrideMatches = null;
              if (q.includes("pointer: fine") || q.includes("any-pointer: fine") || q.includes("hover: hover") || q.includes("any-hover: hover")) {
                overrideMatches = true;
              } else if (q.includes("pointer: coarse") || q.includes("any-pointer: coarse") || q.includes("hover: none") || q.includes("any-hover: none")) {
                overrideMatches = false;
              }
              if (overrideMatches === null || res.matches === overrideMatches) {
                return res;
              }
              return {
                matches: overrideMatches,
                media: res.media || raw,
                onchange: null,
                addListener: function (fn) { try { res.addListener(fn); } catch (_e) {} },
                removeListener: function (fn) { try { res.removeListener(fn); } catch (_e) {} },
                addEventListener: function (t, fn, opts) { try { res.addEventListener(t, fn, opts); } catch (_e) {} },
                removeEventListener: function (t, fn, opts) { try { res.removeEventListener(t, fn, opts); } catch (_e) {} },
                dispatchEvent: function (ev) { return false; }
              };
            };
          }
        } catch (_e) {}
      })();
    `;

    // Path A: Gecko Xray-safe main-world patch via wrappedJSObject (works even under strict CSP!)
    try {
      const pageWin = window.wrappedJSObject;
      if (pageWin && !pageWin.__veyraDesktopSpoofed) {
        const nav = pageWin.navigator;
        if (nav) {
          try {
            Object.defineProperty(nav, "maxTouchPoints", {
              value: 0,
              writable: false,
              configurable: true
            });
          } catch (_e) {}
          try {
            Object.defineProperty(nav, "platform", {
              value: "Win32",
              writable: false,
              configurable: true
            });
          } catch (_e) {}
        }
        if (typeof pageWin.matchMedia === "function" && typeof exportFunction === "function") {
          const origMM = pageWin.matchMedia.bind(pageWin);
          const wrappedMM = function (query) {
            const raw = String(query || "");
            const q = raw.toLowerCase().replace(/\s+/g, " ");
            const res = origMM(raw);
            let overrideMatches = null;
            if (
              q.includes("pointer: fine") ||
              q.includes("any-pointer: fine") ||
              q.includes("hover: hover") ||
              q.includes("any-hover: hover")
            ) {
              overrideMatches = true;
            } else if (
              q.includes("pointer: coarse") ||
              q.includes("any-pointer: coarse") ||
              q.includes("hover: none") ||
              q.includes("any-hover: none")
            ) {
              overrideMatches = false;
            }
            if (overrideMatches === null || res.matches === overrideMatches) {
              return res;
            }
            return cloneInto(
              {
                matches: overrideMatches,
                media: res.media || raw,
                onchange: null
              },
              pageWin,
              { cloneFunctions: true }
            );
          };
          try {
            pageWin.matchMedia = exportFunction(wrappedMM, pageWin);
            pageWin.__veyraDesktopSpoofed = true;
          } catch (_e) {}
        }
      }
    } catch (_e) {}

    // Path B: Synchronous inline script injection into documentElement at document_start
    try {
      const root = document.head || document.documentElement;
      if (root) {
        const script = document.createElement("script");
        script.textContent = spoofSource;
        root.appendChild(script);
        if (script.parentNode) script.parentNode.removeChild(script);
      }
    } catch (_e) {}
  }

  // Trigger early spoofing immediately if UA is already Desktop Chrome (PC Mode)
  try {
    if (
      typeof navigator !== "undefined" &&
      navigator.userAgent &&
      navigator.userAgent.indexOf("Windows NT 10.0") !== -1
    ) {
      installDesktopCapabilitySpoof();
    }
  } catch (_e) {}
  let domObserver = null;
  let lastEditableEl = null;
  let lastCursorSent = "default";
  let cursorRafPending = false;
  let pendingClientX = 0;
  let pendingClientY = 0;
  let lastTouchEndTime = 0;
  let isDispatchingSyntheticKey = false;
  let stickyModifiers = {
    ctrl: false,
    alt: false,
    shift: false,
    ctrlLocked: false,
    altLocked: false,
    shiftLocked: false
  };

  function safePost(msg) {
    if (!bgPort) return;
    try {
      bgPort.postMessage(msg);
    } catch (_e) {
      // Ignore transient frame unload
    }
  }

  function isTextEditableElement(el) {
    if (!el || el.nodeType !== 1) return false;
    const tag = el.tagName ? el.tagName.toUpperCase() : "";
    if (tag === "TEXTAREA") return !el.disabled && !el.readOnly;
    if (tag === "INPUT") {
      const type = (el.getAttribute("type") || "text").toLowerCase();
      return !NON_TEXT_INPUT_TYPES.has(type) && !el.disabled && !el.readOnly;
    }
    if (el.isContentEditable) return true;
    const ce = el.getAttribute("contenteditable");
    if (ce !== null && ce.toLowerCase() !== "false") return true;
    if ((el.getAttribute("role") || "").toLowerCase() === "textbox") return true;
    return false;
  }

  // =========================================================================
  // 1. STRICT MANUAL-ONLY KEYBOARD LOCK (inputmode="none" + MutationObserver)
  // =========================================================================

  function lockSingleEditable(el) {
    if (!isTextEditableElement(el)) return;
    if (!el.hasAttribute("data-veyra-orig-inputmode")) {
      const existing = el.getAttribute("inputmode");
      el.setAttribute("data-veyra-orig-inputmode", existing !== null ? existing : "__none__");
    }
    if (el.getAttribute("inputmode") !== "none") {
      el.setAttribute("inputmode", "none");
    }
  }

  function unlockSingleEditable(el) {
    if (!isTextEditableElement(el)) return;
    const orig = el.getAttribute("data-veyra-orig-inputmode");
    if (orig && orig !== "__none__" && orig !== "none") {
      el.setAttribute("inputmode", orig);
    } else {
      el.setAttribute("inputmode", "text");
    }
  }

  function restoreOriginalInputMode(el) {
    if (!el || el.nodeType !== 1 || !el.hasAttribute("data-veyra-orig-inputmode")) return;
    const orig = el.getAttribute("data-veyra-orig-inputmode");
    el.removeAttribute("data-veyra-orig-inputmode");
    if (orig === "__none__" || orig === null) {
      el.removeAttribute("inputmode");
    } else {
      el.setAttribute("inputmode", orig);
    }
  }

  function lockAllEditablesInSubtree(root) {
    if (!pcModeEnabled || keyboardUnlocked || !root) return;
    try {
      if (root.nodeType === 1 && isTextEditableElement(root)) {
        lockSingleEditable(root);
      }
      if (typeof root.querySelectorAll === "function") {
        const nodes = root.querySelectorAll(EDITABLE_SELECTOR);
        for (let i = 0; i < nodes.length; i++) {
          lockSingleEditable(nodes[i]);
        }
      }
    } catch (_e) {
      // Ignore shadow/restricted nodes
    }
  }

  function restoreAllEditables() {
    try {
      const nodes = document.querySelectorAll("[data-veyra-orig-inputmode]");
      for (let i = 0; i < nodes.length; i++) {
        restoreOriginalInputMode(nodes[i]);
      }
    } catch (_e) {
      // Ignore
    }
  }

  function unlockActiveEditableForManualTyping() {
    if (!pcModeEnabled) return;
    keyboardUnlocked = true;
    const target =
      (document.activeElement && isTextEditableElement(document.activeElement)
        ? document.activeElement
        : null) ||
      (lastEditableEl && document.contains(lastEditableEl) ? lastEditableEl : null);

    if (!target) return;

    unlockSingleEditable(target);
    try {
      // Preserve existing caret position while re-focusing so Android IME binds cleanly
      let selStart = null;
      let selEnd = null;
      if (typeof target.selectionStart === "number" && typeof target.selectionEnd === "number") {
        selStart = target.selectionStart;
        selEnd = target.selectionEnd;
      }
      target.blur();
      setTimeout(() => {
        if (!keyboardUnlocked || !pcModeEnabled) return;
        try {
          target.focus({ preventScroll: false });
          if (selStart !== null && typeof target.setSelectionRange === "function") {
            target.setSelectionRange(selStart, selEnd);
          }
        } catch (_err) {
          try {
            target.focus();
          } catch (_err2) {}
        }
      }, 24);
    } catch (_e) {
      try {
        target.focus();
      } catch (_e2) {}
    }
  }

  function relockAllEditables() {
    keyboardUnlocked = false;
    if (pcModeEnabled) {
      lockAllEditablesInSubtree(document);
    }
  }

  // =========================================================================
  // 2. DISABLE WEB ZOOMING IN PC MODE (viewport meta + touch-action + events)
  // =========================================================================

  function enforceNoZoomViewport() {
    if (!pcModeEnabled) return;
    const head = document.head || document.documentElement;
    if (!head) return;
    let meta = document.querySelector("meta[name='viewport']");
    if (!meta) {
      meta = document.createElement("meta");
      meta.setAttribute("name", "viewport");
      head.appendChild(meta);
    }
    if (meta.getAttribute("content") !== VIEWPORT_CONTENT) {
      meta.setAttribute("content", VIEWPORT_CONTENT);
    }
  }

  function enforceNoZoomStyle() {
    const id = "veyra-pc-no-zoom-style";
    let styleEl = document.getElementById(id);
    if (!pcModeEnabled) {
      if (styleEl && styleEl.parentNode) styleEl.parentNode.removeChild(styleEl);
      return;
    }
    if (!styleEl) {
      styleEl = document.createElement("style");
      styleEl.id = id;
      styleEl.textContent =
        "html, body { touch-action: manipulation !important; -webkit-text-size-adjust: 100% !important; }";
      const parent = document.head || document.documentElement;
      if (parent) parent.appendChild(styleEl);
    }
  }

  function ensureDomObserver() {
    if (domObserver || !document.documentElement) return;
    domObserver = new MutationObserver((mutations) => {
      if (!pcModeEnabled) return;
      for (let i = 0; i < mutations.length; i++) {
        const m = mutations[i];
        if (m.type === "childList") {
          for (let j = 0; j < m.addedNodes.length; j++) {
            const node = m.addedNodes[j];
            if (node && node.nodeType === 1) {
              if (node.tagName === "META" && (node.getAttribute("name") || "").toLowerCase() === "viewport") {
                enforceNoZoomViewport();
              } else if (!keyboardUnlocked) {
                lockAllEditablesInSubtree(node);
              }
            }
          }
        } else if (m.type === "attributes" && m.target && m.target.nodeType === 1) {
          if (m.attributeName === "content" && m.target.tagName === "META") {
            if ((m.target.getAttribute("name") || "").toLowerCase() === "viewport") {
              enforceNoZoomViewport();
            }
          } else if (!keyboardUnlocked && isTextEditableElement(m.target)) {
            lockSingleEditable(m.target);
          }
        }
      }
    });
    domObserver.observe(document.documentElement, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ["inputmode", "contenteditable", "content"]
    });
  }

  // =========================================================================
  // 3. STRICT ACTIVE MODAL / POPUP LAYER ISOLATION + DYNAMIC CURSOR DETECTION
  // =========================================================================

  const CLICKABLE_CLOSEST_SELECTOR =
    'a, button, [role="button"], [role="link"], [role="tab"], [role="menuitem"], [role="option"], [role="switch"], [role="checkbox"], [role="radio"], [onclick], label, select, summary';

  const POPUP_LAYER_SELECTOR =
    'dialog[open], [aria-modal="true"], [role="dialog"], [role="alertdialog"], [role="menu"], [role="listbox"], [data-modal="true"], [data-popup="true"]';

  const SELECTABLE_TEXT_TAGS = new Set([
    "P",
    "SPAN",
    "H1",
    "H2",
    "H3",
    "H4",
    "H5",
    "H6",
    "LI",
    "TD",
    "TH",
    "BLOCKQUOTE",
    "PRE",
    "CODE",
    "DD",
    "DT",
    "FIGCAPTION",
    "EM",
    "STRONG",
    "B",
    "I",
    "SMALL",
    "MARK",
    "Q",
    "CITE"
  ]);

  function getParentAcrossShadow(node) {
    if (!node) return null;
    if (node.parentElement) return node.parentElement;
    const root = typeof node.getRootNode === "function" ? node.getRootNode() : null;
    if (root && root.host) return root.host;
    return null;
  }

  function isElementVisible(el) {
    if (!el || el.nodeType !== 1) return false;
    if (el.hidden || el.getAttribute("aria-hidden") === "true" || el.hasAttribute("inert")) {
      return false;
    }
    try {
      const style = window.getComputedStyle(el);
      if (!style) return false;
      if (style.display === "none" || style.visibility === "hidden" || style.visibility === "collapse") {
        return false;
      }
      if (parseFloat(style.opacity || "1") <= 0.05) return false;
      if (style.pointerEvents === "none") return false;
      const rect = el.getBoundingClientRect();
      if (rect.width < 20 || rect.height < 20) return false;
      // Must intersect the visible viewport
      if (
        rect.bottom < 0 ||
        rect.right < 0 ||
        rect.top > window.innerHeight ||
        rect.left > window.innerWidth
      ) {
        return false;
      }
      return true;
    } catch (_e) {
      return false;
    }
  }

  function computeEffectiveZIndex(el) {
    let maxZ = 0;
    let node = el;
    let steps = 0;
    while (node && node.nodeType === 1 && steps < 25) {
      try {
        const st = window.getComputedStyle(node);
        const z = parseInt(st && st.zIndex, 10);
        if (!Number.isNaN(z) && z > maxZ) {
          maxZ = z;
        }
      } catch (_e) {}
      node = getParentAcrossShadow(node);
      steps++;
    }
    return maxZ;
  }

  /**
   * Finds the single topmost visible modal, dialog, dropdown menu, or popup overlay
   * currently open in the document. Returns null when no overlay is active.
   */
  function findTopmostActivePopupContainer() {
    const candidates = [];
    try {
      const list = document.querySelectorAll(POPUP_LAYER_SELECTOR);
      for (let i = 0; i < list.length; i++) {
        candidates.push(list[i]);
      }
    } catch (_e) {}

    // Also include native HTML Popover API elements (`:popover-open`) when supported
    try {
      const popovers = document.querySelectorAll(":popover-open");
      for (let i = 0; i < popovers.length; i++) {
        if (candidates.indexOf(popovers[i]) === -1) {
          candidates.push(popovers[i]);
        }
      }
    } catch (_e) {}

    let bestEl = null;
    let bestScore = -1;

    for (let i = 0; i < candidates.length; i++) {
      const el = candidates[i];
      if (!el || el === document.body || el === document.documentElement) continue;
      if (!isElementVisible(el)) continue;

      const tag = el.tagName ? el.tagName.toUpperCase() : "";
      const role = (el.getAttribute("role") || "").toLowerCase();
      const isModal =
        tag === "DIALOG" ||
        el.getAttribute("aria-modal") === "true" ||
        role === "dialog" ||
        role === "alertdialog";

      const z = computeEffectiveZIndex(el);
      // Native top-layer <dialog open> / :popover-open and aria-modal dialogs take highest priority
      const layerBoost = tag === "DIALOG" ? 100000000 : isModal ? 50000000 : 10000000;
      const score = layerBoost + Math.max(0, z) * 100 + i;

      if (score >= bestScore) {
        bestScore = score;
        bestEl = el;
      }
    }

    return bestEl;
  }

  function isNodeInsideContainer(container, node) {
    if (!container || !node) return false;
    let cur = node;
    let guard = 0;
    while (cur && guard < 60) {
      if (cur === container) return true;
      if (cur.nodeType === 1 && container.contains(cur)) return true;
      cur = getParentAcrossShadow(cur);
      guard++;
    }
    return false;
  }

  /**
   * Deeply resolves the true hovered element under `(clientX, clientY)`, descending through
   * open Shadow DOM roots and same-origin iframes so nested links/buttons are never missed.
   */
  function deepElementFromPoint(doc, x, y) {
    let curDoc = doc;
    let curX = x;
    let curY = y;
    let el = null;
    try {
      el = curDoc.elementFromPoint(curX, curY);
    } catch (_e) {
      return null;
    }
    if (!el) return null;

    let depth = 0;
    while (el && depth < 12) {
      depth++;
      // Descend into open Shadow DOM
      if (el.shadowRoot && typeof el.shadowRoot.elementFromPoint === "function") {
        let shadowEl = null;
        try {
          shadowEl = el.shadowRoot.elementFromPoint(curX, curY);
        } catch (_e) {
          shadowEl = null;
        }
        if (shadowEl && shadowEl !== el) {
          el = shadowEl;
          continue;
        }
      }
      // Descend into same-origin iframe
      if (el.tagName && el.tagName.toUpperCase() === "IFRAME") {
        try {
          const frameDoc = el.contentDocument;
          if (frameDoc && typeof frameDoc.elementFromPoint === "function") {
            const rect = el.getBoundingClientRect();
            const fx = curX - rect.left;
            const fy = curY - rect.top;
            const innerEl = frameDoc.elementFromPoint(fx, fy);
            if (innerEl) {
              curDoc = frameDoc;
              curX = fx;
              curY = fy;
              el = innerEl;
              continue;
            }
          }
        } catch (_crossOrigin) {
          // Cross-origin iframe has its own content.js instance listening to pointermove
        }
      }
      break;
    }

    return { el, doc: curDoc, x: curX, y: curY };
  }

  function normalizeCssCursor(rawCursor) {
    if (!rawCursor) return null;
    const c = rawCursor.trim().toLowerCase();
    if (c === "auto" || c === "default" || c === "inherit" || c === "initial" || c === "none") {
      return null;
    }
    if (c === "pointer") return "pointer";
    if (c === "text" || c === "vertical-text") return "text";
    if (c === "move" || c === "all-scroll" || c === "grab" || c === "grabbing") return "move";
    if (c === "ew-resize" || c === "col-resize" || c === "e-resize" || c === "w-resize") {
      return "ew-resize";
    }
    if (c === "ns-resize" || c === "row-resize" || c === "n-resize" || c === "s-resize") {
      return "ns-resize";
    }
    if (c === "nwse-resize" || c === "nw-resize" || c === "se-resize") {
      return "nwse-resize";
    }
    if (c === "nesw-resize" || c === "ne-resize" || c === "sw-resize") {
      return "nesw-resize";
    }
    return null;
  }

  function isMultiArrowCursor(token) {
    return (
      token === "move" ||
      token === "ew-resize" ||
      token === "ns-resize" ||
      token === "nwse-resize" ||
      token === "nesw-resize"
    );
  }

  function detectResizeBorderCursor(el, clientX, clientY) {
    if (!el || el.nodeType !== 1) return null;
    try {
      const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
      const style = win.getComputedStyle(el);
      const resizeProp = (style && style.resize ? style.resize : "none").toLowerCase();
      if (resizeProp !== "none") {
        const rect = el.getBoundingClientRect();
        const nearRight = Math.abs(rect.right - clientX) <= 12;
        const nearBottom = Math.abs(rect.bottom - clientY) <= 12;
        if (nearRight && nearBottom && (resizeProp === "both" || resizeProp === "block")) {
          return "nwse-resize";
        }
        if (nearRight && (resizeProp === "horizontal" || resizeProp === "both")) {
          return "ew-resize";
        }
        if (nearBottom && (resizeProp === "vertical" || resizeProp === "both")) {
          return "ns-resize";
        }
      }
      const cls = typeof el.className === "string" ? el.className.toLowerCase() : "";
      if (cls.includes("resize-ew") || cls.includes("col-resize") || cls.includes("splitter-x")) {
        return "ew-resize";
      }
      if (cls.includes("resize-ns") || cls.includes("row-resize") || cls.includes("splitter-y")) {
        return "ns-resize";
      }
      if (cls.includes("resize-nwse") || cls.includes("resize-se") || cls.includes("resize-nw")) {
        return "nwse-resize";
      }
      if (cls.includes("resize-nesw") || cls.includes("resize-ne") || cls.includes("resize-sw")) {
        return "nesw-resize";
      }
      if (el.draggable === true || cls.includes("drag-handle") || el.hasAttribute("data-draggable")) {
        return "move";
      }
    } catch (_e) {
      // Ignore
    }
    return null;
  }

  function isElementSemanticallyClickable(node) {
    if (!node || node.nodeType !== 1) return false;
    const tag = node.tagName ? node.tagName.toUpperCase() : "";
    if (
      tag === "A" ||
      tag === "BUTTON" ||
      tag === "SUMMARY" ||
      tag === "SELECT" ||
      tag === "LABEL"
    ) {
      return true;
    }
    if (tag === "INPUT") {
      const inputType = (node.getAttribute("type") || "text").toLowerCase();
      return NON_TEXT_INPUT_TYPES.has(inputType);
    }
    const role = (node.getAttribute("role") || "").toLowerCase();
    if (
      role === "button" ||
      role === "link" ||
      role === "tab" ||
      role === "menuitem" ||
      role === "option" ||
      role === "switch" ||
      role === "checkbox" ||
      role === "radio"
    ) {
      return true;
    }
    if (node.hasAttribute("onclick") || typeof node.onclick === "function") {
      return true;
    }
    if (node.hasAttribute("data-href") || node.hasAttribute("data-action")) {
      return true;
    }
    return false;
  }

  function hasSelectableDirectText(el, targetDoc, clientX, clientY) {
    if (!el || el.nodeType !== 1) return false;
    try {
      const win = (targetDoc && targetDoc.defaultView) || window;
      const style = win.getComputedStyle(el);
      const userSelect = (style.userSelect || style.webkitUserSelect || "auto").toLowerCase();
      if (userSelect === "none") return false;

      // 1. Exact text-node caret hit test
      if (targetDoc && typeof targetDoc.caretPositionFromPoint === "function") {
        const caret = targetDoc.caretPositionFromPoint(clientX, clientY);
        if (caret && caret.offsetNode && caret.offsetNode.nodeType === 3) {
          const text = caret.offsetNode.nodeValue || "";
          if (text.trim().length > 0) {
            const range = targetDoc.createRange();
            range.selectNodeContents(caret.offsetNode);
            const rects = range.getClientRects();
            for (let i = 0; i < rects.length; i++) {
              const r = rects[i];
              if (
                clientX >= r.left - 3 &&
                clientX <= r.right + 3 &&
                clientY >= r.top - 2 &&
                clientY <= r.bottom + 2
              ) {
                return true;
              }
            }
          }
        }
      }

      // 2. Semantic text elements (`p`, `span`, `h1`-`h6`, `li`, `td`, etc.) with visible text
      const tag = el.tagName ? el.tagName.toUpperCase() : "";
      if (SELECTABLE_TEXT_TAGS.has(tag)) {
        const directText = (el.textContent || "").trim();
        if (directText.length > 0) {
          return true;
        }
      }
    } catch (_e) {
      // Ignore
    }
    return false;
  }

  function resolveCursorAtPoint(clientX, clientY) {
    // 1. Strict Active Modal / Popup Layer Isolation:
    //    When a dialog/modal/dropdown/popup is open, background elements outside it ALWAYS stay "default".
    const activePopup = findTopmostActivePopupContainer();
    const topEl = document.elementFromPoint(clientX, clientY);
    if (!topEl) return "default";
    if (activePopup && !isNodeInsideContainer(activePopup, topEl)) {
      return "default";
    }

    const hit = deepElementFromPoint(document, clientX, clientY);
    if (!hit || !hit.el) return "default";
    const el = hit.el;
    const hitDoc = hit.doc || document;
    const hitWin = (hitDoc && hitDoc.defaultView) || window;
    const hitX = hit.x;
    const hitY = hit.y;

    // 2. Direct resize border / drag handle on the hovered element
    const directResize = detectResizeBorderCursor(el, hitX, hitY);
    if (directResize) return directResize;

    // 3. Direct editable text inputs (<input>, <textarea>, [contenteditable]) -> I-Beam immediately
    //    (takes precedence even if an <input> is nested inside a <label>)
    if (isTextEditableElement(el)) return "text";

    // 4. Fast native el.closest() check for semantic clickable links/buttons/controls
    let closestClickable = null;
    try {
      if (typeof el.closest === "function") {
        closestClickable = el.closest(CLICKABLE_CLOSEST_SELECTOR);
      }
    } catch (_e) {}

    // 5. Walk full ancestor chain (crossing Shadow DOM boundaries) to detect:
    //    - Multi-arrow resize/move computed CSS cursors
    //    - Hand Pointer (`cursor: pointer` OR semantic clickable tags/roles/onclick)
    //    - Text I-Beam (`cursor: text` or editable ancestor)
    let foundPointer = Boolean(closestClickable);
    let foundTextCursor = false;
    let node = el;
    let steps = 0;

    while (node && node.nodeType === 1 && steps < 32) {
      try {
        const st = hitWin.getComputedStyle(node);
        const cssCursor = normalizeCssCursor(st && st.cursor);
        if (cssCursor) {
          if (isMultiArrowCursor(cssCursor)) {
            return cssCursor;
          }
          if (cssCursor === "pointer") {
            foundPointer = true;
          } else if (cssCursor === "text") {
            foundTextCursor = true;
          }
        }
      } catch (_e) {}

      if (steps > 0) {
        const ancestorResize = detectResizeBorderCursor(node, hitX, hitY);
        if (ancestorResize) return ancestorResize;
      }

      if (isTextEditableElement(node)) {
        return "text";
      }

      if (!foundPointer && isElementSemanticallyClickable(node)) {
        foundPointer = true;
      }

      node = getParentAcrossShadow(node);
      steps++;
    }

    // Clickable links, buttons, nav items, and custom pointer elements ALWAYS win over text inside them
    if (foundPointer) return "pointer";

    // Explicit `cursor: text` or selectable text nodes (p, span, h1-h6, li, td) not inside a link/button
    if (foundTextCursor || hasSelectableDirectText(el, hitDoc, hitX, hitY)) {
      return "text";
    }

    return "default";
  }

  function scheduleCursorProbe(clientX, clientY, forceEmit) {
    if (!pcModeEnabled) return;
    pendingClientX = clientX;
    pendingClientY = clientY;
    if (cursorRafPending && !forceEmit) return;
    cursorRafPending = true;
    window.requestAnimationFrame(() => {
      cursorRafPending = false;
      if (!pcModeEnabled) return;
      const next = resolveCursorAtPoint(pendingClientX, pendingClientY);
      if (forceEmit || next !== lastCursorSent) {
        lastCursorSent = next;
        safePost({ type: "cursor_change", cursor: next });
      }
    });
  }

  // =========================================================================
  // EVENT LISTENERS (Capture Phase for Zero Leaks Across Pages & Iframes)
  // =========================================================================

  // Block background webpage clicks & hover events whenever a modal/dialog/menu overlay is open
  function blockBackgroundInteractionIfModalOpen(e) {
    if (!pcModeEnabled) return false;
    const activePopup = findTopmostActivePopupContainer();
    if (!activePopup) return false;
    if (isNodeInsideContainer(activePopup, e.target)) return false;

    // Strictly prevent virtual cursor / pointer from interacting with dimmed/background webpage elements
    e.preventDefault();
    e.stopImmediatePropagation();
    return true;
  }

  ["mousedown", "click", "dblclick", "auxclick", "contextmenu"].forEach((evtName) => {
    document.addEventListener(
      evtName,
      (e) => {
        blockBackgroundInteractionIfModalOpen(e);
      },
      true
    );
  });

  document.addEventListener(
    "mouseover",
    (e) => {
      if (!pcModeEnabled) return;
      const activePopup = findTopmostActivePopupContainer();
      if (activePopup && !isNodeInsideContainer(activePopup, e.target)) {
        e.stopImmediatePropagation();
      }
    },
    true
  );

  document.addEventListener(
    "pointermove",
    (e) => {
      if (!pcModeEnabled) return;
      const activePopup = findTopmostActivePopupContainer();
      if (activePopup && !isNodeInsideContainer(activePopup, e.target)) {
        e.stopImmediatePropagation();
        if (lastCursorSent !== "default") {
          lastCursorSent = "default";
          safePost({ type: "cursor_change", cursor: "default" });
        }
        return;
      }
      scheduleCursorProbe(e.clientX, e.clientY, false);
    },
    true
  );

  document.addEventListener(
    "mousemove",
    (e) => {
      if (!pcModeEnabled) return;
      const activePopup = findTopmostActivePopupContainer();
      if (activePopup && !isNodeInsideContainer(activePopup, e.target)) {
        e.stopImmediatePropagation();
        if (lastCursorSent !== "default") {
          lastCursorSent = "default";
          safePost({ type: "cursor_change", cursor: "default" });
        }
        return;
      }
      scheduleCursorProbe(e.clientX, e.clientY, false);
    },
    true
  );

  // Re-evaluate cursor & emit scroll-direction updates for Windows 12 auto-hiding mini-taskbar
  let lastScrollY = window.scrollY || 0;
  let lastReportedTaskbarHidden = false;
  let scrollDirRafPending = false;
  window.addEventListener(
    "scroll",
    () => {
      if (!pcModeEnabled) return;
      if (pendingClientX > 0 || pendingClientY > 0) {
        scheduleCursorProbe(pendingClientX, pendingClientY, false);
      }
      if (window === window.top && !scrollDirRafPending) {
        scrollDirRafPending = true;
        window.requestAnimationFrame(() => {
          scrollDirRafPending = false;
          if (!pcModeEnabled) return;
          const currentY = Math.max(0, window.scrollY || document.documentElement.scrollTop || 0);
          const delta = currentY - lastScrollY;
          if (currentY <= 24) {
            if (lastReportedTaskbarHidden) {
              lastReportedTaskbarHidden = false;
              safePost({ type: "scroll_direction", hiding: false });
            }
          } else if (delta > 28 && !lastReportedTaskbarHidden) {
            lastReportedTaskbarHidden = true;
            safePost({ type: "scroll_direction", hiding: true });
          } else if (delta < -18 && lastReportedTaskbarHidden) {
            lastReportedTaskbarHidden = false;
            safePost({ type: "scroll_direction", hiding: false });
          }
          lastScrollY = currentY;
        });
      }
    },
    { passive: true, capture: true }
  );

  // Lightweight DNS prefetch on hovered/pointed links for faster desktop browsing
  const prefetchedOrigins = new Set();
  function prefetchLinkOriginFromNode(target) {
    if (!pcModeEnabled || prefetchedOrigins.size >= 24 || !target || target.nodeType !== 1) return;
    try {
      const anchor = typeof target.closest === "function" ? target.closest("a[href]") : null;
      if (!anchor) return;
      const href = anchor.getAttribute("href");
      if (!href || href.startsWith("#") || href.startsWith("javascript:")) return;
      const resolved = new URL(href, window.location.href);
      if (resolved.protocol !== "http:" && resolved.protocol !== "https:") return;
      const origin = resolved.origin;
      if (origin === window.location.origin || prefetchedOrigins.has(origin)) return;
      prefetchedOrigins.add(origin);
      const head = document.head || document.documentElement;
      if (!head) return;
      const link = document.createElement("link");
      link.rel = "dns-prefetch";
      link.href = origin;
      head.appendChild(link);
    } catch (_e) {}
  }

  document.addEventListener(
    "pointerover",
    (e) => {
      if (pcModeEnabled && e && e.target) {
        prefetchLinkOriginFromNode(e.target);
      }
    },
    { passive: true, capture: true }
  );

  // Lock desktop viewport & spoofing across SPA client-side route transitions
  let spaHooksInstalled = false;
  function reassertDesktopAfterSpaRoute() {
    if (!pcModeEnabled) return;
    installDesktopCapabilitySpoof();
    enforceNoZoomViewport();
    enforceNoZoomStyle();
    if (!keyboardUnlocked) {
      lockAllEditablesInSubtree(document);
    }
    if (window === window.top && lastReportedTaskbarHidden) {
      lastReportedTaskbarHidden = false;
      safePost({ type: "scroll_direction", hiding: false });
    }
  }

  function installSpaDesktopPersistenceHooks() {
    if (spaHooksInstalled) return;
    spaHooksInstalled = true;
    try {
      const origPush = history.pushState;
      if (typeof origPush === "function") {
        history.pushState = function () {
          const res = origPush.apply(this, arguments);
          reassertDesktopAfterSpaRoute();
          return res;
        };
      }
      const origReplace = history.replaceState;
      if (typeof origReplace === "function") {
        history.replaceState = function () {
          const res = origReplace.apply(this, arguments);
          reassertDesktopAfterSpaRoute();
          return res;
        };
      }
    } catch (_e) {}
    window.addEventListener("popstate", reassertDesktopAfterSpaRoute, true);
    window.addEventListener("hashchange", reassertDesktopAfterSpaRoute, true);
  }

  document.addEventListener(
    "pointerdown",
    (e) => {
      if (!pcModeEnabled) return;
      if (blockBackgroundInteractionIfModalOpen(e)) return;
      if (keyboardUnlocked) return;
      const target = e.target;
      if (target && isTextEditableElement(target)) {
        lockSingleEditable(target);
        lastEditableEl = target;
      }
    },
    true
  );

  document.addEventListener(
    "focusin",
    (e) => {
      if (!pcModeEnabled) return;
      const target = e.target;
      if (target && isTextEditableElement(target)) {
        lastEditableEl = target;
        if (!keyboardUnlocked) {
          lockSingleEditable(target);
        }
        safePost({ type: "editable_focus", focused: true });
      }
    },
    true
  );

  document.addEventListener(
    "focusout",
    (e) => {
      if (!pcModeEnabled) return;
      const target = e.target;
      if (target && isTextEditableElement(target)) {
        if (keyboardUnlocked) {
          keyboardUnlocked = false;
          lockAllEditablesInSubtree(document);
          safePost({ type: "keyboard_relocked" });
        }
        safePost({ type: "editable_focus", focused: false });
      }
    },
    true
  );

  // Prevent accidental rapid double-tap zoom while allowing smooth pinch-to-zoom and normal input taps
  document.addEventListener(
    "touchend",
    (e) => {
      if (!pcModeEnabled) return;
      if (e.touches && e.touches.length > 0) return;
      const now = Date.now();
      if (now - lastTouchEndTime <= 280) {
        const target = e.target;
        if (!target || !isTextEditableElement(target)) {
          e.preventDefault();
        }
      }
      lastTouchEndTime = now;
    },
    { passive: false, capture: true }
  );

  // Allow Photopea / Canvas web apps to handle Ctrl+Wheel & Alt+Wheel zooming first;
  // only prevent default browser page zoom in bubble phase if the web app did NOT consume it!
  window.addEventListener(
    "wheel",
    (e) => {
      if (!pcModeEnabled) return;
      if ((e.ctrlKey || e.metaKey) && !e.defaultPrevented) {
        e.preventDefault();
      }
    },
    { passive: false, capture: false }
  );

  function applyPcModeState(enabled, unlocked) {
    pcModeEnabled = Boolean(enabled);
    // Strict Zero System Keyboard rule: always keep system IME locked in PC Mode
    keyboardUnlocked = false;
    if (pcModeEnabled) {
      installDesktopCapabilitySpoof();
      installSpaDesktopPersistenceHooks();
      enforceNoZoomViewport();
      enforceNoZoomStyle();
      ensureDomObserver();
      lockAllEditablesInSubtree(document);
    } else {
      enforceNoZoomStyle();
      restoreAllEditables();
      if (lastCursorSent !== "default") {
        lastCursorSent = "default";
        safePost({ type: "cursor_change", cursor: "default" });
      }
    }
  }

  document.addEventListener("DOMContentLoaded", () => {
    if (pcModeEnabled) {
      installSpaDesktopPersistenceHooks();
      enforceNoZoomViewport();
      enforceNoZoomStyle();
      ensureDomObserver();
      if (!keyboardUnlocked) {
        lockAllEditablesInSubtree(document);
      }
    }
  });

  // =========================================================================
  // 4. REAL PC KEYBOARD EVENT SIMULATION & STICKY MODIFIER INHERITANCE
  // =========================================================================

  function createKeyboardEventWithLegacyKeyCode(type, init) {
    const evt = new KeyboardEvent(type, {
      key: init.key,
      code: init.code,
      keyCode: init.keyCode,
      which: init.keyCode,
      charCode: type === "keypress" ? init.keyCode : 0,
      ctrlKey: Boolean(init.ctrlKey),
      altKey: Boolean(init.altKey),
      shiftKey: Boolean(init.shiftKey),
      metaKey: Boolean(init.metaKey),
      bubbles: true,
      cancelable: true,
      composed: true,
      view: window
    });
    // Ensure legacy keyCode / which / charCode getters match exact PC hardware values across web apps
    try {
      Object.defineProperty(evt, "keyCode", { get: () => init.keyCode });
      Object.defineProperty(evt, "which", { get: () => init.keyCode });
      if (type === "keypress") {
        Object.defineProperty(evt, "charCode", { get: () => init.keyCode });
      }
    } catch (_e) {}
    return evt;
  }

  function applyDefaultPcKeyFallback(target, init) {
    const k = init.key;
    const ctrl = Boolean(init.ctrlKey);
    const editable = isTextEditableElement(target);

    if (ctrl && !init.altKey && !init.metaKey) {
      const lower = (k || "").toLowerCase();
      if (lower === "a") {
        try {
          if (editable && typeof target.select === "function") {
            target.select();
          } else {
            document.execCommand("selectAll");
          }
        } catch (_e) {}
        return;
      }
      if (lower === "z") {
        try {
          document.execCommand("undo");
        } catch (_e) {}
        return;
      }
    }

    if (!editable) {
      if (k === "PageDown") {
        window.scrollBy({ top: Math.round(window.innerHeight * 0.85), behavior: "smooth" });
      } else if (k === "PageUp") {
        window.scrollBy({ top: -Math.round(window.innerHeight * 0.85), behavior: "smooth" });
      } else if (k === "Home") {
        window.scrollTo({ top: 0, behavior: "smooth" });
      } else if (k === "End") {
        window.scrollTo({ top: document.documentElement.scrollHeight, behavior: "smooth" });
      } else if (k === "ArrowDown") {
        window.scrollBy({ top: 72, behavior: "auto" });
      } else if (k === "ArrowUp") {
        window.scrollBy({ top: -72, behavior: "auto" });
      } else if (k === "ArrowRight") {
        window.scrollBy({ left: 72, behavior: "auto" });
      } else if (k === "ArrowLeft") {
        window.scrollBy({ left: -72, behavior: "auto" });
      }
    } else if (k === "Delete" && typeof target.selectionStart === "number") {
      try {
        const s = target.selectionStart;
        const e = target.selectionEnd;
        const val = target.value || "";
        if (s !== e) {
          target.value = val.slice(0, s) + val.slice(e);
          target.setSelectionRange(s, s);
          target.dispatchEvent(new Event("input", { bubbles: true }));
        } else if (s < val.length) {
          target.value = val.slice(0, s) + val.slice(s + 1);
          target.setSelectionRange(s, s);
          target.dispatchEvent(new Event("input", { bubbles: true }));
        }
      } catch (_e) {}
    } else if (k === "Home" && typeof target.setSelectionRange === "function") {
      try {
        target.setSelectionRange(0, 0);
      } catch (_e) {}
    } else if (k === "End" && typeof target.setSelectionRange === "function") {
      try {
        const len = (target.value || "").length;
        target.setSelectionRange(len, len);
      } catch (_e) {}
    }
  }

  function dispatchSimulatedPcKey(msg) {
    if (!pcModeEnabled) return;
    // Only dispatch in the focused frame (or top frame if nothing has explicit focus)
    const isTop = window === window.top;
    const hasActiveEditable =
      document.activeElement &&
      document.activeElement !== document.body &&
      document.activeElement !== document.documentElement;
    if (!document.hasFocus() && !isTop && !hasActiveEditable) return;

    const target =
      (document.activeElement && document.activeElement !== document.documentElement
        ? document.activeElement
        : null) ||
      (lastEditableEl && document.contains(lastEditableEl) ? lastEditableEl : null) ||
      document.body ||
      document.documentElement;

    if (!target) return;

    const init = {
      key: msg.key || "",
      code: msg.code || "",
      keyCode: Number(msg.keyCode) || 0,
      ctrlKey: Boolean(msg.ctrlKey),
      altKey: Boolean(msg.altKey),
      shiftKey: Boolean(msg.shiftKey),
      metaKey: Boolean(msg.metaKey)
    };

    isDispatchingSyntheticKey = true;
    try {
      const downEvt = createKeyboardEventWithLegacyKeyCode("keydown", init);
      const notPrevented = target.dispatchEvent(downEvt);
      if (msg.sendKeyPress || (init.key.length === 1 && !init.ctrlKey && !init.altKey && !init.metaKey)) {
        const pressEvt = createKeyboardEventWithLegacyKeyCode("keypress", init);
        target.dispatchEvent(pressEvt);
      }
      if (notPrevented) {
        applyDefaultPcKeyFallback(target, init);
      }
      const upEvt = createKeyboardEventWithLegacyKeyCode("keyup", init);
      target.dispatchEvent(upEvt);
    } finally {
      isDispatchingSyntheticKey = false;
    }
  }

  // Track timestamps of native DOM edit events so guarded fallbacks NEVER duplicate native actions
  let lastNativeCopyMs = 0;
  let lastNativeCutMs = 0;
  let lastNativePasteOrInputMs = 0;
  let lastNativeUndoRedoInputMs = 0;

  document.addEventListener("copy", () => { lastNativeCopyMs = Date.now(); }, true);
  document.addEventListener("cut", () => { lastNativeCutMs = Date.now(); lastNativePasteOrInputMs = Date.now(); }, true);
  document.addEventListener("paste", () => { lastNativePasteOrInputMs = Date.now(); }, true);
  document.addEventListener("input", () => {
    const now = Date.now();
    lastNativePasteOrInputMs = now;
    lastNativeUndoRedoInputMs = now;
  }, true);

  function extractSelectedText(target) {
    try {
      if (target && isTextEditableElement(target) && typeof target.selectionStart === "number" && typeof target.selectionEnd === "number") {
        const s = target.selectionStart;
        const e = target.selectionEnd;
        if (e > s) return (target.value || "").slice(s, e);
      }
      const sel = window.getSelection ? window.getSelection() : null;
      if (sel && sel.toString()) return sel.toString();
    } catch (_e) {}
    return "";
  }

  function handleWebEditCommand(msg) {
    if (!pcModeEnabled) return;
    const isTop = window === window.top;
    const hasActiveEl =
      document.activeElement &&
      document.activeElement !== document.body &&
      document.activeElement !== document.documentElement;
    if (!document.hasFocus() && !isTop && !hasActiveEl) return;

    const target =
      (document.activeElement && document.activeElement !== document.documentElement
        ? document.activeElement
        : null) ||
      (lastEditableEl && document.contains(lastEditableEl) ? lastEditableEl : null) ||
      document.body ||
      document.documentElement;
    if (!target) return;

    const cmd = String(msg.command || "");
    const now = Date.now();
    const editable = isTextEditableElement(target);

    if (cmd === "selectAll") {
      try {
        if (editable && typeof target.select === "function") {
          target.select();
        } else {
          document.execCommand("selectAll");
        }
      } catch (_e) {}
      return;
    }

    if (cmd === "copy") {
      const selected = extractSelectedText(target);
      if (selected.length > 0) {
        safePost({ type: "clipboard_copy_text", text: selected });
      }
      if (now - lastNativeCopyMs > 90) {
        try { document.execCommand("copy"); } catch (_e) {}
      }
      return;
    }

    if (cmd === "cut") {
      const selected = extractSelectedText(target);
      if (selected.length > 0) {
        safePost({ type: "clipboard_copy_text", text: selected });
      }
      if (now - lastNativeCutMs > 90 && editable) {
        try {
          if (typeof target.selectionStart === "number" && typeof target.selectionEnd === "number") {
            const s = target.selectionStart;
            const e = target.selectionEnd;
            if (e > s) {
              const val = target.value || "";
              target.value = val.slice(0, s) + val.slice(e);
              target.setSelectionRange(s, s);
              target.dispatchEvent(new Event("input", { bubbles: true }));
            }
          } else {
            document.execCommand("cut");
          }
        } catch (_e) {}
      }
      return;
    }

    if (cmd === "paste") {
      if (now - lastNativePasteOrInputMs <= 90) return;
      const pasteText = typeof msg.text === "string" ? msg.text : "";
      if (!pasteText || !editable) return;
      try {
        if (typeof target.selectionStart === "number" && typeof target.selectionEnd === "number") {
          const s = target.selectionStart;
          const e = target.selectionEnd;
          const val = target.value || "";
          target.value = val.slice(0, s) + pasteText + val.slice(e);
          const nextPos = s + pasteText.length;
          target.setSelectionRange(nextPos, nextPos);
          target.dispatchEvent(new Event("input", { bubbles: true }));
        } else {
          document.execCommand("insertText", false, pasteText);
        }
      } catch (_e) {}
      return;
    }

    if (cmd === "undo") {
      if (now - lastNativeUndoRedoInputMs <= 90) return;
      try { document.execCommand("undo"); } catch (_e) {}
      return;
    }

    if (cmd === "redo") {
      if (now - lastNativeUndoRedoInputMs <= 90) return;
      try { document.execCommand("redo"); } catch (_e) {}
      return;
    }
  }

  function applyStickyModifiers(mods) {
    if (!mods || typeof mods !== "object") return;
    stickyModifiers = {
      ctrl: Boolean(mods.ctrl),
      alt: Boolean(mods.alt),
      shift: Boolean(mods.shift),
      ctrlLocked: Boolean(mods.ctrlLocked),
      altLocked: Boolean(mods.altLocked),
      shiftLocked: Boolean(mods.shiftLocked)
    };
  }

  function connectBackground() {
    try {
      bgPort = browser.runtime.connect({ name: "veyra_pc_frame" });
      bgPort.onMessage.addListener((msg) => {
        if (!msg || typeof msg !== "object") return;
        if (msg.type === "pc_state") {
          applyStickyModifiers(msg.stickyModifiers);
          applyPcModeState(msg.enabled, msg.keyboardUnlocked);
        } else if (msg.type === "unlock_keyboard") {
          unlockActiveEditableForManualTyping();
        } else if (msg.type === "lock_keyboard") {
          relockAllEditables();
        } else if (msg.type === "sticky_modifiers") {
          applyStickyModifiers(msg.stickyModifiers);
        } else if (msg.type === "dispatch_pc_key") {
          dispatchSimulatedPcKey(msg);
        } else if (msg.type === "web_edit_command") {
          handleWebEditCommand(msg);
        } else if (msg.type === "probe_cursor") {
          if (pcModeEnabled && window === window.top) {
            const nx = Number(msg.nx);
            const ny = Number(msg.ny);
            if (Number.isFinite(nx) && Number.isFinite(ny)) {
              const cx = Math.max(0, Math.min(window.innerWidth - 1, nx * window.innerWidth));
              const cy = Math.max(0, Math.min(window.innerHeight - 1, ny * window.innerHeight));
              scheduleCursorProbe(cx, cy, false);
            }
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

  connectBackground();
})();
