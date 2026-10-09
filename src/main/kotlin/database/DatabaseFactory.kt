package com.apols.database

import com.apols.config.AppConfig
import com.apols.database.models.AdminStats
import com.apols.database.models.Businesses
import com.apols.database.models.Messages
import com.apols.database.models.Notifications
import com.apols.database.models.Payments
import com.apols.database.models.Properties
import com.apols.database.models.PropertyImages
import com.apols.database.models.UserRole
import com.apols.database.models.Users
import com.apols.database.models.ViewingSchedules
import com.apols.utils.PasswordHasher
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import org.jetbrains.exposed.v1.core.StdOutSqlLogger
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.experimental.newSuspendedTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

@Suppress("Deprecation")
object DatabaseFactory {
    fun init() {
        Database.connect("jdbc:h2:mem:test;DB_CLOSE_DELAY=-1", driver = "org.h2.Driver")

        transaction {
            addLogger(StdOutSqlLogger)

            // Create all tables
            SchemaUtils.createMissingTablesAndColumns(
                Users,
                Businesses,
                Properties,
                PropertyImages,
                ViewingSchedules,
                Messages,
                Notifications,
                Payments,
                AdminStats
            )

            // Create admin user if not exists
            val adminExists = Users.selectAll().where { Users.role eq UserRole.ADMIN }.count() > 0
            if (!adminExists) {
                Users.insert {
                    it[email] = "admin@realestate.com"
                    it[passwordHash] = PasswordHasher.hash("admin123")
                    it[firstName] = "Admin"
                    it[lastName] = "User"
                    it[role] = UserRole.ADMIN
                    it[isVerified] = true
                }
                println("Admin user created: admin@realestate.com / admin123")
            }
        }
    }

    private fun hikari(): HikariDataSource {
        val config = HikariConfig()
        config.driverClassName = AppConfig.dbDriver
        config.jdbcUrl = AppConfig.dbUrl
        config.username = AppConfig.dbUser
        config.password = AppConfig.dbPassword
        config.maximumPoolSize = 10
        config.isAutoCommit = false
        config.transactionIsolation = "TRANSACTION_REPEATABLE_READ"
        config.validate()

        return HikariDataSource(config)
    }

    suspend fun <T> dbQuery(block: suspend () -> T): T =
        newSuspendedTransaction(Dispatchers.IO) {
            block()
        }
}
