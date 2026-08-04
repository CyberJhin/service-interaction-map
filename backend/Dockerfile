FROM gradle:8.10.2-jdk21 AS build
WORKDIR /workspace
COPY . .
RUN chmod +x gradlew && ./gradlew :backend:bootJar --no-daemon

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
RUN useradd --system --uid 10001 --create-home service-map \
    && mkdir -p /app/storage /app/legacy-data \
    && chown -R service-map:service-map /app
COPY --from=build --chown=service-map:service-map /workspace/backend/build/libs/app.jar /app/app.jar
USER service-map
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=prod
ENV SERVICE_MAP_SOURCE_STORAGE_DIR=/app/storage
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
