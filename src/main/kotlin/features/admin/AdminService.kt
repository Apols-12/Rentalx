package com.apols.features.admin

import com.apols.database.DatabaseFactory
import com.apols.database.models.AdminStats
import com.apols.database.models.Businesses
import com.apols.database.models.ListingType
import com.apols.database.models.NotificationType
import com.apols.database.models.PaymentStatus
import com.apols.database.models.Payments
import com.apols.database.models.Properties
import com.apols.database.models.PropertyType
import com.apols.database.models.SubscriptionPlan
import com.apols.database.models.UserRole
import com.apols.database.models.Users
import com.apols.features.notification.NotificationService
import kotlinx.serialization.*
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.sum
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.math.BigDecimal
import java.time.LocalDate

@Serializable
data class DashboardStats(
    val date: String,
    val totalUsers: Long,
    val totalBusinesses: Long,
    val activeBusinesses: Long,
    val totalProperties: Long,
    val activeProperties: Long,
    val totalPayments: Long,
    val totalRevenue: Double,
    val todayUsers: Long,
    val todayBusinesses: Long,
    val todayProperties: Long,
    val todayPayments: Long,
    val todayRevenue: Double,
    val platformFree: Boolean
)

@Serializable
data class VerificationList(
    val businesses: List<PendingBusiness>,
    val properties: List<PendingProperty>
)

@Serializable
data class PendingBusiness(
    val id: Int,
    val businessName: String,
    val userId: Int,
    val userEmail: String,
    val userName: String,
    val createdAt: String,
    val licenseNumber: String?,
    val taxId: String?
)

@Serializable
data class PendingProperty(
    val id: Int,
    val title: String,
    val businessId: Int,
    val businessName: String,
    val propertyType: PropertyType,
    val listingType: ListingType,
    val price: Double,
    val createdAt: String
)

@Serializable
data class VerifyRequest(
    val approve: Boolean,
    val notes: String? = null
)

@Serializable
data class ToggleFreeRequest(
    val free: Boolean,
    val endDate: String? = null // ISO date format
)

class AdminService(private val notificationService: NotificationService) {

    suspend fun getDashboardStats(): DashboardStats {
        return DatabaseFactory.dbQuery {
            val today = LocalDate.now()

            // Update or create today's stats
            updateDailyStats(today)

            // Get today's stats
            val todayStats = AdminStats.selectAll().where { AdminStats.date eq today }.singleOrNull()

            // Get overall stats
            val totalUsers = Users.selectAll().count()
            val totalBusinesses = Businesses.selectAll().count()
            val activeBusinesses = Businesses.selectAll().where { Businesses.isVerified eq true }.count()
            val totalProperties = Properties.selectAll().count()
            val activeProperties = Properties.selectAll().where { Properties.isActive eq true }.count()
            val totalPayments = Payments.selectAll().where { Payments.status eq PaymentStatus.SUCCESS }.count()
            val totalRevenue = Payments
                .selectAll().where { Payments.status eq PaymentStatus.SUCCESS }
                .single()[Payments.amount.sum()] ?: BigDecimal.ZERO

            DashboardStats(
                date = today.toString(),
                totalUsers = totalUsers,
                totalBusinesses = totalBusinesses,
                activeBusinesses = activeBusinesses,
                totalProperties = totalProperties,
                activeProperties = activeProperties,
                totalPayments = totalPayments,
                totalRevenue = totalRevenue.toDouble(),
                todayUsers = todayStats?.get(AdminStats.totalUsers)?.toLong() ?: 0,
                todayBusinesses = todayStats?.get(AdminStats.totalBusinesses)?.toLong() ?: 0,
                todayProperties = todayStats?.get(AdminStats.totalProperties)?.toLong() ?: 0,
                todayPayments = todayStats?.get(AdminStats.totalPayments)?.toLong() ?: 0,
                todayRevenue = todayStats?.get(AdminStats.totalRevenue) ?: 0.0,
                platformFree = todayStats?.get(AdminStats.platformFree) ?: false
            )
        }
    }

    suspend fun getPendingVerifications(): VerificationList {
        return DatabaseFactory.dbQuery {
            // Get pending businesses
            val pendingBusinesses = Businesses
                .join(Users, JoinType.INNER, Businesses.userId, Users.id)
                .selectAll().where { Businesses.isVerified eq false }
                .map { row ->
                    PendingBusiness(
                        id = row[Businesses.id],
                        businessName = row[Businesses.businessName],
                        userId = row[Businesses.userId],
                        userEmail = row[Users.email],
                        userName = "${row[Users.firstName]} ${row[Users.lastName]}",
                        createdAt = row[Businesses.createdAt].toString(),
                        licenseNumber = row[Businesses.licenseNumber],
                        taxId = row[Businesses.taxId]
                    )
                }

            // Get pending properties (properties from unverified businesses)
            val pendingProperties = Properties
                .join(Businesses, JoinType.INNER, Properties.businessId, Businesses.id)
                .selectAll().where { Businesses.isVerified eq false }
                .map { row ->
                    PendingProperty(
                        id = row[Properties.id],
                        title = row[Properties.title],
                        businessId = row[Properties.businessId],
                        businessName = row[Businesses.businessName],
                        propertyType = row[Properties.propertyType],
                        listingType = row[Properties.listingType],
                        price = row[Properties.price].toDouble(),
                        createdAt = row[Properties.createdAt].toString()
                    )
                }

            VerificationList(
                businesses = pendingBusinesses,
                properties = pendingProperties
            )
        }
    }

    suspend fun verifyBusiness(businessId: Int, approve: Boolean, notes: String? = null): Boolean {
        return DatabaseFactory.dbQuery {
            val business = Businesses.selectAll().where { Businesses.id eq businessId }.singleOrNull()
                ?: return@dbQuery false

            val status = if (approve) "verified" else "rejected"
            val verificationBadge = approve

            Businesses.update({ Businesses.id eq businessId }) {
                it[Businesses.isVerified] = approve
                it[Businesses.verificationBadge] = verificationBadge
            }

            // Notify business owner
            val userId = business[Businesses.userId]
            notificationService.createNotification(
                userId = userId,
                type = if (approve) NotificationType.BUSINESS_VERIFIED else NotificationType.BUSINESS_VERIFIED,
                title = if (approve) "Business Verified" else "Business Verification Rejected",
                message = if (approve)
                    "Congratulations! Your business has been verified."
                else
                    "Your business verification was rejected.${notes?.let { " Reason: $it" } ?: ""}",
                data = mapOf(
                    "businessId" to businessId.toString(),
                    "status" to status,
                    "notes" to notes
                )
            )

            true
        }
    }

    suspend fun verifyProperty(propertyId: Int, approve: Boolean, notes: String? = null): Boolean {
        return DatabaseFactory.dbQuery {
            val property = Properties.selectAll().where { Properties.id eq propertyId }.singleOrNull()
                ?: return@dbQuery false

            Properties.update({ Properties.id eq propertyId }) {
                it[Properties.isActive] = approve
            }

            // Get business owner
            val businessId = property[Properties.businessId]
            val business = Businesses.selectAll().where { Businesses.id eq businessId }.singleOrNull()
            business?.let {
                notificationService.createNotification(
                    userId = it[Businesses.userId],
                    type = NotificationType.PROPERTY_VERIFIED,
                    title = if (approve) "Property Approved" else "Property Rejected",
                    message = if (approve)
                        "Your property '${property[Properties.title]}' has been approved and is now visible to clients."
                    else
                        "Your property '${property[Properties.title]}' was rejected.${notes?.let { " Reason: $it" } ?: ""}",
                    data = mapOf(
                        "propertyId" to propertyId.toString(),
                        "propertyTitle" to property[Properties.title],
                        "status" to if (approve) "approved" else "rejected",
                        "notes" to notes
                    )
                )
            }

            true
        }
    }

    suspend fun togglePlatformFree(free: Boolean, endDate: LocalDate? = null): Boolean {
        return DatabaseFactory.dbQuery {
            val today = LocalDate.now()
            val effectiveEndDate = endDate ?: today.plusDays(7)

            AdminStats.update({ AdminStats.date eq today }) {
                it[AdminStats.platformFree] = free
            }

            // If making platform free, update all business subscriptions
            if (free) {
                Businesses.update {
                    it[Businesses.subscriptionEnd] = effectiveEndDate.atStartOfDay()
                }
            }

            true
        }
    }

    suspend fun getBusinesses(page: Int = 1, pageSize: Int = 20): Pair<List<BusinessDto>, Long> {
        return DatabaseFactory.dbQuery {
            val query = Businesses
                .join(Users, JoinType.INNER, Businesses.userId, Users.id).selectAll()

            val total = query.count()

            val businesses = query
                .orderBy(Businesses.createdAt to SortOrder.DESC)
                .limit(pageSize)
                .map { row ->
                    BusinessDto(
                        id = row[Businesses.id],
                        name = row[Businesses.businessName],
                        userId = row[Businesses.userId],
                        userEmail = row[Users.email],
                        userName = "${row[Users.firstName]} ${row[Users.lastName]}",
                        description = row[Businesses.description],
                        licenseNumber = row[Businesses.licenseNumber],
                        taxId = row[Businesses.taxId],
                        isVerified = row[Businesses.isVerified],
                        verificationBadge = row[Businesses.verificationBadge],
                        subscriptionPlan = row[Businesses.subscriptionPlan],
                        subscriptionStart = row[Businesses.subscriptionStart]?.toString(),
                        subscriptionEnd = row[Businesses.subscriptionEnd]?.toString(),
                        priorityLevel = row[Businesses.priorityLevel],
                        createdAt = row[Businesses.createdAt].toString()
                    )
                }

            businesses to total
        }
    }

    suspend fun getUsers(page: Int = 1, pageSize: Int = 20): Pair<List<UserDto>, Long> {
        return DatabaseFactory.dbQuery {
            val query = Users.selectAll()
            val total = query.count()

            val users = query
                .orderBy(Users.createdAt to SortOrder.DESC)
                .limit(pageSize)
                .map { row ->
                    UserDto(
                        id = row[Users.id],
                        email = row[Users.email],
                        firstName = row[Users.firstName],
                        lastName = row[Users.lastName],
                        phone = row[Users.phone],
                        role = row[Users.role],
                        isVerified = row[Users.isVerified],
                        createdAt = row[Users.createdAt].toString()
                    )
                }

            users to total
        }
    }

    private suspend fun updateDailyStats(date: LocalDate) {
        DatabaseFactory.dbQuery {
            val startOfDay = date.atStartOfDay()
            val endOfDay = date.plusDays(1).atStartOfDay()

            val todayUsers = Users.selectAll().where {
                (Users.createdAt greaterEq startOfDay) and (Users.createdAt lessEq endOfDay)
            }.count().toInt()

            val todayBusinesses = Businesses.selectAll().where {
                (Businesses.createdAt greaterEq startOfDay) and (Businesses.createdAt lessEq endOfDay)
            }.count().toInt()

            val todayProperties = Properties.selectAll().where {
                (Properties.createdAt greaterEq startOfDay) and (Properties.createdAt lessEq endOfDay)
            }.count().toInt()

            val todayPayments = Payments.selectAll().where {
                (Payments.createdAt greaterEq startOfDay) and (Payments.createdAt lessEq endOfDay) and
                        (Payments.status eq PaymentStatus.SUCCESS)
            }.count().toInt()

            val todayRevenue = Payments
                .selectAll().where {
                    (Payments.createdAt greaterEq startOfDay) and (Payments.createdAt lessEq endOfDay) and
                            (Payments.status eq PaymentStatus.SUCCESS)
                }
                .single()[Payments.amount.sum()]?.toDouble() ?: 0.0

            // Insert or update stats
            val existing = AdminStats.selectAll().where { AdminStats.date eq date }.singleOrNull()
            if (existing == null) {
                AdminStats.insert {
                    it[AdminStats.date] = date
                    it[AdminStats.totalUsers] = todayUsers
                    it[AdminStats.totalBusinesses] = todayBusinesses
                    it[AdminStats.totalProperties] = todayProperties
                    it[AdminStats.totalPayments] = todayPayments
                    it[AdminStats.totalRevenue] = todayRevenue
                }
            } else {
                AdminStats.update({ AdminStats.date eq date }) {
                    it[AdminStats.totalUsers] = todayUsers
                    it[AdminStats.totalBusinesses] = todayBusinesses
                    it[AdminStats.totalProperties] = todayProperties
                    it[AdminStats.totalPayments] = todayPayments
                    it[AdminStats.totalRevenue] = todayRevenue
                }
            }
        }
    }
}

@Serializable
data class BusinessDto(
    val id: Int,
    val name: String,
    val userId: Int,
    val userEmail: String,
    val userName: String,
    val description: String?,
    val licenseNumber: String?,
    val taxId: String?,
    val isVerified: Boolean,
    val verificationBadge: Boolean,
    val subscriptionPlan: SubscriptionPlan,
    val subscriptionStart: String?,
    val subscriptionEnd: String?,
    val priorityLevel: Int,
    val createdAt: String
)

@Serializable
data class UserDto(
    val id: Int,
    val email: String,
    val firstName: String,
    val lastName: String,
    val phone: String?,
    val role: UserRole,
    val isVerified: Boolean,
    val createdAt: String
)
