# Multi-stage Dockerfile for Vehicle Traffic Fine Management System
# Stage 1: Download pinned MySQL Connector/J (SHA-256 verified) & compile Java 17 backend
FROM eclipse-temurin:17-jdk-jammy AS builder

WORKDIR /app

ENV DRIVER_VERSION=8.4.0
ENV DRIVER_URL=https://repo1.maven.org/maven2/com/mysql/mysql-connector-j/${DRIVER_VERSION}/mysql-connector-j-${DRIVER_VERSION}.jar
ENV DRIVER_SHA256=d77962877d010777cff997015da90ee689f0f4bb76848340e1488f2b83332af5

RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates && rm -rf /var/lib/apt/lists/* \
    && mkdir -p backend/lib backend/out \
    && curl -fsSL "$DRIVER_URL" -o "backend/lib/mysql-connector-j-${DRIVER_VERSION}.jar" \
    && echo "${DRIVER_SHA256}  backend/lib/mysql-connector-j-${DRIVER_VERSION}.jar" | sha256sum -c -

COPY backend/src ./backend/src
RUN find backend/src -name "*.java" > /tmp/sources.txt \
    && javac --release 17 -encoding UTF-8 -cp "backend/lib/mysql-connector-j-${DRIVER_VERSION}.jar" -d backend/out @/tmp/sources.txt \
    && rm -f /tmp/sources.txt

# Stage 2: Minimal runtime with JRE 17 + Tesseract OCR (English traineddata) + CA certs for TiDB SSL
FROM eclipse-temurin:17-jre-jammy

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-eng ca-certificates \
    && rm -rf /var/lib/apt/lists/* \
    && mkdir -p /app/uploads/evidence /app/backups

COPY --from=builder /app/backend/lib ./backend/lib
COPY --from=builder /app/backend/out ./backend/out
COPY frontend ./frontend

ENV PORT=8080
ENV DB_NAME=traffic_fine_db
ENV DB_SSL=true
ENV TF_TESSERACT_PATH=/usr/bin/tesseract
ENV TF_TESSDATA_PATH=/usr/share/tesseract-ocr/4.00/tessdata

EXPOSE 8080

CMD ["java", "-cp", "backend/out:backend/lib/mysql-connector-j-8.4.0.jar", "server.Main"]
