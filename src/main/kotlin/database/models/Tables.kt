package com.apols.database.models

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.IntIdTable
import org.jetbrains.exposed.v1.core.dao.id.UUIDTable
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.javatime.datetime
import java.time.LocalDateTime

object Users : Table("users") {
    val id = integer("id").autoIncrement()
    val email = varchar("email", 255).uniqueIndex()
    val passwordHash = varchar("password_hash", 255)
    val firstName = varchar("first_name", 100)
    val lastName = varchar("last_name", 100)
    val phone = varchar("phone", 20).nullable()
    val role = enumeration("role", UserRole::class)
    val isVerified = bool("is_verified").default(false)
    val verificationToken = varchar("verification_token", 255).nullable()
    val resetToken = varchar("reset_token", 255).nullable()
    val resetTokenExpiry = datetime("reset_token_expiry").nullable()
    val createdAt = datetime("created_at").clientDefault { LocalDateTime.now() }
    val updatedAt = datetime("updated_at").clientDefault { LocalDateTime.now() }

    override val primaryKey = PrimaryKey(id)
}

enum class UserRole {
    CLIENT, BUSINESS, ADMIN
}

object Businesses : Table("businesses") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id)
    val businessName = varchar("business_name", 255)
    val description = text("description").nullable()
    val licenseNumber = varchar("license_number", 100).nullable()
    val taxId = varchar("tax_id", 100).nullable()
    val isVerified = bool("is_verified").default(false)
    val verificationBadge = bool("verification_badge").default(false)
    val subscriptionPlan = enumeration("subscription_plan", SubscriptionPlan::class).default(SubscriptionPlan.FREE)
    val subscriptionStart = datetime("subscription_start").nullable()
    val subscriptionEnd = datetime("subscription_end").nullable()
    val priorityLevel = integer("priority_level").default(0)
    val createdAt = datetime("created_at").clientDefault { LocalDateTime.now() }

    override val primaryKey = PrimaryKey(id)
}

enum class SubscriptionPlan {
    FREE, PRO
}

object Properties : Table("properties") {
    val id = integer("id").autoIncrement()
    val businessId = integer("business_id").references(Businesses.id)
    val title = varchar("title", 255)
    val description = text("description")
    val propertyType = enumeration("property_type", PropertyType::class)
    val listingType = enumeration("listing_type", ListingType::class)
    val price = double("price")
    val currency = varchar("currency", 3).default("XAF")
    val latitude = double("latitude")
    val longitude = double("longitude")
    val address = varchar("address", 500)
    val city = varchar("city", 100)
    val country = varchar("country", 100)
    val bedrooms = integer("bedrooms").nullable()
    val bathrooms = integer("bathrooms").nullable()
    val area = double("area").nullable()
    val areaUnit = varchar("area_unit", 20).nullable()
    val amenities = text("amenities").nullable()
    val isActive = bool("is_active").default(true)
    val isFeatured = bool("is_featured").default(false)
    val viewCount = integer("view_count").default(0)
    val createdAt = datetime("created_at").clientDefault { LocalDateTime.now() }
    val updatedAt = datetime("updated_at").clientDefault { LocalDateTime.now() }

    override val primaryKey = PrimaryKey(id)
}

enum class PropertyType {
    HOUSE, APARTMENT, HOTEL, LAND, COMMERCIAL, VACATION_HOME
}

enum class ListingType {
    RENT, SALE, LEASE
}

object PropertyImages : Table("property_images") {
    val id = integer("id").autoIncrement()
    val propertyId = integer("property_id").references(Properties.id)
    val imageUrl = varchar("image_url", 500)
    val thumbnailUrl = varchar("thumbnail_url", 500).nullable()
    val isPrimary = bool("is_primary").default(false)
    val uploadOrder = integer("upload_order").default(0)
    val createdAt = datetime("created_at").clientDefault { LocalDateTime.now() }

    override val primaryKey = PrimaryKey(id)
}

object ViewingSchedules : Table("viewing_schedules") {
    val id = integer("id").autoIncrement()
    val propertyId = integer("property_id").references(Properties.id)
    val clientId = integer("client_id").references(Users.id)
    val scheduledDate = datetime("scheduled_date")
    val status = enumeration("status", ViewingStatus::class).default(ViewingStatus.PENDING)
    val notes = text("notes").nullable()
    val createdAt = datetime("created_at").clientDefault { LocalDateTime.now() }
    val updatedAt = datetime("updated_at").clientDefault { LocalDateTime.now() }

    override val primaryKey = PrimaryKey(id)
}

enum class ViewingStatus {
    PENDING, CONFIRMED, CANCELLED, COMPLETED
}

object Messages : Table("messages") {
    val id = integer("id").autoIncrement()
    val senderId = integer("sender_id").references(Users.id)
    val receiverId = integer("receiver_id").references(Users.id)
    val propertyId = integer("property_id").references(Properties.id).nullable()
    val message = text("message")
    val isRead = bool("is_read").default(false)
    val createdAt = datetime("created_at").clientDefault { LocalDateTime.now() }

    override val primaryKey = PrimaryKey(id)
}

object Notifications : Table("notifications") {
    val id = integer("id").autoIncrement()
    val userId = integer("user_id").references(Users.id)
    val type = enumeration("type", NotificationType::class)
    val title = varchar("title", 255)
    val message = text("message")
    val data = text("data").nullable()
    val isRead = bool("is_read").default(false)
    val createdAt = datetime("created_at").clientDefault { LocalDateTime.now() }

    override val primaryKey = PrimaryKey(id)
}

enum class NotificationType {
    NEW_MESSAGE, VIEWING_SCHEDULED, VIEWING_CONFIRMED, VIEWING_CANCELLED,
    PAYMENT_SUCCESS, PAYMENT_FAILED, PROPERTY_VERIFIED, BUSINESS_VERIFIED
}

object Payments : Table("payments") {
    val id = integer("id").autoIncrement()
    val businessId = integer("business_id").references(Businesses.id)
    val amount = decimal("amount", 10, 2)
    val currency = varchar("currency", 3).default("XAF")
    val paymentMethod = varchar("payment_method", 50)
    val transactionId = varchar("transaction_id", 255).uniqueIndex()
    val status = enumeration("status", PaymentStatus::class)
    val airtelTransactionId = varchar("airtel_transaction_id", 255).nullable()
    val subscriptionPlan = enumeration("subscription_plan", SubscriptionPlan::class)
    val subscriptionDuration = integer("subscription_duration")
    val metadata = text("metadata").nullable()
    val createdAt = datetime("created_at").clientDefault { LocalDateTime.now() }

    override val primaryKey = PrimaryKey(id)
}

enum class PaymentStatus {
    PENDING, SUCCESS, FAILED, REFUNDED
}

object AdminStats : Table("admin_stats") {
    val id = integer("id").autoIncrement()
    val date = date("date").uniqueIndex()
    val totalUsers = integer("total_users").default(0)
    val totalBusinesses = integer("total_businesses").default(0)
    val totalProperties = integer("total_properties").default(0)
    val totalPayments = integer("total_payments").default(0)
    val totalRevenue = double("total_revenue").default(0.00)
    val platformFree = bool("platform_free").default(false)

    override val primaryKey = PrimaryKey(id)
}


object SupportTickets : IntIdTable("support_tickets") {
    val userId = reference("user_id", Users.id, ReferenceOption.CASCADE)
    val title = varchar("title", 255)
    val description = text("description")
    val status = varchar("status", 50).default("open") // open, in_progress, resolved
    val createdAt = datetime("created_at").default(LocalDateTime.now())
    val updatedAt = datetime("updated_at").default(LocalDateTime.now())
}

object TicketReplies : IntIdTable("ticket_replies") {
    val ticketId = reference("ticket_id", SupportTickets.id, ReferenceOption.CASCADE)
    val userId = reference("user_id", Users.id, ReferenceOption.CASCADE)
    val message = text("message")
    val isAdminReply = bool("is_admin_reply").default(false)
    val createdAt = datetime("created_at").default(LocalDateTime.now())
}