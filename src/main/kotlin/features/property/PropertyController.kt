package com.apols.features.property

import com.apols.database.DatabaseFactory
import com.apols.database.models.Businesses
import com.apols.database.models.UserRole
import com.apols.features.auth.CreatePropertyRequest
import com.apols.features.auth.PropertyDetailResponse
import com.apols.features.auth.PropertyResponse
import com.apols.features.auth.SearchRequest
import com.apols.features.auth.SearchResponse
import com.apols.features.auth.UpdatePropertyRequest
import com.apols.features.auth.UploadImageResponse
import com.apols.utils.FileUploader
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.utils.io.InternalAPI
import kotlinx.io.readByteArray
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.slf4j.LoggerFactory

class PropertyController(
    private val propertyService: PropertyService,
    private val fileUploader: FileUploader
) {

    @OptIn(InternalAPI::class)
    fun configureRoutes(route: Route) {
        val logger = LoggerFactory.getLogger(this::class.java)

        route.route("/api/properties") {
            // Search properties (public)
            post("/search") {
                try {
                    val request = call.receive<SearchRequest>()
                    val response = propertyService.searchProperties(request)
                    call.respond(response)
                } catch (e: Exception) {
                    logger.error("Error: ${e.localizedMessage}")
                    call.respond(
                        HttpStatusCode.BadRequest,
                        SearchResponse(false, emptyList(), 0, 1, 20, 0)
                    )
                }
            }

            // Get property details (public)
            get("/{id}") {
                try {
                    val propertyId = call.parameters["id"]?.toIntOrNull()
                        ?: return@get call.respond(HttpStatusCode.BadRequest, "Invalid property ID")

                    val response = propertyService.getPropertyDetails(propertyId)
                    call.respond(response)
                } catch (e: PropertyException) {
                    logger.error("property error: ${e.localizedMessage}")
                    call.respond(HttpStatusCode.NotFound,
                        PropertyDetailResponse(false, null, null)
                    )
                } catch (e: Exception) {
                    logger.error("exception : ${e.localizedMessage}")
                    call.respond(HttpStatusCode.BadRequest,
                        PropertyDetailResponse(false, null, null))
                }
            }

            // Create property (authenticated - business only)
            authenticate {
                post {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class)
                        val role = principal?.getClaim("role", String::class)

                        if (role != UserRole.BUSINESS.name) {
                            call.respond(HttpStatusCode.Forbidden, "Only businesses can create properties")
                            return@post
                        }

                        if (userId == null) {
                            call.respond(HttpStatusCode.Unauthorized, "UnAuthenticated user, Access denied")
                            return@post
                        }

                        val request = call.receive<CreatePropertyRequest>()

                        // Validation
                        if (request.title.isBlank() || request.description.isBlank()) {
                            call.respond(HttpStatusCode.BadRequest, "Title and description are required")
                            return@post
                        }

                        if (request.price <= 0.0) {
                            call.respond(HttpStatusCode.BadRequest, "Price must be greater than zero")
                            return@post
                        }

                        // Get business ID for this user
                        val businessId = DatabaseFactory.dbQuery {
                            Businesses.selectAll().where { Businesses.userId eq userId }
                                .singleOrNull()?.get(Businesses.id)
                        } ?: run {
                            call.respond(HttpStatusCode.BadRequest, "Business not found")
                            return@post
                        }

                        val response = propertyService.createProperty(businessId, request)
                        call.respond(HttpStatusCode.Created, response)
                    } catch (e: PropertyException) {
                        logger.error("Property error: ${e.localizedMessage}")
                        call.respond(HttpStatusCode.BadRequest,
                            PropertyResponse(false, 0, e.message ?: "Failed to create property")
                        )
                    } catch (e: Exception) {
                        logger.error("property exception: ${e.localizedMessage}")
                        call.respond(HttpStatusCode.BadRequest,
                            PropertyResponse(false, 0, "Failed to create property: ${e.message}"))
                    }
                }

                // Update property
                put("/{id}") {
                    try {
                        val principal = call.principal<JWTPrincipal>()
                        val userId = principal?.getClaim("userId", Int::class) ?: return@put call.respond(HttpStatusCode.Unauthorized)
                        val role = principal.getClaim("role", String::class) ?: return@put call.respond(HttpStatusCode.Unauthorized)

                        if (role != UserRole.BUSINESS.name) {
                            call.respond(HttpStatusCode.Forbidden, "Only businesses can update properties")
                            return@put
                        }

                        val propertyId = call.parameters["id"]?.toIntOrNull()
                            ?: return@put call.respond(HttpStatusCode.BadRequest, "Invalid property ID")

                        val request = call.receive<UpdatePropertyRequest>()

                        // Get business ID for this user
                        val businessId = DatabaseFactory.dbQuery {
                            Businesses.selectAll().where { Businesses.userId eq userId }
                                .singleOrNull()?.get(Businesses.id)
                        } ?: run {
                            call.respond(HttpStatusCode.BadRequest, "Business not found")
                            return@put
                        }

                        val success = propertyService.updateProperty(propertyId, businessId, request)
                        if (success) {
                            call.respond(HttpStatusCode.OK, mapOf("success" to true))
                        } else {
                            call.respond(HttpStatusCode.NotFound, mapOf("success" to false))
                        }
                    } catch (e: Exception) {
                        logger.error("update property error: ${e.localizedMessage}")
                        call.respond(HttpStatusCode.BadRequest,
                            mapOf("success" to false, "message" to e.message))
                    }
                }

                // Upload property image
                post("/{id}/images") {
                    try {
                        val principal = call.principal<JWTPrincipal>() ?: return@post call.respond(HttpStatusCode.Unauthorized)
                        val userId = principal.getClaim("userId", Int::class) ?: return@post call.respond(HttpStatusCode.Unauthorized)
                        val role = principal.getClaim("role", String::class) ?: return@post call.respond(HttpStatusCode.Unauthorized)

                        if (role != UserRole.BUSINESS.name) {
                            call.respond(HttpStatusCode.Forbidden, "Only businesses can upload images")
                            return@post
                        }

                        val propertyId = call.parameters["id"]?.toIntOrNull()
                            ?: return@post call.respond(HttpStatusCode.BadRequest, "Invalid property ID")

                        // Get business ID for this user
                        val businessId = DatabaseFactory.dbQuery {
                            Businesses.selectAll().where { Businesses.userId eq userId }
                                .singleOrNull()?.get(Businesses.id)
                        } ?: run {
                            call.respond(HttpStatusCode.BadRequest, "Business not found")
                            return@post
                        }

                        val multipart = call.receiveMultipart()
                        var imageUrl: String? = null
                        var thumbnailUrl: String? = null
                        var isPrimary = false

                        multipart.forEachPart { part ->
                            when (part) {
                                is PartData.FileItem -> {
                                    // Upload file
                                    val fileBytes = part.provider().readBuffer.readByteArray()

                                    val fileName = "${System.currentTimeMillis()}_${part.originalFileName}"
                                    val uploadedFile = fileUploader.uploadFile(fileBytes, fileName)
                                    imageUrl = uploadedFile.url
                                    thumbnailUrl = uploadedFile.thumbnailUrl
                                }
                                is PartData.FormItem -> {
                                    when (part.name) {
                                        "isPrimary" -> isPrimary = part.value.toBoolean()
                                        "thumbnailUrl" -> thumbnailUrl = part.value
                                    }
                                }

                                else -> {

                                }
                            }
                            part.dispose()
                        }

                        if (imageUrl == null) {
                            call.respond(HttpStatusCode.BadRequest, "No image provided")
                            return@post
                        }

                        val imageId = propertyService.uploadPropertyImage(
                            propertyId = propertyId,
                            businessId = businessId,
                            imageUrl = imageUrl,
                            thumbnailUrl = thumbnailUrl,
                            isPrimary = isPrimary
                        )

                        call.respond(HttpStatusCode.Created,
                            UploadImageResponse(true, imageId, imageUrl)
                        )
                    } catch (e: PropertyException) {
                        logger.error("upload property image error: ${e.localizedMessage}")
                        call.respond(HttpStatusCode.BadRequest,
                            UploadImageResponse(false, 0, ""))
                    } catch (e: Exception) {
                        logger.error("upload property image exception: ${e.localizedMessage}")
                        call.respond(HttpStatusCode.BadRequest,
                            UploadImageResponse(false, 0, ""))
                    }
                }

                // Get business properties
                get("/business/my-properties") {
                    try {
                        val principal = call.principal<JWTPrincipal>() ?: return@get call.respond(HttpStatusCode.Unauthorized)
                        val userId = principal.getClaim("userId", Int::class) ?: return@get call.respond(HttpStatusCode.Unauthorized)
                        val role = principal.getClaim("role", String::class) ?: return@get call.respond(HttpStatusCode.Unauthorized)

                        if (role != UserRole.BUSINESS.name) {
                            call.respond(HttpStatusCode.Forbidden, "Only businesses can view their properties")
                            return@get
                        }

                        // Get business ID for this user
                        val businessId = DatabaseFactory.dbQuery {
                            Businesses.selectAll().where { Businesses.userId eq userId }
                                .singleOrNull()?.get(Businesses.id)
                        } ?: run {
                            call.respond(HttpStatusCode.BadRequest, "Business not found")
                            return@get
                        }

                        val page = call.request.queryParameters["page"]?.toIntOrNull() ?: 1
                        val pageSize = call.request.queryParameters["pageSize"]?.toIntOrNull() ?: 20

                        val response = propertyService.getBusinessProperties(businessId, page, pageSize)
                        call.respond(response)
                    } catch (e: Exception) {
                        logger.error("error getting properties: ${e.localizedMessage}")
                        call.respond(HttpStatusCode.BadRequest,
                            SearchResponse(false, emptyList(), 0, 1, 20, 0))
                    }
                }
            }
        }
    }
}
