# syntax=docker/dockerfile:1
# Genesis Drop backend: build the Spring Boot jar, run it on a slim JRE as a non-root user.

FROM eclipse-temurin:21.0.13.1_2-jdk-noble AS build
WORKDIR /workspace
# Dependencies first so they are cached between source changes.
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN ./gradlew --no-daemon --quiet dependencies > /dev/null
COPY src/main ./src/main
RUN ./gradlew --no-daemon --quiet bootJar \
 && java -Djarmode=tools -jar build/libs/genesis-drop-*.jar extract --layers --launcher --destination /workspace/extracted

FROM eclipse-temurin:21.0.13.1_2-jre-noble
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --home-dir /app --shell /usr/sbin/nologin app \
 && mkdir -p /tmp/genesis-drop \
 && chown app:app /tmp/genesis-drop
WORKDIR /app
# Layered copy: dependencies change rarely, the application often.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./
USER app
# Size the heap from the container memory limit (compose sets mem_limit).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError" \
    TEMPORARY_FILE_PATH=/tmp/genesis-drop
EXPOSE 8100
HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=5 \
  CMD curl -fsS http://127.0.0.1:8100/actuator/health/readiness > /dev/null || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
