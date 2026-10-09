package com.apols.plugins

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.respond
import org.slf4j.event.Level

fun Application.configureMonitoring() {
//    install(DefaultHeaders)
    install(CallLogging) {
        level = Level.INFO
        filter { call -> call.request.path().startsWith("/") }
    }
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            call.respond(
                HttpStatusCode.InternalServerError,
                mapOf("success" to false, "message" to "Internal server error"))
            println("Unhandled exception: ${cause.message}")
            cause.printStackTrace()
        }
        status(HttpStatusCode.NotFound) { call, status ->
            call.respond(HttpStatusCode.NotFound,
                mapOf("success" to false, "message" to "Resource not found"))
        }
        status(HttpStatusCode.Unauthorized) { call, status ->
            call.respond(HttpStatusCode.Unauthorized,
                mapOf("success" to false, "message" to "Authentication required"))
        }
        status(HttpStatusCode.Forbidden) { call, status ->
            call.respond(HttpStatusCode.Forbidden,
                mapOf("success" to false, "message" to "Access forbidden"))
        }
    }
}
