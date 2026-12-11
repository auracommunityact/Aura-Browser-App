package com.example.premium

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.tasks.await

/**
 * Abstraction for retrieving the authenticated user's Firebase ID token.
 * Reuses the existing FirebaseAuth session without duplicating Firebase initialization.
 */
interface FirebaseIdTokenProvider {
    suspend fun getIdToken(forceRefresh: Boolean = true): Result<String>
    fun currentUid(): String?
}

class DefaultFirebaseIdTokenProvider : FirebaseIdTokenProvider {

    override suspend fun getIdToken(forceRefresh: Boolean): Result<String> {
        return try {
            val user = Firebase.auth.currentUser
                ?: return Result.failure(IllegalStateException("Sign in with Google first to continue."))
            val tokenResult = user.getIdToken(forceRefresh).await()
            val token = tokenResult?.token?.trim().orEmpty()
            if (token.isBlank()) {
                Result.failure(IllegalStateException("Unable to retrieve Firebase authentication token."))
            } else {
                Result.success(token)
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed retrieving Firebase ID token: ${e.javaClass.simpleName}")
            Result.failure(e)
        }
    }

    override fun currentUid(): String? = runCatching {
        Firebase.auth.currentUser?.uid
    }.getOrNull()

    companion object {
        private const val TAG = "VeyraIdTokenProvider"
    }
}
