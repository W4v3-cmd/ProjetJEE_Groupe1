# ProjetJEE Groupe 1 : le dîner des philosophes en microservices

Projet de Master Informatique. Des philosophes sont des microservices Spring Boot qui pensent, ont faim et mangent. On part d'une version sans ressource partagée, puis on ajoute les fourchettes : superviseur naïf, verrou, protocole distribué par jetons et ZooKeeper. On finit par du calcul distribué sur un graphe et un déploiement avec Docker, Kafka et Kubernetes. L'énoncé est dans `projet (1).pdf`.

## Lancer tout le système en une commande

Prérequis : Docker Desktop.

```bash
cd ProjetJEE
docker compose up --build
```

Ça lance Kafka, ZooKeeper, le moniteur, le superviseur, 5 philosophes et Prometheus. La première construction des images prend quelques minutes, et les services sont prêts environ 2 minutes après.

- Tableau de bord : http://localhost:8080
- Prometheus : http://localhost:9090
- État du protocole d'un philosophe : http://localhost:8081/token/state (8081 à 8085)

Par défaut, les philosophes utilisent le protocole par jetons. On peut choisir une autre partie de l'énoncé :

```bash
MODE=pair docker compose up --build        # superviseur avec verrou (partie 3.2)
MODE=zookeeper docker compose up --build   # verrous ZooKeeper (partie 3.4)
docker compose down                        # tout arrêter
```

## Lancer sans Docker

Prérequis : Java 21.

```bash
cd ProjetJEE
./mvnw package               # construit les jars
./run.sh 5                   # partie 1 : philosophes gâtés
./run.sh 5 supervised        # partie 2 : superviseur naïf (ajouter --philosopher.max-duration-ms=20 pour voir l'interblocage)
./run.sh 5 pair              # partie 3.1 : les deux fourchettes d'un coup, sans verrou
./run.sh 5 pair-locked       # partie 3.2 : avec verrou
./run.sh 5 token             # partie 3.3 : protocole par jetons
./run.sh 5 zookeeper         # partie 3.4 : ZooKeeper (serveur local fourni)
```

Ctrl+C arrête tout. Les logs sont dans `ProjetJEE/logs/`.

Calcul distribué sur un graphe (partie 5), une fois des philosophes lancés :

```bash
curl -X POST "localhost:8081/graph/master/degrees?nodes=20000&edges=100000"
curl -X POST "localhost:8081/graph/master/reachability?nodes=20000&edges=60000&source=0&target=19999"
```

## Tests

```bash
cd ProjetJEE
./mvnw verify                # 102 tests : unitaires, intégration, concurrence, résilience (environ 1 min)
```

Mesures de performance de la partie 5 (quelques minutes) :

```bash
./mvnw verify -pl integration-tests -am -Dbenchmark=true -Dtest=GraphBenchmarkIT -Dsurefire.failIfNoSpecifiedTests=false
```

Si vous obtenez `UnsupportedClassVersionError`, votre terminal utilise une autre version de Java. Sur macOS : `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`.

## Kubernetes

Avec Kubernetes activé (par exemple dans Docker Desktop) et les images construites par `docker compose build` :

```bash
cd ProjetJEE
kubectl apply -k deploy/k8s
kubectl -n philosophes get pods
```

Tableau de bord sur http://localhost:30080, Prometheus sur http://localhost:30090.

## Organisation du code

| Dossier | Contenu |
|---|---|
| `ProjetJEE/common` | messages partagés entre services |
| `ProjetJEE/monitor-service` | réception des événements (HTTP ou Kafka) et tableau de bord |
| `ProjetJEE/supervisor-service` | état des fourchettes, version naïve ou avec verrou |
| `ProjetJEE/philosopher-service` | le philosophe, ses stratégies de fourchettes, le protocole par jetons (`token/`), le Master–Worker (`graph/`) |
| `ProjetJEE/zookeeper-dev` | petit serveur ZooKeeper pour lancer la partie 3.4 sans Docker |
| `ProjetJEE/integration-tests` | tests avec plusieurs vrais services reliés en HTTP |
| `ProjetJEE/deploy` | manifestes Kubernetes et configuration Prometheus |
| `.github/workflows/ci.yml` | chaîne CI/CD |

## Documentation

- `docs/api.md` : contrat de toutes les routes et propriétés
- `docs/conception-jetons.md` : conception du protocole par jetons
- `docs/rapport/partie-2.md` à `partie-6.md` : rapport technique, partie par partie
- `docs/feuille-de-route.md` : lots de travail et répartition dans le groupe
