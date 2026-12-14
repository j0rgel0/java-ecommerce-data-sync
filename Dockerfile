FROM node:24-alpine AS web
WORKDIR /web
COPY dashboard/package*.json ./
RUN npm ci --no-audit --no-fund
COPY dashboard/ ./
COPY examples/mixed.csv /examples/mixed.csv
RUN npm test && npm run build

FROM eclipse-temurin:17-jdk-alpine AS backend
WORKDIR /project
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw
COPY src/ src/
COPY --from=web /web/dist/ src/main/resources/static/
ENV MAVEN_OPTS="-XX:ActiveProcessorCount=2 -Xmx256m"
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp verify

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=backend /project/target/orderflow.jar app.jar
ENV BIND_ADDRESS=0.0.0.0
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:ActiveProcessorCount=2", "-Xmx256m", "-jar", "app.jar"]
