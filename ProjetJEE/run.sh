#!/usr/bin/env bash
# Lance le moniteur, les services nécessaires au mode choisi, et N philosophes. Ctrl+C arrête tout.
#
# Usage : ./run.sh [N] [mode] [options supplémentaires pour les philosophes]
#   ./run.sh 5                 partie 1 : philosophes gâtés
#   ./run.sh 5 supervised      partie 2 : superviseur naïf, fourchettes une par une
#   ./run.sh 5 pair            partie 3.1 : les deux fourchettes d'un coup, sans verrou
#   ./run.sh 5 pair-locked     partie 3.2 : les deux fourchettes d'un coup, avec verrou
#   ./run.sh 5 token           partie 3.3 : protocole distribué par jetons, sans superviseur
#   ./run.sh 5 zookeeper       partie 3.4 : verrous distribués ZooKeeper (lance un ZooKeeper local)
#
# Exemple pour provoquer vite l'interblocage de la partie 2 :
#   ./run.sh 5 supervised --philosopher.min-duration-ms=0 --philosopher.max-duration-ms=20
#
# Prérequis : ./mvnw package (pour construire les jars) et Java 21.

N=${1:-5}
MODE=${2:-free}
shift 2 2>/dev/null
EXTRA_ARGS=("$@")

JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
VERSION=0.0.1-SNAPSHOT
mkdir -p logs

trap 'echo "Arrêt..."; kill $(jobs -p) 2>/dev/null; exit 0' INT TERM

"$JAVA" -jar monitor-service/target/monitor-service-$VERSION-exec.jar > logs/monitor.log 2>&1 &
echo "Moniteur lancé : http://localhost:8080"

PHILOSOPHER_MODE=$MODE
case $MODE in
    supervised|pair|pair-locked)
        LOCKING=false
        [ "$MODE" = "pair-locked" ] && LOCKING=true && PHILOSOPHER_MODE=pair
        "$JAVA" -jar supervisor-service/target/supervisor-service-$VERSION-exec.jar \
            --forks.count=$N --supervisor.locking=$LOCKING > logs/supervisor.log 2>&1 &
        echo "Superviseur lancé : http://localhost:8090/forks (verrou : $LOCKING)"
        ;;
    zookeeper)
        "$JAVA" -jar zookeeper-dev/target/zookeeper-dev-$VERSION.jar 2181 > logs/zookeeper.log 2>&1 &
        echo "ZooKeeper local lancé : localhost:2181"
        ;;
esac

sleep 3   # laisse le temps aux services de démarrer avant les philosophes

for ((i = 0; i < N; i++)); do
    "$JAVA" -jar philosopher-service/target/philosopher-service-$VERSION-exec.jar \
        --philosopher.id=$i --server.port=$((8081 + i)) \
        --philosopher.count=$N --philosopher.mode=$PHILOSOPHER_MODE \
        "${EXTRA_ARGS[@]}" > logs/philosopher-$i.log 2>&1 &
    echo "Philosophe $i lancé (port $((8081 + i)), mode $MODE)"
done

echo "Logs dans le dossier logs/. Ctrl+C pour tout arrêter."
wait
