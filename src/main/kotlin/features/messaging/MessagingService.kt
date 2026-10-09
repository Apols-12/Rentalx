package com.apols.features.messaging

import com.apols.database.DatabaseFactory
import com.apols.database.models.Messages
import com.apols.database.models.Properties
import com.apols.database.models.Users
import com.apols.features.notification.NotificationService
import kotlinx.serialization.*
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDateTime

@Serializable
data class SendMessageRequest(
    val receiverId: Int,
    val propertyId: Int? = null,
    val message: String
)

@Serializable
data class MessageResponse(
    val success: Boolean,
    val messageId: Int,
    val timestamp: String
)

@Serializable
data class MessageDto(
    val id: Int,
    val senderId: Int,
    val receiverId: Int,
    val propertyId: Int?,
    val message: String,
    val isRead: Boolean,
    val createdAt: String,
    val senderName: String? = null,
    val receiverName: String? = null,
    val propertyTitle: String? = null
)

@Serializable
data class ConversationResponse(
    val success: Boolean,
    val messages: List<MessageDto>,
    val total: Long,
    val page: Int,
    val pageSize: Int
)

@Serializable
data class ConversationDto(
    val otherUserId: Int,
    val otherUserName: String,
    val otherUserEmail: String,
    val propertyId: Int?,
    val propertyTitle: String?,
    val lastMessage: String,
    val lastMessageTime: String,
    val unreadCount: Long
)

class MessagingService(private val notificationService: NotificationService) {

    suspend fun sendMessage(
        senderId: Int,
        receiverId: Int,
        propertyId: Int?,
        message: String
    ): MessageResponse {
        return DatabaseFactory.dbQuery {
            // Check if users exist
            val sender = Users.selectAll().where { Users.id eq senderId }.singleOrNull()
                ?: throw MessagingException("Sender not found")

            val receiver = Users.selectAll().where { Users.id eq receiverId }.singleOrNull()
                ?: throw MessagingException("Receiver not found")

            // Save message
            val messageId = Messages.insert {
                it[Messages.senderId] = senderId
                it[Messages.receiverId] = receiverId
                it[Messages.propertyId] = propertyId
                it[Messages.message] = message
            } get Messages.id

            // Send notification
            notificationService.sendNewMessageNotification(
                receiverId = receiverId,
                senderId = senderId,
                senderName = "${sender[Users.firstName]} ${sender[Users.lastName]}",
                message = message,
                propertyId = propertyId
            )

            MessageResponse(
                success = true,
                messageId = messageId,
                timestamp = LocalDateTime.now().toString()
            )
        }
    }

    suspend fun getConversation(
        userId1: Int,
        userId2: Int,
        propertyId: Int? = null,
        page: Int = 1,
        pageSize: Int = 50
    ): ConversationResponse {
        return DatabaseFactory.dbQuery {
            var query = Messages.selectAll().where {
                ((Messages.senderId eq userId1) and (Messages.receiverId eq userId2)) or
                        ((Messages.senderId eq userId2) and (Messages.receiverId eq userId1))
            }

            propertyId?.let {
                query = query.andWhere { Messages.propertyId eq it }
            }

            val total = query.count()

            val messages = query
                .orderBy(Messages.createdAt to SortOrder.DESC)
                .limit(pageSize)
                .map { row ->
                    val senderId = row[Messages.senderId]
                    val receiverId = row[Messages.receiverId]

                    val sender = Users.selectAll().where { Users.id eq senderId }.singleOrNull()
                    val receiver = Users.selectAll().where { Users.id eq receiverId }.singleOrNull()
                    val property = row[Messages.propertyId]?.let { pid ->
                        Properties.selectAll().where { Properties.id eq pid }.singleOrNull()
                    }

                    MessageDto(
                        id = row[Messages.id],
                        senderId = senderId,
                        receiverId = receiverId,
                        propertyId = row[Messages.propertyId],
                        message = row[Messages.message],
                        isRead = row[Messages.isRead],
                        createdAt = row[Messages.createdAt].toString(),
                        senderName = sender?.let { "${it[Users.firstName]} ${it[Users.lastName]}" },
                        receiverName = receiver?.let { "${it[Users.firstName]} ${it[Users.lastName]}" },
                        propertyTitle = property?.get(Properties.title)
                    )
                }
                .reversed()

            // Mark messages as read
            Messages.update({
                (Messages.receiverId eq userId1) and
                        (Messages.senderId eq userId2) and
                        (Messages.isRead eq false)
            }) {
                it[Messages.isRead] = true
            }

            ConversationResponse(
                success = true,
                messages = messages,
                total = total,
                page = page,
                pageSize = pageSize
            )
        }
    }

    suspend fun getConversations(userId: Int): List<ConversationDto> {
        return DatabaseFactory.dbQuery {
            // Get distinct conversations
            val conversations = Messages.selectAll().where {
                    (Messages.senderId eq userId) or (Messages.receiverId eq userId)
                }
                .groupBy(Messages.senderId, Messages.receiverId, Messages.propertyId)
                .orderBy(Messages.createdAt.max() to SortOrder.DESC)
                .limit(50)
                .map { row ->
                    val otherUserId = if (row[Messages.senderId] == userId) {
                        row[Messages.receiverId]
                    } else {
                        row[Messages.senderId]
                    }

                    val otherUser = Users.selectAll().where { Users.id eq otherUserId }.singleOrNull()
                    val property = row[Messages.propertyId]?.let { pid ->
                        Properties.selectAll().where { Properties.id eq pid }.singleOrNull()
                    }

                    // Get last message
                    val lastMessage = Messages
                        .selectAll().where {
                            ((Messages.senderId eq userId) and (Messages.receiverId eq otherUserId)) or
                                    ((Messages.senderId eq otherUserId) and (Messages.receiverId eq userId))
                        }
                        .orderBy(Messages.createdAt to SortOrder.DESC)
                        .limit(1)
                        .singleOrNull()
                        ?.get(Messages.message) ?: ""

                    ConversationDto(
                        otherUserId = otherUserId,
                        otherUserName = otherUser?.let { "${it[Users.firstName]} ${it[Users.lastName]}" } ?: "",
                        otherUserEmail = otherUser?.get(Users.email) ?: "",
                        propertyId = row[Messages.propertyId],
                        propertyTitle = property?.get(Properties.title),
                        lastMessage = lastMessage,
                        lastMessageTime = row[Messages.createdAt].toString(),
                        unreadCount = Messages.selectAll().where {
                            (Messages.senderId eq otherUserId) and
                                    (Messages.receiverId eq userId) and
                                    (Messages.isRead eq false)
                        }.count()
                    )
                }

            conversations
        }
    }

    suspend fun getUnreadCount(userId: Int): Long {
        return DatabaseFactory.dbQuery {
            Messages.selectAll().where {
                (Messages.receiverId eq userId) and (Messages.isRead eq false)
            }.count()
        }
    }
}

class MessagingException(message: String) : Exception(message)
