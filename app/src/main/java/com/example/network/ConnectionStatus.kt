package com.example.network

/**
 * Genuine, verified network reachability state for VEYRA Browser.
 * Never derived solely from Wi-Fi icon state or cached booleans.
 */
enum class ConnectionStatus(val label: String, val userSummary: String) {
    VERIFIED_ONLINE(
        label = "Verified Online",
        userSummary = "Internet reachability verified."
    ),
    OFFLINE(
        label = "No Internet / Offline",
        userSummary = "No active internet connection detected. Check Wi-Fi, mobile data, or Airplane Mode."
    ),
    CAPTIVE_PORTAL_OR_UNSTABLE(
        label = "Captive Portal / Unstable Connection",
        userSummary = "Connected to a network, but internet access requires sign-in or is currently unstable."
    )
}

enum class NetworkTransportKind(val label: String) {
    WIFI("Wi-Fi"),
    CELLULAR("Mobile Data"),
    ETHERNET("Ethernet"),
    VPN("VPN"),
    NONE("No Network"),
    OTHER("Network")
}

/**
 * Outcome of a single lightweight HTTP reachability probe (e.g., HTTP 204 connectivity check).
 */
sealed class ConnectivityProbeResult {
    data class VerifiedOnline(val latencyMs: Long, val httpCode: Int) : ConnectivityProbeResult()
    data class CaptivePortalDetected(val httpCode: Int, val portalUrl: String?, val latencyMs: Long) : ConnectivityProbeResult()
    data class Unreachable(val reason: String, val timedOut: Boolean) : ConnectivityProbeResult()
}

/**
 * Immutable snapshot of Android [android.net.ConnectivityManager] capabilities combined
 * with the latest event-driven HTTP probe verification.
 */
data class NetworkSnapshot(
    val status: ConnectionStatus = ConnectionStatus.VERIFIED_ONLINE,
    val transport: NetworkTransportKind = NetworkTransportKind.OTHER,
    val hasActiveNetwork: Boolean = true,
    val hasInternetCapability: Boolean = true,
    val isOsValidated: Boolean = true,
    val isOsCaptivePortal: Boolean = false,
    val captivePortalUrl: String? = null,
    val probeHttpCode: Int? = null,
    val probeLatencyMs: Long? = null,
    val detailReason: String = "",
    val isVerifying: Boolean = false,
    val lastCheckedAtMs: Long = 0L
) {
    val isVerifiedOnline: Boolean
        get() = status == ConnectionStatus.VERIFIED_ONLINE

    val isCaptivePortal: Boolean
        get() = isOsCaptivePortal || !captivePortalUrl.isNullOrBlank()
}
