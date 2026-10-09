FROM gradle:8.5-jdk17-alpine AS build
WORKDIR /app

# Copy build files
COPY build.gradle.kts settings.gradle.kts ./
COPY src ./src

# Build the application
RUN gradle build --no-daemon

# Runtime stage
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# Create non-root user
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

# Copy built application
COPY --from=build /app/build/libs/local-platform.jar ./app.jar

# Create directories
RUN mkdir -p ./uploads ./logs && chown -R appuser:appgroup ./uploads ./logs

# Switch to non-root user
USER appuser

# Expose port
EXPOSE 8080

# Run the application
ENTRYPOINT ["java", "-jar", "app.jar"]
