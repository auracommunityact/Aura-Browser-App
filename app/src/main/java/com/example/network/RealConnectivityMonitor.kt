package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Abstraction for the lightweight connectivity probe so production uses real OkHttp
 * HEAD requests (2.5s timeout) and Robolectric unit tests can verify deterministic outcomes.
 */
fun interface ConnectivityProbeExecutor {
    suspend fun probe(): ConnectivityProbeResult
}

/**
 * Production HTTP reachability prober:
 * - Sends a lightweight HEAD request (zero body download) with strict 2.5s connect/read/call timeouts.
 * - Never follows redirects so Wi-Fi captive portals (HTTP 302/307/200 login splash pages) are
 *   reliably distinguished from true HTTP 204 internet connectivity.
 * - Never runs in a polling loop; invoked strictly on network change events, failed loads, or user retry.
 */
class HttpConnectivityProbeExecutor(
    private val probeUrl: String = DEFAULT_PROBE_URL,
    private val httpsFallbackUrl: String = HTTPS_FALLBACK_PROBE_URL,
    private val client: OkHttpClient = buildProbeClient()
) : ConnectivityProbeExecutor {

    override suspend fun probe(): ConnectivityProbeResult = withContext(Dispatchers.IO) {
        val primary = executeSingleProbe(probeUrl)
        if (primary is ConnectivityProbeResult.VerifiedOnline ||
            primary is ConnectivityProbeResult.CaptivePortalDetected
        ) {
            return@withContext primary
        }
        // Fallback HTTPS probe in case cleartext port 80 is filtered by a corporate firewall
        executeSingleProbe(httpsFallbackUrl)
    }

    private fun executeSingleProbe(url: String): ConnectivityProbeResult {
        val startNs = System.nanoTime()
        val request = Request.Builder()
            .url(url)
            .head()
            .header("Cache-Control", "no-cache, no-store, max-age=0")
            .header("Pragma", "no-cache")
            .header("User-Agent", "VEYRA-ConnectivityCheck/1.0")
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                val latencyMs = TimeUnit.NANOSECONDS.toMillis((System.nanoTime() - startNs).coerceAtLeast(0L))
                val code = response.code
                val location = response.header("Location")?.trim()?.takeIf {
                    it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true)
                }
                when {
                    code == 204 -> ConnectivityProbeResult.VerifiedOnline(
                        latencyMs = latencyMs,
                        httpCode = code
                    )
                    code in 300..399 -> ConnectivityProbeResult.CaptivePortalDetected(
                        httpCode = code,
                        portalUrl = location,
                        latencyMs = latencyMs
                    )
                    code == 200 -> {
                        // A 204 endpoint returning HTTP 200 with HTML content indicates a captive portal hijack
                        ConnectivityProbeResult.CaptivePortalDetected(
                            httpCode = code,
                            portalUrl = location ?: DEFAULT_CAPTIVE_LOGIN_URL,
                            latencyMs = latencyMs
                        )
                    }
                    else -> ConnectivityProbeResult.Unreachable(
                        reason = "Unexpected HTTP $code from connectivity check",
                        timedOut = false
                    )
                }
            }
        } catch (e: SocketTimeoutException) {
            ConnectivityProbeResult.Unreachable(
                reason = "Connectivity probe timed out",
                timedOut = true
            )
        } catch (e: IOException) {
            ConnectivityProbeResult.Unreachable(
                reason = e.localizedMessage ?: e.javaClass.simpleName,
                timedOut = false
            )
        } catch (t: Throwable) {
            ConnectivityProbeResult.Unreachable(
                reason = t.javaClass.simpleName,
                timedOut = false
            )
        }
    }

    companion object {
        const val DEFAULT_PROBE_URL = "http://connectivitycheck.gstatic.com/generate_204"
        const val HTTPS_FALLBACK_PROBE_URL = "https://connectivitycheck.gstatic.com/generate_204"
        const val DEFAULT_CAPTIVE_LOGIN_URL = "http://neverssl.com/"

        fun buildProbeClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(2500, TimeUnit.MILLISECONDS)
                .readTimeout(2500, TimeUnit.MILLISECONDS)
                .writeTimeout(2500, TimeUnit.MILLISECONDS)
                .callTimeout(2800, TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .build()
        }
    }
}

/**
 * Genuine Android connectivity monitor combining:
 * 1. Native [ConnectivityManager.registerDefaultNetworkCallback] capability events
 *    (`NET_CAPABILITY_INTERNET`, `NET_CAPABILITY_VALIDATED`, `NET_CAPABILITY_CAPTIVE_PORTAL`).
 * 2. Event-driven lightweight HTTP HEAD reachability probe (2.5s timeout) executed strictly
 *    off the main thread on network transitions, failed page loads, or manual retry.
 * 3. Reliable 3-state classification (`VERIFIED_ONLINE`, `OFFLINE`, `CAPTIVE_PORTAL_OR_UNSTABLE`).
 * 4. One-shot restoration callback ([onVerifiedOnlineRestored]) whenever connectivity recovers
 *    from `OFFLINE` or `CAPTIVE_PORTAL_OR_UNSTABLE` to `VERIFIED_ONLINE` so failed pages auto-reload.
 */
class RealConnectivityMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val probeExecutor: ConnectivityProbeExecutor = HttpConnectivityProbeExecutor(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onVerifiedOnlineRestored: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _snapshot = MutableStateFlow(readCurrentCapabilitiesSnapshot())
    val snapshot: StateFlow<NetworkSnapshot> = _snapshot.asStateFlow()

    private val started = AtomicBoolean(false)
    private var activeProbeJob: Job? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            onNetworkStateChanged(reason = "network_available")
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            onNetworkStateChanged(reason = "capabilities_changed", overrideCaps = networkCapabilities)
        }

        override fun onLost(network: Network) {
            onNetworkStateChanged(reason = "network_lost")
        }

        override fun onUnavailable() {
            publishSnapshot(
                NetworkSnapshot(
                    status = ConnectionStatus.OFFLINE,
                    transport = NetworkTransportKind.NONE,
                    hasActiveNetwork = false,
                    hasInternetCapability = false,
                    isOsValidated = false,
                    isOsCaptivePortal = false,
                    detailReason = "No network route available",
                    lastCheckedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    fun start() {
        if (!started.compareAndSet(false, true)) return
        val cm = connectivityManager
        if (cm != null) {
            runCatching {
                cm.registerDefaultNetworkCallback(networkCallback)
            }.onFailure { err ->
                Log.w(TAG, "Unable to register default network callback: ${err.javaClass.simpleName}")
            }
        }
        // Perform one initial real verification off the main thread
        triggerVerificationProbe(reason = "initial_startup")
    }

    fun stop() {
        if (!started.compareAndSet(true, false)) return
        activeProbeJob?.cancel()
        activeProbeJob = null
        connectivityManager?.let { cm ->
            runCatching { cm.unregisterNetworkCallback(networkCallback) }
        }
    }

    /**
     * Event-driven verification triggered on failed page load, explicit user retry,
     * or network transition. Runs strictly off the main UI thread.
     */
    fun triggerVerificationProbe(reason: String = "manual_check") {
        val osSnapshot = readCurrentCapabilitiesSnapshot()
        if (!osSnapshot.hasActiveNetwork || !osSnapshot.hasInternetCapability) {
            activeProbeJob?.cancel()
            publishSnapshot(
                osSnapshot.copy(
                    status = ConnectionStatus.OFFLINE,
                    detailReason = "No active network interface ($reason)",
                    isVerifying = false,
                    lastCheckedAtMs = System.currentTimeMillis()
                )
            )
            return
        }

        activeProbeJob?.cancel()
        _snapshot.value = _snapshot.value.copy(isVerifying = true)
        activeProbeJob = scope.launch(ioDispatcher) {
            val probeResult = runCatching { probeExecutor.probe() }
                .getOrElse { err ->
                    ConnectivityProbeResult.Unreachable(
                        reason = err.javaClass.simpleName,
                        timedOut = false
                    )
                }
            val latestOs = readCurrentCapabilitiesSnapshot()
            val classified = classifyState(
                osSnapshot = latestOs,
                probeResult = probeResult,
                checkedAtMs = System.currentTimeMillis()
            )
            publishSnapshot(classified)
        }
    }

    private fun onNetworkStateChanged(
        reason: String,
        overrideCaps: NetworkCapabilities? = null
    ) {
        val osSnapshot = readCurrentCapabilitiesSnapshot(overrideCaps)
        if (!osSnapshot.hasActiveNetwork || !osSnapshot.hasInternetCapability) {
            activeProbeJob?.cancel()
            publishSnapshot(
                osSnapshot.copy(
                    status = ConnectionStatus.OFFLINE,
                    detailReason = "Network disconnected ($reason)",
                    isVerifying = false,
                    lastCheckedAtMs = System.currentTimeMillis()
                )
            )
            return
        }
        if (osSnapshot.isOsCaptivePortal) {
            publishSnapshot(
                osSnapshot.copy(
                    status = ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE,
                    captivePortalUrl = osSnapshot.captivePortalUrl
                        ?: HttpConnectivityProbeExecutor.DEFAULT_CAPTIVE_LOGIN_URL,
                    detailReason = "Network requires Wi-Fi sign-in",
                    isVerifying = true,
                    lastCheckedAtMs = System.currentTimeMillis()
                )
            )
        }
        triggerVerificationProbe(reason)
    }

    private fun publishSnapshot(next: NetworkSnapshot) {
        val previous = _snapshot.value
        _snapshot.value = next
        val recoveredFromBadState =
            previous.status != ConnectionStatus.VERIFIED_ONLINE &&
                next.status == ConnectionStatus.VERIFIED_ONLINE
        if (recoveredFromBadState) {
            onVerifiedOnlineRestored()
        }
    }

    private fun readCurrentCapabilitiesSnapshot(
        overrideCaps: NetworkCapabilities? = null
    ): NetworkSnapshot {
        val cm = connectivityManager
        val activeNetwork = runCatching { cm?.activeNetwork }.getOrNull()
        val caps = overrideCaps ?: activeNetwork?.let { runCatching { cm?.getNetworkCapabilities(it) }.getOrNull() }

        if (activeNetwork == null && caps == null) {
            return NetworkSnapshot(
                status = ConnectionStatus.OFFLINE,
                transport = NetworkTransportKind.NONE,
                hasActiveNetwork = false,
                hasInternetCapability = false,
                isOsValidated = false,
                isOsCaptivePortal = false,
                detailReason = "No active network",
                lastCheckedAtMs = System.currentTimeMillis()
            )
        }

        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val isCaptive = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true
        val transport = resolveTransport(caps)

        val preliminaryStatus = when {
            !hasInternet -> ConnectionStatus.OFFLINE
            isCaptive -> ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE
            isValidated -> ConnectionStatus.VERIFIED_ONLINE
            else -> ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE
        }

        return NetworkSnapshot(
            status = preliminaryStatus,
            transport = transport,
            hasActiveNetwork = true,
            hasInternetCapability = hasInternet,
            isOsValidated = isValidated,
            isOsCaptivePortal = isCaptive,
            detailReason = if (isCaptive) "Captive portal flagged by Android OS" else "",
            lastCheckedAtMs = System.currentTimeMillis()
        )
    }

    companion object {
        private const val TAG = "RealConnectivityMonitor"

        fun resolveTransport(caps: NetworkCapabilities?): NetworkTransportKind {
            if (caps == null) return NetworkTransportKind.NONE
            return when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkTransportKind.VPN
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransportKind.WIFI
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransportKind.CELLULAR
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransportKind.ETHERNET
                else -> NetworkTransportKind.OTHER
            }
        }

        /**
         * Pure deterministic classifier mapping Android OS network capabilities + real HTTP probe
         * result into VEYRA's 3 genuine connectivity states.
         */
        fun classifyState(
            osSnapshot: NetworkSnapshot,
            probeResult: ConnectivityProbeResult,
            checkedAtMs: Long = System.currentTimeMillis()
        ): NetworkSnapshot {
            if (!osSnapshot.hasActiveNetwork || !osSnapshot.hasInternetCapability) {
                return osSnapshot.copy(
                    status = ConnectionStatus.OFFLINE,
                    captivePortalUrl = null,
                    probeHttpCode = null,
                    probeLatencyMs = null,
                    detailReason = "No active internet interface",
                    isVerifying = false,
                    lastCheckedAtMs = checkedAtMs
                )
            }

            return when (probeResult) {
                is ConnectivityProbeResult.VerifiedOnline -> {
                    osSnapshot.copy(
                        status = ConnectionStatus.VERIFIED_ONLINE,
                        isOsCaptivePortal = false,
                        captivePortalUrl = null,
                        probeHttpCode = probeResult.httpCode,
                        probeLatencyMs = probeResult.latencyMs,
                        detailReason = "Verified HTTP ${probeResult.httpCode} (${probeResult.latencyMs} ms)",
                        isVerifying = false,
                        lastCheckedAtMs = checkedAtMs
                    )
                }

                is ConnectivityProbeResult.CaptivePortalDetected -> {
                    osSnapshot.copy(
                        status = ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE,
                        isOsCaptivePortal = true,
                        captivePortalUrl = probeResult.portalUrl
                            ?: HttpConnectivityProbeExecutor.DEFAULT_CAPTIVE_LOGIN_URL,
                        probeHttpCode = probeResult.httpCode,
                        probeLatencyMs = probeResult.latencyMs,
                        detailReason = "Captive portal login detected (HTTP ${probeResult.httpCode})",
                        isVerifying = false,
                        lastCheckedAtMs = checkedAtMs
                    )
                }

                is ConnectivityProbeResult.Unreachable -> {
                    // Network interface is connected (e.g. Wi-Fi with no uplink or captive portal drop)
                    val state = if (osSnapshot.isOsCaptivePortal || probeResult.timedOut || osSnapshot.hasActiveNetwork) {
                        if (osSnapshot.isOsCaptivePortal || probeResult.timedOut) {
                            ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE
                        } else if (!osSnapshot.isOsValidated) {
                            ConnectionStatus.OFFLINE
                        } else {
                            ConnectionStatus.CAPTIVE_PORTAL_OR_UNSTABLE
                        }
                    } else {
                        ConnectionStatus.OFFLINE
                    }
                    osSnapshot.copy(
                        status = state,
                        captivePortalUrl = if (osSnapshot.isOsCaptivePortal) {
                            HttpConnectivityProbeExecutor.DEFAULT_CAPTIVE_LOGIN_URL
                        } else null,
                        probeHttpCode = null,
                        probeLatencyMs = null,
                        detailReason = probeResult.reason,
                        isVerifying = false,
                        lastCheckedAtMs = checkedAtMs
                    )
                }
            }
        }
    }
}
