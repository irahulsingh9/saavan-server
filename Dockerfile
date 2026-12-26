# Production image for the Spring Boot server. Used by Render (see render.yaml).
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY . .
RUN mvn -q -pl server-spring -am package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /build/server-spring/target/server-spring-*.jar app.jar
ENV SAAVAN_MEDIA_DIR=/tmp/saavan-media \
    SAAVAN_JWT_KEY_DIR=/tmp/saavan-keys
EXPOSE 8081
# Hosting platforms give the port in PORT. Local Docker defaults to 8081.
ENTRYPOINT ["sh", "-c", "exec java -XX:MaxRAMPercentage=70 -Dserver.port=${PORT:-8081} -jar app.jar"]
