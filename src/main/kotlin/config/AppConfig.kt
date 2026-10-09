package com.apols.config


object AppConfig {

    // Database
    val dbUrl = "jdbc:postgresql://localhost:1025/localplatform"
    val dbDriver = "org.postgresql.Driver"
    val dbUser = "postgres"
    val dbPassword = "postgres"

    // JWT
    val jwtSecret = "your-super-secret-jwt-key-change-this-in-production"
    val jwtIssuer = "local-platform"
    val jwtAudience = "Access to the platform"
    val jwtRealm = "local-platform-users"

    // Uploads
    val uploadDir = "uploads"

    // Airtel Money
    val airtelApiUrl = "https://openapi.airtel.africa"
    val airtelMerchantId = "your-merchant-id"
    val airtelApiKey = "your-api-key"
    val airtelApiSecret = "your-api-secret"
    val airtelCurrency = "XAF"

    // Subscription
    val freeTrialDays = 30
    val proMonthlyPrice = 5000.0
}
