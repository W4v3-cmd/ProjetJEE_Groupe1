# Contrats d'API

Ce fichier décrit comment les microservices communiquent entre eux. Toute modification d'une route ou d'un format de message doit être faite **ici d'abord**, puis dans le code, dans la même Pull Request.

Version actuelle : **partie 1, philosophes gâtés**. Les routes du superviseur (partie 2) et du protocole par jetons (partie 3.3) seront ajoutées au fil du projet.

## Vue d'ensemble

```
philosopher-service (id 0, port 8081) ─┐
philosopher-service (id 1, port 8082) ─┼── POST /events ──► monitor-service (port 8080) ──► GET /  (tableau de bord)
philosopher-service (id 2, port 8083) ─┘
```

Les philosophes ne communiquent pas entre eux dans la partie 1. Ils envoient seulement leurs événements au moniteur.

## Ports

| Service               | Port               | Exemple                     |
|-----------------------|--------------------|-----------------------------|
| `monitor-service`     | 8080               | http://localhost:8080       |
| `philosopher-service` | 8081 + `id`        | id 0 → 8081, id 4 → 8085    |

## Configuration d'un philosophe

Propriétés lues au démarrage (`application.properties`, surchargeables en ligne de commande) :

| Propriété        | Défaut                  | Rôle                                   |
|------------------|-------------------------|----------------------------------------|
| `philosopher.id` | `0`                     | identifiant unique du philosophe       |
| `server.port`    | `8081`                  | port HTTP de l'instance                |
| `monitor.url`    | `http://localhost:8080` | adresse du `monitor-service`           |
| `philosopher.min-duration-ms` | `1000`     | durée minimale de réflexion et de repas |
| `philosopher.max-duration-ms` | `5000`     | durée maximale de réflexion et de repas |
| `philosopher.autostart`       | `true`     | `false` pour ne pas lancer la boucle (tests) |

Lancer le philosophe n°2 :

```bash
java -jar philosopher-service/target/philosopher-service-0.0.1-SNAPSHOT-exec.jar \
     --philosopher.id=2 --server.port=8083
```

## monitor-service

### `POST /events`

Un philosophe signale un changement d'état.

**Corps de la requête** (`Content-Type: application/json`), correspond au record `com.projetjee.common.Event` :

```json
{
  "philosopherId": 2,
  "type": "EATING",
  "clock": 17,
  "timestamp": "2026-11-22T17:30:00Z"
}
```

| Champ           | Type                         | Description                                                                 |
|-----------------|------------------------------|-----------------------------------------------------------------------------|
| `philosopherId` | entier ≥ 0                   | identifiant du philosophe émetteur                                          |
| `type`          | `HUNGRY` \| `EATING` \| `DONE` | événement (voir cycle ci-dessous)                                           |
| `clock`         | entier ≥ 1                   | horloge logique locale du philosophe, incrémentée **avant** chaque envoi    |
| `timestamp`     | date ISO-8601 (UTC)          | heure réelle d'émission, utilisée **uniquement pour l'affichage**           |

**Réponses**

| Code              | Cas                                         |
|-------------------|---------------------------------------------|
| `202 Accepted`    | événement enregistré, pas de corps          |
| `400 Bad Request` | JSON invalide ou champ manquant             |

**Cycle d'un philosophe et événements émis**

```
Penser ──► HUNGRY ──► EATING ──► (mange) ──► DONE ──► Penser ...
```

Pour un même philosophe, `clock` augmente de 1 à chaque événement : HUNGRY (n), EATING (n+1), DONE (n+2), HUNGRY (n+3)…

**Règles côté moniteur**

- L'ordre des événements **d'un même philosophe** est reconstruit en triant par `clock`, pas par ordre d'arrivée : deux requêtes HTTP peuvent arriver dans le désordre.
- Les horloges de deux philosophes différents sont **indépendantes** : on ne peut pas en déduire un ordre entre leurs événements.
- Un trou dans la suite des `clock` d'un philosophe (par exemple 4 puis 6) signale un événement perdu.

**Règles côté philosophe**

- Si le moniteur ne répond pas, le philosophe journalise l'erreur et **continue sa boucle** : l'indisponibilité du moniteur ne doit jamais bloquer un philosophe.

### `GET /`

Tableau de bord HTML (Thymeleaf) : état courant de chaque philosophe et historique de ses événements trié par `clock`.

## supervisor-service

**Partie 2.** Port `8090`. Gère l'état des N fourchettes, numérotées de `0` à `N-1` (propriété `forks.count`).
Fourchette gauche du philosophe `i` = `i`, fourchette droite = `(i + 1) % N`.

Implémentation **volontairement naïve** : aucun contrôle de cohérence, aucune synchronisation (voir [guide-partie-2.md](guide-partie-2.md)).

### `GET /forks`

État de toutes les fourchettes.

```json
[
  {"forkId": 0, "available": false, "holder": 4},
  {"forkId": 1, "available": true,  "holder": null}
]
```

### `GET /forks/{id}`

```json
{"forkId": 1, "available": true, "holder": null}
```

| Code            | Cas                       |
|-----------------|---------------------------|
| `200 OK`        | fourchette existante      |
| `404 Not Found` | `id` hors de `[0, N-1]`   |

Le JSON correspond au record `com.projetjee.common.ForkStatus(int forkId, boolean available, Integer holder)`.

### `POST /forks/{id}/acquire?philosopherId={p}`

Le philosophe `p` demande la fourchette `id`. Pas de corps.

| Code            | Cas                                        |
|-----------------|--------------------------------------------|
| `200 OK`        | fourchette attribuée à `p`                 |
| `409 Conflict`  | fourchette déjà tenue, rien n'est modifié  |
| `404 Not Found` | `id` inexistant                            |

### `POST /forks/{id}/release?philosopherId={p}`

Le philosophe `p` rend la fourchette `id`. Pas de corps.

| Code            | Cas                                                                                   |
|-----------------|---------------------------------------------------------------------------------------|
| `200 OK`        | fourchette rendue. Version naïve : **toujours**, même si `p` ne la tenait pas          |
| `403 Forbidden` | version verrouillée (`supervisor.locking=true`) : `p` ne tient pas cette fourchette    |
| `404 Not Found` | `id` inexistant                                                                       |

### `POST /forks/pair/acquire?left={l}&right={r}&philosopherId={p}`

**Parties 3.1 et 3.2.** Le philosophe `p` demande ses deux fourchettes en une seule requête. Le superviseur vérifie `l` et `r`, puis réserve les deux ou refuse.

| Code            | Cas                                         |
|-----------------|---------------------------------------------|
| `200 OK`        | les deux fourchettes sont attribuées à `p`  |
| `409 Conflict`  | au moins une est prise, rien n'est modifié  |
| `404 Not Found` | `l` ou `r` inexistant                       |

Sans verrou (3.1), la vérification et la réservation ne sont pas atomiques : deux requêtes simultanées peuvent obtenir la même fourchette. Avec verrou (3.2), elles forment une section critique.

### `POST /forks/pair/release?left={l}&right={r}&philosopherId={p}`

Rend les deux fourchettes. Mêmes codes que `release` : `200`, ou `403` en version verrouillée si `p` ne les tient pas toutes les deux.

### Configuration du superviseur

| Propriété            | Défaut  | Rôle                                                              |
|----------------------|---------|-------------------------------------------------------------------|
| `forks.count`        | `5`     | nombre de fourchettes                                             |
| `supervisor.locking` | `false` | `false` = version naïve (2 et 3.1), `true` = avec verrou (3.2)    |

### Configuration du philosophe (parties 2 et 3)

| Propriété           | Défaut                  | Rôle                                                   |
|---------------------|-------------------------|--------------------------------------------------------|
| `philosopher.mode`  | `free`                  | `free` = partie 1, `supervised` = partie 2, `pair` = parties 3.1 et 3.2, `token` = partie 3.3, `zookeeper` = partie 3.4 |
| `philosopher.retry-delay-ms` | `100`          | délai avant de redemander une fourchette refusée       |
| `philosopher.count` | `5`                     | nombre de philosophes, pour calculer la fourchette droite |
| `supervisor.url`    | `http://localhost:8090` | adresse du `supervisor-service`                        |

## philosopher-service : protocole par jetons

**Partie 3.3**, actif seulement avec `philosopher.mode=token`. Les philosophes s'envoient ces messages directement, sans superviseur. Conception détaillée : [conception-jetons.md](conception-jetons.md).

| Route | Corps | Rôle |
|---|---|---|
| `POST /token/request` | `{"philosopherId": 2, "timestamp": 14, "firstFork": 2, "secondFork": 3}` | demande diffusée à tous |
| `POST /token/release` | `{"philosopherId": 2, "requestTimestamp": 14, "clock": 20}` | fin de repas diffusée à tous |
| `POST /token/transfer` | `{"forkId": 3, "seq": 7, "from": 4, "clock": 18}` | envoi d'un jeton à un seul philosophe |
| `GET /token/state` | | état courant : horloge, jetons détenus, file des demandes (pour déboguer) |

Toutes les routes `POST` répondent `200` une fois le message pris en compte. Sans cette réponse, l'expéditeur réessaie.

| Propriété | Défaut | Rôle |
|---|---|---|
| `philosopher.peers` | vide | adresses des philosophes dans l'ordre des id, séparées par des virgules |
| `philosopher.base-port` | `8081` | si `peers` est vide : philosophe `i` = `http://localhost:<base-port + i>` |
| `philosopher.token.resend-delay-ms` | `200` | délai entre deux renvois d'un message |

## Partie 3.4 : ZooKeeper

Avec `philosopher.mode=zookeeper`, chaque fourchette `f` est un verrou distribué (`InterProcessMutex` de Curator) sur le chemin `/philosophes/fourchettes/f`. Il n'y a pas de route HTTP supplémentaire : tout passe par le serveur ZooKeeper.

| Propriété | Défaut | Rôle |
|---|---|---|
| `zookeeper.connect` | `localhost:2181` | adresse du serveur ZooKeeper |

## philosopher-service : Master–Worker sur un graphe

**Partie 5.** Tout philosophe peut être Worker. Celui à qui on envoie une requête `/graph/master/*` joue le rôle de Master, et ses Workers sont les autres philosophes (`philosopher.peers`). Conception et résultats : [rapport/partie-5.md](rapport/partie-5.md).

### Routes du Master

| Route | Paramètres | Réponse |
|---|---|---|
| `POST /graph/master/degrees` | `nodes`, `edges`, `seed` (défaut 1), `partitions` (défaut : nombre de Workers), `workPerEdge` (défaut 0) | `{"nodes", "edges", "workers", "partitions", "correct", "distributedMs", "sequentialMs", "reassignments", "duplicatesIgnored", "maxDegree"}` |
| `POST /graph/master/reachability` | `nodes`, `edges`, `seed`, `source`, `target` | `{"source", "target", "reachable", "correct", "levels", "distributedMs", "reassignments"}` |

Le graphe est généré à partir de la graine : même graine, même graphe. `correct` compare le résultat distribué au calcul séquentiel.

### Routes d'un Worker

| Route | Corps | Réponse |
|---|---|---|
| `POST /graph/degree` | `{"taskId", "nodes": [...], "from": [...], "to": [...], "workPerEdge"}` | `{"taskId", "nodes": [...], "degrees": [...]}` |
| `PUT /graph/partitions/{key}` | `{"nodes": [...], "successors": [[...], ...]}` | `200` : partition gardée en mémoire |
| `POST /graph/bfs-step` | `{"partitionKey", "frontier": [...]}` | successeurs des nœuds de la frontière, ou `404` si la partition n'est pas chargée ici |

| Propriété | Défaut | Rôle |
|---|---|---|
| `graph.task-timeout-ms` | `5000` | délai maximum d'une tâche avant de la confier à un autre Worker |
| `graph.worker.delay-ms` | `0` | rend ce Worker lent exprès (tests de résilience) |

## Partie 6 : Kafka et supervision

Les philosophes peuvent envoyer leurs événements au moniteur par Kafka au lieu de `POST /events`. Le message est le même JSON que pour `POST /events`, avec pour clé l'id du philosophe.

| Propriété | Service | Défaut | Rôle |
|---|---|---|---|
| `events.transport` | philosophe | `http` | `http` = `POST /events`, `kafka` = topic Kafka |
| `events.kafka.enabled` | moniteur | `false` | `true` = le moniteur lit aussi le topic Kafka |
| `events.kafka.topic` | les deux | `philosopher-events` | nom du topic (3 partitions) |
| `spring.kafka.bootstrap-servers` | les deux | `localhost:9092` | adresse de Kafka |

Le moniteur prend un nouveau groupe de consommateurs à chaque démarrage et lit le topic depuis le début : après un redémarrage, il reconstruit tout son tableau de bord.

Tous les services exposent :

| Route | Rôle |
|---|---|
| `GET /actuator/health` | état général |
| `GET /actuator/health/liveness`, `/readiness` | sondes Kubernetes |
| `GET /actuator/prometheus` | métriques Prometheus (JVM, HTTP, et pour le moniteur `monitor_events_received`, `monitor_philosophers_eating`, `monitor_philosophers_known`) |

Dans Docker et Kubernetes, toutes les propriétés se donnent en variables d'environnement : `philosopher.mode` devient `PHILOSOPHER_MODE`, et ainsi de suite.

## Tous les services

### `GET /actuator/health`

Vérifie qu'une instance est démarrée. Réponse : `{"status":"UP"}`.
