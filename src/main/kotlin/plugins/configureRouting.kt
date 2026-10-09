package com.apols.plugins

import com.apols.di.ServiceModule
import com.apols.features.admin.AdminService
import com.apols.features.admin.configureRoutes
import com.apols.features.auth.AuthController
import com.apols.features.messaging.MessagingController
import com.apols.features.notification.NotificationController
import com.apols.features.payment.PaymentController
import com.apols.features.property.PropertyController
import com.apols.features.scheduling.SchedulingController
import com.apols.features.supports.SupportsController
import io.ktor.server.application.Application
import io.ktor.server.http.content.staticFiles
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import java.io.File

fun Application.configureRouting() {
    // Initialize services
    val authController = AuthController(ServiceModule.authService)
    val propertyController = PropertyController(
        ServiceModule.propertyService,
        ServiceModule.fileUploader
    )
    val messagingController = MessagingController(ServiceModule.messagingService)
    val schedulingController = SchedulingController(ServiceModule.schedulingService)
    val paymentController = PaymentController(ServiceModule.paymentService)
    val notificationController = NotificationController(ServiceModule.notificationService)
    val webSocketHandler = ServiceModule.webSocketHandler
    val supportsController = SupportsController(ServiceModule.supportService, ServiceModule.authService)

    routing {
        // Health check
        get("/health") {
            call.respond(mapOf("status" to "OK", "timestamp" to System.currentTimeMillis().toString()))
        }

        // API routes
        authController.configureRoutes(this)
        propertyController.configureRoutes(this)
        messagingController.configureRoutes(this)
        supportsController.configureRoutes(this)
        schedulingController.configureRoutes(this)
        paymentController.configureRoutes(this)
        notificationController.configureRoutes(this)
        configureRoutes(ServiceModule.adminService)

        // WebSocket endpoint
        webSocket("/api/ws") {
            try {
                val token = call.request.queryParameters["token"]
                if (token == null) {
                    close(
                        CloseReason(
                            CloseReason.Codes.VIOLATED_POLICY,
                            "Token required"
                        )
                    )
                    return@webSocket
                }

                val jwt = ServiceModule.jwtConfig.verifyToken(token)
                if (jwt == null) {
                    close(CloseReason(
                        CloseReason.Codes.VIOLATED_POLICY,
                        "Invalid token"
                    ))
                    return@webSocket
                }

                val userId = jwt.getClaim("userId").asInt()
                webSocketHandler.connect(userId, this)
            } catch (e: Exception) {
                println("WebSocket error: ${e.message}")
                close(CloseReason(
                    CloseReason.Codes.INTERNAL_ERROR,
                    "Internal error"
                ))
            }
        }

        // Serve uploaded files
        staticFiles("/uploads", File("uploads"))

        // Documentation/API info
        get("/") {
            call.respondText(
                """
                Real Estate Platform API
                =======================
                
                Available endpoints:
                
                Authentication:
                  POST   /api/auth/register
                  POST   /api/auth/login
                  GET    /api/auth/verify-email
                  POST   /api/auth/forgot-password
                  POST   /api/auth/reset-password
                  POST   /api/auth/change-password (authenticated)
                  GET    /api/auth/me (authenticated)
                
                Properties:
                  POST   /api/properties/search (public)
                  GET    /api/properties/{id} (public)
                  POST   /api/properties (authenticated - business)
                  PUT    /api/properties/{id} (authenticated - business)
                  POST   /api/properties/{id}/images (authenticated - business)
                  GET    /api/properties/business/my-properties (authenticated - business)
                
                Messaging:
                  POST   /api/messages/send (authenticated)
                  GET    /api/messages/conversation/{userId} (authenticated)
                  GET    /api/messages/conversations (authenticated)
                  GET    /api/messages/unread-count (authenticated)
                
                Scheduling:
                  POST   /api/viewings/schedule (authenticated - client)
                  PUT    /api/viewings/{id}/status (authenticated)
                  GET    /api/viewings/my-viewings (authenticated)
                  GET    /api/viewings/upcoming (authenticated)
                  GET    /api/viewings/{id} (authenticated)
                
                Payments:
                  POST   /api/payments/subscribe (authenticated - business)
                  GET    /api/payments/verify/{transactionId} (authenticated)
                  GET    /api/payments/status/{transactionId} (authenticated)
                  GET    /api/payments/business/my-payments (authenticated - business)
                
                Notifications:
                  GET    /api/notifications (authenticated)
                  PUT    /api/notifications/{id}/read (authenticated)
                  PUT    /api/notifications/read-all (authenticated)
                  GET    /api/notifications/unread-count (authenticated)
                  DELETE /api/notifications/{id} (authenticated)
                
                Admin:
                  GET    /api/admin/dashboard (authenticated - admin)
                  GET    /api/admin/pending-verifications (authenticated - admin)
                  PUT    /api/admin/verify-business/{id} (authenticated - admin)
                  PUT    /api/admin/verify-property/{id} (authenticated - admin)
                  PUT    /api/admin/platform-free (authenticated - admin)
                  GET    /api/admin/businesses (authenticated - admin)
                  GET    /api/admin/users (authenticated - admin)
                  GET    /api/admin/properties (authenticated - admin)
                
                WebSocket:
                  WS     /api/ws?token={jwt_token}
                
                Health:
                  GET    /health
                """.trimIndent()
            )
        }
    }
}
