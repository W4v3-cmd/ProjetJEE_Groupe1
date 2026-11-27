# Partie 6 : approche DevOps

## Ce qui a été mis en place

| Énoncé | Réalisation | Fichiers |
|---|---|---|
| Docker | un `Dockerfile` en deux étapes pour les 3 services, et `docker compose` pour tout lancer | `ProjetJEE/Dockerfile`, `ProjetJEE/docker-compose.yml` |
| Kafka | les philosophes publient leurs événements dans un topic, le moniteur les consomme | `KafkaEventPublisher`, `KafkaEventListener` |
| Kubernetes | manifestes pour tout le système, philosophes en StatefulSet | `ProjetJEE/deploy/k8s/` |
| CI/CD | GitHub Actions : tests, validation Kubernetes, images publiées, déploiement | `.github/workflows/ci.yml` |
| Supervision | sondes de santé, métriques Prometheus, Prometheus inclus | `/actuator/*`, `MonitorMetrics`, `deploy/prometheus.yml` |
| Journalisation | logs en JSON (format ECS), prêts à être centralisés | `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs` |
| Gestion des pannes | politique de redémarrage réfléchie, sondes, reconstruction de l'état par Kafka | voir la section 5 |

## 1. Conteneurisation

Le `Dockerfile` sert pour les trois services : on choisit le module avec `--build-arg MODULE=...`.

- **Étape 1** : compilation avec Maven dans un conteneur. Le résultat ne dépend pas de la machine, et le cache Maven est conservé entre deux constructions.
- **Étape 2** : image finale avec seulement Java 21 (JRE) et le jar exécutable, lancée avec un utilisateur non root.

`docker compose up --build` lance Kafka, ZooKeeper, le moniteur, le superviseur, 5 philosophes et Prometheus. Le mode se choisit avec une variable d'environnement (`MODE=pair docker compose up`). Toutes les propriétés Spring passent en variables d'environnement (`philosopher.mode` devient `PHILOSOPHER_MODE`).

## 2. Kafka : communication asynchrone

Avec `events.transport=kafka`, un philosophe publie ses événements dans le topic `philosopher-events` (3 partitions) au lieu d'appeler le moniteur en HTTP. La clé du message est l'id du philosophe : Kafka garde l'ordre des messages d'une même clé, donc les événements d'un philosophe arrivent dans l'ordre.

Ce que ça change :

- un philosophe n'attend plus le moniteur, et ne perd plus ses événements quand le moniteur est arrêté : ils attendent dans le topic ;
- le moniteur prend un nouveau groupe de consommateurs à chaque démarrage et lit le topic depuis le début. Il reconstruit donc tout son tableau de bord à partir de l'historique (principe de l'« event sourcing »).

Tests : `KafkaEventPublisherTest` (unitaire), `KafkaEventListenerTest` (broker Kafka embarqué, messages illisibles ou invalides ignorés), et `KafkaIT.monitorStartedLateReceivesEveryEventWithoutGap` : le moniteur démarre 3 s après les philosophes et reçoit tous leurs événements depuis clock = 1, sans aucun trou.

## 3. Kubernetes

`kubectl apply -k deploy/k8s` déploie tout dans le namespace `philosophes` :

- **philosophes** : un StatefulSet de 5 pods et un service « headless ». Chaque pod a un nom et une adresse DNS stables (`philosopher-0.philosopher`), indispensables pour que les philosophes se trouvent dans le protocole par jetons. Le numéro de philosophe vient du numéro du pod (label `apps.kubernetes.io/pod-index`, transmis par l'API Downward) ;
- **moniteur et superviseur** : des Deployments avec sondes de démarrage, de vie et de disponibilité branchées sur Actuator (`/actuator/health/liveness` et `/readiness`) ;
- **Kafka, ZooKeeper, Prometheus** : un Deployment et un Service chacun ;
- **réglages communs** : une ConfigMap (mode, adresses, durées) ;
- **accès** : tableau de bord sur `localhost:30080`, Prometheus sur `localhost:30090` (NodePort).

Les 15 ressources sont validées par kubeconform (`Valid: 15, Invalid: 0`). Kubernetes n'était pas activé dans Docker Desktop pendant ce travail : le déploiement réel reste à tester (*Settings → Kubernetes → Enable*).

## 4. CI/CD

`.github/workflows/ci.yml` s'exécute à chaque push et à chaque Pull Request :

1. **build-and-test** : Java 21, `./mvnw verify` (102 tests), rapports de tests conservés même en cas d'échec ;
2. **validate-k8s** : assemblage des manifestes avec kustomize, puis validation avec kubeconform ;
3. **docker** (sur `main` seulement) : construction des 3 images et publication sur GitHub Container Registry, avec deux étiquettes (`latest` et le numéro du commit) ;
4. **deploy** (sur `main` seulement) : si un secret `KUBECONFIG` est configuré, les images de ce commit sont déployées sur le cluster, et on attend que le déploiement soit terminé. Sans secret, l'étape est ignorée.

Le fichier est validé par actionlint. Il n'a pas encore tourné, puisque le code n'a pas encore été poussé sur GitHub.

## 5. Supervision et gestion des pannes

**Supervision.** Chaque service expose `/actuator/health` et `/actuator/prometheus`. Prometheus collecte toutes les 5 s les métriques techniques (JVM, HTTP) et nos métriques métier :

- `monitor_events_received` : nombre d'événements reçus ;
- `monitor_philosophers_eating` : nombre de philosophes en train de manger ;
- `monitor_philosophers_known` : nombre de philosophes qui ont envoyé au moins un événement.

En vrai, les 7 cibles (moniteur, superviseur, 5 philosophes) étaient bien vues par Prometheus.

**Politique de redémarrage.** C'est un choix réfléchi, pas un oubli :

| Service | Redémarrage automatique | Pourquoi |
|---|---|---|
| moniteur | oui | il reconstruit son état en relisant Kafka |
| Kafka, ZooKeeper, Prometheus | oui | services d'infrastructure |
| philosophes | **non** | un philosophe relancé à neuf recréerait le jeton de sa fourchette alors qu'un autre l'a peut-être : deux jetons, exclusion mutuelle cassée |
| superviseur | **non** | il oublierait qui tient quelle fourchette |

Il vaut mieux une panne visible qu'un redémarrage qui casse la sûreté. Pour la même raison, le StatefulSet des philosophes n'a pas de sonde de vie dans Kubernetes.

## 6. Essai en vrai avec `docker compose` (mode jetons, transport Kafka)

| Essai | Résultat |
|---|---|
| Démarrage complet | toute la pile prête en 98 s (attente de Kafka comprise) |
| Fonctionnement | 4 à 5 repas par philosophe en 48 s (durées de 200 à 1 500 ms), **aucun cas de voisins mangeant en même temps** (analyse des logs des 5 conteneurs) |
| Kafka | tous les événements arrivent au moniteur |
| Moniteur arrêté 20 s puis relancé | 137 événements avant l'arrêt, 371 après le redémarrage, historique repris depuis clock 1 : **rien de perdu** |
| Philosophe P2 arrêté pendant 30 s | P1 et P3 (ses voisins) ne mangent plus du tout, P0 et P4 presque plus : limite connue du protocole par jetons |
| Prometheus | les 7 cibles collectées |

## 7. Problèmes découverts grâce au déploiement

Le passage en conteneurs a révélé deux problèmes invisibles dans les tests en un seul processus.

1. **Démarrage de 4 à 5 minutes.** Les 7 JVM démarrent en même temps dans de petits conteneurs (320 Mo) et se disputent le processeur de la machine virtuelle Docker. L'état des threads montrait le moniteur occupé à charger ses classes, avec 32 s de calcul pour le seul thread principal. Correction : `-XX:TieredStopAtLevel=1 -XX:+UseSerialGC` (compilation JIT légère, ramasse-miettes série). Le démarrage passe de 272 s à 28 s.
2. **Protocole par jetons bloqué.** Sur des machines lentes, chaque envoi HTTP pouvait attendre jusqu'à 2 s. Les rediffusions de demandes s'accumulaient dans la file d'envoi, et les jetons restaient coincés derrière : c'est une variante de la tempête de messages de la partie 3.3. Corrections dans `TokenNode` :
   - les jetons ont leur propre file d'envoi, prioritaire (`tokenOutbox`) ;
   - une demande n'est rediffusée que si l'envoi précédent est terminé.

   Tous les tests passent toujours, et le débit des tests de concurrence passe de 121-125 à 165-169 repas par philosophe en 3 s.

Un troisième point reste à améliorer : un philosophe arrêté met plus de 10 s à s'éteindre proprement, et Docker finit par le tuer (code 137).

## 8. Limites

- Kubernetes n'a pas été testé sur un vrai cluster (manifestes validés seulement).
- La chaîne CI/CD n'a pas encore tourné sur GitHub.
- Kafka, ZooKeeper et le moniteur ne sont pas répliqués : chacun est un point unique de défaillance. En production, on utiliserait 3 brokers Kafka, un ensemble de 3 ZooKeeper, et un stockage persistant pour Kafka.
- L'état des philosophes et du superviseur n'est pas persisté : c'est pourquoi on ne les redémarre pas automatiquement.
