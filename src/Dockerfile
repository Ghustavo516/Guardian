# syntax=docker/dockerfile:1

FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /app
COPY pom.xml .
COPY src ./src

RUN --mount=type=cache,target=/root/.m2 mvn -B -q clean package -DskipTests
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S guardian && adduser -S guardian -G guardian
WORKDIR /app
COPY --from=builder --chown=guardian:guardian /app/target/*.jar /app/app.jar
USER guardian
EXPOSE 8095
ENTRYPOINT ["java", "-jar", "/app/app.jar"]