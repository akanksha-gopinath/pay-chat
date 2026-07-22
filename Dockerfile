FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
COPY gradle gradle
COPY gradlew build.gradle.kts settings.gradle.kts ./
RUN echo "" > gradle.properties
RUN ./gradlew dependencies --no-daemon || true
COPY src src
RUN ./gradlew installDist --no-daemon

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/build/install/pay-chat ./
CMD ["./bin/pay-chat"]
