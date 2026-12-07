package com.example.adblock

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/**
 * Result of a real RFC 8484 DNS-over-HTTPS (DoH) lookup or connectivity check.
 */
sealed interface DohQueryResult {
    data class Success(
        val rcode: Int,
        val answersCount: Int,
        val isSinkholed: Boolean,
        val latencyMs: Long,
        val protocolLabel: String
    ) : DohQueryResult

    data class Failure(
        val isTimeout: Boolean,
        val isOfflineOrDnsError: Boolean,
        val isTlsError: Boolean,
        val message: String
    ) : DohQueryResult
}

/**
 * Genuine RFC 8484 DNS-over-HTTPS (DoH) client backed by OkHttp.
 *
 * - Communicates strictly over HTTPS (never falls back to cleartext HTTP).
 * - Sends standard RFC 1035 binary DNS wire queries (`application/dns-message`),
 *   with automatic fallback to `application/dns-json` for JSON-only resolvers.
 * - Measures real network round-trip latency and inspects DNS RCODE and sinkhole answers.
 */
class DohClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {

    suspend fun testProviderConnectivity(
        dohUrl: String,
        probeDomain: String = DEFAULT_PROBE_DOMAIN
    ): DohQueryResult = withContext(Dispatchers.IO) {
        val validated = PrivateDnsValidator.validateProviderInput(dohUrl)
        if (validated is DnsValidationResult.Invalid) {
            return@withContext DohQueryResult.Failure(
                isTimeout = false,
                isOfflineOrDnsError = false,
                isTlsError = false,
                message = validated.reason
            )
        }
        val secureUrl = (validated as DnsValidationResult.Valid).dohUrl

        // 1. Primary: RFC 8484 binary wire query (supported by AdGuard, Mullvad, Control D, Quad9, Cloudflare, NextDNS)
        val wireResult = queryWireFormat(secureUrl, probeDomain)
        if (wireResult is DohQueryResult.Success) {
            return@withContext wireResult
        }

        // 2. Fallback: DNS-over-HTTPS JSON API if provider rejected wire format (e.g. HTTP 415/400)
        if (wireResult is DohQueryResult.Failure && !wireResult.isTimeout && !wireResult.isTlsError && !wireResult.isOfflineOrDnsError) {
            val jsonResult = queryJsonFormat(secureUrl, probeDomain)
            if (jsonResult is DohQueryResult.Success) {
                return@withContext jsonResult
            }
        }

        wireResult
    }

    private fun queryWireFormat(dohUrl: String, domain: String): DohQueryResult {
        val wireQuery = buildDnsWireQuery(domain)
        val body = wireQuery.toRequestBody(MEDIA_TYPE_DNS_MESSAGE)
        val request = Request.Builder()
            .url(dohUrl)
            .post(body)
            .header("Accept", "application/dns-message")
            .header("Cache-Control", "no-cache")
            .build()

        val startMs = safeElapsedMs()
        return try {
            httpClient.newCall(request).execute().use { response ->
                val elapsed = (safeElapsedMs() - startMs).coerceAtLeast(1L)
                if (!response.isSuccessful) {
                    return DohQueryResult.Failure(
                        isTimeout = false,
                        isOfflineOrDnsError = false,
                        isTlsError = false,
                        message = "DNS provider returned HTTP ${response.code}"
                    )
                }
                val bytes = response.body?.bytes()
                if (bytes == null || bytes.size < 12) {
                    return DohQueryResult.Failure(
                        isTimeout = false,
                        isOfflineOrDnsError = false,
                        isTlsError = false,
                        message = "DNS provider returned an invalid DNS response"
                    )
                }
                parseDnsWireResponse(bytes, elapsed)
            }
        } catch (e: SocketTimeoutException) {
            DohQueryResult.Failure(
                isTimeout = true,
                isOfflineOrDnsError = false,
                isTlsError = false,
                message = "DNS provider timed out"
            )
        } catch (e: SSLException) {
            DohQueryResult.Failure(
                isTimeout = false,
                isOfflineOrDnsError = false,
                isTlsError = true,
                message = "Secure TLS handshake with DNS provider failed"
            )
        } catch (e: UnknownHostException) {
            DohQueryResult.Failure(
                isTimeout = false,
                isOfflineOrDnsError = true,
                isTlsError = false,
                message = "Unable to reach DNS provider host"
            )
        } catch (e: IOException) {
            DohQueryResult.Failure(
                isTimeout = false,
                isOfflineOrDnsError = true,
                isTlsError = false,
                message = "Network error while contacting DNS provider"
            )
        }
    }

    private fun queryJsonFormat(dohUrl: String, domain: String): DohQueryResult {
        val separator = if (dohUrl.contains('?')) '&' else '?'
        val url = "$dohUrl${separator}name=$domain&type=A"
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/dns-json")
            .header("Cache-Control", "no-cache")
            .build()

        val startMs = safeElapsedMs()
        return try {
            httpClient.newCall(request).execute().use { response ->
                val elapsed = (safeElapsedMs() - startMs).coerceAtLeast(1L)
                if (!response.isSuccessful) {
                    return DohQueryResult.Failure(
                        isTimeout = false,
                        isOfflineOrDnsError = false,
                        isTlsError = false,
                        message = "DNS provider returned HTTP ${response.code}"
                    )
                }
                val raw = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                    ?: return DohQueryResult.Failure(
                        isTimeout = false,
                        isOfflineOrDnsError = false,
                        isTlsError = false,
                        message = "DNS provider returned unreadable JSON"
                    )
                val status = json.optInt("Status", -1)
                if (status !in 0..5) {
                    return DohQueryResult.Failure(
                        isTimeout = false,
                        isOfflineOrDnsError = false,
                        isTlsError = false,
                        message = "Unexpected DNS response status"
                    )
                }
                val answers = json.optJSONArray("Answer")
                val count = answers?.length() ?: 0
                var sinkholed = status == RCODE_NXDOMAIN
                if (!sinkholed && answers != null) {
                    for (i in 0 until answers.length()) {
                        val data = answers.optJSONObject(i)?.optString("data").orEmpty().trim()
                        if (data == "0.0.0.0" || data == "::" || data == "127.0.0.1") {
                            sinkholed = true
                            break
                        }
                    }
                }
                DohQueryResult.Success(
                    rcode = status,
                    answersCount = count,
                    isSinkholed = sinkholed,
                    latencyMs = elapsed,
                    protocolLabel = "DoH JSON"
                )
            }
        } catch (e: SocketTimeoutException) {
            DohQueryResult.Failure(true, false, false, "DNS provider timed out")
        } catch (e: SSLException) {
            DohQueryResult.Failure(false, false, true, "Secure TLS handshake failed")
        } catch (e: IOException) {
            DohQueryResult.Failure(false, true, false, "Unable to reach DNS provider")
        }
    }

    private fun safeElapsedMs(): Long {
        return runCatching { SystemClock.elapsedRealtime() }.getOrElse { System.currentTimeMillis() }
    }

    companion object {
        const val DEFAULT_PROBE_DOMAIN = "example.com"
        const val RCODE_NOERROR = 0
        const val RCODE_SERVFAIL = 2
        const val RCODE_NXDOMAIN = 3
        private val MEDIA_TYPE_DNS_MESSAGE = "application/dns-message".toMediaType()

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .writeTimeout(5, TimeUnit.SECONDS)
                .callTimeout(7, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(true)
                .build()
        }

        /**
         * Encodes a standard RFC 1035 DNS A-record query packet for [domain].
         */
        internal fun buildDnsWireQuery(domain: String): ByteArray {
            val out = ByteArrayOutputStream(64)
            // Header (12 bytes): ID=0x0000 (RFC 8484 recommends 0 for HTTP caching), Flags=0x0100 (RD=1), QDCOUNT=1
            out.write(0x00)
            out.write(0x00)
            out.write(0x01)
            out.write(0x00)
            out.write(0x00)
            out.write(0x01) // QDCOUNT = 1
            out.write(0x00)
            out.write(0x00) // ANCOUNT = 0
            out.write(0x00)
            out.write(0x00) // NSCOUNT = 0
            out.write(0x00)
            out.write(0x00) // ARCOUNT = 0

            // QNAME labels
            val labels = domain.trim().trimEnd('.').split('.')
            for (label in labels) {
                val bytes = label.toByteArray(Charsets.US_ASCII)
                out.write(bytes.size and 0x3F)
                out.write(bytes)
            }
            out.write(0x00) // Root label terminator

            // QTYPE = A (1), QCLASS = IN (1)
            out.write(0x00)
            out.write(0x01)
            out.write(0x00)
            out.write(0x01)
            return out.toByteArray()
        }

        /**
         * Parses a binary RFC 1035 DNS wire response packet to extract RCODE, answer count,
         * and whether an A record was sinkholed to `0.0.0.0`.
         */
        internal fun parseDnsWireResponse(bytes: ByteArray, latencyMs: Long): DohQueryResult {
            if (bytes.size < 12) {
                return DohQueryResult.Failure(false, false, false, "Truncated DNS response")
            }
            val flags = ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)
            val isResponse = (flags and 0x8000) != 0
            if (!isResponse) {
                return DohQueryResult.Failure(false, false, false, "Invalid DNS response flags")
            }
            val rcode = flags and 0x000F
            val qdCount = ((bytes[4].toInt() and 0xFF) shl 8) or (bytes[5].toInt() and 0xFF)
            val anCount = ((bytes[6].toInt() and 0xFF) shl 8) or (bytes[7].toInt() and 0xFF)

            if (rcode == RCODE_SERVFAIL) {
                return DohQueryResult.Failure(false, false, false, "DNS resolver returned SERVFAIL")
            }

            var sinkholed = rcode == RCODE_NXDOMAIN
            if (!sinkholed && anCount > 0) {
                // Advance past question section to inspect A records for 0.0.0.0 sinkhole
                var offset = 12
                repeat(qdCount) {
                    offset = skipDnsName(bytes, offset)
                    offset += 4 // QTYPE + QCLASS
                }
                repeat(anCount) {
                    if (offset >= bytes.size) return@repeat
                    offset = skipDnsName(bytes, offset)
                    if (offset + 10 > bytes.size) return@repeat
                    val type = ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
                    val rdLength = ((bytes[offset + 8].toInt() and 0xFF) shl 8) or (bytes[offset + 9].toInt() and 0xFF)
                    offset += 10
                    if (type == 1 && rdLength == 4 && offset + 4 <= bytes.size) {
                        val b0 = bytes[offset].toInt() and 0xFF
                        val b1 = bytes[offset + 1].toInt() and 0xFF
                        val b2 = bytes[offset + 2].toInt() and 0xFF
                        val b3 = bytes[offset + 3].toInt() and 0xFF
                        if (b0 == 0 && b1 == 0 && b2 == 0 && b3 == 0) {
                            sinkholed = true
                        }
                    }
                    offset += rdLength
                }
            }

            return DohQueryResult.Success(
                rcode = rcode,
                answersCount = anCount,
                isSinkholed = sinkholed,
                latencyMs = latencyMs,
                protocolLabel = "DoH (RFC 8484)"
            )
        }

        private fun skipDnsName(bytes: ByteArray, startOffset: Int): Int {
            var offset = startOffset
            var guard = 0
            while (offset < bytes.size && guard < 128) {
                val len = bytes[offset].toInt() and 0xFF
                if (len == 0) {
                    return offset + 1
                }
                // Compression pointer (top two bits set: 11xxxxxx)
                if ((len and 0xC0) == 0xC0) {
                    return offset + 2
                }
                offset += 1 + len
                guard++
            }
            return bytes.size
        }
    }
}
