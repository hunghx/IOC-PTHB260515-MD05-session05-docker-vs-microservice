# syntax=docker/dockerfile:1

# Stage 1: Build with Gradle (Alpine + JDK 17)
FROM gradle:8.14.3-jdk17-alpine AS builder
USER root
WORKDIR /app

ENV GRADLE_USER_HOME=/root/.gradle

# Copy build scripts first to leverage Docker layer caching
COPY settings.gradle build.gradle gradle.properties ./

# Download dependencies using BuildKit cache mount (shared across builds & services)
RUN --mount=type=cache,id=gradle-cache,target=/root/.gradle,sharing=locked \
    gradle dependencies --no-daemon

# Copy source code and build bootJar reusing the Gradle cache
COPY src ./src
RUN --mount=type=cache,id=gradle-cache,target=/root/.gradle,sharing=locked \
    gradle bootJar -x test --no-daemon \
    && find build/libs -maxdepth 1 -name "*.jar" ! -name "*-plain.jar" -exec cp {} /app/app.jar \;

# Stage 2: Lightweight JRE Runtime
FROM eclipse-temurin:17-jre-alpine AS runtime
WORKDIR /app

# Run as non-root user
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

COPY --from=builder --chown=appuser:appgroup /app/app.jar app.jar

USER appuser

EXPOSE 8082

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
