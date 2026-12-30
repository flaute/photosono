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

# All four folders live on one disk (one mount), so moving files out of input is an instant rename.
ENV PHOTOSONO_INPUT_DIR=/data/input \
    PHOTOSONO_ORIGINALS_DIR=/data/originals \
    PHOTOSONO_FAILURES_DIR=/data/failures \
    PHOTOSONO_REPORTS_DIR=/data/reports

ENTRYPOINT ["java", "-jar", "/app/photosono.jar"]
