# Runtime image for the Trophy server. Build the jar first (the Gradle build also contains
# the Android app, so it isn't built inside Docker):
#   ./gradlew :server:buildFatJar
FROM eclipse-temurin:17-jre-alpine

RUN addgroup -S trophy && adduser -S trophy -G trophy
WORKDIR /app
COPY build/libs/trophy-server.jar /app/trophy-server.jar
USER trophy

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/trophy-server.jar"]
