package com.apols.features.scheduling

import com.apols.database.DatabaseFactory
import com.apols.database.models.Businesses
import com.apols.database.models.Properties
import com.apols.database.models.UserRole
import com.apols.database.models.Users
import com.apols.database.models.ViewingSchedules
import com.apols.database.models.ViewingStatus
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.slf4j.LoggerFactory
import java.time.LocalDateTime
import java.time.format.DateTimeParseException

class SchedulingController(private val schedulingService: SchedulingService) {

    fun configureRoutes(route: Route) {
        val logger = LoggerFactory.getLogger(this::class.java)

        route.authenticate {
            route("/api/viewings") {
                // Schedule viewing
                post("/schedule") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val clientId = principal?.getClaim("userId", Int::class)
                        val role = principal?.getClaim("role", String::class)

                        if (role != UserRole.CLIENT.name) {
                            call.respond(HttpStatusCode.Forbidden, "Only clients can schedule viewings")
                            return@post
                        }

                        val request = call.receive<ScheduleViewingRequest>()

                        // Parse scheduled date
                        val scheduledDate = try {
                            LocalDateTime.parse(request.scheduledDate)
                        } catch (e: DateTimeParseException) {
                            logger.error("Invalid date format: ${e.message}")
                            call.respond(HttpStatusCode.BadRequest,
                                ViewingResponse(false, 0, "Invalid date format"))
                            return@post
                        }

                        // Validate date (must be in future)
                        if (scheduledDate.isBefore(LocalDateTime.now())) {
                            call.respond(HttpStatusCode.BadRequest,
                                ViewingResponse(false, 0, "Viewing must be scheduled for future"))
                            return@post
                        }

                        val response = schedulingService.scheduleViewing(
                            propertyId = request.propertyId,
                            clientId = clientId!!,
                            scheduledDate = scheduledDate,
                            notes = request.notes
                        )

                        call.respond(HttpStatusCode.Created, response)
                    } catch (e: SchedulingException) {
                        call.respond(HttpStatusCode.BadRequest,
                            ViewingResponse(false, 0, e.message ?: "Failed to schedule viewing"))
                    } catch (e: Exception) {
                        call.respond(HttpStatusCode.BadRequest,
                            ViewingResponse(false, 0, "Failed to schedule viewing: ${e.message}"))
                    }
                }

                // Update viewing status
                put("/{id}/status") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@put call.respond(HttpStatusCode.Unauthorized)

                        val viewingId = call.parameters["id"]?.toIntOrNull()
                            ?: return@put call.respond(HttpStatusCode.BadRequest, "Invalid viewing ID")

                        val request = call.receive<UpdateViewingStatusRequest>()
                        val status = try {
                            ViewingStatus.valueOf(request.status.uppercase())
                        } catch (e: IllegalArgumentException) {
                            logger.error("Invalid : ${e.message}")
                            call.respond(HttpStatusCode.BadRequest,
                                mapOf("success" to false, "message" to "Invalid status"))
                            return@put
                        }

                        val success = schedulingService.updateViewingStatus(
                            viewingId = viewingId,
                            userId = userId,
                            status = status,
                            notes = request.notes
                        )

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

                // Get user's viewings
                get("/my-viewings") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                        val role = principal?.getClaim("role", String::class)
                            ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        val userRole = try {
                            UserRole.valueOf(role)
                        } catch (e: IllegalArgumentException) {
                            logger.error("error viewing: ${e.message}")
                            call.respond(HttpStatusCode.BadRequest,
                                mapOf("success" to false, "viewings" to emptyList<ViewingDto>()))
                            return@get
                        }

                        val viewings = schedulingService.getViewings(userId!!, userRole)
                        call.respond(mapOf("success" to true, "viewings" to viewings))
                    } catch (e: Exception) {
                        logger.error("error in viewing: ${e.localizedMessage}")
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "viewings" to emptyList<ViewingDto>()))
                    }
                }

                // Get upcoming viewings
                get("/upcoming") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        val days = call.request.queryParameters["days"]?.toIntOrNull() ?: 7

                        val viewings = schedulingService.getUpcomingViewings(userId, days)
                        call.respond(mapOf("success" to true, "viewings" to viewings))
                    } catch (e: Exception) {
                        logger.error("viewings error: ${e.localizedMessage}")
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "viewings" to emptyList<ViewingDto>()))
                    }
                }

                // Get viewing details
                get("/{id}") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                            ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        val viewingId = call.parameters["id"]?.toIntOrNull()
                            ?: return@get call.respond(HttpStatusCode.BadRequest, "Invalid viewing ID")

                        DatabaseFactory.dbQuery {
                            val viewing = ViewingSchedules
                                .join(Properties, JoinType.INNER, ViewingSchedules.propertyId, Properties.id)
                                .join(Users, JoinType.LEFT, ViewingSchedules.clientId, Users.id)
                                .join(Businesses, JoinType.LEFT, Properties.businessId, Businesses.id)
                                .selectAll().where { ViewingSchedules.id eq viewingId }
                                .singleOrNull()
                                ?: return@dbQuery call.respond(HttpStatusCode.NotFound)

                            // Check permission
                            val isClient = viewing[ViewingSchedules.clientId] == userId
                            val isOwner = viewing[Businesses.userId] == userId

                            if (!isClient && !isOwner) {
                                call.respond(HttpStatusCode.Forbidden)
                                return@dbQuery
                            }

                            val viewingDto = ViewingDto(
                                id = viewing[ViewingSchedules.id],
                                propertyId = viewing[ViewingSchedules.propertyId],
                                propertyTitle = viewing[Properties.title],
                                propertyAddress = viewing[Properties.address],
                                clientId = viewing[ViewingSchedules.clientId],
                                clientName = "${viewing[Users.firstName]} ${viewing[Users.lastName]}",
                                clientEmail = viewing[Users.email],
                                clientPhone = viewing[Users.phone],
                                businessId = viewing[Properties.businessId],
                                businessName = viewing[Businesses.businessName],
                                scheduledDate = viewing[ViewingSchedules.scheduledDate].toString(),
                                status = viewing[ViewingSchedules.status],
                                notes = viewing[ViewingSchedules.notes],
                                createdAt = viewing[ViewingSchedules.createdAt].toString()
                            )

                            call.respond(mapOf("success" to true, "viewing" to viewingDto))
                        }
                    } catch (e: Exception) {
                        logger.error("viewing error: ${e.localizedMessage}")
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "message" to e.message))
                    }
                }
            }
        }
    }
}
