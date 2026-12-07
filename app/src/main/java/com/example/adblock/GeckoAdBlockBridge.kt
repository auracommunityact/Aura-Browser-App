package com.example.adblock

import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.WebExtension
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Bridges VEYRA Private DNS & Built-in Ad Blocker directly into Mozilla [GeckoRuntime]:
 *
 * 1. Configures GeckoView's process-local Trusted Recursive Resolver (DNS-over-HTTPS / TRR)
 *    using [GeckoRuntimeSettings.setTrustedRecursiveResolverMode],
 *    [GeckoRuntimeSettings.setTrustedRecursiveResolverUri], and
 *    [GeckoRuntimeSettings.setTrustedRecursiveResolverExcludedDomains] — never touching
 *    Android's system-wide Private DNS settings.
 * 2. Installs and connects to VEYRA's built-in WebExtension (`veyra-adblock@veyra.aurastudio`)
 *    for synchronous pre-load request blocking (`webRequest.onBeforeRequest`) across subresources,
 *    third-party trackers, scripts, iframes, and redirects.
 * 3. Streams genuine blocked request events from the WebExtension back to [onRealRequestBlocked].
 */
object GeckoAdBlockBridge {

    private const val TAG = "GeckoAdBlockBridge"
    private const val EXTENSION_LOCATION = "resource://android/assets/extensions/veyra_adblock/"
    private const val EXTENSION_ID = "veyra-adblock@veyra.aurastudio"
    private const val NATIVE_APP_NAME = "veyraAdblock"

    private val extensionInstalled = AtomicBoolean(false)
    private val extensionInstalling = AtomicBoolean(false)
    private val activePortRef = AtomicReference<WebExtension.Port?>(null)
    private val latestConfigRef = AtomicReference(PrivateDnsConfig())
    private val latestAllowlistRef = AtomicReference<List<WhitelistEntry>>(emptyList())
    private val blocklistEngineRef = AtomicReference<DomainBlocklistEngine?>(null)
    private val onBlockedCallbackRef = AtomicReference<((String, BlockCategory) -> Unit)?>(null)

    fun attachEngine(
        engine: DomainBlocklistEngine,
        onRealRequestBlocked: (domain: String, category: BlockCategory) -> Unit
    ) {
        blocklistEngineRef.set(engine)
        onBlockedCallbackRef.set(onRealRequestBlocked)
    }

    /**
     * Applies VEYRA Private DNS (DoH) settings directly onto a [GeckoRuntimeSettings.Builder]
     * during initial runtime creation.
     */
    fun applyToBuilder(
        builder: GeckoRuntimeSettings.Builder,
        config: PrivateDnsConfig
    ) {
        val dohUrl = config.resolveActiveDohUrl()
        if (!config.isProtectionActive || dohUrl.isNullOrBlank()) {
            builder.trustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_DISABLED)
        } else {
            val mode = if (config.strictDohOnly) {
                GeckoRuntimeSettings.TRR_MODE_ONLY
            } else {
                GeckoRuntimeSettings.TRR_MODE_FIRST
            }
            builder.trustedRecursiveResolverMode(mode)
            builder.trustedRecursiveResolverUri(dohUrl)
        }
    }

    /**
     * Applies VEYRA Private DNS (DoH) + allowlist exclusions + WebExtension rules onto a live [GeckoRuntime].
     * Always executes safely on the Android main thread.
     */
    fun syncWithRuntime(
        runtime: GeckoRuntime?,
        config: PrivateDnsConfig,
        allowlist: List<WhitelistEntry>,
        forceFullRuleSync: Boolean = false
    ) {
        latestConfigRef.set(config)
        latestAllowlistRef.set(allowlist)

        if (runtime == null) return

        runOnMainThread {
            applyDohSettingsToLiveRuntime(runtime, config, allowlist)
            ensureBuiltInExtensionInstalled(runtime)
            pushStateToExtensionPort(includeRules = forceFullRuleSync)
        }
    }

    /**
     * Ensures the built-in request-blocking WebExtension is installed on [runtime].
     */
    fun ensureBuiltInExtensionInstalled(runtime: GeckoRuntime) {
        if (extensionInstalled.get() || !extensionInstalling.compareAndSet(false, true)) {
            return
        }
        runOnMainThread {
            try {
                runtime.webExtensionController
                    .ensureBuiltIn(EXTENSION_LOCATION, EXTENSION_ID)
                    .accept(
                        { extension ->
                            extensionInstalling.set(false)
                            if (extension != null) {
                                extensionInstalled.set(true)
                                bindExtensionMessaging(extension)
                            }
                        },
                        { error ->
                            extensionInstalling.set(false)
                            Log.w(TAG, "Built-in adblock extension unavailable: ${error?.javaClass?.simpleName}")
                        }
                    )
            } catch (t: Throwable) {
                extensionInstalling.set(false)
                Log.w(TAG, "Failed ensuring built-in adblock extension: ${t.javaClass.simpleName}")
            }
        }
    }

    private fun applyDohSettingsToLiveRuntime(
        runtime: GeckoRuntime,
        config: PrivateDnsConfig,
        allowlist: List<WhitelistEntry>
    ) {
        try {
            val settings = runtime.settings
            settings.setDohAutoselectEnabled(false)

            val dohUrl = config.resolveActiveDohUrl()
            val nowMs = System.currentTimeMillis()
            val excludedDomains = allowlist
                .filterNot { it.isExpired(nowMs) }
                .map { it.domain }
                .distinct()

            if (!config.isProtectionActive || dohUrl.isNullOrBlank()) {
                settings.setTrustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_DISABLED)
                settings.setTrustedRecursiveResolverExcludedDomains(emptyList())
            } else {
                settings.setTrustedRecursiveResolverUri(dohUrl)
                settings.setTrustedRecursiveResolverExcludedDomains(excludedDomains)
                settings.setTrustedRecursiveResolverMode(
                    if (config.strictDohOnly) {
                        GeckoRuntimeSettings.TRR_MODE_ONLY
                    } else {
                        GeckoRuntimeSettings.TRR_MODE_FIRST
                    }
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to apply GeckoView DoH TRR settings: ${t.javaClass.simpleName}")
        }
    }

    private fun bindExtensionMessaging(extension: WebExtension) {
        val messageDelegate = object : WebExtension.MessageDelegate {
            override fun onConnect(port: WebExtension.Port) {
                activePortRef.set(port)
                port.setDelegate(object : WebExtension.PortDelegate {
                    override fun onPortMessage(message: Any, port: WebExtension.Port) {
                        handleExtensionMessage(message)
                    }

                    override fun onDisconnect(port: WebExtension.Port) {
                        activePortRef.compareAndSet(port, null)
                    }
                })
                pushStateToExtensionPort(includeRules = true)
            }
        }
        try {
            extension.setMessageDelegate(messageDelegate, NATIVE_APP_NAME)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed binding WebExtension MessageDelegate: ${t.javaClass.simpleName}")
        }
    }

    private fun handleExtensionMessage(rawMessage: Any) {
        val json = rawMessage as? JSONObject ?: return
        when (json.optString("type")) {
            "ready" -> pushStateToExtensionPort(includeRules = true)
            "blocked" -> {
                val domain = json.optString("domain").trim().lowercase(Locale.US)
                val categoryRaw = json.optString("category").trim().uppercase(Locale.US)
                val category = runCatching { BlockCategory.valueOf(categoryRaw) }.getOrNull() ?: return
                if (domain.isNotEmpty()) {
                    onBlockedCallbackRef.get()?.invoke(domain, category)
                }
            }
        }
    }

    private fun pushStateToExtensionPort(includeRules: Boolean) {
        val port = activePortRef.get() ?: return
        val engine = blocklistEngineRef.get() ?: return
        val payload = engine.buildWebExtensionSyncPayload(
            config = latestConfigRef.get(),
            allowlist = latestAllowlistRef.get(),
            includeRules = includeRules
        )
        runCatching {
            port.postMessage(payload)
        }.onFailure { err ->
            Log.w(TAG, "Failed posting rules to adblock extension: ${err.javaClass.simpleName}")
        }
    }

    private fun runOnMainThread(action: () -> Unit) {
        val mainLooper = Looper.getMainLooper()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            action()
        } else {
            Handler(mainLooper).post(action)
        }
    }
}
