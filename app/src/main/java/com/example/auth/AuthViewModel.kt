package com.example.auth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Isolated ViewModel managing VEYRA Browser user authentication and account lifecycle.
 *
 * Intentionally separated from BrowserViewModel so authentication state changes never
 * interrupt active GeckoView tabs or force guest users to sign in.
 */
class AuthViewModel(
    private val repository: AuthRepository
) : ViewModel() {

    private val _sessionState = MutableStateFlow<AuthSessionState>(AuthSessionState.Loading)
    val sessionState: StateFlow<AuthSessionState> = _sessionState.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _formError = MutableStateFlow<String?>(null)
    val formError: StateFlow<String?> = _formError.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _requiresRecentLoginForDelete = MutableStateFlow(false)
    val requiresRecentLoginForDelete: StateFlow<Boolean> = _requiresRecentLoginForDelete.asStateFlow()

    private var silentAttempted = false
    private var silentSignInJob: Job? = null

    init {
        observeAuthChanges()
        refreshPersistedSession()
    }

    private fun observeAuthChanges() {
        viewModelScope.launch {
            repository.observeAuthState().collect { profile ->
                _sessionState.value = if (profile != null) {
                    AuthSessionState.Authenticated(profile)
                } else {
                    AuthSessionState.Unauthenticated
                }
            }
        }
    }

    fun refreshPersistedSession() {
        viewModelScope.launch {
            when (val result = repository.refreshSession()) {
                is AuthActionResult.Success -> {
                    _sessionState.value = result.user?.let { AuthSessionState.Authenticated(it) }
                        ?: AuthSessionState.Unauthenticated
                }
                is AuthActionResult.Failure -> {
                    _sessionState.value = AuthSessionState.AuthenticationError(result.message)
                    _statusBanner.value = result.message
                }
                AuthActionResult.Cancelled -> Unit
            }
        }
    }

    fun attemptSilentGoogleSignInIfNeeded(activityContext: Context) {
        if (silentAttempted || repository.currentUser != null || _isBusy.value || silentSignInJob?.isActive == true) return
        silentAttempted = true
        silentSignInJob = viewModelScope.launch {
            try {
                val result = repository.attemptSilentGoogleSignIn(activityContext)
                if (result is AuthActionResult.Success && result.user != null) {
                    _sessionState.value = AuthSessionState.Authenticated(result.user)
                }
            } finally {
                silentSignInJob = null
            }
        }
    }

    fun continueWithGoogle(activityContext: Context, onAuthenticated: () -> Unit = {}) {
        if (_isBusy.value) return
        _isBusy.value = true
        _formError.value = null
        viewModelScope.launch {
            try {
                val inFlightSilent = silentSignInJob
                if (inFlightSilent != null && inFlightSilent.isActive) {
                    inFlightSilent.cancel()
                    inFlightSilent.join()
                    val alreadySignedIn = repository.currentUser
                    if (alreadySignedIn != null) {
                        _sessionState.value = AuthSessionState.Authenticated(alreadySignedIn)
                        onAuthenticated()
                        return@launch
                    }
                }
                when (val result = repository.signInWithGoogle(activityContext)) {
                    is AuthActionResult.Success -> {
                        result.user?.let { _sessionState.value = AuthSessionState.Authenticated(it) }
                        result.message?.let { _statusBanner.value = it }
                        onAuthenticated()
                    }
                    AuthActionResult.Cancelled -> {
                        // User cancelled the native account picker — return cleanly without an error banner.
                        _formError.value = null
                    }
                    is AuthActionResult.Failure -> {
                        _formError.value = result.message
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun loginWithEmail(email: String, password: String, onAuthenticated: () -> Unit = {}) {
        if (_isBusy.value) return
        val emailError = AuthValidator.validateEmail(email)
        if (emailError != null) {
            _formError.value = emailError
            return
        }
        val passwordError = AuthValidator.validateLoginPassword(password)
        if (passwordError != null) {
            _formError.value = passwordError
            return
        }

        _isBusy.value = true
        _formError.value = null
        viewModelScope.launch {
            try {
                when (val result = repository.signInWithEmail(email.trim(), password)) {
                    is AuthActionResult.Success -> {
                        result.user?.let { _sessionState.value = AuthSessionState.Authenticated(it) }
                        result.message?.let { _statusBanner.value = it }
                        onAuthenticated()
                    }
                    AuthActionResult.Cancelled -> Unit
                    is AuthActionResult.Failure -> {
                        _formError.value = result.message
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun signUpWithEmail(
        fullName: String,
        email: String,
        password: String,
        confirmPassword: String,
        onAuthenticated: () -> Unit = {}
    ) {
        if (_isBusy.value) return
        val nameError = AuthValidator.validateFullName(fullName)
        if (nameError != null) {
            _formError.value = nameError
            return
        }
        val emailError = AuthValidator.validateEmail(email)
        if (emailError != null) {
            _formError.value = emailError
            return
        }
        val passwordError = AuthValidator.validateStrongPassword(password)
        if (passwordError != null) {
            _formError.value = passwordError
            return
        }
        val confirmError = AuthValidator.validateConfirmPassword(password, confirmPassword)
        if (confirmError != null) {
            _formError.value = confirmError
            return
        }

        _isBusy.value = true
        _formError.value = null
        viewModelScope.launch {
            try {
                when (val result = repository.signUpWithEmail(fullName.trim(), email.trim(), password)) {
                    is AuthActionResult.Success -> {
                        result.user?.let { _sessionState.value = AuthSessionState.Authenticated(it) }
                        result.message?.let { _statusBanner.value = it }
                        onAuthenticated()
                    }
                    AuthActionResult.Cancelled -> Unit
                    is AuthActionResult.Failure -> {
                        _formError.value = result.message
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun sendPasswordReset(email: String, onSent: (String) -> Unit = {}) {
        if (_isBusy.value) return
        val emailError = AuthValidator.validateEmail(email)
        if (emailError != null) {
            _formError.value = emailError
            return
        }

        _isBusy.value = true
        _formError.value = null
        viewModelScope.launch {
            try {
                when (val result = repository.sendPasswordResetEmail(email.trim())) {
                    is AuthActionResult.Success -> {
                        val msg = result.message
                            ?: "If an account exists for that email address, password reset instructions have been sent."
                        _statusBanner.value = msg
                        onSent(msg)
                    }
                    AuthActionResult.Cancelled -> Unit
                    is AuthActionResult.Failure -> {
                        _formError.value = result.message
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun logout(onLoggedOut: () -> Unit = {}) {
        if (_isBusy.value) return
        _isBusy.value = true
        _formError.value = null
        _requiresRecentLoginForDelete.value = false
        viewModelScope.launch {
            try {
                when (val result = repository.signOut()) {
                    is AuthActionResult.Success -> {
                        _sessionState.value = AuthSessionState.Unauthenticated
                        result.message?.let { _statusBanner.value = it }
                        onLoggedOut()
                    }
                    AuthActionResult.Cancelled -> Unit
                    is AuthActionResult.Failure -> {
                        _formError.value = result.message
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteAccount(onDeleted: () -> Unit = {}) {
        if (_isBusy.value) return
        _isBusy.value = true
        _formError.value = null
        _requiresRecentLoginForDelete.value = false
        viewModelScope.launch {
            try {
                when (val result = repository.deleteAccount()) {
                    is AuthActionResult.Success -> {
                        _sessionState.value = AuthSessionState.Unauthenticated
                        result.message?.let { _statusBanner.value = it }
                        onDeleted()
                    }
                    AuthActionResult.Cancelled -> Unit
                    is AuthActionResult.Failure -> {
                        _requiresRecentLoginForDelete.value = result.requiresRecentLogin
                        _formError.value = result.message
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun updateDisplayName(
        displayName: String,
        onSuccess: (AuthUserProfile) -> Unit = {},
        onFailure: (String) -> Unit = {}
    ) {
        val cleanName = displayName.trim()
        val nameError = AuthValidator.validateFullName(cleanName)
        if (nameError != null) {
            _formError.value = nameError
            onFailure(nameError)
            return
        }
        if (_isBusy.value) return
        _isBusy.value = true
        _formError.value = null
        viewModelScope.launch {
            try {
                when (val result = repository.updateDisplayName(cleanName)) {
                    is AuthActionResult.Success -> {
                        val updated = result.user
                        if (updated != null) {
                            _sessionState.value = AuthSessionState.Authenticated(updated)
                            onSuccess(updated)
                        }
                        result.message?.let { _statusBanner.value = it }
                    }
                    AuthActionResult.Cancelled -> Unit
                    is AuthActionResult.Failure -> {
                        _formError.value = result.message
                        onFailure(result.message)
                    }
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun clearFormError() {
        _formError.value = null
    }

    fun consumeStatusBanner() {
        _statusBanner.value = null
    }
}
