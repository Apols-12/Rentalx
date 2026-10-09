package com.apols.features.auth

import com.apols.database.DatabaseFactory
import com.apols.database.models.Businesses
import com.apols.database.models.UserRole
import com.apols.database.models.Users
import com.apols.utils.Validation.validateEmail
import com.apols.utils.Validation.validatePassword
import database.models.AuthResponse
import database.models.ChangePasswordRequest
import database.models.ForgotPasswordRequest
import database.models.LoginRequest
import database.models.RegisterRequest
import database.models.ResetPasswordRequest
import database.models.UserResponse
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class AuthController(private val authService: AuthService) {
    fun configureRoutes(route: Route) {
        route.route("/api/auth") {
            // Register
            post("/register") {
                try {
                    val request = call.receive<RegisterRequest>()

                    // Validation
                    if (!validateEmail(request.email)) {
                        call.respond(
                            HttpStatusCode.BadRequest,
                            AuthResponse(false, "Invalid email format")
                        )
                        return@post
                    }

                    if (!validatePassword(request.password)) {
                        call.respond(HttpStatusCode.BadRequest,
                            AuthResponse(false, "Password must be at least 8 characters"))
                        return@post
                    }

                    if (request.firstName.isBlank() || request.lastName.isBlank()) {
                        call.respond(HttpStatusCode.BadRequest,
                            AuthResponse(false, "First name and last name are required"))
                        return@post
                    }

                    val response = authService.register(request)

                    if (response.success) {
                        call.respond(HttpStatusCode.Created, response)
                    } else {
                        call.respond(HttpStatusCode.BadRequest, response)
                    }
                } catch (e: Exception) {
                    call.respond(HttpStatusCode.BadRequest,
                        AuthResponse(false, "Registration failed: ${e.message}"))
                }
            }

            // Login
            post("/login") {
                try {
                    val request = call.receive<LoginRequest>()
                    val response = authService.login(request)
                    call.respond(response)
                } catch (e: AuthException) {
                    call.respond(HttpStatusCode.Unauthorized,
                        AuthResponse(false, e.message ?: "Login failed"))
                } catch (e: Exception) {
                    call.respond(HttpStatusCode.BadRequest,
                        AuthResponse(false, "Login failed: ${e.message}"))
                }
            }

            // Verify email
            get("/verify-email") {
                val token = call.request.queryParameters["token"]
                if (token.isNullOrEmpty()) {
                    call.respond(HttpStatusCode.BadRequest, "Token is required")
                    return@get
                }

                val success = authService.verifyEmail(token)
                if (success) {
                    call.respondText("Email verified successfully. You can now login.")
                } else {
                    call.respond(HttpStatusCode.BadRequest, "Invalid or expired token")
                }
            }

            // Forgot password
            post("/forgot-password") {
                try {
                    val request = call.receive<ForgotPasswordRequest>()
                    authService.forgotPassword(request.email)
                    call.respond(AuthResponse(true, "If email exists, reset instructions sent"))
                } catch (e: Exception) {
                    call.respond(HttpStatusCode.BadRequest,
                        AuthResponse(false, "Failed to process request: ${e.message}"))
                }
            }

            // Reset password
            post("/reset-password") {
                try {
                    val request = call.receive<ResetPasswordRequest>()

                    if (!validatePassword(request.newPassword)) {
                        call.respond(HttpStatusCode.BadRequest,
                            AuthResponse(false, "Password must be at least 8 characters"))
                        return@post
                    }

                    val success = authService.resetPassword(request.token, request.newPassword)
                    if (success) {
                        call.respond(AuthResponse(true, "Password reset successful"))
                    } else {
                        call.respond(HttpStatusCode.BadRequest,
                            AuthResponse(false, "Invalid or expired token"))
                    }
                } catch (e: Exception) {
                    call.respond(HttpStatusCode.BadRequest,
                        AuthResponse(false, "Failed to reset password: ${e.message}"))
                }
            }

            // Change password (authenticated)
            authenticate {
                post("/change-password") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@post call.respond(HttpStatusCode.Unauthorized)

                        val request = call.receive<ChangePasswordRequest>()

                        if (!validatePassword(request.newPassword)) {
                            call.respond(HttpStatusCode.BadRequest,
                                AuthResponse(false, "Password must be at least 8 characters"))
                            return@post
                        }

                        val success = authService.changePassword(
                            userId,
                            request.currentPassword,
                            request.newPassword
                        )

                        if (success) {
                            call.respond(AuthResponse(true, "Password changed successfully"))
                        } else {
                            call.respond(HttpStatusCode.BadRequest,
                                AuthResponse(false, "Current password is incorrect"))
                        }
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            AuthResponse(false, "Failed to change password: ${e.message}"))
                    }
                }
            }

            // Get current user
            authenticate {
                get("/me") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        DatabaseFactory.dbQuery {
                            val user = Users.selectAll().where { Users.id eq userId }.singleOrNull()
                                ?: return@dbQuery call.respond(HttpStatusCode.NotFound)

                            var businessId: Int? = null
                            var businessName: String? = null

                            if (user[Users.role] == UserRole.BUSINESS) {
                                val business = Businesses.selectAll().where {
                                    Businesses.userId eq userId
                                }.singleOrNull()
                                businessId = business?.get(Businesses.id)
                                businessName = business?.get(Businesses.businessName)
                            }

                            call.respond(
                                UserResponse(
                                    id = user[Users.id],
                                    email = user[Users.email],
                                    firstName = user[Users.firstName],
                                    lastName = user[Users.lastName],
                                    role = user[Users.role],
                                    phone = user[Users.phone],
                                    isVerified = user[Users.isVerified],
                                    businessId = businessId,
                                    businessName = businessName
                                )
                            )
                        }
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            AuthResponse(false, "Failed to get user: ${e.message}"))
                    }
                }
            }
        }
    }
}
