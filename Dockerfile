# Imaginea backend-ului (modulul api) pentru gazduirea online (Render). Frontend-ul sta separat, pe Vercel.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle gradle.properties ./
COPY gradle ./gradle
COPY backend ./backend
RUN chmod +x gradlew && ./gradlew --no-daemon :api:bootJar -x test

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 golstat
COPY --from=build /src/backend/api/build/libs/api-0.1.0.jar /app/app.jar
USER golstat
# instanta gratuita Render are 512 MB; lasam loc pentru metaspace si thread-uri
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
