package com.apols.utils

object Validation {

    fun validateEmail(email: String): Boolean {
        val emailRegex = "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\$"
        return email.matches(emailRegex.toRegex())
    }

    fun validatePassword(password: String): Boolean {
        return password.length >= 8
    }

    fun validatePhone(phone: String): Boolean {
        // Basic phone validation
        return phone.matches(Regex("^\\+?[0-9]{10,15}\$"))
    }

    fun validateCoordinates(latitude: Double, longitude: Double): Boolean {
        return latitude in -90.0..90.0 && longitude in -180.0..180.0
    }
}
