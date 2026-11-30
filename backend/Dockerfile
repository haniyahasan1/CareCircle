# syntax=docker/dockerfile:1
#
# The API as a container image, in two stages:
#   1. "build": a full JDK + Maven compiles and packages the app (big, thrown away afterwards)
#   2. runtime: only a Java runtime (JRE) and the packaged app (small, what actually ships)
#
# Tests aren't run here: CI runs them before building the image (they need Docker themselves).

# ---------- 1. Build ----------
# --platform=$BUILDPLATFORM: compile on the build machine's own CPU type, even when making an
# image for another one (e.g. an ARM server). A .jar runs anywhere, so this is safe and much
# faster than compiling under emulation.
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jdk AS build
WORKDIR /src

# Download dependencies first, in their own layer: they only change when pom.xml does, so
# Docker reuses this layer on most rebuilds. The cache mount keeps ~/.m2 between builds too.
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline

COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests

# Split the jar into layers: libraries (rarely change) and our code (changes every commit),
# so an update only re-downloads the small code layer.
RUN java -Djarmode=tools -jar target/carecircle-backend-*.jar extract --layers --launcher --destination extracted

# ---------- 2. Runtime ----------
# Alpine Linux: the same Java runtime on a much smaller base image.
FROM eclipse-temurin:21-jre-alpine

# Don't run as root: if the app were ever compromised, the attacker gets a powerless user.
RUN addgroup -S carecircle && adduser -S -G carecircle -H carecircle
WORKDIR /app
COPY --from=build /src/extracted/dependencies/ ./
COPY --from=build /src/extracted/spring-boot-loader/ ./
COPY --from=build /src/extracted/snapshot-dependencies/ ./
COPY --from=build /src/extracted/application/ ./
USER carecircle

EXPOSE 8080
# Use up to 75% of the container's memory limit for the Java heap; restart cleanly on out-of-memory.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
