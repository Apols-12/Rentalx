package com.apols.features.auth

import com.apols.config.AppConfig
import com.apols.database.models.UserRole
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.exceptions.JWTVerificationException
import com.auth0.jwt.interfaces.DecodedJWT
import java.util.Date

class JwtConfig {
    private val algorithm = Algorithm.HMAC256(AppConfig.jwtSecret)

    fun generateToken(userId: Int, role: UserRole): String {
        return JWT.create()
            .withSubject("Authentication")
            .withIssuer(AppConfig.jwtIssuer)
            .withAudience(AppConfig.jwtAudience)
            .withClaim("userId", userId)
            .withClaim("role", role.name)
            .withExpiresAt(Date(System.currentTimeMillis() + 7 * 24 * 60 * 60 * 1000)) // 7 days
            .sign(algorithm)
    }

    fun verifyToken(token: String): DecodedJWT? {
        return try {
            JWT.require(algorithm)
                .withIssuer(AppConfig.jwtIssuer)
                .build()
                .verify(token)
        } catch (e: JWTVerificationException) {
            null
        }
    }
}
