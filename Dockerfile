# syntax=docker/dockerfile:1
# Dockerfile compartido por los 3 servicios. Uso: docker build --build-arg MODULO=cuentas-service .
# Compila con Maven dentro del contenedor: no se necesita Java ni Maven instalados en el PC.

FROM maven:3.9-eclipse-temurin-11 AS build
WORKDIR /src
COPY pom.xml .
COPY cuentas-service/pom.xml cuentas-service/
COPY transferencias-service/pom.xml transferencias-service/
COPY gateway/pom.xml gateway/
COPY cuentas-service/src cuentas-service/src
COPY transferencias-service/src transferencias-service/src
COPY gateway/src gateway/src
ARG MODULO
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl ${MODULO} -am package -DskipTests

FROM eclipse-temurin:11-jre
ARG MODULO
WORKDIR /app
COPY --from=build /src/${MODULO}/target/${MODULO}.jar /app/app.jar
# El proceso no corre como root dentro del contenedor
RUN useradd --system --no-create-home app
USER app
ENV JAVA_TOOL_OPTIONS="-Xms64m -Xmx256m -XX:+UseSerialGC"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
