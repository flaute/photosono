# Build stage
FROM maven:3.10.3-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

# Run stage
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /build/target/photosono-*.jar /app/photosono.jar

ENV PHOTOSONO_INPUT_DIR=/input \
    PHOTOSONO_ORIGINALS_DIR=/originals \
    PHOTOSONO_UNKNOWN_TYPE_DIR=/unknown-type \
    PHOTOSONO_CORRUPTED_DIR=/corrupted \
    PHOTOSONO_INVALID_SIZE_DIR=/invalid-size

ENTRYPOINT ["java", "-jar", "/app/photosono.jar"]
