package com.example.auth

enum class AuthProviderType(val displayLabel: String) {
    GOOGLE("Google"),
    EMAIL_PASSWORD("Email & Password"),
    MULTIPLE("Google & Email"),
    UNKNOWN("VEYRA Account")
}

data class AuthUserProfile(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String? = null,
    val provider: AuthProviderType = AuthProviderType.UNKNOWN,
    val isEmailVerified: Boolean = false
) {
    val initials: String
        get() {
            val source = displayName.ifBlank { email.substringBefore("@") }.trim()
            if (source.isEmpty()) return "V"
            val parts = source.split(Regex("\\s+")).filter { it.isNotBlank() }
            return when {
                parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}".uppercase()
                else -> source.take(2).uppercase()
            }
        }
}

sealed interface AuthSessionState {
    data object Loading : AuthSessionState
    data object Unauthenticated : AuthSessionState
    data class Authenticated(val user: AuthUserProfile) : AuthSessionState
    data class AuthenticationError(val message: String) : AuthSessionState
}

sealed interface AuthActionResult {
    data class Success(val user: AuthUserProfile? = null, val message: String? = null) : AuthActionResult
    data object Cancelled : AuthActionResult
    data class Failure(val message: String, val requiresRecentLogin: Boolean = false) : AuthActionResult
}
