# syntax=docker/dockerfile:1.7
# Une seule recette pour les trois services. On choisit le module à construire avec --build-arg MODULE=...
#   docker build --build-arg MODULE=monitor-service -t projetjee/monitor-service .

# Étape 1 : compilation avec Maven, dans un conteneur (le résultat ne dépend pas de la machine)
FROM maven:3.9-eclipse-temurin-21 AS build
ARG MODULE
WORKDIR /build
COPY . .
# Le cache Maven est gardé entre deux constructions : on ne retélécharge pas les dépendances
RUN --mount=type=cache,target=/root/.m2 mvn -q -B -pl ${MODULE} -am package -DskipTests

# Étape 2 : image finale, avec seulement Java (JRE) et le jar exécutable
FROM eclipse-temurin:21-jre
ARG MODULE
RUN useradd --system --uid 1001 app
WORKDIR /app
COPY --from=build /build/${MODULE}/target/${MODULE}-*-exec.jar app.jar
# On ne tourne pas en root
USER app
EXPOSE 8080
ENV SERVER_PORT=8080 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
