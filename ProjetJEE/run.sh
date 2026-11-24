#!/usr/bin/env bash
# Lance le moniteur et N philosophes (5 par défaut). Ctrl+C arrête tout.
# Usage : ./run.sh [N]
# Prérequis : ./mvnw package (pour construire les jars) et Java 21.

N=${1:-5}
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
MONITOR_JAR=monitor-service/target/monitor-service-0.0.1-SNAPSHOT.jar
PHILOSOPHER_JAR=philosopher-service/target/philosopher-service-0.0.1-SNAPSHOT.jar
mkdir -p logs

trap 'echo "Arrêt..."; kill $(jobs -p) 2>/dev/null; exit 0' INT TERM

"$JAVA" -jar "$MONITOR_JAR" > logs/monitor.log 2>&1 &
echo "Moniteur lancé : http://localhost:8080"

for ((i = 0; i < N; i++)); do
    "$JAVA" -jar "$PHILOSOPHER_JAR" --philosopher.id=$i --server.port=$((8081 + i)) > logs/philosopher-$i.log 2>&1 &
    echo "Philosophe $i lancé (port $((8081 + i)))"
done

echo "Logs dans le dossier logs/. Ctrl+C pour tout arrêter."
wait
