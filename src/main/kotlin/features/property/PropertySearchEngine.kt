package com.apols.features.property

import com.apols.database.DatabaseFactory
import com.apols.database.models.Businesses
import com.apols.database.models.ListingType
import com.apols.database.models.Properties
import com.apols.database.models.PropertyImages
import com.apols.database.models.PropertyType
import com.apols.features.auth.PropertyDto
import com.apols.features.auth.PropertyImageDto
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.math.cos

class PropertySearchEngine {

    suspend fun search(
        latitude: Double?,
        longitude: Double?,
        radius: Double?,
        propertyType: PropertyType?,
        listingType: ListingType?,
        minPrice: Double?,
        maxPrice: Double?,
        bedrooms: Int?,
        bathrooms: Int?,
        city: String?,
        country: String?,
        page: Int = 1,
        pageSize: Int = 20,
        sortBy: String = "createdAt",
        sortOrder: SortOrder = SortOrder.DESC
    ): Pair<List<PropertyDto>, Long> {
        return DatabaseFactory.dbQuery {
            var query = Properties
                .join(Businesses, JoinType.INNER, Properties.businessId, Businesses.id)
                .selectAll().where { Properties.isActive eq true }

            // Apply filters
            propertyType?.let {
                query = query.andWhere { Properties.propertyType eq it }
            }

            listingType?.let {
                query = query.andWhere { Properties.listingType eq it }
            }

            minPrice?.let {
                query = query.andWhere { Properties.price greaterEq it }
            }

            maxPrice?.let {
                query = query.andWhere { Properties.price lessEq it }
            }

            bedrooms?.let {
                query = query.andWhere { Properties.bedrooms eq it }
            }

            bathrooms?.let {
                query = query.andWhere { Properties.bathrooms eq it }
            }

            city?.let {
                query = query.andWhere { Properties.city eq it }
            }

            country?.let {
                query = query.andWhere { Properties.country eq it }
            }

            // Location-based search (simple bounding box)
            if (latitude != null && longitude != null && radius != null) {
                val latDelta = radius / 111.0
                val lonDelta = radius / (111.0 * cos(Math.toRadians(latitude)))

                query = query.andWhere {
                    (Properties.latitude greaterEq latitude - latDelta) and
                            (Properties.latitude lessEq latitude + latDelta) and
                            (Properties.longitude greaterEq longitude - lonDelta) and
                            (Properties.longitude lessEq longitude + lonDelta)
                }
            }

            // Count total
            val total = query.count()

            // Apply sorting
            val sortedQuery = when (sortBy) {
                "price" -> query.orderBy(Properties.price to sortOrder)
                "createdAt" -> query.orderBy(Properties.createdAt to sortOrder)
                "priority" -> query.orderBy(
                    Businesses.priorityLevel to SortOrder.DESC,
                    Properties.isFeatured to SortOrder.DESC,
                    Properties.createdAt to SortOrder.DESC
                )
                else -> query.orderBy(Properties.createdAt to sortOrder)
            }

            // Apply pagination
            val properties = sortedQuery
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
                        businessName = row[Businesses.businessName],
                        verificationBadge = row[Businesses.verificationBadge],
                        viewCount = row[Properties.viewCount],
                        isFeatured = row[Properties.isFeatured],
                        createdAt = row[Properties.createdAt].toString()
                    )
                }

            // Fetch images for properties
            val propertyIds = properties.map { it.id }
            if (propertyIds.isNotEmpty()) {
                val images = PropertyImages
                    .selectAll().where { PropertyImages.propertyId inList propertyIds }
                    .map { row ->
                        row[PropertyImages.propertyId] to PropertyImageDto(
                            id = row[PropertyImages.id],
                            imageUrl = row[PropertyImages.imageUrl],
                            thumbnailUrl = row[PropertyImages.thumbnailUrl],
                            isPrimary = row[PropertyImages.isPrimary]
                        )
                    }
                    .groupBy({ it.first }, { it.second })

                // Attach images to properties
                properties.forEach { property ->
                    property.images = images[property.id] ?: emptyList()
                }
            }

            properties to total
        }
    }

    suspend fun findSimilarProperties(
        propertyId: Int,
        limit: Int = 5
    ): List<PropertyDto> {
        return DatabaseFactory.dbQuery {
            val property = Properties.selectAll().where { Properties.id eq propertyId }.singleOrNull()
                ?: return@dbQuery emptyList()

            val propertyType = property[Properties.propertyType]
            val city = property[Properties.city]
            val price = property[Properties.price]

            Properties
                .join(Businesses, JoinType.INNER, Properties.businessId, Businesses.id)
                .selectAll().where {
                    (Properties.id neq propertyId) and
                            (Properties.isActive eq true) and
                            (Properties.propertyType eq propertyType) and
                            (Properties.city eq city) and
                            (Properties.price greaterEq  price * 0.7) and (Properties.price lessEq price*1.3)
                }
                .orderBy(Properties.createdAt to SortOrder.DESC)
                .limit(limit)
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
                        businessName = row[Businesses.businessName],
                        verificationBadge = row[Businesses.verificationBadge],
                        viewCount = row[Properties.viewCount],
                        isFeatured = row[Properties.isFeatured],
                        createdAt = row[Properties.createdAt].toString()
                    )
                }
        }
    }
}
