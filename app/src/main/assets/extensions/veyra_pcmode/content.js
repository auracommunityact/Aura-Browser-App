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
    "width=device-width, initial-scale=1.0, minimum-scale=1.0, maximum-scale=1.0, user-scalable=no";

  let pcModeEnabled = false;
  let keyboardUnlocked = false;
  let bgPort = null;
  let domObserver = null;
  let lastEditableEl = null;
  let lastCursorSent = "default";
  let cursorRafPending = false;
  let pendingClientX = 0;
  let pendingClientY = 0;
  let lastTouchEndTime = 0;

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
        "html, body { touch-action: pan-x pan-y !important; -webkit-text-size-adjust: 100% !important; }";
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
  // 3. DYNAMIC PC MULTI-STATE VIRTUAL CURSOR (document.elementFromPoint)
  // =========================================================================

  function normalizeCssCursor(rawCursor) {
    if (!rawCursor) return null;
    const c = rawCursor.trim().toLowerCase();
    if (c === "auto" || c === "default" || c === "inherit" || c === "initial") return null;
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

  function detectResizeBorderCursor(el, clientX, clientY) {
    if (!el || el.nodeType !== 1) return null;
    try {
      const style = window.getComputedStyle(el);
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

  function isDirectlyOverText(el, clientX, clientY) {
    if (!el || el.nodeType !== 1) return false;
    try {
      const style = window.getComputedStyle(el);
      const userSelect = (style.userSelect || style.webkitUserSelect || "auto").toLowerCase();
      if (userSelect === "none") return false;

      // Exact hit-test against text nodes using caretPositionFromPoint / caretRangeFromPoint
      if (typeof document.caretPositionFromPoint === "function") {
        const caret = document.caretPositionFromPoint(clientX, clientY);
        if (caret && caret.offsetNode && caret.offsetNode.nodeType === 3) {
          const text = caret.offsetNode.nodeValue || "";
          if (text.trim().length > 0) {
            const range = document.createRange();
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
    } catch (_e) {
      // Ignore
    }
    return false;
  }

  function resolveCursorAtPoint(clientX, clientY) {
    const el = document.elementFromPoint(clientX, clientY);
    if (!el) return "default";

    // 1. Check explicit CSS cursor & resize/draggable handles on hovered element
    try {
      const directStyle = window.getComputedStyle(el);
      const explicit = normalizeCssCursor(directStyle && directStyle.cursor);
      if (explicit) return explicit;
    } catch (_e) {}

    const borderResize = detectResizeBorderCursor(el, clientX, clientY);
    if (borderResize) return borderResize;

    // 2. Editable inputs -> I-beam
    if (isTextEditableElement(el)) return "text";

    // 3. Climb up to 5 ancestors for interactive links, buttons, roles, or explicit CSS cursors
    let node = el;
    for (let depth = 0; depth < 6 && node && node.nodeType === 1; depth++) {
      const tag = node.tagName ? node.tagName.toUpperCase() : "";
      if (tag === "A" && node.hasAttribute("href")) return "pointer";
      if (tag === "BUTTON" || tag === "SUMMARY" || tag === "SELECT" || tag === "LABEL") {
        return "pointer";
      }
      if (tag === "INPUT") {
        const inputType = (node.getAttribute("type") || "text").toLowerCase();
        return NON_TEXT_INPUT_TYPES.has(inputType) ? "pointer" : "text";
      }
      if (tag === "TEXTAREA" || node.isContentEditable) return "text";

      const role = (node.getAttribute("role") || "").toLowerCase();
      if (
        role === "button" ||
        role === "link" ||
        role === "tab" ||
        role === "menuitem" ||
        role === "switch" ||
        role === "checkbox" ||
        role === "radio"
      ) {
        return "pointer";
      }
      if (role === "textbox" || role === "searchbox") return "text";

      if (node.hasAttribute("onclick") || typeof node.onclick === "function") {
        return "pointer";
      }

      if (depth > 0) {
        try {
          const st = window.getComputedStyle(node);
          const inherited = normalizeCssCursor(st && st.cursor);
          if (inherited) return inherited;
        } catch (_e) {}
      }
      node = node.parentElement;
    }

    // 4. Selectable text directly underneath coordinates -> I-beam
    if (isDirectlyOverText(el, clientX, clientY)) {
      return "text";
    }

    return "default";
  }

  function scheduleCursorProbe(clientX, clientY) {
    if (!pcModeEnabled) return;
    pendingClientX = clientX;
    pendingClientY = clientY;
    if (cursorRafPending) return;
    cursorRafPending = true;
    window.requestAnimationFrame(() => {
      cursorRafPending = false;
      if (!pcModeEnabled) return;
      const next = resolveCursorAtPoint(pendingClientX, pendingClientY);
      if (next !== lastCursorSent) {
        lastCursorSent = next;
        safePost({ type: "cursor_change", cursor: next });
      }
    });
  }

  // =========================================================================
  // EVENT LISTENERS (Capture Phase for Zero Leaks Across Pages & Iframes)
  // =========================================================================

  document.addEventListener(
    "pointermove",
    (e) => {
      if (!pcModeEnabled) return;
      scheduleCursorProbe(e.clientX, e.clientY);
    },
    true
  );

  document.addEventListener(
    "mousemove",
    (e) => {
      if (!pcModeEnabled) return;
      scheduleCursorProbe(e.clientX, e.clientY);
    },
    true
  );

  document.addEventListener(
    "pointerdown",
    (e) => {
      if (!pcModeEnabled || keyboardUnlocked) return;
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

  // Block multi-touch pinch zoom
  document.addEventListener(
    "touchstart",
    (e) => {
      if (!pcModeEnabled) return;
      if (e.touches && e.touches.length > 1) {
        e.preventDefault();
      }
    },
    { passive: false, capture: true }
  );

  document.addEventListener(
    "touchmove",
    (e) => {
      if (!pcModeEnabled) return;
      if (e.touches && e.touches.length > 1) {
        e.preventDefault();
      }
    },
    { passive: false, capture: true }
  );

  // Block rapid double-tap zoom while preserving normal button/input taps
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

  // Block gesturestart/gesturechange/gestureend pinch zoom
  ["gesturestart", "gesturechange", "gestureend"].forEach((evtName) => {
    document.addEventListener(
      evtName,
      (e) => {
        if (!pcModeEnabled) return;
        e.preventDefault();
      },
      { passive: false, capture: true }
    );
  });

  // Block Ctrl+Scroll / Meta+Scroll zoom
  window.addEventListener(
    "wheel",
    (e) => {
      if (!pcModeEnabled) return;
      if (e.ctrlKey || e.metaKey) {
        e.preventDefault();
      }
    },
    { passive: false, capture: true }
  );

  function applyPcModeState(enabled, unlocked) {
    pcModeEnabled = Boolean(enabled);
    keyboardUnlocked = Boolean(unlocked);
    if (pcModeEnabled) {
      enforceNoZoomViewport();
      enforceNoZoomStyle();
      ensureDomObserver();
      if (!keyboardUnlocked) {
        lockAllEditablesInSubtree(document);
      }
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
      enforceNoZoomViewport();
      enforceNoZoomStyle();
      ensureDomObserver();
      if (!keyboardUnlocked) {
        lockAllEditablesInSubtree(document);
      }
    }
  });

  function connectBackground() {
    try {
      bgPort = browser.runtime.connect({ name: "veyra_pc_frame" });
      bgPort.onMessage.addListener((msg) => {
        if (!msg || typeof msg !== "object") return;
        if (msg.type === "pc_state") {
          applyPcModeState(msg.enabled, msg.keyboardUnlocked);
        } else if (msg.type === "unlock_keyboard") {
          unlockActiveEditableForManualTyping();
        } else if (msg.type === "lock_keyboard") {
          relockAllEditables();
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
