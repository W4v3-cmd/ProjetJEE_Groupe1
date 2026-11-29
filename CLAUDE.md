# ProjetJEE Groupe 1 : le dîner des philosophes en microservices

Projet de Master Informatique, groupe de 4. Énoncé : `projet (1).pdf`. On simule le dîner des philosophes avec des microservices Spring Boot, du cas naïf jusqu'à un protocole distribué d'exclusion mutuelle, puis du calcul distribué sur un graphe et un déploiement DevOps.

## Architecture

Projet Maven multi-modules dans `ProjetJEE/`, Java 21, Spring Boot 4.2.

| Module | Rôle | Port |
|---|---|---|
| `common` | messages partagés : `Event`, `EventType`, `ForkStatus` | |
| `monitor-service` | reçoit les événements HUNGRY / EATING / DONE (HTTP ou Kafka), tableau de bord Thymeleaf | 8080 |
| `supervisor-service` | état des fourchettes, version naïve ou verrouillée (`supervisor.locking`) | 8090 |
| `philosopher-service` | un philosophe, lancé N fois ; joue aussi Master ou Worker pour le graphe | 8081 + id |
| `zookeeper-dev` | serveur ZooKeeper local, sans Docker | 2181 |
| `integration-tests` | tests qui démarrent plusieurs vrais services reliés en HTTP | |

Le philosophe ne change jamais : la façon d'obtenir les fourchettes est une stratégie (interface `Forks`), choisie par `philosopher.mode` :

| Mode | Classe | Partie de l'énoncé |
|---|---|---|
| `free` | `NoForks` | 1 : philosophes gâtés |
| `supervised` | `SupervisedForks` | 2 : superviseur naïf, fourchettes une par une |
| `pair` | `PairForks` | 3.1 et 3.2 : les deux d'un coup, sans ou avec verrou |
| `token` | `token/TokenForks` + `TokenNode` | 3.3 : protocole par jetons, horloges de Lamport |
| `zookeeper` | `ZooKeeperForks` | 3.4 : verrous distribués Curator |

Partie 5 : package `philosopher-service/.../graph` (`Partitioner`, `DegreeWorker`, `GraphMaster`).
Partie 6 : `Dockerfile`, `docker-compose.yml`, `deploy/k8s/`, `deploy/prometheus.yml`, `.github/workflows/ci.yml`, Kafka (`KafkaEventPublisher`, `KafkaEventListener`).

## Commandes

```bash
cd ProjetJEE
./mvnw verify                 # tous les tests (environ 1 min), Java 21 obligatoire
./mvnw package                # jars exécutables : */target/*-exec.jar
./run.sh 5 [mode]             # moniteur + services utiles + 5 philosophes ; tableau de bord http://localhost:8080
docker compose up --build     # tout en conteneurs (Kafka, ZooKeeper, Prometheus sur :9090)
```

Mesures de performance de la partie 5 (désactivées par défaut) :
`./mvnw verify -pl integration-tests -am -Dbenchmark=true -Dtest=GraphBenchmarkIT -Dsurefire.failIfNoSpecifiedTests=false`

## Documentation

- `docs/api.md` : contrat de toutes les routes et propriétés. On le met à jour avant le code, dans la même PR.
- `docs/conception-jetons.md` : conception du protocole par jetons (sûreté, absence d'interblocage et de famine, exemple à 3 philosophes).
- `docs/rapport/partie-2.md` à `partie-5.md` : choix, résultats de tests, traces réelles, mesures, limites.
- `docs/feuille-de-route.md` : lots de travail et répartition.

## Conventions

- Une branche par tâche depuis `main`, une Pull Request relue par un autre membre.
- Messages de commit en français, à l'impératif.
- Commentaires en français, seulement pour expliquer un « pourquoi » non évident.
- Dans les parties 2 et 3.1, les failles sont voulues : on ne les corrige pas, on les prouve par des tests (`naive_*`).
- Les tests de concurrence utilisent un compteur par fourchette pendant chaque repas : au-delà de 1, c'est une violation de l'exclusion mutuelle.

## Points à connaître

- Si le terminal lance Java 17, on obtient `UnsupportedClassVersionError` : sur macOS, `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`.
- Ne pas redémarrer automatiquement un philosophe en mode `token` : il recréerait son jeton alors qu'un autre l'a peut-être.
- Le moniteur peut redémarrer sans risque avec Kafka : il relit tout le topic et reconstruit son tableau de bord.
- L'énoncé autorise l'IA comme assistant, mais chaque membre doit pouvoir expliquer et défendre le code (section 8.2). Quand on aide un membre, on explique le raisonnement, pas seulement la solution.
