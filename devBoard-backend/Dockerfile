FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp -DskipTests package && cp target/devboard-backend-*.jar /app.jar

FROM eclipse-temurin:17-jre-alpine
RUN apk add --no-cache curl \
    && addgroup -S devboard && adduser -S -G devboard devboard
WORKDIR /app
COPY --from=build /app.jar .
USER devboard
ENTRYPOINT ["java", "-jar", "app.jar"]
