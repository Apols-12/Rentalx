package com.apols.features.messaging

import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import java.util.concurrent.ConcurrentHashMap

import kotlinx.serialization.*
import kotlinx.serialization.json.Json

@Serializable
data class WebSocketMessage(
    val type: String,
    val data: Map<String, String?> = emptyMap()
)

class WebSocketHandler {
    private val connections = ConcurrentHashMap<Int, WebSocketSession>()

    suspend fun connect(userId: Int, session: WebSocketSession) {
        connections[userId] = session
        println("User $userId connected to WebSocket")

        try {
            // Send connection success
            session.send(
                Json.encodeToString(WebSocketMessage("CONNECTED", mapOf("userId" to userId.toString())))
            )

            for (frame in session.incoming) {
                frame as? Frame.Text ?: continue
                val message = frame.readText()
                handleMessage(userId, message, session)
            }
        } catch (e: ClosedReceiveChannelException) {
            println("WebSocket closed for user $userId")
        } catch (e: Throwable) {
            println("WebSocket error for user $userId: ${e.message}")
        } finally {
            connections.remove(userId)
            println("User $userId disconnected from WebSocket")
        }
    }

    private suspend fun handleMessage(userId: Int, message: String, session: WebSocketSession) {
        try {
            val wsMessage = Json.decodeFromString<WebSocketMessage>(message)

            when (wsMessage.type) {
                "PING" -> {
                    session.send(Json.encodeToString(WebSocketMessage("PONG")))
                }
                "TYPING" -> {
                    val receiverId = wsMessage.data["receiverId"]?.toIntOrNull()
                    receiverId?.let {
                        sendToUser(it, WebSocketMessage("TYPING", mapOf("userId" to userId.toString())))
                    }
                }
                else -> {
                    println("Unknown WebSocket message type: ${wsMessage.type}")
                }
            }
        } catch (e: Exception) {
            println("Error handling WebSocket message: ${e.message}")
        }
    }

    suspend fun sendToUser(userId: Int, message: WebSocketMessage) {
        val session = connections[userId]
        if (session != null) {
            try {
                val json = Json.encodeToString(message)
                session.send(Frame.Text(json))
            } catch (e: Exception) {
                println("Failed to send WebSocket message to user $userId: ${e.message}")
            }
        }
    }

    suspend fun sendNewMessage(
        receiverId: Int,
        senderId: Int,
        messageId: Int,
        message: String,
        propertyId: Int? = null
    ) {
        sendToUser(receiverId, WebSocketMessage(
            "NEW_MESSAGE",
            mapOf(
                "messageId" to messageId.toString(),
                "senderId" to senderId.toString(),
                "message" to message,
                "propertyId" to propertyId?.toString(),
                "timestamp" to System.currentTimeMillis().toString()
            )
        ))
    }

    suspend fun sendViewingNotification(
        userId: Int,
        viewingId: Int,
        propertyId: Int,
        status: String
    ) {
        sendToUser(userId, WebSocketMessage(
            "VIEWING_UPDATE",
            mapOf(
                "viewingId" to viewingId.toString(),
                "propertyId" to propertyId.toString(),
                "status" to status,
                "timestamp" to System.currentTimeMillis().toString()
            )
        ))
    }

    suspend fun sendPaymentNotification(
        userId: Int,
        transactionId: String,
        status: String,
        amount: Double
    ) {
        sendToUser(userId, WebSocketMessage(
            "PAYMENT_UPDATE",
            mapOf(
                "transactionId" to transactionId,
                "status" to status,
                "amount" to amount.toString(),
                "timestamp" to System.currentTimeMillis().toString()
            )
        ))
    }

    fun disconnect(userId: Int) {
        connections.remove(userId)
    }
}
