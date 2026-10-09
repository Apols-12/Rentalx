package com.apols.features.payment

import com.apols.database.DatabaseFactory
import com.apols.database.models.Businesses
import com.apols.database.models.SubscriptionPlan
import com.apols.database.models.UserRole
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
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class PaymentController(private val paymentService: PaymentService) {

    fun configureRoutes(route: Route) {
        route.authenticate {
            route("/api/payments") {
                // Initiate payment
                post("/subscribe") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                        val role = principal?.getClaim("role", String::class)

                        if (role != UserRole.BUSINESS.name) {
                            call.respond(HttpStatusCode.Forbidden, "Only businesses can subscribe")
                            return@post
                        }

                        val request = call.receive<InitiatePaymentRequest>()

                        // Parse plan
                        val plan = try {
                            SubscriptionPlan.valueOf(request.plan.uppercase())
                        } catch (e: IllegalArgumentException) {
                            call.respond(HttpStatusCode.BadRequest,
                                PaymentResponse(false, "", 0.0, "", "", "Invalid plan"))
                            return@post
                        }

                        // Validate duration
                        if (request.duration < 1 || request.duration > 12) {
                            call.respond(HttpStatusCode.BadRequest,
                                PaymentResponse(false, "", 0.0, "", "", "Duration must be between 1 and 12 months"))
                            return@post
                        }

                        // Validate phone number (Chad format: +235XXXXXXXXX)
                        if (!request.phoneNumber.matches(Regex("^\\+235[0-9]{9}\$"))) {
                            call.respond(HttpStatusCode.BadRequest,
                                PaymentResponse(false, "", 0.0, "", "", "Invalid phone number format. Use +235XXXXXXXXX"))
                            return@post
                        }

                        // Get business ID for this user
                        val businessId = DatabaseFactory.dbQuery {
                            Businesses.selectAll().where { Businesses.userId eq userId!! }
                                .singleOrNull()?.get(Businesses.id)
                        } ?: run {
                            call.respond(HttpStatusCode.BadRequest,
                                PaymentResponse(false, "", 0.0, "", "", "Business not found"))
                            return@post
                        }

                        val response = paymentService.initiatePayment(
                            businessId = businessId,
                            plan = plan,
                            duration = request.duration,
                            phoneNumber = request.phoneNumber
                        )

                        call.respond(response)
                    } catch (e: PaymentException) {
                        call.respond(HttpStatusCode.BadRequest,
                            PaymentResponse(false, "", 0.0, "", "", e.message ?: "Payment failed"))
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            PaymentResponse(false, "", 0.0, "", "", "Payment failed: ${e.message}"))
                    }
                }

                // Verify payment
                get("/verify/{transactionId}") {
                    try {
                        val transactionId = call.parameters["transactionId"]
                            ?: return@get call.respond(HttpStatusCode.BadRequest, "Transaction ID required")

                        val success = paymentService.verifyPayment(transactionId)
                        if (success) {
                            call.respond(mapOf("success" to true, "message" to "Payment verified successfully"))
                        } else {
                            call.respond(HttpStatusCode.BadRequest,
                                mapOf("success" to false, "message" to "Payment verification failed"))
                        }
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "message" to "Verification failed: ${e.message}"))
                    }
                }

                // Get payment status
                get("/status/{transactionId}") {
                    try {
                        val transactionId = call.parameters["transactionId"]
                            ?: return@get call.respond(HttpStatusCode.BadRequest, "Transaction ID required")

                        val status = paymentService.getPaymentStatus(transactionId)
                        if (status != null) {
                            call.respond(mapOf("success" to true, "status" to status.name))
                        } else {
                            call.respond(HttpStatusCode.NotFound,
                                mapOf("success" to false, "message" to "Payment not found"))
                        }
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "message" to "Failed to get status: ${e.message}"))
                    }
                }

                // Get business payments
                get("/business/my-payments") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                        val role = principal?.getClaim("role", String::class)

                        if (role != UserRole.BUSINESS.name) {
                            call.respond(HttpStatusCode.Forbidden, "Only businesses can view payments")
                            return@get
                        }

                        // Get business ID for this user
                        val businessId = DatabaseFactory.dbQuery {
                            Businesses.selectAll().where { Businesses.userId eq userId!! }
                                .singleOrNull()?.get(Businesses.id)
                        } ?: run {
                            call.respond(HttpStatusCode.BadRequest,
                                mapOf("success" to false, "payments" to emptyList<PaymentDto>()))
                            return@get
                        }

                        val payments = paymentService.getBusinessPayments(businessId)
                        call.respond(mapOf("success" to true, "payments" to payments))
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "payments" to emptyList<PaymentDto>()))
                    }
                }
            }
        }
    }
}
