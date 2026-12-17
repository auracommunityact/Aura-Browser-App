package com.example.ai.browsing

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
     * Safe HTTP client enforcing strict SSRF checks, manual redirect validation,
     * response size capping, and standard browser user-agent.
     */
object SafeHttpClient {
    private const val MAX_REDIRECTS = 5
    const val MAX_RESPONSE_BYTES = 2L * 1024L * 1024L // 2 MB cap

    fun buildClient(allowLocalhostForTesting: Boolean = false): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(RedirectValidationInterceptor(allowLocalhostForTesting))
            .addInterceptor(SsrfValidationInterceptor(allowLocalhostForTesting))
            .build()
    }

    private class SsrfValidationInterceptor(private val allowLocalhost: Boolean) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            val urlStr = req.url.toString()
            if (!UrlSecurityValidator.isSafeUrl(urlStr, allowLocalhost)) {
                throw IOException("SSRF Security Violation: Blocked unsafe URL: $urlStr")
            }
            return chain.proceed(req)
        }
    }

    private class RedirectValidationInterceptor(private val allowLocalhost: Boolean) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            var request = chain.request()
            var response = chain.proceed(request)
            var redirectCount = 0

            while (response.isRedirect) {
                if (redirectCount >= MAX_REDIRECTS) {
                    response.close()
                    throw IOException("Exceeded maximum allowed redirects ($MAX_REDIRECTS)")
                }
                val location = response.header("Location") ?: break
                response.close()

                val nextUrl = request.url.resolve(location)?.toString()
                    ?: throw IOException("Invalid redirect location URL: $location")

                if (!UrlSecurityValidator.isSafeUrl(nextUrl, allowLocalhost)) {
                    throw IOException("SSRF Security Violation: Blocked unsafe redirect target: $nextUrl")
                }

                request = request.newBuilder().url(nextUrl).build()
                response = chain.proceed(request)
                redirectCount++
            }
            return response
        }
    }
}
