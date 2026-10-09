package database.models

import com.apols.database.models.UserRole
import kotlinx.serialization.*

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val firstName: String,
    val lastName: String,
    val phone: String? = null,
    val role: String,
    val businessName: String? = null
)

@Serializable
data class LoginRequest(
    val email: String,
    val password: String
)

@Serializable
data class ForgotPasswordRequest(
    val email: String
)

@Serializable
data class ResetPasswordRequest(
    val token: String,
    val newPassword: String
)

@Serializable
data class ChangePasswordRequest(
    val currentPassword: String,
    val newPassword: String
)

@Serializable
data class AuthResponse(
    val success: Boolean,
    val message: String,
    val data: Map<String, String> = emptyMap()
)

@Serializable
data class LoginResponse(
    val success: Boolean,
    val token: String,
    val user: UserResponse
)

@Serializable
data class UserResponse(
    val id: Int,
    val email: String,
    val firstName: String,
    val lastName: String,
    val role: UserRole,
    val phone: String?,
    val isVerified: Boolean,
    val businessId: Int? = null,
    val businessName: String? = null
)

@Serializable
data class UpdateUserRequest (
    val id: Int,
    val firstName: String? = null,
    val lastName: String? = null,
    val phone: String? = null,
    val businessName: String? = null
)