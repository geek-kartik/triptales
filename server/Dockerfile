FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /app
COPY gradlew gradlew.bat settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle
COPY server ./server
COPY shared/build.gradle.kts ./shared/build.gradle.kts
COPY composeApp/build.gradle.kts ./composeApp/build.gradle.kts
RUN chmod +x gradlew && ./gradlew :server:installDist --no-daemon

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=build /app/server/build/install/server /app
RUN mkdir -p /app/uploads
EXPOSE 8080
ENTRYPOINT ["/app/bin/server"]
