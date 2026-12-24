# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml ./
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests package

FROM eclipse-temurin:25-jre
ARG APP_UID=1001
RUN useradd --uid "${APP_UID}" --create-home --shell /usr/sbin/nologin app
WORKDIR /app
COPY --from=build /build/target/sonarqube-issue-exporter-*.jar app.jar
USER app
ENV SERVER_ADDRESS=0.0.0.0 \
    SERVER_PORT=8080 \
    SONAR_EXPORT_REMOTE_ONLY=true \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
