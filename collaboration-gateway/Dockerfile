FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src/main ./src/main
COPY Healthcheck.java .
RUN mvn -B -DskipTests package && javac Healthcheck.java
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system codemesh && useradd --system --gid codemesh codemesh
COPY --from=build /build/target/codemesh-collaboration-gateway-0.1.0-SNAPSHOT.jar app.jar
COPY --from=build /build/Healthcheck.class /app/Healthcheck.class
USER codemesh
EXPOSE 8081
ENTRYPOINT ["java","-jar","/app/app.jar"]
