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
java -jar philosopher-service/target/philosopher-service-0.0.1-SNAPSHOT.jar \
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

| Code            | Cas                                                                 |
|-----------------|---------------------------------------------------------------------|
| `200 OK`        | **toujours**, même si `p` ne tenait pas la fourchette (naïf)        |
| `404 Not Found` | `id` inexistant                                                     |

### Configuration du philosophe (partie 2)

| Propriété           | Défaut                  | Rôle                                                   |
|---------------------|-------------------------|--------------------------------------------------------|
| `philosopher.mode`  | `free`                  | `free` = partie 1, `supervised` = partie 2             |
| `philosopher.count` | `5`                     | nombre de philosophes, pour calculer la fourchette droite |
| `supervisor.url`    | `http://localhost:8090` | adresse du `supervisor-service`                        |

## Tous les services

### `GET /actuator/health`

Vérifie qu'une instance est démarrée. Réponse : `{"status":"UP"}`.
