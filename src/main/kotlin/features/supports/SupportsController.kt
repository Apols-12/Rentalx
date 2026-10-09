package com.apols.features.supports

import com.apols.database.models.UserRole
import com.apols.features.auth.AuthService
import com.apols.features.auth.SupportTicketCreate
import com.apols.features.auth.TicketReplyCreate
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import org.slf4j.LoggerFactory

class SupportsController (private val supportsService: SupportsService, private val authService: AuthService) {
    fun configureRoutes(route: Route) {
        val logger = LoggerFactory.getLogger(this::class.java)

        route.authenticate {
            route("/api/support") {

                authenticate("auth-jwt") {
                    // Create Support Ticket
                    post("/create") {
                        try {
                            val userId = getUserIdFromCall(call) ?: return@post call.respond(HttpStatusCode.Unauthorized)
                            val supportTicket = call.receive<SupportTicketCreate>()

                            supportsService.createSupportTicket(supportTicket, userId)

                            call.respond(HttpStatusCode.Created, "Created successfully")
                        } catch (e: Exception) {
                            logger.error("Error: ${e.localizedMessage}")
                            call.respond(HttpStatusCode.Unauthorized)
                        } catch (e: Exception) {
                            logger.error("Error - High: ${e.cause?.message}")
                            call.respond(HttpStatusCode.InternalServerError, "Failed to process the request")
                        }

                    }

                    get {
                        try {
                            val userId = getUserIdFromCall(call) ?: return@get call.respond(HttpStatusCode.Unauthorized)

                            val supports = supportsService.getSupportTicketsByUser(userId)
                            call.respond(HttpStatusCode.OK, supports)
                        } catch (e: Exception) {
                            logger.error("An Exception: ${e.localizedMessage}")
                            call.respond(HttpStatusCode.InternalServerError, "Failed to process the request")
                        }
                    }

                    // View Ticket Details
                    get("/{id}") {
                        try {
                            val userId = getUserIdFromCall(call) ?: return@get call.respond(HttpStatusCode.Unauthorized)
                            val ticketId = call.parameters["id"]?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.BadRequest, "Missing id")

                            val user = authService.findUserById(userId)


                            val ticket = supportsService.getSupportTicketById(ticketId)

                            if (ticket == null || (ticket.userId != user?.id) || (user?.role != UserRole.ADMIN)) {
                                call.respond(HttpStatusCode.Unauthorized, "Have no access")
                                return@get
                            }

                            call.respond(HttpStatusCode.OK, ticket)
                        } catch (e: Exception) {
                            logger.error("Excpt: ${e.localizedMessage}")
                            call.respond(HttpStatusCode.InternalServerError)
                        }
                    }

                    // Add Ticket Reply
                    post("/replies") {

                        try {
                            val userId = getUserIdFromCall(call) ?: return@post call.respond(HttpStatusCode.Unauthorized)
                            val ticket = call.receive<TicketReplyCreate>()


                            val user = authService.findUserById(userId) ?: return@post call.respond(HttpStatusCode.Unauthorized)

                            if (user.role != UserRole.ADMIN || ticket.userId != userId) {
                                call.respond(HttpStatusCode.Unauthorized, "Have no access")
                            }
                            if (user.role == UserRole.ADMIN) {
                                val updated = ticket.copy(isAdminReply = true)
                                supportsService.updateTicketStatus(ticket.ticketId, "in_progress")
                                supportsService.addTicketReply(updated)
                            } else {
                                supportsService.addTicketReply(ticket)
                            }

                            call.respond(HttpStatusCode.OK, "Reply successful")
                        } catch (e: Exception) {
                            e.printStackTrace()
                            call.respond(HttpStatusCode.InternalServerError)
                        }

                    }

                    // Resolve Ticket (Admin only)
                    post("admin/{id}/resolve") {
                        try {
                            val userId = getUserIdFromCall(call) ?: return@post call.respond(HttpStatusCode.Unauthorized)

                            val user = authService.findUserById(userId) ?: return@post call.respond(HttpStatusCode.Unauthorized)
                            if (user.role != UserRole.ADMIN) {
                                call.respond(HttpStatusCode.Unauthorized, "Not allowed to access")
                                return@post
                            }

                            val ticketId = call.parameters["id"]?.toIntOrNull() ?: throw IllegalArgumentException("missing param")
                            supportsService.updateTicketStatus(ticketId, "resolved")

                            call.respond(HttpStatusCode.OK, "Update successfully")

                        } catch (e: Exception) {
                            e.printStackTrace()
                            call.respond(HttpStatusCode.InternalServerError, "Failed to process the request")
                        }
                    }

                    // Admin Support Management
                    get("/admin") {
                        try {
                            val userId = getUserIdFromCall(call) ?: return@get call.respond(HttpStatusCode.Unauthorized)

                            val user = authService.findUserById(userId) ?: return@get call.respond(HttpStatusCode.Unauthorized)
                            if (user.role != UserRole.ADMIN) {
                                call.respond(HttpStatusCode.Unauthorized, "Not allowed to access")
                                return@get
                            }

                            val allTickets = supportsService.getAllSupportTickets()
                            call.respond(HttpStatusCode.OK, allTickets)

                        } catch (e: Exception) {
                            e.printStackTrace()
                            call.respond(HttpStatusCode.InternalServerError, "Failed to perform the operation")
                        }
                    }
                }
            }
        }
    }
}

private fun getUserIdFromCall(call: ApplicationCall): Int? {
    val principal = call.principal<JWTPrincipal>() ?: throw IllegalStateException("Not authenticated")
    return principal["user_id"]?.toInt()
}