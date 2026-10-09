package com.apols.features.admin

import com.apols.database.DatabaseFactory
import com.apols.database.models.Businesses
import com.apols.database.models.Properties
import com.apols.database.models.UserRole
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.LocalDate

val AdminPlugin = createRouteScopedPlugin("WhiteList") {
    onCall { call ->
        val principal = call.principal<JWTPrincipal>()
        val role = principal?.getClaim("role", String::class)

        if (role != UserRole.ADMIN.name) {
            call.respond(
                HttpStatusCode.Forbidden,
                mapOf("success" to false, "message" to "Admin access required"))

            return@onCall
        }
    }
}

fun Application.configureRoutes(adminService: AdminService) {
   routing {
       authenticate {

           route("/api/admin") {
               // Admin authorization middleware
               install(AdminPlugin)
               // Get dashboard stats
               get("/dashboard") {
                   try {
                       val stats = adminService.getDashboardStats()
                       call.respond(mapOf("success" to true, "stats" to stats))
                   } catch (e: Exception) {
                       call.respond(HttpStatusCode.BadRequest,
                           mapOf("success" to false, "message" to e.message))
                   }
               }

               // Get pending verifications
               get("/pending-verifications") {
                   try {
                       val verifications = adminService.getPendingVerifications()
                       call.respond(mapOf("success" to true, "verifications" to verifications))
                   } catch (e: Exception) {
                       call.respond(HttpStatusCode.BadRequest,
                           mapOf("success" to false, "message" to e.message))
                   }
               }

               // Verify business
               put("/verify-business/{id}") {
                   try {
                       val businessId = call.parameters["id"]?.toIntOrNull()
                           ?: return@put call.respond(HttpStatusCode.BadRequest, "Invalid business ID")

                       val request = call.receive<VerifyRequest>()
                       val success = adminService.verifyBusiness(businessId, request.approve, request.notes)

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

               // Verify property
               put("/verify-property/{id}") {
                   try {
                       val propertyId = call.parameters["id"]?.toIntOrNull()
                           ?: return@put call.respond(HttpStatusCode.BadRequest, "Invalid property ID")

                       val request = call.receive<VerifyRequest>()
                       val success = adminService.verifyProperty(propertyId, request.approve, request.notes)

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

               // Toggle platform free
               put("/platform-free") {
                   try {
                       val request = call.receive<ToggleFreeRequest>()
                       val endDate = request.endDate?.let { LocalDate.parse(it) }
                       val success = adminService.togglePlatformFree(request.free, endDate)

                       call.respond(mapOf("success" to success.toString()))
                   } catch (e: Exception) {
                       call.respond(HttpStatusCode.BadRequest,
                           mapOf("success" to false, "message" to e.message))
                   }
               }

               // Get businesses
               get("/businesses") {
                   try {
                       val page = call.request.queryParameters["page"]?.toIntOrNull() ?: 1
                       val pageSize = call.request.queryParameters["pageSize"]?.toIntOrNull() ?: 20

                       val (businesses, total) = adminService.getBusinesses(page, pageSize)
                       val totalPages = (total + pageSize - 1) / pageSize

                       call.respond(
                           mapOf(
                               "success" to true,
                               "businesses" to businesses,
                               "total" to total,
                               "page" to page,
                               "pageSize" to pageSize,
                               "totalPages" to totalPages.toInt()
                           )
                       )
                   } catch (e: Exception) {
                       call.respond(HttpStatusCode.BadRequest,
                           mapOf("success" to false, "message" to e.message))
                   }
               }

               // Get users
               get("/users") {
                   try {
                       val page = call.request.queryParameters["page"]?.toIntOrNull() ?: 1
                       val pageSize = call.request.queryParameters["pageSize"]?.toIntOrNull() ?: 20

                       val (users, total) = adminService.getUsers(page, pageSize)
                       val totalPages = (total + pageSize - 1) / pageSize

                       call.respond(
                           mapOf(
                               "success" to true,
                               "users" to users,
                               "total" to total.toString(),
                               "page" to page.toString(),
                               "pageSize" to pageSize,
                               "totalPages" to totalPages.toInt()
                           )
                       )
                   } catch (e: Exception) {
                       call.respond(HttpStatusCode.BadRequest,
                           mapOf("success" to false, "message" to e.message))
                   }
               }

               // Get properties (admin view)
               get("/properties") {
                   try {
                       val page = call.request.queryParameters["page"]?.toIntOrNull() ?: 1
                       val pageSize = call.request.queryParameters["pageSize"]?.toIntOrNull() ?: 20

                       DatabaseFactory.dbQuery {
                           val query = Properties
                               .join(Businesses, JoinType.INNER, Properties.businessId, Businesses.id).selectAll()

                           val total = query.count()

                           val properties = query
                               .orderBy(Properties.createdAt to SortOrder.DESC)
                               .limit(pageSize)
                               .map { row ->
                                   mapOf(
                                       "id" to row[Properties.id].toString(),
                                       "title" to row[Properties.title],
                                       "businessId" to row[Properties.businessId].toString(),
                                       "businessName" to row[Businesses.businessName],
                                       "propertyType" to row[Properties.propertyType].name,
                                       "listingType" to row[Properties.listingType].name,
                                       "price" to row[Properties.price].toString(),
                                       "isActive" to row[Properties.isActive].toString(),
                                       "viewCount" to row[Properties.viewCount].toString(),
                                       "createdAt" to row[Properties.createdAt].toString()
                                   )
                               }


                           call.respond(
                               mapOf(
                                   "success" to "true",
                                   "properties" to properties,
                                   "total" to total.toString(),
                                   "page" to page.toString(),
                                   "pageSize" to pageSize.toString()
                               )
                           )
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
