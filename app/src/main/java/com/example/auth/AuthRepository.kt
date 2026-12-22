package com.example.auth

import android.content.Context
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val currentUser: AuthUserProfile?
    fun observeAuthState(): Flow<AuthUserProfile?>
    suspend fun signInWithGoogle(activityContext: Context): AuthActionResult
    suspend fun attemptSilentGoogleSignIn(activityContext: Context): AuthActionResult
    suspend fun signInWithEmail(email: String, password: String): AuthActionResult
    suspend fun signUpWithEmail(fullName: String, email: String, password: String): AuthActionResult
    suspend fun sendPasswordResetEmail(email: String): AuthActionResult
    suspend fun signOut(): AuthActionResult
    suspend fun deleteAccount(): AuthActionResult
    suspend fun refreshSession(): AuthActionResult
    suspend fun updateDisplayName(displayName: String): AuthActionResult =
        AuthActionResult.Failure("Profile updates are not supported in this build.")
}
