# syntax=docker/dockerfile:1
FROM eclipse-temurin:17-jdk-jammy AS build

WORKDIR /workspace
COPY gradlew build.gradle settings.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew
COPY src ./src
RUN --mount=type=cache,target=/root/.gradle ./gradlew bootJar --no-daemon

FROM eclipse-temurin:17-jre-jammy AS runtime

WORKDIR /app
RUN groupadd --system --gid 10001 opervia \
    && useradd --system --uid 10001 --gid opervia --no-create-home opervia
COPY --from=build --chown=opervia:opervia /workspace/build/libs/*.jar /app/app.jar

ENV PORT=10000
EXPOSE 10000
USER opervia
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
