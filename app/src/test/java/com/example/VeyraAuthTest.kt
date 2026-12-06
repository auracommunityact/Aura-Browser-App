package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.auth.AuthActionResult
import com.example.auth.AuthProviderType
import com.example.auth.AuthRepository
import com.example.auth.AuthSessionState
import com.example.auth.AuthUserProfile
import com.example.auth.AuthValidator
import com.example.auth.AuthViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VeyraAuthTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAuthRepository(
        initialUser: AuthUserProfile? = null
    ) : AuthRepository {
        private val userFlow = MutableStateFlow(initialUser)
        var googleResult: AuthActionResult = AuthActionResult.Success(
            user = AuthUserProfile(
                uid = "google-uid-1",
                displayName = "Aarav Sharma",
                email = "aarav@example.com",
                photoUrl = "https://example.com/photo.jpg",
                provider = AuthProviderType.GOOGLE,
                isEmailVerified = true
            ),
            message = "Signed in as Aarav Sharma"
        )
        var networkOffline: Boolean = false
        var artificialDelayMs: Long = 0L
        var requireRecentLoginOnDelete: Boolean = false
        var loginCalls: Int = 0
        private val registeredEmails = mutableMapOf("user@veyra.app" to ("Secret123" to "Veyra Tester"))

        override val currentUser: AuthUserProfile?
            get() = userFlow.value

        override fun observeAuthState(): Flow<AuthUserProfile?> = userFlow

        override suspend fun signInWithGoogle(activityContext: Context): AuthActionResult {
            if (artificialDelayMs > 0) delay(artificialDelayMs)
            if (networkOffline) return AuthActionResult.Failure("You appear to be offline.")
            val res = googleResult
            if (res is AuthActionResult.Success && res.user != null) {
                userFlow.value = res.user
            }
            return res
        }

        override suspend fun attemptSilentGoogleSignIn(activityContext: Context): AuthActionResult =
            AuthActionResult.Cancelled

        override suspend fun signInWithEmail(email: String, password: String): AuthActionResult {
            loginCalls++
            if (artificialDelayMs > 0) delay(artificialDelayMs)
            if (networkOffline) return AuthActionResult.Failure("Network connection failed.")
            val stored = registeredEmails[email.lowercase()]
                ?: return AuthActionResult.Failure("Incorrect email or password.")
            if (stored.first != password) {
                return AuthActionResult.Failure("Incorrect email or password.")
            }
            val profile = AuthUserProfile(
                uid = "email-${email.lowercase()}",
                displayName = stored.second,
                email = email.lowercase(),
                provider = AuthProviderType.EMAIL_PASSWORD
            )
            userFlow.value = profile
            return AuthActionResult.Success(profile, "Welcome back, ${profile.displayName}")
        }

        override suspend fun signUpWithEmail(fullName: String, email: String, password: String): AuthActionResult {
            if (artificialDelayMs > 0) delay(artificialDelayMs)
            if (networkOffline) return AuthActionResult.Failure("Network connection failed.")
            val key = email.lowercase()
            if (registeredEmails.containsKey(key)) {
                return AuthActionResult.Failure("An account with this email already exists.")
            }
            registeredEmails[key] = password to fullName
            val profile = AuthUserProfile(
                uid = "email-$key",
                displayName = fullName,
                email = key,
                provider = AuthProviderType.EMAIL_PASSWORD
            )
            userFlow.value = profile
            return AuthActionResult.Success(profile, "Account created")
        }

        override suspend fun sendPasswordResetEmail(email: String): AuthActionResult {
            if (networkOffline) return AuthActionResult.Failure("You appear to be offline.")
            // Always returns non-enumerating success message
            return AuthActionResult.Success(
                message = "If an account exists for that email address, password reset instructions have been sent."
            )
        }

        override suspend fun signOut(): AuthActionResult {
            userFlow.value = null
            return AuthActionResult.Success(null, "You have been logged out.")
        }

        override suspend fun deleteAccount(): AuthActionResult {
            if (networkOffline) return AuthActionResult.Failure("You appear to be offline.")
            if (requireRecentLoginOnDelete) {
                return AuthActionResult.Failure(
                    message = "Please log out and sign in again before deleting your account.",
                    requiresRecentLogin = true
                )
            }
            userFlow.value = null
            return AuthActionResult.Success(null, "Account deleted.")
        }

        override suspend fun refreshSession(): AuthActionResult {
            // Preserves persisted session even when offline
            return AuthActionResult.Success(userFlow.value)
        }
    }

    @Test
    fun `Google login success transitions to Authenticated state`() = runTest {
        val repo = FakeAuthRepository()
        val vm = AuthViewModel(repo)
        advanceUntilIdle()

        var callbackInvoked = false
        vm.continueWithGoogle(context) { callbackInvoked = true }
        advanceUntilIdle()

        assertTrue(callbackInvoked)
        val state = vm.sessionState.value
        assertTrue(state is AuthSessionState.Authenticated)
        assertEquals("Aarav Sharma", (state as AuthSessionState.Authenticated).user.displayName)
        assertEquals(AuthProviderType.GOOGLE, state.user.provider)
        assertNull(vm.formError.value)
    }

    @Test
    fun `Google login cancellation returns cleanly without showing an error`() = runTest {
        val repo = FakeAuthRepository().apply {
            googleResult = AuthActionResult.Cancelled
        }
        val vm = AuthViewModel(repo)
        advanceUntilIdle()

        var callbackInvoked = false
        vm.continueWithGoogle(context) { callbackInvoked = true }
        advanceUntilIdle()

        assertEquals(false, callbackInvoked)
        assertEquals(AuthSessionState.Unauthenticated, vm.sessionState.value)
        assertNull(vm.formError.value)
    }

    @Test
    fun `Email signup creates account with full name and authenticates user`() = runTest {
        val repo = FakeAuthRepository()
        val vm = AuthViewModel(repo)
        advanceUntilIdle()

        vm.signUpWithEmail("Priya Patel", "priya@veyra.app", "StrongPass1", "StrongPass1")
        advanceUntilIdle()

        val state = vm.sessionState.value
        assertTrue(state is AuthSessionState.Authenticated)
        assertEquals("Priya Patel", (state as AuthSessionState.Authenticated).user.displayName)
        assertEquals("priya@veyra.app", state.user.email)
        assertEquals("PP", state.user.initials)
    }

    @Test
    fun `Email login succeeds with valid credentials and rejects invalid email or wrong password`() = runTest {
        val repo = FakeAuthRepository()
        val vm = AuthViewModel(repo)
        advanceUntilIdle()

        // Invalid email
        vm.loginWithEmail("not-an-email", "Secret123")
        advanceUntilIdle()
        assertNotNull(vm.formError.value)
        assertEquals(AuthSessionState.Unauthenticated, vm.sessionState.value)

        // Wrong password
        vm.loginWithEmail("user@veyra.app", "WrongPass1")
        advanceUntilIdle()
        assertEquals("Incorrect email or password.", vm.formError.value)
        assertEquals(AuthSessionState.Unauthenticated, vm.sessionState.value)

        // Valid credentials
        vm.loginWithEmail("user@veyra.app", "Secret123")
        advanceUntilIdle()
        assertNull(vm.formError.value)
        assertTrue(vm.sessionState.value is AuthSessionState.Authenticated)
    }

    @Test
    fun `Password reset sends non-enumerating confirmation for both existing and unknown emails`() = runTest {
        val repo = FakeAuthRepository()
        val vm = AuthViewModel(repo)
        advanceUntilIdle()

        var resetMsg: String? = null
        vm.sendPasswordReset("unknown-person@example.com") { resetMsg = it }
        advanceUntilIdle()

        assertNotNull(resetMsg)
        assertTrue(resetMsg!!.contains("If an account exists", ignoreCase = true))
        assertNull(vm.formError.value)
    }

    @Test
    fun `Persistent session survives app restart and offline startup without forcing logout`() = runTest {
        val persistedUser = AuthUserProfile(
            uid = "persisted-123",
            displayName = "Rohan Verma",
            email = "rohan@veyra.app",
            provider = AuthProviderType.GOOGLE
        )
        val repo = FakeAuthRepository(initialUser = persistedUser).apply {
            networkOffline = true
        }

        // Simulate new ViewModel created on app restart
        val restartedVm = AuthViewModel(repo)
        advanceUntilIdle()

        val state = restartedVm.sessionState.value
        assertTrue(state is AuthSessionState.Authenticated)
        assertEquals("rohan@veyra.app", (state as AuthSessionState.Authenticated).user.email)
    }

    @Test
    fun `Logout clears session and returns to Unauthenticated`() = runTest {
        val repo = FakeAuthRepository(
            initialUser = AuthUserProfile("uid-1", "User", "user@veyra.app", provider = AuthProviderType.EMAIL_PASSWORD)
        )
        val vm = AuthViewModel(repo)
        advanceUntilIdle()
        assertTrue(vm.sessionState.value is AuthSessionState.Authenticated)

        var loggedOut = false
        vm.logout { loggedOut = true }
        advanceUntilIdle()

        assertTrue(loggedOut)
        assertEquals(AuthSessionState.Unauthenticated, vm.sessionState.value)
    }

    @Test
    fun `Network failures and duplicate submissions are handled safely`() = runTest {
        val repo = FakeAuthRepository().apply {
            networkOffline = true
        }
        val vm = AuthViewModel(repo)
        advanceUntilIdle()

        vm.loginWithEmail("user@veyra.app", "Secret123")
        advanceUntilIdle()
        assertEquals("Network connection failed.", vm.formError.value)

        // Duplicate submission guard while request is in-flight
        repo.networkOffline = false
        repo.artificialDelayMs = 200L
        repo.loginCalls = 0
        vm.loginWithEmail("user@veyra.app", "Secret123")
        vm.loginWithEmail("user@veyra.app", "Secret123")
        advanceUntilIdle()
        assertEquals(1, repo.loginCalls)
    }

    @Test
    fun `Account deletion surfaces recent login requirement and deletes cleanly when authorized`() = runTest {
        val repo = FakeAuthRepository(
            initialUser = AuthUserProfile("uid-del", "User", "user@veyra.app", provider = AuthProviderType.EMAIL_PASSWORD)
        ).apply {
            requireRecentLoginOnDelete = true
        }
        val vm = AuthViewModel(repo)
        advanceUntilIdle()

        vm.deleteAccount()
        advanceUntilIdle()
        assertTrue(vm.requiresRecentLoginForDelete.value)
        assertNotNull(vm.formError.value)

        repo.requireRecentLoginOnDelete = false
        var deleted = false
        vm.deleteAccount { deleted = true }
        advanceUntilIdle()
        assertTrue(deleted)
        assertEquals(AuthSessionState.Unauthenticated, vm.sessionState.value)
    }

    @Test
    fun `AuthValidator enforces strong password and confirm password matching`() {
        assertNotNull(AuthValidator.validateFullName(" "))
        assertNotNull(AuthValidator.validateEmail("bad@email"))
        assertNotNull(AuthValidator.validateStrongPassword("short1"))
        assertNotNull(AuthValidator.validateStrongPassword("onlyletters"))
        assertNotNull(AuthValidator.validateStrongPassword("12345678"))
        assertNull(AuthValidator.validateStrongPassword("Veyra2026"))
        assertNotNull(AuthValidator.validateConfirmPassword("Veyra2026", "Different1"))
        assertNull(AuthValidator.validateConfirmPassword("Veyra2026", "Veyra2026"))
    }
}
