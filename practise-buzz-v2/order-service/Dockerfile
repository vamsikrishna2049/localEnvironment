# Stage 1: Build executable JAR using Maven & JDK 21
FROM maven:3.9.9-eclipse-temurin-21 AS builder
WORKDIR /build
COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn clean package -DskipTests -B

# Stage 2: Minimal Google Distroless runtime (non-root UID 65532, no shell)
FROM gcr.io/distroless/java21-debian12:nonroot
ARG APP_VERSION=dev
ENV APP_VERSION=${APP_VERSION}
WORKDIR /app
COPY --from=builder --chown=nonroot:nonroot /build/target/*.jar /app/app.jar
EXPOSE 8082
ENTRYPOINT ["java", "-Djava.io.tmpdir=/tmp", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
