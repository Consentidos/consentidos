# ================================
# Multi-stage Dockerfile for Spring Boot
# ================================

# Stage 1: Build - Use full JDK image for compilation
# Debian/Ubuntu-based tags: the -alpine variants are published for amd64 only
FROM eclipse-temurin:17-jdk AS builder

# Set working directory
WORKDIR /app

# Copy Gradle configuration files
COPY gradle gradle/
COPY gradlew .
COPY gradle.properties* .
COPY build.gradle .
COPY settings.gradle .

# Give execution permissions to Gradle wrapper and convert line endings
RUN sed -i 's/\r$//' ./gradlew && chmod +x ./gradlew

# Download dependencies (this layer is cached if dependencies don't change)
RUN ./gradlew dependencies --no-daemon

# Copy source code
COPY src src/

# Compile and build JAR
RUN ./gradlew build --no-daemon -x test

# ================================
# Stage 2: Runtime - Lightweight image with JRE only
FROM eclipse-temurin:17-jre

# curl is what the HEALTHCHECK below (and the workspace compose) call; the base image is not
# guaranteed to ship it
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

# Create non-root user for security
RUN groupadd --system --gid 1001 spring \
    && useradd --system --uid 1001 --gid spring --no-create-home spring

# Create directory for the application
WORKDIR /app

# Copy JAR from build stage
COPY --from=builder /app/build/libs/*.jar app.jar

# Change file owner
RUN chown spring:spring app.jar

# Switch to non-root user
USER spring

# Expose port (default Spring Boot port)
EXPOSE 8080

# Environment variables for JVM optimization in containers
ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=70.0 -XX:+UseG1GC"

# Command to run the application
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]

# Healthcheck to verify the application is running
HEALTHCHECK --interval=30s --timeout=3s --start-period=60s --retries=3 \
    CMD curl -f http://localhost:8080/api/health || exit 1