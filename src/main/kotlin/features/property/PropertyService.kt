package com.apols.features.property

import com.apols.database.DatabaseFactory
import com.apols.database.models.Businesses
import com.apols.database.models.ListingType
import com.apols.database.models.Properties
import com.apols.database.models.PropertyImages
import com.apols.database.models.PropertyType
import com.apols.database.models.SubscriptionPlan
import com.apols.di.ServiceModule
import com.apols.features.auth.BusinessInfoDto
import com.apols.features.auth.CreatePropertyRequest
import com.apols.features.auth.PropertyDetailResponse
import com.apols.features.auth.PropertyDto
import com.apols.features.auth.PropertyImageDto
import com.apols.features.auth.PropertyResponse
import com.apols.features.auth.SearchRequest
import com.apols.features.auth.SearchResponse
import com.apols.features.auth.UpdatePropertyRequest
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.math.BigDecimal
import java.time.LocalDateTime

class PropertyService {
    private val searchEngine = ServiceModule.propertySearchEngine

    suspend fun createProperty(
        businessId: Int,
        request: CreatePropertyRequest
    ): PropertyResponse {
        return DatabaseFactory.dbQuery {
            // Check business subscription
            val business = Businesses.selectAll().where { Businesses.id eq businessId }.singleOrNull()
                ?: throw PropertyException("Business not found")

            val subscriptionEnd = business[Businesses.subscriptionEnd]
            if (subscriptionEnd != null && subscriptionEnd.isBefore(LocalDateTime.now())) {
                throw PropertyException("Subscription has expired")
            }

            // Parse enums
            val propertyType = try {
                PropertyType.valueOf(request.propertyType.uppercase())
            } catch (e: IllegalArgumentException) {
                throw PropertyException("Invalid property type")
            }

            val listingType = try {
                ListingType.valueOf(request.listingType.uppercase())
            } catch (e: IllegalArgumentException) {
                throw PropertyException("Invalid listing type")
            }

            // Validate price
            if (request.price <= 0.0) {
                throw PropertyException("Price must be greater than zero")
            }

            // Validate coordinates
            if (request.latitude < -90.0 || request.latitude > 90.0) {
                throw PropertyException("Invalid latitude")
            }

            if (request.longitude < -180.0 || request.longitude > 180.0) {
                throw PropertyException("Invalid longitude")
            }

            // Create property
            val propertyId = Properties.insert {
                it[Properties.businessId] = businessId
                it[Properties.title] = request.title
                it[Properties.description] = request.description
                it[Properties.propertyType] = propertyType
                it[Properties.listingType] = listingType
                it[Properties.price] = request.price
                it[Properties.latitude] = request.latitude
                it[Properties.longitude] = request.longitude
                it[Properties.address] = request.address
                it[Properties.city] = request.city
                it[Properties.country] = request.country
                it[Properties.bedrooms] = request.bedrooms
                it[Properties.bathrooms] = request.bathrooms
                it[Properties.area] = request.area
                it[Properties.areaUnit] = request.areaUnit
                it[Properties.amenities] = request.amenities
            } get Properties.id

            PropertyResponse(
                success = true,
                propertyId = propertyId,
                message = "Property created successfully"
            )
        }
    }

    suspend fun updateProperty(
        propertyId: Int,
        businessId: Int,
        request: UpdatePropertyRequest
    ): Boolean {
        return DatabaseFactory.dbQuery {
            // Verify property belongs to business
            val property = Properties.selectAll().where {
                (Properties.id eq propertyId) and (Properties.businessId eq businessId)
            }.singleOrNull()
                ?: return@dbQuery false

            // Update property
            Properties.update({ Properties.id eq propertyId }) {
                request.title?.let { title -> it[Properties.title] = title }
                request.description?.let { desc -> it[Properties.description] = desc }
                request.price?.let { price -> it[Properties.price] = price }
                request.bedrooms?.let { bedrooms -> it[Properties.bedrooms] = bedrooms }
                request.bathrooms?.let { bathrooms -> it[Properties.bathrooms] = bathrooms }
                request.area?.let { area -> it[Properties.area] = area }
                request.areaUnit?.let { areaUnit -> it[Properties.areaUnit] = areaUnit }
                request.amenities?.let { amenities -> it[Properties.amenities] = amenities }
                request.isActive?.let { isActive -> it[Properties.isActive] = isActive }
                it[Properties.updatedAt] = LocalDateTime.now()
            }

            true
        }
    }

    suspend fun getPropertyDetails(propertyId: Int): PropertyDetailResponse {
        return DatabaseFactory.dbQuery {
            // Increment view count
            Properties.update({ Properties.id eq propertyId }) {
                it.update(viewCount, viewCount + 1)
            }

            // Get property with business info
            val propertyRow = Properties
                .join(Businesses, JoinType.INNER, Properties.businessId, Businesses.id)
                .selectAll().where { Properties.id eq propertyId }
                .singleOrNull()
                ?: throw PropertyException("Property not found")

            // Get images
            val images = PropertyImages
                .selectAll().where { PropertyImages.propertyId eq propertyId }
                .orderBy(PropertyImages.uploadOrder)
                .map { row ->
                    PropertyImageDto(
                        id = row[PropertyImages.id],
                        imageUrl = row[PropertyImages.imageUrl],
                        thumbnailUrl = row[PropertyImages.thumbnailUrl],
                        isPrimary = row[PropertyImages.isPrimary]
                    )
                }

            // Get business info
            val businessInfo = Businesses
                .selectAll().where { Businesses.id eq propertyRow[Properties.businessId] }
                .singleOrNull()
                ?.let { row ->
                    BusinessInfoDto(
                        id = row[Businesses.id],
                        name = row[Businesses.businessName],
                        description = row[Businesses.description],
                        isVerified = row[Businesses.isVerified],
                        verificationBadge = row[Businesses.verificationBadge],
                        subscriptionPlan = row[Businesses.subscriptionPlan],
                        createdAt = row[Businesses.createdAt].toString()
                    )
                }

            // Get similar properties
            val similarProperties = searchEngine.findSimilarProperties(propertyId)

            // Create property DTO
            val property = PropertyDto(
                id = propertyRow[Properties.id],
                title = propertyRow[Properties.title],
                description = propertyRow[Properties.description],
                propertyType = propertyRow[Properties.propertyType],
                listingType = propertyRow[Properties.listingType],
                price = propertyRow[Properties.price],
                currency = propertyRow[Properties.currency],
                latitude = propertyRow[Properties.latitude],
                longitude = propertyRow[Properties.longitude],
                address = propertyRow[Properties.address],
                city = propertyRow[Properties.city],
                country = propertyRow[Properties.country],
                bedrooms = propertyRow[Properties.bedrooms],
                bathrooms = propertyRow[Properties.bathrooms],
                area = propertyRow[Properties.area],
                areaUnit = propertyRow[Properties.areaUnit],
                amenities = propertyRow[Properties.amenities],
                businessId = propertyRow[Properties.businessId],
                businessName = propertyRow[Businesses.businessName],
                verificationBadge = propertyRow[Businesses.verificationBadge],
                viewCount = propertyRow[Properties.viewCount],
                isFeatured = propertyRow[Properties.isFeatured],
                createdAt = propertyRow[Properties.createdAt].toString(),
                images = images
            )

            PropertyDetailResponse(
                success = true,
                property = property,
                businessInfo = businessInfo,
                similarProperties = similarProperties
            )
        }
    }

    suspend fun searchProperties(request: SearchRequest): SearchResponse {
        val propertyType = request.propertyType?.let {
            try {
                PropertyType.valueOf(it.uppercase())
            } catch (e: IllegalArgumentException) {
                null
            }
        }

        val listingType = request.listingType?.let {
            try {
                ListingType.valueOf(it.uppercase())
            } catch (e: IllegalArgumentException) {
                null
            }
        }

        val sortOrder = if (request.sortOrder == "asc") SortOrder.ASC else SortOrder.DESC

        val (properties, total) = searchEngine.search(
            latitude = request.latitude,
            longitude = request.longitude,
            radius = request.radius,
            propertyType = propertyType,
            listingType = listingType,
            minPrice = request.minPrice,
            maxPrice = request.maxPrice,
            bedrooms = request.bedrooms,
            bathrooms = request.bathrooms,
            city = request.city,
            country = request.country,
            page = request.page,
            pageSize = request.pageSize,
            sortBy = request.sortBy,
            sortOrder = sortOrder
        )

        val totalPages = (total + request.pageSize - 1) / request.pageSize

        return SearchResponse(
            success = true,
            properties = properties,
            total = total,
            page = request.page,
            pageSize = request.pageSize,
            totalPages = totalPages.toInt()
        )
    }

    suspend fun uploadPropertyImage(
        propertyId: Int,
        businessId: Int,
        imageUrl: String,
        thumbnailUrl: String? = null,
        isPrimary: Boolean = false
    ): Int {
        return DatabaseFactory.dbQuery {
            // Verify property belongs to business
            val property = Properties.selectAll().where {
                (Properties.id eq propertyId) and (Properties.businessId eq businessId)
            }.singleOrNull()
                ?: throw PropertyException("Property not found")

            // Check if business can upload unlimited images (Pro plan)
            val business = Businesses.selectAll().where { Businesses.id eq businessId }.singleOrNull()
            val subscriptionPlan = business?.get(Businesses.subscriptionPlan)

            if (subscriptionPlan == SubscriptionPlan.FREE) {
                val imageCount = PropertyImages.selectAll().where { PropertyImages.propertyId eq propertyId }.count()
                if (imageCount >= 5) {
                    throw PropertyException("Free tier limited to 5 images. Upgrade to Pro for unlimited uploads.")
                }
            }

            // If setting as primary, update existing primary
            if (isPrimary) {
                PropertyImages.update({
                    (PropertyImages.propertyId eq propertyId) and (PropertyImages.isPrimary eq true)
                }) {
                    it[PropertyImages.isPrimary] = false
                }
            }

            // Get next upload order
            val maxOrder = PropertyImages
                .selectAll().where { PropertyImages.propertyId eq propertyId }
                .singleOrNull()
                ?.get(PropertyImages.uploadOrder.max()) ?: 0

            // Insert image
            val imageId = PropertyImages.insert {
                it[PropertyImages.propertyId] = propertyId
                it[PropertyImages.imageUrl] = imageUrl
                it[PropertyImages.thumbnailUrl] = thumbnailUrl
                it[PropertyImages.isPrimary] = isPrimary
                it[PropertyImages.uploadOrder] = maxOrder + 1
            } get PropertyImages.id

            imageId
        }
    }

    suspend fun getBusinessProperties(
        businessId: Int,
        page: Int = 1,
        pageSize: Int = 20
    ): SearchResponse {
        return DatabaseFactory.dbQuery {
            val query = Properties.selectAll().where { Properties.businessId eq businessId }
            val total = query.count()

            val properties = query
                .orderBy(Properties.createdAt to SortOrder.DESC)
                .limit(pageSize)
                .map { row ->
                    PropertyDto(
                        id = row[Properties.id],
                        title = row[Properties.title],
                        description = row[Properties.description],
                        propertyType = row[Properties.propertyType],
                        listingType = row[Properties.listingType],
                        price = row[Properties.price],
                        currency = row[Properties.currency],
                        latitude = row[Properties.latitude],
                        longitude = row[Properties.longitude],
                        address = row[Properties.address],
                        city = row[Properties.city],
                        country = row[Properties.country],
                        bedrooms = row[Properties.bedrooms],
                        bathrooms = row[Properties.bathrooms],
                        area = row[Properties.area],
                        areaUnit = row[Properties.areaUnit],
                        amenities = row[Properties.amenities],
                        businessId = row[Properties.businessId],
                        businessName = "", // Would need business join
                        verificationBadge = false,
                        viewCount = row[Properties.viewCount],
                        isFeatured = row[Properties.isFeatured],
                        createdAt = row[Properties.createdAt].toString()
                    )
                }

            val totalPages = (total + pageSize - 1) / pageSize

            SearchResponse(
                success = true,
                properties = properties,
                total = total,
                page = page,
                pageSize = pageSize,
                totalPages = totalPages.toInt()
            )
        }
    }
}

class PropertyException(message: String) : Exception(message)
