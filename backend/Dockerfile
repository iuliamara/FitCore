FROM eclipse-temurin:21.0.9_10-jdk-jammy@sha256:41c8a28993a03b5dd042ce1afc7973c9a98bfbbbd6336eb1e32e673b1718d99c AS build
WORKDIR /workspace/backend
COPY backend/gradlew backend/build.gradle backend/settings.gradle ./
COPY backend/gradle/ ./gradle/
COPY backend/src/ ./src/
RUN sh ./gradlew --no-daemon bootJar

FROM eclipse-temurin:21.0.9_10-jre-jammy@sha256:cc11c035bb25cc709d7b1e3f43cbff15d69e06e2dba23eec431b64627d27e705
RUN command -v wget \
    && groupadd --system --gid 10001 fitcore \
    && useradd --system --uid 10001 --gid fitcore --no-create-home --shell /usr/sbin/nologin fitcore \
    && install -d -m 0755 /var/lib/fitcore \
    && install -d -m 0750 -o fitcore -g fitcore /var/lib/fitcore/data
WORKDIR /app
COPY --from=build /workspace/backend/build/libs/fitcore-backend-0.0.1-SNAPSHOT.jar ./fitcore.jar
USER 10001:10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/fitcore.jar"]
