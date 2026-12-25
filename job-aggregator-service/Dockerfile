FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /src
COPY . .
RUN mvn -q -B -pl job-aggregator-service -am package -DskipTests

FROM eclipse-temurin:21-jre-alpine
# Pull latest Alpine security updates at build time so Trivy OS scans stay clean
RUN apk upgrade --no-cache
WORKDIR /app
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app
COPY --from=build /src/job-aggregator-service/target/*.jar app.jar
USER 10001:10001
EXPOSE 8082
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
