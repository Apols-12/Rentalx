package com.apols.features.auth

import at.favre.lib.crypto.bcrypt.BCrypt
import com.apols.config.AppConfig
import com.apols.database.DatabaseFactory
import com.apols.database.DatabaseFactory.dbQuery
import com.apols.database.models.Businesses
import com.apols.database.models.SubscriptionPlan
import com.apols.database.models.UserRole
import com.apols.database.models.Users
import com.apols.di.ServiceModule
import com.apols.utils.EmailService
import database.models.AuthResponse
import database.models.LoginRequest
import database.models.LoginResponse
import database.models.RegisterRequest
import database.models.UpdateUserRequest
import database.models.UserResponse
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDateTime
import java.util.UUID

class AuthService(private val emailService: EmailService) {

    suspend fun register(request: RegisterRequest): AuthResponse {
        return dbQuery {
            // Validate email
            if (!isValidEmail(request.email)) {
                return@dbQuery AuthResponse(false, "Invalid email format")
            }

            // Check if user exists
            val existingUser = Users.selectAll().where { Users.email eq request.email }.singleOrNull()
            if (existingUser != null) {
                return@dbQuery AuthResponse(false, "User with this email already exists")
            }

            // Validate role
            val role = try {
                UserRole.valueOf(request.role.uppercase())
            } catch (e: IllegalArgumentException) {
                return@dbQuery AuthResponse(false, "Invalid role. Must be CLIENT or BUSINESS")
            }

            // Hash password
            val passwordHash = BCrypt.withDefaults().hashToString(12, request.password.toCharArray())

            // Create verification token
            val verificationToken = UUID.randomUUID().toString()

            // Create user
            val userId = Users.insert {
                it[Users.email] = request.email
                it[Users.passwordHash] = passwordHash
                it[Users.firstName] = request.firstName
                it[Users.lastName] = request.lastName
                it[Users.phone] = request.phone
                it[Users.role] = role
                it[Users.verificationToken] = verificationToken
            } get Users.id

            var businessId: Int? = null

            // If business role, create business record
            if (role == UserRole.BUSINESS) {
                if (request.businessName.isNullOrEmpty()) {
                    return@dbQuery AuthResponse(false, "Business name is required for business accounts")
                }

                val now = LocalDateTime.now()
                val trialEnd = now.plusDays(AppConfig.freeTrialDays.toLong())

                businessId = Businesses.insert {
                    it[Businesses.userId] = userId
                    it[Businesses.businessName] = request.businessName
                    it[Businesses.subscriptionPlan] = SubscriptionPlan.FREE
                    it[Businesses.subscriptionStart] = now
                    it[Businesses.subscriptionEnd] = trialEnd
                } get Businesses.id
            }

            // Send verification email
            emailService.sendVerificationEmail(request.email, verificationToken)

            AuthResponse(
                success = true,
                message = "Registration successful. Please check your email to verify your account.",
                data = mapOf("userId" to userId.toString(), "businessId" to businessId.toString())
            )
        }
    }

    suspend fun login(request: LoginRequest): LoginResponse {
        return DatabaseFactory.dbQuery {
            val user = Users.selectAll().where { Users.email eq request.email }.singleOrNull()
                ?: throw AuthException("Invalid email or password")

            // Check if email is verified
            if (!user[Users.isVerified]) {
                throw AuthException("Please verify your email first")
            }

            // Verify password
            val isValid = BCrypt.verifyer().verify(
                request.password.toCharArray(),
                user[Users.passwordHash]
            ).verified

            if (!isValid) {
                throw AuthException("Invalid email or password")
            }

            // Generate JWT token
            val token = ServiceModule.jwtConfig.generateToken(user[Users.id], user[Users.role])

            // Get business info if user is business
            var businessId: Int? = null
            var businessName: String? = null

            if (user[Users.role] == UserRole.BUSINESS) {
                val business = Businesses.selectAll().where { Businesses.userId eq user[Users.id] }.singleOrNull()
                businessId = business?.get(Businesses.id)
                businessName = business?.get(Businesses.businessName)
            }

            LoginResponse(
                success = true,
                token = token,
                user = UserResponse(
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
    }

    suspend fun verifyEmail(token: String): Boolean {
        return DatabaseFactory.dbQuery {
            val user = Users.selectAll().where { Users.verificationToken eq token }.singleOrNull()
                ?: return@dbQuery false

            Users.update({ Users.id eq user[Users.id] }) {
                it[Users.isVerified] = true
                it[Users.verificationToken] = null
            }

            true
        }
    }

    suspend fun forgotPassword(email: String): Boolean {
        return DatabaseFactory.dbQuery {
            val user = Users.selectAll().where { Users.email eq email }.singleOrNull()
                ?: return@dbQuery true // Don't reveal if user exists

            val resetToken = UUID.randomUUID().toString()
            val expiry = LocalDateTime.now().plusHours(24)

            Users.update({ Users.id eq user[Users.id] }) {
                it[Users.resetToken] = resetToken
                it[Users.resetTokenExpiry] = expiry
            }

            emailService.sendPasswordResetEmail(email, resetToken)
            true
        }
    }

    suspend fun resetPassword(token: String, newPassword: String): Boolean {
        return DatabaseFactory.dbQuery {
            val user = Users.selectAll().where {
                (Users.resetToken eq token) and
                        (Users.resetTokenExpiry greater LocalDateTime.now())
            }.singleOrNull()
                ?: return@dbQuery false

            val passwordHash = BCrypt.withDefaults().hashToString(12, newPassword.toCharArray())

            Users.update({ Users.id eq user[Users.id] }) {
                it[Users.passwordHash] = passwordHash
                it[Users.resetToken] = null
                it[Users.resetTokenExpiry] = null
            }

            true
        }
    }

    suspend fun changePassword(userId: Int, currentPassword: String, newPassword: String): Boolean {
        return DatabaseFactory.dbQuery {
            val user = Users.selectAll().where { Users.id eq userId }.singleOrNull()
                ?: return@dbQuery false

            // Verify current password
            val isValid = BCrypt.verifyer().verify(
                currentPassword.toCharArray(),
                user[Users.passwordHash]
            ).verified

            if (!isValid) {
                return@dbQuery false
            }

            // Hash new password
            val passwordHash = BCrypt.withDefaults().hashToString(12, newPassword.toCharArray())

            Users.update({ Users.id eq userId }) {
                it[Users.passwordHash] = passwordHash
            }

            true
        }
    }

    suspend fun findUserById(id: Int): UserResponse? = dbQuery {
            val user = Users.selectAll().where { Users.id eq id }.singleOrNull() ?: return@dbQuery null

            var businessId: Int? = null
            var businessName: String? = null

            if (user[Users.role] == UserRole.BUSINESS) {
                val business = Businesses.selectAll().where {
                    Businesses.userId eq id
                }.singleOrNull()
                businessId = business?.get(Businesses.id)
                businessName = business?.get(Businesses.businessName)
            }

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
    }


    suspend fun findUserByEmail(email: String): UserResponse? = dbQuery {
        val user = Users.selectAll().where { Users.email eq email }.singleOrNull() ?: return@dbQuery null

        var businessId: Int? = null
        var businessName: String? = null

        if (user[Users.role] == UserRole.BUSINESS) {
            val business = Businesses.selectAll().where {
                Businesses.userId eq user[Users.id]
            }.singleOrNull()
            businessId = business?.get(Businesses.id)
            businessName = business?.get(Businesses.businessName)
        }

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

    }

    suspend fun updateUser(userUpdate: UpdateUserRequest): UserResponse? = dbQuery {
        Users.update({ Users.id eq userUpdate.id }) {
            userUpdate.firstName?.let { firstName -> it[Users.firstName] = firstName }
            userUpdate.lastName?.let { lastName -> it[Users.lastName] = lastName }
            userUpdate.phone?.let { phone -> it[Users.phone] = phone }
            it[phone] = userUpdate.phone
            it[updatedAt] = LocalDateTime.now()
        }

        val user = Users.selectAll().where { Users.id eq userUpdate.id }.singleOrNull() ?: return@dbQuery null

        var businessId: Int? = null
        var businessName: String? = null

        if (user[Users.role] == UserRole.BUSINESS) {
            val business = Businesses.selectAll().where {
                Businesses.userId eq userUpdate.id
            }.singleOrNull()
            businessId = business?.get(Businesses.id)
            businessName = business?.get(Businesses.businessName)
        }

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
    }


    private fun isValidEmail(email: String): Boolean {
        val emailRegex = "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\$"
        return email.matches(emailRegex.toRegex())
    }
}

class AuthException(message: String) : Exception(message)
