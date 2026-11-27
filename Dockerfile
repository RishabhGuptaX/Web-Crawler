FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
COPY examples ./examples
RUN mvn -B clean verify

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /build/target/advanced-web-crawler-1.2.0.jar /app/app.jar
COPY --from=build /build/examples /app/examples
VOLUME ["/app/reports", "/app/data"]
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
