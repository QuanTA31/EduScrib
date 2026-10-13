# syntax=docker/dockerfile:1
# EduScrib backend image. Build context: be/   (docker build -t eduscrib-be be)

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
# Resolve dependencies first so they stay cached until pom.xml changes
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package \
    && cp target/be-*.jar /app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --create-home app \
    && mkdir -p /data/storage \
    && chown -R app:app /data
WORKDIR /app
COPY --from=build --chown=app:app /app.jar app.jar
USER app

ENV SPRING_PROFILES_ACTIVE=prod \
    STORAGE_ROOT=/data/storage \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError"
VOLUME /data/storage
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
