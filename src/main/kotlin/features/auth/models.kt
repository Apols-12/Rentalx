package com.apols.features.auth

import com.apols.database.models.ListingType
import com.apols.database.models.PropertyType
import com.apols.database.models.SubscriptionPlan
import kotlinx.serialization.*

@Serializable
data class CreatePropertyRequest(
    val title: String,
    val description: String,
    val propertyType: String,
    val listingType: String,
    val price: Double,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val city: String,
    val country: String,
    val bedrooms: Int? = null,
    val bathrooms: Int? = null,
    val area: Double? = null,
    val areaUnit: String? = null,
    val amenities: String? = null
)

@Serializable
data class UpdatePropertyRequest(
    val title: String? = null,
    val description: String? = null,
    val price: Double? = null,
    val bedrooms: Int? = null,
    val bathrooms: Int? = null,
    val area: Double? = null,
    val areaUnit: String? = null,
    val amenities: String? = null,
    val isActive: Boolean? = null
)

@Serializable
data class PropertyResponse(
    val success: Boolean,
    val propertyId: Int,
    val message: String
)

@Serializable
data class SearchRequest(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radius: Double? = null, // in kilometers
    val propertyType: String? = null,
    val listingType: String? = null,
    val minPrice: Double? = null,
    val maxPrice: Double? = null,
    val bedrooms: Int? = null,
    val bathrooms: Int? = null,
    val city: String? = null,
    val country: String? = null,
    val page: Int = 1,
    val pageSize: Int = 20,
    val sortBy: String = "createdAt",
    val sortOrder: String = "desc"
)

@Serializable
data class SearchResponse(
    val success: Boolean,
    val properties: List<PropertyDto>,
    val total: Long,
    val page: Int,
    val pageSize: Int,
    val totalPages: Int
)

@Serializable
data class PropertyDto(
    val id: Int,
    val title: String,
    val description: String,
    val propertyType: PropertyType,
    val listingType: ListingType,
    val price: Double,
    val currency: String,
    val latitude: Double,
    val longitude: Double,
    val address: String,
    val city: String,
    val country: String,
    val bedrooms: Int?,
    val bathrooms: Int?,
    val area: Double?,
    val areaUnit: String?,
    val amenities: String?,
    val businessId: Int,
    val businessName: String,
    val verificationBadge: Boolean,
    val viewCount: Int,
    val isFeatured: Boolean,
    val createdAt: String,
    var images: List<PropertyImageDto> = emptyList()
)

@Serializable
data class PropertyDetailResponse(
    val success: Boolean,
    val property: PropertyDto?,
    val businessInfo: BusinessInfoDto? = null,
    val similarProperties: List<PropertyDto> = emptyList()
)

@Serializable
data class BusinessInfoDto(
    val id: Int,
    val name: String,
    val description: String?,
    val isVerified: Boolean,
    val verificationBadge: Boolean,
    val subscriptionPlan: SubscriptionPlan,
    val createdAt: String
)

@Serializable
data class PropertyImageDto(
    val id: Int,
    val imageUrl: String,
    val thumbnailUrl: String?,
    val isPrimary: Boolean
)

@Serializable
data class UploadImageResponse(
    val success: Boolean,
    val imageId: Int,
    val imageUrl: String
)

@Serializable
data class SupportTicket(
    val id: Int? = null,
    val userId: Int?,
    val title: String,
    val description: String,
    val status: String = "open",
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val userName: String? = null,
    val replies: List<TicketReply> = emptyList()
)

@Serializable
data class SupportTicketCreate(
    val title: String,
    val description: String,
    val status: String = "open"
)

@Serializable
data class TicketReply(
    val id: Int? = null,
    val ticketId: Int,
    val userId: Int,
    val message: String,
    val isAdminReply: Boolean = false,
    val createdAt: String? = null,
    val userName: String? = null
)
@Serializable
data class TicketReplyCreate(
    val ticketId: Int,
    val userId: Int,
    val message: String,
    val isAdminReply: Boolean = false
)
