package com.apols.features.notification

import com.apols.database.DatabaseFactory
import com.apols.database.models.NotificationType
import com.apols.database.models.Notifications
import com.apols.database.models.Users
import com.apols.database.models.ViewingStatus
import com.apols.features.messaging.WebSocketHandler
import com.apols.utils.EmailService
import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDateTime

@Serializable
data class NotificationDto(
    val id: Int,
    val type: NotificationType,
    val title: String,
    val message: String,
    val data: Map<String, String>?,
    val isRead: Boolean,
    val createdAt: String
)

class NotificationService(
    private val webSocketHandler: WebSocketHandler,
    private val emailService: EmailService
) {

    suspend fun createNotification(
        userId: Int,
        type: NotificationType,
        title: String,
        message: String,
        data: Map<String, String?>? = null
    ): Int {
        return DatabaseFactory.dbQuery {
            val userRow = Users.selectAll().where { Users.id eq userId }.singleOrNull()!!
            emailService.sendNotificationEmail(userRow[Users.email], title, message)

            Notifications.insert {
                it[Notifications.userId] = userId
                it[Notifications.type] = type
                it[Notifications.title] = title
                it[Notifications.message] = message
                it[Notifications.data] = data?.let {t -> Json.encodeToString(t) }
            } get Notifications.id
        }
    }

    suspend fun sendNewMessageNotification(
        receiverId: Int,
        senderId: Int,
        senderName: String,
        message: String,
        propertyId: Int? = null
    ) {
        val notificationId = createNotification(
            userId = receiverId,
            type = NotificationType.NEW_MESSAGE,
            title = "New Message",
            message = "You have a new message from $senderName",
            data = mapOf(
                "senderId" to senderId.toString(),
                "senderName" to senderName,
                "message" to message,
                "propertyId" to propertyId?.toString()
            )
        )

        // Send WebSocket notification
        webSocketHandler.sendNewMessage(
            receiverId = receiverId,
            senderId = senderId,
            messageId = notificationId,
            message = message,
            propertyId = propertyId
        )
    }

    suspend fun sendViewingScheduledNotification(
        ownerId: Int,
        clientId: Int,
        propertyId: Int,
        propertyTitle: String,
        scheduledDate: LocalDateTime
    ) {
        val notificationId = createNotification(
            userId = ownerId,
            type = NotificationType.VIEWING_SCHEDULED,
            title = "New Viewing Scheduled",
            message = "A client has scheduled a viewing for $propertyTitle",
            data = mapOf(
                "clientId" to clientId.toString(),
                "propertyId" to propertyId.toString(),
                "propertyTitle" to propertyTitle,
                "scheduledDate" to scheduledDate.toString()
            )
        )

        // Send WebSocket notification
        webSocketHandler.sendViewingNotification(
            userId = ownerId,
            viewingId = notificationId,
            propertyId = propertyId,
            status = "SCHEDULED"
        )

    }

    suspend fun sendViewingStatusNotification(
        ownerId: Int? = null,
        clientId: Int? = null,
        propertyId: Int,
        propertyTitle: String,
        status: ViewingStatus,
        notes: String? = null
    ) {
        val userId = ownerId ?: clientId ?: return
        val notificationType = when (status) {
            ViewingStatus.CONFIRMED -> NotificationType.VIEWING_CONFIRMED
            ViewingStatus.CANCELLED -> NotificationType.VIEWING_CANCELLED
            else -> null
        }

        notificationType?.let { type ->
            val title = when (type) {
                NotificationType.VIEWING_CONFIRMED -> "Viewing Confirmed"
                NotificationType.VIEWING_CANCELLED -> "Viewing Cancelled"
                else -> "Viewing Update"
            }

            val message = when (type) {
                NotificationType.VIEWING_CONFIRMED -> "Your viewing for $propertyTitle has been confirmed"
                NotificationType.VIEWING_CANCELLED -> "Your viewing for $propertyTitle has been cancelled"
                else -> "Your viewing for $propertyTitle has been updated"
            }

            val notificationId = createNotification(
                userId = userId,
                type = type,
                title = title,
                message = message,
                data = mapOf(
                    "propertyId" to propertyId.toString(),
                    "propertyTitle" to propertyTitle,
                    "status" to status.name,
                    "notes" to notes
                )
            )

            // Send WebSocket notification
            webSocketHandler.sendViewingNotification(
                userId = userId,
                viewingId = notificationId,
                propertyId = propertyId,
                status = status.name
            )
        }
    }

    suspend fun sendPaymentSuccessNotification(
        userId: Int,
        transactionId: String,
        plan: String,
        amount: Double,
        duration: Int
    ) {
        createNotification(
            userId = userId,
            type = NotificationType.PAYMENT_SUCCESS,
            title = "Payment Successful",
            message = "Your $plan subscription has been activated for $duration days",
            data = mapOf(
                "transactionId" to transactionId,
                "plan" to plan,
                "amount" to amount.toString(),
                "duration" to duration.toString()
            )
        )


        // Send WebSocket notification
        webSocketHandler.sendPaymentNotification(
            userId = userId,
            transactionId = transactionId,
            status = "SUCCESS",
            amount = amount
        )
    }

    suspend fun getUserNotifications(
        userId: Int,
        unreadOnly: Boolean = false,
        page: Int = 1,
        pageSize: Int = 20
    ): Pair<List<NotificationDto>, Long> {
        return DatabaseFactory.dbQuery {
            var query = Notifications.selectAll().where { Notifications.userId eq userId }

            if (unreadOnly) {
                query = query.andWhere { Notifications.isRead eq false }
            }

            val total = query.count()

            val notifications = query
                .orderBy(Notifications.createdAt to SortOrder.DESC)
                .limit(pageSize)
                .map { row ->
                    NotificationDto(
                        id = row[Notifications.id],
                        type = row[Notifications.type],
                        title = row[Notifications.title],
                        message = row[Notifications.message],
                        data = row[Notifications.data]?.let { Json.decodeFromString(it) },
                        isRead = row[Notifications.isRead],
                        createdAt = row[Notifications.createdAt].toString()
                    )
                }

            notifications to total
        }
    }

    suspend fun markAsRead(notificationId: Int, userId: Int): Boolean {
        return DatabaseFactory.dbQuery {
            Notifications.update({
                (Notifications.id eq notificationId) and (Notifications.userId eq userId)
            }) {
                it[Notifications.isRead] = true
            } > 0
        }
    }

    suspend fun markAllAsRead(userId: Int): Boolean {
        return DatabaseFactory.dbQuery {
            Notifications.update({ Notifications.userId eq userId }) {
                it[Notifications.isRead] = true
            } > 0
        }
    }

    suspend fun getUnreadCount(userId: Int): Long {
        return DatabaseFactory.dbQuery {
            Notifications.selectAll().where {
                (Notifications.userId eq userId) and (Notifications.isRead eq false)
            }.count()
        }
    }

    suspend fun deleteNotification(notificationId: Int, userId: Int): Boolean {
        return DatabaseFactory.dbQuery {
            Notifications.deleteWhere {
                (Notifications.id eq notificationId) and (Notifications.userId eq userId)
            } > 0
        }
    }
}
