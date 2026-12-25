# Stage 1: build the application JAR with Maven (JDK 17)
FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /app

# Copy only the build descriptor first so the dependency layer is cached
# whenever pom.xml has not changed.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

# Copy source code and package the executable Spring Boot fat JAR.
COPY src ./src
RUN mvn -B package -DskipTests && \
    rm -f target/*.original && \
    mv target/*.jar target/app.jar

# Stage 2: minimal JRE 17 runtime image running as a non-root user
FROM eclipse-temurin:17-jre AS runtime

RUN groupadd --system --gid 10001 appgroup && \
    useradd --system --uid 10001 --gid appgroup --no-create-home appuser

WORKDIR /app

COPY --from=build --chown=appuser:appgroup /app/target/app.jar /app/app.jar

USER appuser

EXPOSE 8080

# Use exec form so Java is PID 1 and receives SIGTERM directly for graceful shutdown.
# MaxRAMPercentage lets the JVM respect container memory limits.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
