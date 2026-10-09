package com.apols

import com.apols.database.DatabaseFactory
import com.apols.plugins.configureAuthentication
import com.apols.plugins.configureCORS
import com.apols.plugins.configureRouting
import com.apols.plugins.configureSerialization
import com.apols.plugins.configureWebSockets
import io.ktor.server.application.Application
import io.ktor.server.netty.EngineMain

fun main(args: Array<String>) {
    EngineMain.main(args)
}

fun Application.module() {
    // Configure monitoring first
    configureMonitoring()

    // Configure serialization
    configureSerialization()

    // Configure CORS
    configureCORS()

    // Initialize database
    DatabaseFactory.init()

    // Configure authentication
    configureAuthentication()

    // Configure WebSockets
    configureWebSockets()

    // Configure routing
    configureRouting()
}


