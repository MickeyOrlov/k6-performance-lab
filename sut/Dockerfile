# Build the jar first: ./gradlew :sut:bootJar
FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
RUN addgroup -S shop && adduser -S shop -G shop
USER shop
COPY build/libs/shop.jar /app/shop.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/shop.jar"]
