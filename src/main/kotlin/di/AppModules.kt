package com.apols.di

import com.apols.features.admin.AdminService
import com.apols.features.auth.AuthService
import com.apols.features.auth.JwtConfig
import com.apols.features.messaging.MessagingService
import com.apols.features.messaging.WebSocketHandler
import com.apols.features.notification.NotificationService
import com.apols.features.payment.PaymentService
import com.apols.features.property.PropertySearchEngine
import com.apols.features.property.PropertyService
import com.apols.features.scheduling.SchedulingService
import com.apols.features.supports.SupportsService
import com.apols.utils.EmailService
import com.apols.utils.FileUploader

object ServiceModule {
    val jwtConfig = JwtConfig()
    val emailService = EmailService()
    val fileUploader = FileUploader()
    val webSocketHandler = WebSocketHandler()

    val notificationService = NotificationService(webSocketHandler, emailService)
    val authService = AuthService(emailService)
    val propertyService = PropertyService()
    val propertySearchEngine = PropertySearchEngine()
    val messagingService = MessagingService(notificationService)
    val schedulingService = SchedulingService(notificationService)
    val paymentService = PaymentService(notificationService)
    val adminService = AdminService(notificationService)
    val supportService = SupportsService()
}
