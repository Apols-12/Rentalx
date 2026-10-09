package com.apols.features.payment

import com.apols.config.AppConfig
import com.apols.database.DatabaseFactory
import com.apols.database.models.Businesses
import com.apols.database.models.PaymentStatus
import com.apols.database.models.Payments
import com.apols.database.models.SubscriptionPlan
import com.apols.features.notification.NotificationService
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.append
import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.LocalDateTime
import java.util.UUID

@Serializable
data class InitiatePaymentRequest(
    val plan: String,
    val duration: Int, // in months
    val phoneNumber: String
)

@Serializable
data class PaymentResponse(
    val success: Boolean,
    val transactionId: String,
    val amount: Double,
    val currency: String,
    val phoneNumber: String,
    val message: String,
    val checkoutUrl: String? = null // For web integration
)

@Serializable
data class AirtelPaymentRequest(
    val reference: String,
    val subscriber: AirtelSubscriber,
    val transaction: AirtelTransaction
)

@Serializable
data class AirtelSubscriber(
    val country: String = "TD",
    val currency: String = AppConfig.airtelCurrency,
    val msisdn: String
)

@Serializable
data class AirtelTransaction(
    val amount: Double,
    val country: String = "TD",
    val currency: String = AppConfig.airtelCurrency,
    val id: String
)

@Serializable
data class AirtelPaymentResponse(
    val data: AirtelData? = null,
    val status: AirtelStatus
)

@Serializable
data class AirtelData(
    val transaction: AirtelTransactionData
)

@Serializable
data class AirtelTransactionData(
    val id: String,
    val status: String
)

@Serializable
data class AirtelStatus(
    val code: String,
    val success: Boolean,
    val result_code: String,
    val message: String
)

@Serializable
data class PaymentDto(
    val id: Int,
    val businessId: Int,
    val businessName: String,
    val amount: Double,
    val currency: String,
    val paymentMethod: String,
    val transactionId: String,
    val status: PaymentStatus,
    val subscriptionPlan: SubscriptionPlan,
    val subscriptionDuration: Int,
    val createdAt: String
)

class PaymentService(private val notificationService: NotificationService) {
    private val client = HttpClient()

    suspend fun initiatePayment(
        businessId: Int,
        plan: SubscriptionPlan,
        duration: Int,
        phoneNumber: String
    ): PaymentResponse {
        return DatabaseFactory.dbQuery {
            val business = Businesses.selectAll().where { Businesses.id eq businessId }.singleOrNull()
                ?: throw PaymentException("Business not found")

            val amount = calculateAmount(plan, duration)
            val transactionId = UUID.randomUUID().toString()

            // Create payment record
            Payments.insert {
                it[Payments.businessId] = businessId
                it[Payments.amount] = amount.toBigDecimal()
                it[Payments.paymentMethod] = "AIRTEL_MONEY"
                it[Payments.transactionId] = transactionId
                it[Payments.status] = PaymentStatus.PENDING
                it[Payments.subscriptionPlan] = plan
                it[Payments.subscriptionDuration] = duration * 30 // Convert to days
            }

            // For MVP, simulate payment initiation
            // In production, integrate with Airtel Money API

            PaymentResponse(
                success = true,
                transactionId = transactionId,
                amount = amount,
                currency = AppConfig.airtelCurrency,
                phoneNumber = phoneNumber,
                message = "Payment initiated. Please complete payment on your phone.",
                checkoutUrl = "https://example.com/pay/$transactionId" // Simulated
            )
        }
    }

    suspend fun verifyPayment(transactionId: String): Boolean {
        return DatabaseFactory.dbQuery {
            val payment = Payments.selectAll().where { Payments.transactionId eq transactionId }.singleOrNull()
                ?: return@dbQuery false

            // For MVP, simulate payment verification
            // In production, verify with Airtel Money API

            val isSuccess = true // Simulate successful payment

            if (isSuccess) {
                // Update payment status
                Payments.update({ Payments.transactionId eq transactionId }) {
                    it[Payments.status] = PaymentStatus.SUCCESS
                    it[Payments.airtelTransactionId] = "SIMULATED_AIRTEL_${UUID.randomUUID()}"
                }

                // Update business subscription
                val businessId = payment[Payments.businessId]
                val plan = payment[Payments.subscriptionPlan]
                val duration = payment[Payments.subscriptionDuration]

                val now = LocalDateTime.now()
                Businesses.update({ Businesses.id eq businessId }) {
                    it[Businesses.subscriptionPlan] = plan
                    it[Businesses.subscriptionStart] = now
                    it[Businesses.subscriptionEnd] = now.plusDays(duration.toLong())
                    it[Businesses.priorityLevel] = if (plan == SubscriptionPlan.PRO) 10 else 0
                }

                // Get business user ID for notification
                val business = Businesses.selectAll().where { Businesses.id eq businessId }.singleOrNull()
                business?.let {
                    val userId = it[Businesses.userId]

                    // Send notification
                    notificationService.sendPaymentSuccessNotification(
                        userId = userId,
                        transactionId = transactionId,
                        plan = plan.name,
                        amount = payment[Payments.amount].toDouble(),
                        duration = duration
                    )
                }

                true
            } else {
                Payments.update({ Payments.transactionId eq transactionId }) {
                    it[Payments.status] = PaymentStatus.FAILED
                }
                false
            }
        }
    }

    suspend fun getBusinessPayments(businessId: Int): List<PaymentDto> {
        return DatabaseFactory.dbQuery {
            Payments
                .join(Businesses, JoinType.INNER, Payments.businessId, Businesses.id)
                .selectAll().where { Payments.businessId eq businessId }
                .orderBy(Payments.createdAt to SortOrder.DESC)
                .map { row ->
                    PaymentDto(
                        id = row[Payments.id],
                        businessId = row[Payments.businessId],
                        businessName = row[Businesses.businessName],
                        amount = row[Payments.amount].toDouble(),
                        currency = row[Payments.currency],
                        paymentMethod = row[Payments.paymentMethod],
                        transactionId = row[Payments.transactionId],
                        status = row[Payments.status],
                        subscriptionPlan = row[Payments.subscriptionPlan],
                        subscriptionDuration = row[Payments.subscriptionDuration],
                        createdAt = row[Payments.createdAt].toString()
                    )
                }
        }
    }

    suspend fun getPaymentStatus(transactionId: String): PaymentStatus? {
        return DatabaseFactory.dbQuery {
            Payments
                .selectAll().where { Payments.transactionId eq transactionId }
                .singleOrNull()
                ?.get(Payments.status)
        }
    }

    private fun calculateAmount(plan: SubscriptionPlan, duration: Int): Double {
        return when (plan) {
            SubscriptionPlan.FREE -> 0.0
            SubscriptionPlan.PRO -> AppConfig.proMonthlyPrice * duration
        }
    }

    private suspend fun callAirtelAPI(request: AirtelPaymentRequest): AirtelPaymentResponse {
        return try {
            val response = client.post("${AppConfig.airtelApiUrl}/payments/") {
                headers {
                    append(HttpHeaders.Authorization, "Bearer ${AppConfig.airtelApiKey}")
                    append(HttpHeaders.ContentType, ContentType.Application.Json)
                }
                setBody(request)
            }

            Json.decodeFromString(response.body())
        } catch (e: Exception) {
            throw PaymentException("Failed to initiate payment: ${e.message}")
        }
    }
}

class PaymentException(message: String) : Exception(message)
