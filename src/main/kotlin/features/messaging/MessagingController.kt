package com.apols.features.messaging

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.time.LocalDateTime

class MessagingController(private val messagingService: MessagingService) {

    fun configureRoutes(route: Route) {
        route.authenticate {
            route("/api/messages") {
                // Send message
                post("/send") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val senderId = principal?.getClaim("userId", Int::class)
                            ?: return@post call.respond(HttpStatusCode.Unauthorized)

                        val request = call.receive<SendMessageRequest>()

                        // Validation
                        if (request.message.isBlank()) {
                            call.respond(HttpStatusCode.BadRequest,
                                MessageResponse(false, 0, LocalDateTime.now().toString()))
                            return@post
                        }

                        if (senderId == request.receiverId) {
                            call.respond(HttpStatusCode.BadRequest,
                                MessageResponse(false, 0, LocalDateTime.now().toString()))
                            return@post
                        }

                        val response = messagingService.sendMessage(
                            senderId = senderId,
                            receiverId = request.receiverId,
                            propertyId = request.propertyId,
                            message = request.message
                        )

                        call.respond(HttpStatusCode.Created, response)
                    } catch (e: MessagingException) {
                        call.respond(HttpStatusCode.BadRequest,
                            MessageResponse(false, 0, LocalDateTime.now().toString()))
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            MessageResponse(false, 0, LocalDateTime.now().toString()))
                    }
                }

                // Get conversation
                get("/conversation/{userId}") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val currentUserId = principal?.getClaim("userId", Int::class)
                            ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        val otherUserId = call.parameters["userId"]?.toIntOrNull()
                            ?: return@get call.respond(HttpStatusCode.BadRequest, "Invalid user ID")

                        val propertyId = call.request.queryParameters["propertyId"]?.toIntOrNull()
                        val page = call.request.queryParameters["page"]?.toIntOrNull() ?: 1
                        val pageSize = call.request.queryParameters["pageSize"]?.toIntOrNull() ?: 50

                        val response = messagingService.getConversation(
                            userId1 = currentUserId,
                            userId2 = otherUserId,
                            propertyId = propertyId,
                            page = page,
                            pageSize = pageSize
                        )

                        call.respond(response)
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            ConversationResponse(false, emptyList(), 0, 1, 50))
                    }
                }

                // Get conversations list
                get("/conversations") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        val conversations = messagingService.getConversations(userId)
                        call.respond(mapOf("success" to "true", "conversations" to conversations))
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to "false", "conversations" to emptyList<ConversationDto>()))
                    }
                }

                // Get unread count
                get("/unread-count") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        val count = messagingService.getUnreadCount(userId)
                        call.respond(mapOf("success" to true, "count" to count))
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "count" to 0))
                    }
                }
            }
        }
    }
}
