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
    keyboardUnlocked: false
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
        keyboardUnlocked: state.keyboardUnlocked
      });
    } else if (msg.type === "unlock_keyboard") {
      state.keyboardUnlocked = true;
      broadcastToFrames({ type: "unlock_keyboard" });
    } else if (msg.type === "lock_keyboard") {
      state.keyboardUnlocked = false;
      broadcastToFrames({ type: "lock_keyboard" });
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
        keyboardUnlocked: state.keyboardUnlocked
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
      }
    });

    port.onDisconnect.addListener(() => {
      framePorts.delete(port);
    });
  });

  connectNativeBridge();
})();
