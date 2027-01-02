# Single container for a small free host: Kafka + the Spring Boot app.
# docker-compose.yml is still the "proper" layout with one process per container.

# Stage 1: Build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY wikimedia-ingest/pom.xml wikimedia-ingest/
COPY kafka-consumer-api/pom.xml kafka-consumer-api/
COPY kafka-producer-api/pom.xml kafka-producer-api/
RUN mvn -B dependency:go-offline -pl kafka-consumer-api -am
COPY wikimedia-ingest/src wikimedia-ingest/src
COPY kafka-consumer-api/src kafka-consumer-api/src
RUN mvn -B package -pl kafka-consumer-api -am -DskipTests

FROM eclipse-temurin:21-jre-alpine AS jre

# Stage 2: Runtime. kafka-native needs roughly a quarter of the JVM broker's memory,
# but Apache recommends it for development and testing only.
FROM apache/kafka-native:4.4.0
COPY --from=jre /opt/java/openjdk /opt/java/openjdk
COPY --from=build /app/kafka-consumer-api/target/*.jar /app/app.jar
COPY --chmod=755 render/start.sh /app/start.sh

# The log cleaner reserves 128 MB by default, far more than this tiny broker needs.
ENV SPRING_PROFILES_ACTIVE=render \
    KAFKA_NODE_ID=1 \
    KAFKA_PROCESS_ROLES=broker,controller \
    KAFKA_LISTENERS=PLAINTEXT://localhost:9092,CONTROLLER://localhost:9093 \
    KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://localhost:9092 \
    KAFKA_LISTENER_SECURITY_PROTOCOL_MAP=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT \
    KAFKA_CONTROLLER_QUORUM_VOTERS=1@localhost:9093 \
    KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER \
    KAFKA_INTER_BROKER_LISTENER_NAME=PLAINTEXT \
    KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=1 \
    KAFKA_OFFSETS_TOPIC_NUM_PARTITIONS=1 \
    KAFKA_LOG_SEGMENT_BYTES=10485760 \
    KAFKA_LOG_RETENTION_BYTES=52428800 \
    KAFKA_LOG_CLEANER_DEDUPE_BUFFER_SIZE=8388608 \
    KAFKA_OPTS=-Xmx96m

CMD ["/app/start.sh"]
