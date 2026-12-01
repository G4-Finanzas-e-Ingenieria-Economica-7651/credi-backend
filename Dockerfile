# syntax=docker/dockerfile:1

FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY pom.xml mvnw ./
COPY .mvn .mvn
COPY config config
COPY src src

RUN mvn package -DskipTests -B \
    && find target -maxdepth 1 -type f -name '*.jar' ! -name '*.original' -exec cp {} /build/app.jar \;

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S credi && adduser -S -G credi credi \
    && mkdir -p /app/uploads \
    && chown -R credi:credi /app

COPY --from=builder --chown=credi:credi /build/app.jar /app/app.jar

USER credi:credi

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom"
ENV UPLOAD_DIR="/app/uploads"
ENV TZ="America/Lima"

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=45s --retries=5 \
    CMD wget -q -O /dev/null http://127.0.0.1:${PORT:-8080}/api/rate-caps/active || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
