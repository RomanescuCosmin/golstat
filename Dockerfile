# Imaginea backend-ului (modulul api) pentru gazduirea online (Render). Frontend-ul sta separat, pe Vercel.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle gradle.properties ./
COPY gradle ./gradle
COPY backend ./backend
RUN chmod +x gradlew && ./gradlew --no-daemon :api:bootJar -x test
# jar-ul despachetat (lib/ separat) porneste mai repede decat jar-ul cu jar-uri imbricate
RUN java -Djarmode=tools -jar backend/api/build/libs/api-0.1.0.jar extract --destination /src/extras

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 1001 golstat
COPY --from=build /src/extras/ /app/
USER golstat
# Instanta gratuita Render: 512 MB, 0.1 CPU. Heap ~280 MB, restul pentru metaspace, cod compilat si fire.
# ParallelGC cu un fir (cat SerialGC pe un CPU) are in plus limita de "GC overhead": cand JVM-ul ar sta doar
# in colectare, arunca OutOfMemoryError, iar ExitOnOutOfMemoryError opreste procesul -> Render il reporneste
# in loc sa ramana agatat fara sa raspunda.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=55 -XX:+UseParallelGC -XX:ParallelGCThreads=1 -XX:+ExitOnOutOfMemoryError -XX:MaxMetaspaceSize=192m -XX:ReservedCodeCacheSize=64m -XX:MaxDirectMemorySize=32m -Xss512k"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/api-0.1.0.jar"]
