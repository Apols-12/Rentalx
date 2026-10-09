package com.apols.features.scheduling

import com.apols.database.DatabaseFactory
import com.apols.database.models.Businesses
import com.apols.database.models.Properties
import com.apols.database.models.UserRole
import com.apols.database.models.Users
import com.apols.database.models.ViewingSchedules
import com.apols.database.models.ViewingStatus
import com.apols.features.notification.NotificationService
import kotlinx.serialization.*
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDateTime

@Serializable
data class ScheduleViewingRequest(
    val propertyId: Int,
    val scheduledDate: String, // ISO format
    val notes: String? = null
)

@Serializable
data class ViewingResponse(
    val success: Boolean,
    val viewingId: Int,
    val message: String
)

@Serializable
data class ViewingDto(
    val id: Int,
    val propertyId: Int,
    val propertyTitle: String,
    val propertyAddress: String,
    val clientId: Int,
    val clientName: String? = null,
    val clientEmail: String? = null,
    val clientPhone: String? = null,
    val businessId: Int,
    val businessName: String? = null,
    val scheduledDate: String,
    val status: ViewingStatus,
    val notes: String?,
    val createdAt: String
)

@Serializable
data class UpdateViewingStatusRequest(
    val status: String,
    val notes: String? = null
)

class SchedulingService(private val notificationService: NotificationService) {

    suspend fun scheduleViewing(
        propertyId: Int,
        clientId: Int,
        scheduledDate: LocalDateTime,
        notes: String? = null
    ): ViewingResponse {
        return DatabaseFactory.dbQuery {
            // Get property
            val property = Properties.selectAll().where { Properties.id eq propertyId }.singleOrNull()
                ?: throw SchedulingException("Property not found")

            // Get business owner
            val businessId = property[Properties.businessId]
            val business = Businesses.selectAll().where { Businesses.id eq businessId }.singleOrNull()
                ?: throw SchedulingException("Business not found")

            val ownerId = business[Businesses.userId]

            // Check for scheduling conflicts (within 2 hours)
            val conflictingViewings = ViewingSchedules.selectAll().where {
                (ViewingSchedules.propertyId eq propertyId) and
                        (ViewingSchedules.scheduledDate greaterEq
                                scheduledDate.minusHours(2)) and (ViewingSchedules.scheduledDate lessEq scheduledDate.plusHours(2)) and
                        (ViewingSchedules.status inList listOf(ViewingStatus.PENDING, ViewingStatus.CONFIRMED))
            }.count()

            if (conflictingViewings > 0) {
                throw SchedulingException("Time slot not available. Please choose a different time.")
            }

            // Create viewing schedule
            val viewingId = ViewingSchedules.insert {
                it[ViewingSchedules.propertyId] = propertyId
                it[ViewingSchedules.clientId] = clientId
                it[ViewingSchedules.scheduledDate] = scheduledDate
                it[ViewingSchedules.notes] = notes
            } get ViewingSchedules.id

            // Send notification to property owner
            notificationService.sendViewingScheduledNotification(
                ownerId = ownerId,
                clientId = clientId,
                propertyId = propertyId,
                propertyTitle = property[Properties.title],
                scheduledDate = scheduledDate
            )

            ViewingResponse(
                success = true,
                viewingId = viewingId,
                message = "Viewing scheduled successfully"
            )
        }
    }

    suspend fun updateViewingStatus(
        viewingId: Int,
        userId: Int,
        status: ViewingStatus,
        notes: String? = null
    ): Boolean {
        return DatabaseFactory.dbQuery {
            val viewing = ViewingSchedules.selectAll().where { ViewingSchedules.id eq viewingId }.singleOrNull()
                ?: return@dbQuery false

            val propertyId = viewing[ViewingSchedules.propertyId]
            val property = Properties.selectAll().where { Properties.id eq propertyId }.singleOrNull()
                ?: return@dbQuery false

            val businessId = property[Properties.businessId]
            val business = Businesses.selectAll().where { Businesses.id eq businessId }.singleOrNull()
                ?: return@dbQuery false

            // Check if user has permission
            val isOwner = business[Businesses.userId] == userId
            val isClient = viewing[ViewingSchedules.clientId] == userId

            if (!isOwner && !isClient) {
                return@dbQuery false
            }

            // Update status
            ViewingSchedules.update({ ViewingSchedules.id eq viewingId }) {
                it[ViewingSchedules.status] = status
                notes?.let { note -> it[ViewingSchedules.notes] = note }
                it[ViewingSchedules.updatedAt] = LocalDateTime.now()
            }

            // Send notification
            if (isOwner) {
                // Notify client
                notificationService.sendViewingStatusNotification(
                    clientId = viewing[ViewingSchedules.clientId],
                    propertyId = propertyId,
                    propertyTitle = property[Properties.title],
                    status = status,
                    notes = notes
                )
            } else if (isClient && status == ViewingStatus.CANCELLED) {
                // Notify owner if client cancels
                notificationService.sendViewingStatusNotification(
                    ownerId = business[Businesses.userId],
                    propertyId = propertyId,
                    propertyTitle = property[Properties.title],
                    status = status,
                    notes = notes
                )
            }

            true
        }
    }

    suspend fun getViewings(userId: Int, role: UserRole): List<ViewingDto> {
        return DatabaseFactory.dbQuery {
            when (role) {
                UserRole.CLIENT -> {
                    ViewingSchedules
                        .join(Properties, JoinType.INNER, ViewingSchedules.propertyId, Properties.id)
                        .join(Businesses, JoinType.INNER, Properties.businessId, Businesses.id)
                        .selectAll().where { ViewingSchedules.clientId eq userId }
                        .orderBy(ViewingSchedules.scheduledDate to SortOrder.ASC)
                        .map { row ->
                            ViewingDto(
                                id = row[ViewingSchedules.id],
                                propertyId = row[ViewingSchedules.propertyId],
                                propertyTitle = row[Properties.title],
                                propertyAddress = row[Properties.address],
                                clientId = row[ViewingSchedules.clientId],
                                businessId = row[Properties.businessId],
                                businessName = row[Businesses.businessName],
                                scheduledDate = row[ViewingSchedules.scheduledDate].toString(),
                                status = row[ViewingSchedules.status],
                                notes = row[ViewingSchedules.notes],
                                createdAt = row[ViewingSchedules.createdAt].toString()
                            )
                        }
                }
                UserRole.BUSINESS -> {
                    val business = Businesses.selectAll().where { Businesses.userId eq userId }.singleOrNull()
                    val businessId = business?.get(Businesses.id) ?: return@dbQuery emptyList()

                    ViewingSchedules
                        .join(Properties, JoinType.INNER, ViewingSchedules.propertyId, Properties.id)
                        .join(Users, JoinType.INNER, ViewingSchedules.clientId, Users.id)
                        .selectAll().where { Properties.businessId eq businessId }
                        .orderBy(ViewingSchedules.scheduledDate to SortOrder.ASC)
                        .map { row ->
                            ViewingDto(
                                id = row[ViewingSchedules.id],
                                propertyId = row[ViewingSchedules.propertyId],
                                propertyTitle = row[Properties.title],
                                propertyAddress = row[Properties.address],
                                clientId = row[ViewingSchedules.clientId],
                                clientName = "${row[Users.firstName]} ${row[Users.lastName]}",
                                clientEmail = row[Users.email],
                                clientPhone = row[Users.phone],
                                businessId = businessId,
                                scheduledDate = row[ViewingSchedules.scheduledDate].toString(),
                                status = row[ViewingSchedules.status],
                                notes = row[ViewingSchedules.notes],
                                createdAt = row[ViewingSchedules.createdAt].toString()
                            )
                        }
                }
                else -> emptyList()
            }
        }
    }

    suspend fun getUpcomingViewings(userId: Int, days: Int = 7): List<ViewingDto> {
        return DatabaseFactory.dbQuery {
            val now = LocalDateTime.now()
            val endDate = now.plusDays(days.toLong())

            ViewingSchedules
                .join(Properties, JoinType.INNER, ViewingSchedules.propertyId, Properties.id)
                .join(Users, JoinType.LEFT, ViewingSchedules.clientId, Users.id)
                .join(Businesses, JoinType.LEFT, Properties.businessId, Businesses.id)
                .selectAll().where {
                    (ViewingSchedules.scheduledDate greaterEq  now) or (ViewingSchedules.scheduledDate lessEq endDate) and
                            ((ViewingSchedules.clientId eq userId) or (Businesses.userId eq userId)) and
                            (ViewingSchedules.status eq ViewingStatus.CONFIRMED)
                }
                .orderBy(ViewingSchedules.scheduledDate to SortOrder.ASC)
                .map { row ->
                    ViewingDto(
                        id = row[ViewingSchedules.id],
                        propertyId = row[ViewingSchedules.propertyId],
                        propertyTitle = row[Properties.title],
                        propertyAddress = row[Properties.address],
                        clientId = row[ViewingSchedules.clientId],
                        clientName = "${row[Users.firstName]} ${row[Users.lastName]}",
                        clientEmail = row[Users.email],
                        clientPhone = row[Users.phone],
                        businessId = row[Properties.businessId],
                        businessName = row[Businesses.businessName],
                        scheduledDate = row[ViewingSchedules.scheduledDate].toString(),
                        status = row[ViewingSchedules.status],
                        notes = row[ViewingSchedules.notes],
                        createdAt = row[ViewingSchedules.createdAt].toString()
                    )
                }
        }
    }
}

class SchedulingException(message: String) : Exception(message)
