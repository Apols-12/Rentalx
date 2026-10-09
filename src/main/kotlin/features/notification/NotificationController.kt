package com.apols.features.notification

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.route

class NotificationController(private val notificationService: NotificationService) {

    fun configureRoutes(route: Route) {
        route.authenticate {
            route("/api/notifications") {
                // Get notifications
                get {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        val unreadOnly = call.request.queryParameters["unreadOnly"]?.toBoolean() ?: false
                        val page = call.request.queryParameters["page"]?.toIntOrNull() ?: 1
                        val pageSize = call.request.queryParameters["pageSize"]?.toIntOrNull() ?: 20

                        val (notifications, total) = notificationService.getUserNotifications(
                            userId = userId,
                            unreadOnly = unreadOnly,
                            page = page,
                            pageSize = pageSize
                        )

                        val totalPages = (total + pageSize - 1) / pageSize

                        call.respond(
                            mapOf(
                                "success" to true,
                                "notifications" to notifications,
                                "total" to total,
                                "page" to page,
                                "pageSize" to pageSize,
                                "totalPages" to totalPages.toInt()
                            )
                        )
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "notifications" to emptyList<NotificationDto>()))
                    }
                }

                // Mark notification as read
                put("/{id}/read") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@put call.respond(HttpStatusCode.Unauthorized)

                        val notificationId = call.parameters["id"]?.toIntOrNull()
                            ?: return@put call.respond(HttpStatusCode.BadRequest, "Invalid notification ID")

                        val success = notificationService.markAsRead(notificationId, userId)
                        if (success) {
                            call.respond(mapOf("success" to true))
                        } else {
                            call.respond(HttpStatusCode.NotFound, mapOf("success" to false))
                        }
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "message" to e.message))
                    }
                }

                // Mark all as read
                put("/read-all") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@put call.respond(HttpStatusCode.Unauthorized)

                        val success = notificationService.markAllAsRead(userId)
                        call.respond(mapOf("success" to success))
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "message" to e.message))
                    }
                }

                // Get unread count
                get("/unread-count") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        val count = notificationService.getUnreadCount(userId)
                        call.respond(mapOf("success" to true, "count" to count))
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "count" to 0))
                    }
                }

                // Delete notification
                delete("/{id}") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@delete call.respond(HttpStatusCode.Unauthorized)

                        val notificationId = call.parameters["id"]?.toIntOrNull()
                            ?: return@delete call.respond(HttpStatusCode.BadRequest, "Invalid notification ID")

                        val success = notificationService.deleteNotification(notificationId, userId)
                        if (success) {
                            call.respond(HttpStatusCode.OK, mapOf("success" to true))
                        } else {
                            call.respond(HttpStatusCode.NotFound, mapOf("success" to false))
                        }
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "message" to e.message))
                    }
                }
            }
        }
    }
}
