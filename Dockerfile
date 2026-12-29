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

# Everything lives in one folder (one mount), so moving input files to processed is an instant rename.
ENV PHOTOSONO_INPUT_DIR=/data/input \
    PHOTOSONO_PROCESSED_DIR=/data/processed \
    PHOTOSONO_ORIGINALS_DIR=/data/originals \
    PHOTOSONO_UNKNOWN_TYPE_DIR=/data/unknown-type \
    PHOTOSONO_CORRUPTED_DIR=/data/corrupted \
    PHOTOSONO_INVALID_SIZE_DIR=/data/invalid-size \
    PHOTOSONO_REPORT_FILE=/data/photosono-report.txt

ENTRYPOINT ["java", "-jar", "/app/photosono.jar"]
