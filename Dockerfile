# syntax=docker/dockerfile:1
# Multi-stage build: every test (TypeScript and Java, both over protocol/fixtures) runs inside the build,
# so a failing test fails the image. No secret is baked in: configuration comes from the environment only.

# --- Client: build and test the React app -------------------------------------------------------------
FROM node:26-slim AS client
WORKDIR /build
COPY protocol/ protocol/
COPY client/package.json client/package-lock.json client/
RUN --mount=type=cache,target=/root/.npm npm ci --prefix client
COPY client/ client/
WORKDIR /build/client
RUN npm test && npm run build

# --- Server: test and package Spring Boot with the client build as static resources -------------------
FROM maven:3.9-eclipse-temurin-25 AS server
WORKDIR /build
COPY protocol/ protocol/
COPY server/pom.xml server/
COPY server/src/ server/src/
COPY --from=client /build/client/dist/ server/src/main/resources/static/
WORKDIR /build/server
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package

# --- Runtime: JRE only, non-root -----------------------------------------------------------------------
FROM eclipse-temurin:25-jre
RUN groupadd --system belote \
    && useradd --system --gid belote --no-create-home belote \
    && mkdir /data \
    && chown belote:belote /data
WORKDIR /app
COPY --from=server /build/server/target/belote-server.jar app.jar
USER belote
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
