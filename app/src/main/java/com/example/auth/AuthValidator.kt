package com.example.auth

/**
 * Pure Kotlin validation rules for VEYRA Browser authentication forms.
 * Keeps input validation deterministic, testable, and free of Android framework dependencies.
 */
object AuthValidator {

    private val emailRegex = Regex(
        pattern = "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"
    )

    const val MIN_PASSWORD_LENGTH = 8
    const val MAX_NAME_LENGTH = 80
    const val MAX_EMAIL_LENGTH = 254

    fun validateEmail(rawEmail: String): String? {
        val email = rawEmail.trim()
        if (email.isEmpty()) return "Email address is required."
        if (email.length > MAX_EMAIL_LENGTH) return "Email address is too long."
        if (!emailRegex.matches(email)) return "Enter a valid email address."
        return null
    }

    fun validateLoginPassword(password: String): String? {
        if (password.isBlank()) return "Password is required."
        return null
    }

    fun validateFullName(rawName: String): String? {
        val name = rawName.trim()
        if (name.isEmpty()) return "Full name is required."
        if (name.length < 2) return "Enter at least 2 characters for your name."
        if (name.length > MAX_NAME_LENGTH) return "Name must be under $MAX_NAME_LENGTH characters."
        return null
    }

    fun validateStrongPassword(password: String): String? {
        if (password.isEmpty()) return "Password is required."
        if (password.length < MIN_PASSWORD_LENGTH) {
            return "Password must be at least $MIN_PASSWORD_LENGTH characters."
        }
        val hasLetter = password.any { it.isLetter() }
        val hasDigit = password.any { it.isDigit() }
        if (!hasLetter || !hasDigit) {
            return "Password must include at least one letter and one number."
        }
        return null
    }

    fun validateConfirmPassword(password: String, confirmPassword: String): String? {
        if (confirmPassword.isEmpty()) return "Please confirm your password."
        if (password != confirmPassword) return "Passwords do not match."
        return null
    }
}
