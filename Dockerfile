FROM eclipse-temurin:21-jdk-jammy as deps

WORKDIR /src_d

COPY --chmod=0755 mvnw mvnw
COPY .mvn/ .mvn/

RUN --mount=type=bind,source=pom.xml,target=pom.xml \
    --mount=type=cache,target=/root/.m2 ./mvnw dependency:go-offline -DskipTests

FROM deps as package

WORKDIR /src_d

COPY ./src src/
RUN --mount=type=bind,source=pom.xml,target=pom.xml \
    --mount=type=cache,target=/root/.m2 \
    ./mvnw clean install -DskipTests && \
    mv target/$(./mvnw help:evaluate -Dexpression=project.artifactId -q -DforceStdout)-$(./mvnw help:evaluate -Dexpression=project.version -q -DforceStdout).jar target/app.jar


FROM package as extract

WORKDIR /src_d

RUN java -Djarmode=layertools -jar target/app.jar extract --destination target/extracted

FROM eclipse-temurin:21-jre-jammy AS final

RUN useradd -r -u 10001 appuser
USER appuser

COPY --from=extract src_d/target/extracted/dependencies/ ./
COPY --from=extract src_d/target/extracted/spring-boot-loader/ ./
COPY --from=extract src_d/target/extracted/snapshot-dependencies/ ./
COPY --from=extract src_d/target/extracted/application/ ./

EXPOSE 8080

ENTRYPOINT [ "java", "org.springframework.boot.loader.launch.JarLauncher" ]