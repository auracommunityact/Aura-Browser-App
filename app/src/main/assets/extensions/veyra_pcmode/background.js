"use strict";

/**
 * VEYRA PC Mode Background Bridge.
 * Relays PC Mode state, manual keyboard unlock/lock commands, and real-time DOM cursor
 * state changes between Kotlin (GeckoPcModeBridge) and every loaded page + iframe.
 */
(function () {
  const NATIVE_APP_NAME = "veyraPcMode";

  const state = {
    pcModeEnabled: false,
    keyboardUnlocked: false,
    stickyModifiers: {
      ctrl: false,
      alt: false,
      shift: false,
      ctrlLocked: false,
      altLocked: false,
      shiftLocked: false
    }
  };

  let nativePort = null;
  const framePorts = new Set();
  let lastReportedCursor = "default";

  function broadcastToFrames(payload) {
    framePorts.forEach((port) => {
      try {
        port.postMessage(payload);
      } catch (_e) {
        framePorts.delete(port);
      }
    });
  }

  function postToNative(payload) {
    if (!nativePort) return;
    try {
      nativePort.postMessage(payload);
    } catch (_e) {
      // Ignore transient disconnect
    }
  }

  function handleNativeMessage(msg) {
    if (!msg || typeof msg !== "object") return;
    if (msg.type === "pc_state") {
      state.pcModeEnabled = Boolean(msg.enabled);
      state.keyboardUnlocked = Boolean(msg.keyboardUnlocked);
      broadcastToFrames({
        type: "pc_state",
        enabled: state.pcModeEnabled,
        keyboardUnlocked: state.keyboardUnlocked,
        stickyModifiers: state.stickyModifiers
      });
    } else if (msg.type === "unlock_keyboard") {
      state.keyboardUnlocked = true;
      broadcastToFrames({ type: "unlock_keyboard" });
    } else if (msg.type === "lock_keyboard") {
      state.keyboardUnlocked = false;
      broadcastToFrames({ type: "lock_keyboard" });
    } else if (msg.type === "sticky_modifiers") {
      state.stickyModifiers = {
        ctrl: Boolean(msg.ctrl),
        alt: Boolean(msg.alt),
        shift: Boolean(msg.shift),
        ctrlLocked: Boolean(msg.ctrlLocked),
        altLocked: Boolean(msg.altLocked),
        shiftLocked: Boolean(msg.shiftLocked)
      };
      broadcastToFrames({
        type: "sticky_modifiers",
        stickyModifiers: state.stickyModifiers
      });
    } else if (msg.type === "dispatch_pc_key") {
      broadcastToFrames({
        type: "dispatch_pc_key",
        key: msg.key || "",
        code: msg.code || "",
        keyCode: Number(msg.keyCode) || 0,
        ctrlKey: Boolean(msg.ctrlKey),
        altKey: Boolean(msg.altKey),
        shiftKey: Boolean(msg.shiftKey),
        metaKey: Boolean(msg.metaKey),
        sendKeyPress: Boolean(msg.sendKeyPress)
      });
    } else if (msg.type === "probe_cursor") {
      broadcastToFrames({
        type: "probe_cursor",
        nx: Number(msg.nx),
        ny: Number(msg.ny)
      });
    } else if (msg.type === "web_edit_command") {
      broadcastToFrames({
        type: "web_edit_command",
        command: String(msg.command || ""),
        text: typeof msg.text === "string" ? msg.text : ""
      });
    }
  }

  function connectNativeBridge() {
    try {
      nativePort = browser.runtime.connectNative(NATIVE_APP_NAME);
      nativePort.onMessage.addListener(handleNativeMessage);
      nativePort.onDisconnect.addListener(() => {
        nativePort = null;
        setTimeout(connectNativeBridge, 1200);
      });
      nativePort.postMessage({ type: "ready" });
    } catch (_e) {
      nativePort = null;
    }
  }

  browser.runtime.onConnect.addListener((port) => {
    if (!port || port.name !== "veyra_pc_frame") return;
    framePorts.add(port);

    try {
      port.postMessage({
        type: "pc_state",
        enabled: state.pcModeEnabled,
        keyboardUnlocked: state.keyboardUnlocked,
        stickyModifiers: state.stickyModifiers
      });
    } catch (_e) {
      framePorts.delete(port);
      return;
    }

    port.onMessage.addListener((msg) => {
      if (!msg || typeof msg !== "object") return;
      if (msg.type === "cursor_change") {
        const nextCursor = typeof msg.cursor === "string" ? msg.cursor : "default";
        if (nextCursor !== lastReportedCursor) {
          lastReportedCursor = nextCursor;
          postToNative({ type: "cursor_change", cursor: nextCursor });
        }
      } else if (msg.type === "editable_focus") {
        postToNative({
          type: "editable_focus",
          focused: Boolean(msg.focused)
        });
      } else if (msg.type === "keyboard_relocked") {
        state.keyboardUnlocked = false;
        postToNative({ type: "keyboard_relocked" });
      } else if (msg.type === "sticky_consumed") {
        if (!state.stickyModifiers.ctrlLocked) state.stickyModifiers.ctrl = false;
        if (!state.stickyModifiers.altLocked) state.stickyModifiers.alt = false;
        if (!state.stickyModifiers.shiftLocked) state.stickyModifiers.shift = false;
        postToNative({ type: "sticky_consumed" });
      } else if (msg.type === "clipboard_copy_text") {
        if (typeof msg.text === "string" && msg.text.length > 0) {
          postToNative({
            type: "clipboard_copy_text",
            text: msg.text
          });
        }
      }
    });

    port.onDisconnect.addListener(() => {
      framePorts.delete(port);
    });
  });

  connectNativeBridge();
})();
