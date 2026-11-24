# Feuille de route – ProjetJEE Groupe 1

## Vue d'ensemble

Le projet se découpe en 7 lots de travail (L0 à L6) qui suivent les parties de l'énoncé. Seul le socle commun (L0) bloque tout le monde : une fois posé, les lots peuvent avancer en parallèle.

**Objectif :** simuler le dîner des philosophes en microservices Spring Boot, du cas naïf (aucun partage) jusqu'à un protocole distribué d'exclusion mutuelle par jetons, puis l'étendre à du calcul distribué (Master–Worker) et à un déploiement DevOps.

**Microservices visés :**

- `philosopher-service` : lancé N fois, une instance par philosophe. Il fait évoluer le philosophe dans le cycle penser → avoir faim → manger.
- `monitor-service` : reçoit les événements HUNGRY / EATING / DONE horodatés et affiche le tableau de bord.
- `supervisor-service` : gère l'état des fourchettes (parties 2 et 3.1–3.2 uniquement).
- ZooKeeper (partie 3.4) et Kafka (partie 6) : des briques d'infrastructure, pas du code à écrire.

**Ordre et dépendances :**

1. **L0 Socle commun** : à faire en premier, en 1 à 2 jours, par une seule personne.
2. **L1 Philosophes gâtés** : démarre dès que L0 est fusionné.
3. **L2 Superviseur naïf**, puis **L3 Verrou**, qui modifie le code de L2.
4. **L4 Protocole par jetons**, puis **L4b ZooKeeper**, qui sert de comparaison.
5. **L5 Master–Worker** : indépendant des fourchettes et faisable en parallèle de L2 à L4.
6. **L6 DevOps** : la CI démarre dès L0, et Docker/Kubernetes/Kafka arrivent une fois les services stables.
7. **Tests (partie 4) et rapport** : transverses, chaque lot livre ses propres tests et sa section de rapport.

## Organisation et conventions

Toute contribution passe par une branche et une Pull Request relue par un autre membre. `main` doit toujours compiler et passer les tests.

**Structure du dépôt** : un projet Maven multi-modules, un module par microservice.

```
ProjetJEE/
├── pom.xml                 (parent, packaging pom)
├── common/                 (DTO partagés : Event, EventType, ForkRequest…)
├── philosopher-service/
├── monitor-service/
├── supervisor-service/
├── graph-service/          (Master–Worker, ou rôle activé dans philosopher-service)
└── deploy/                 (docker-compose, manifests Kubernetes)
docs/                       (rapport, schémas, résultats de tests)
```

**Workflow Git :**

- Une branche par tâche : `feature/L1-monitor-dashboard`, `fix/L3-race-condition`…
- Une PR par tâche, avec au moins 1 relecteur. On fusionne seulement si la CI est verte.
- Une issue GitHub par tâche de ce document, assignée à son responsable. On suit l'avancement dans un GitHub Project (tableau Kanban).
- Messages de commit en français, à l'impératif : « Ajoute l'endpoint POST /events ».

**Contrats partagés, à figer dans L0 avant de coder** : ils permettent à chacun de travailler sans attendre les autres.

- Événement : `{ philosopherId, type: HUNGRY|EATING|DONE, clock, timestamp }` envoyé en `POST /events` au moniteur.
- Fourchettes : `POST /forks/{id}/acquire`, `POST /forks/{id}/release`, `GET /forks/{id}` sur le superviseur.
- Configuration d'un philosophe : `philosopher.id`, `philosopher.count`, `server.port`, `monitor.url`, `supervisor.url`, `peers` (liste des URL des autres philosophes, pour L4).
- Ports : moniteur 8080, superviseur 8090, philosophes 8081 + id.

**Conventions de code :** Java 21 et Spring Boot 4.2 (versions du dépôt), `RestClient` pour les appels HTTP, Lombok autorisé, tests JUnit 5 + Mockito, et des logs via SLF4J (jamais de `System.out`).

## Lots de travail

Chaque lot a un responsable unique, des tâches à cocher et un critère de fin vérifiable. Un lot est terminé quand son code, ses tests et sa section de rapport sont fusionnés.

### L0 — Socle commun

- [x] Transformer `ProjetJEE` en projet Maven multi-modules (pom parent + modules vides)
- [x] Créer le module `common` avec les DTO et enums partagés
- [x] Figer les contrats d'API (section précédente) dans `docs/api.md`
- [ ] Workflow GitHub Actions minimal : `./mvnw verify` à chaque PR (reporté en L6)
- [ ] Créer les issues et le tableau GitHub Project (optionnel, non demandé par l'énoncé)

**Fini quand :** `./mvnw verify` passe en CI et chaque module démarre une application vide.

### L1 — Philosophes gâtés (partie 1)

- [x] `monitor-service` : `POST /events` avec un stockage thread-safe (`ConcurrentHashMap`)
- [x] `monitor-service` : tableau de bord Thymeleaf (état courant de chaque philosophe + historique trié par horloge)
- [x] `philosopher-service` : boucle penser/faim/manger dans un thread dédié, durées aléatoires
- [x] Horloge logique locale (`AtomicLong`) incrémentée avant chaque événement
- [x] Client HTTP vers le moniteur, qui ne fait pas planter le philosophe si le moniteur est indisponible
- [x] Script de lancement de N philosophes (`ProjetJEE/run.sh`)
- [x] Tests : ordre HUNGRY → EATING → DONE et horloge croissante (Mockito), contrôleur du moniteur (`@WebMvcTest`)

**Fini quand :** 5 philosophes tournent et le tableau de bord montre plusieurs philosophes qui mangent en même temps.

### L2 — Superviseur naïf (partie 2)

Guide pas à pas : [`docs/guide-partie-2.md`](guide-partie-2.md). Contrat d'API déjà figé : [`docs/api.md`](api.md#supervisor-service).

- [ ] Étapes 1–3 : `supervisor-service` (`ForkTable` naïf + `ForkController`)
- [ ] Étape 4 : `SupervisorClient` côté philosophe
- [ ] Étape 5 : interface `Forks` (`NoForks` / `SupervisedForks`) branchée dans `Philosopher`, partie 1 toujours fonctionnelle
- [ ] Étape 6 : `./run.sh 5 supervised`
- [ ] Étape 7 : jeu de tests qui prouve les 5 failles (interblocage, double attribution, libération par un non-détenteur, aucun contrôle de cohérence, superviseur indisponible)
- [ ] Étape 8 : interblocage observé en vrai, avec capture
- [ ] Étape 9 : `docs/rapport/partie-2.md`

**Fini quand :** chaque faille listée est reproduite par un test, et la partie 1 fonctionne toujours.

### L3 — Section critique et verrou (partie 3.1–3.2)

- [ ] Endpoint de demande atomique des deux fourchettes Fᵢ et Fᵢ₊₁
- [ ] 3.1 sans verrou : test de concurrence (`ExecutorService` + `CountDownLatch`) qui montre une double attribution
- [ ] 3.2 avec verrou : `synchronized` ou `ReentrantLock` sur la vérification + réservation
- [ ] Comparer un verrou global et un verrou par fourchette (risque d'interblocage, ordre d'acquisition)
- [ ] Le même test de concurrence passe désormais 1000 fois de suite

**Fini quand :** le test échoue sans verrou et réussit avec.

### L4 — Protocole distribué par jetons (partie 3.3), le lot le plus lourd

- [ ] Conception écrite d'abord : règle d'attribution des 2 fourchettes, horloge de Lamport, file des demandes, règle de transfert de jeton (par exemple inspirée de Ricart–Agrawala ou de Suzuki–Kasami)
- [ ] Diffusion `POST /requests` à tous les pairs, avec id et horodatage
- [ ] Réception et mémorisation des demandes, priorité par (horloge, id)
- [ ] Transfert de jeton `POST /tokens/{forkId}` et section critique locale thread-safe
- [ ] Timeouts et retransmission des demandes perdues
- [ ] Preuve informelle : exclusion mutuelle, absence d'interblocage (ordre total), absence de famine (équité par horodatage)
- [ ] Traces d'exécution envoyées au moniteur et analysées

**Fini quand :** avec 5 philosophes ou plus en concurrence pendant 10 minutes, aucune fourchette n'est détenue par deux philosophes à la fois et chaque philosophe mange.

### L4b — ZooKeeper (partie 3.4)

- [ ] ZooKeeper via Docker, client Apache Curator
- [ ] Une fourchette = un `InterProcessMutex` ; acquisition dans un ordre global pour éviter l'interblocage
- [ ] Comparaison avec L4 : latence, nombre de messages, tolérance aux pannes, complexité du code

**Fini quand :** le profil ZooKeeper tourne avec les mêmes tests de concurrence que L4 et le tableau comparatif est rédigé.

### L5 — Master–Worker sur un graphe (partie 5)

- [ ] Générateur ou chargeur de grand graphe
- [ ] Partitionnement par nœuds (par exemple hash de l'id), chaque Worker reçoit ses nœuds et leurs listes d'adjacence
- [ ] Calcul du degré par les Workers, agrégation par le Master sans double comptage (chaque nœud a un seul propriétaire)
- [ ] Gestion d'un Worker en panne ou lent : timeout et réassignation, résultats idempotents par id de tâche
- [ ] Accessibilité s → t parallélisée (BFS par niveaux distribué entre Workers)
- [ ] Mesures de performance selon le nombre de Workers et la taille du graphe

**Fini quand :** les résultats sont identiques à un calcul séquentiel de référence, y compris quand un Worker est tué en cours de calcul.

### L6 — DevOps (partie 6)

- [ ] Un Dockerfile par service et un `docker-compose.yml` qui lance tout (N philosophes, moniteur, superviseur, ZooKeeper, Kafka)
- [ ] Kafka : envoi des événements vers le moniteur en asynchrone, en remplacement ou en complément du HTTP
- [ ] Manifests Kubernetes (Deployment / StatefulSet pour les philosophes, Service)
- [ ] CI/CD GitHub Actions : build, tests, image Docker
- [ ] Supervision : Actuator + health checks, logs centralisés

**Fini quand :** un nouveau clone démarre tout le système avec une seule commande documentée dans le README.

## Répartition et planning

Répartition proposée pour 5 membres (A à E) : chacun porte un lot principal et relit celui d'un autre. Remplacez les lettres par les prénoms ; si le groupe compte 4 personnes, A reprend aussi L6.

| Lot | Responsable | Relecteur / renfort | Semaines | Charge | Statut |
| --- | --- | --- | --- | --- | --- |
| L0 Socle commun | A | B | S1 | Faible | Terminé |
| L1 Philosophes gâtés | B | A | S1–S2 | Moyenne | Terminé |
| L2 Superviseur naïf | A | D | S2–S3 | Moyenne | À faire |
| L3 Section critique et verrou | A | D | S3–S4 | Moyenne | À faire |
| L4 Protocole par jetons | C | D | S2–S6 | Forte | À faire |
| L4b ZooKeeper | D | C | S5–S6 | Moyenne | À faire |
| L5 Master–Worker sur graphe | E | B | S2–S5 | Forte | À faire |
| L6 DevOps (CI en S1, reste ensuite) | B | E | S1, S5–S7 | Moyenne | À faire |
| Partie 4 tests et rapport final | D (coordination), tous | Tous | S6–S8 | Moyenne | À faire |

```mermaid
gantt
    title Planning des lots (semaines relatives S1 à S8)
    dateFormat X
    axisFormat S%s
    section Socle
    L0 Socle commun (A)            :0, 1
    section Fourchettes
    L1 Philosophes gâtés (B)       :0, 2
    L2 Superviseur naïf (A)        :1, 3
    L3 Section critique (A)        :2, 4
    L4 Protocole par jetons (C)    :crit, 1, 6
    L4b ZooKeeper (D)              :4, 6
    section Graphe
    L5 Master–Worker (E)           :1, 5
    section DevOps et livrables
    L6 CI (B)                      :0, 1
    L6 Déploiement (B)             :4, 7
    Tests partie 4 et rapport (tous) :5, 8
```

L4 est le lot le plus long : tout retard s'y répercute sur L4b et sur la campagne de tests finale.

**Pourquoi ce découpage :**

- L2 et L3 vont à la même personne parce que L3 modifie directement le code de L2.
- L4 est le cœur du projet : C y est à plein temps, et D l'épaule pour la conception puis enchaîne sur ZooKeeper, qui doit être comparé à L4.
- L5 ne dépend que du socle et des communications HTTP, donc E peut avancer en totale autonomie.
- D coordonne la partie 4 (stratégie de tests, tests de concurrence et de résilience communs), mais chaque responsable écrit les tests de son lot.

**Jalons :**

1. **Fin S1** : socle fusionné, CI verte, contrats d'API figés.
2. **Fin S2** : démo de la partie 1 (tableau de bord avec 5 philosophes).
3. **Fin S4** : parties 2 et 3.1–3.2 terminées, failles documentées.
4. **Fin S6** : protocole par jetons et ZooKeeper fonctionnels, Master–Worker terminé.
5. **Fin S7** : déploiement Docker/Kubernetes/Kafka, campagne de tests de la partie 4.
6. **S8** : rapport final, README, répétition de la soutenance.

Question ouverte : la date de rendu n'est pas connue, et les semaines S1 à S8 sont à recaler dessus.

## Livrables transverses et vigilance

Les trois livrables attendus (code, rapport, tests) se construisent au fil des lots, pas à la fin.

**Tests (partie 4) : qui fait quoi**

| Type de test | Outils | Porté par |
| --- | --- | --- |
| Unitaires | JUnit 5, Mockito | Chaque responsable de lot |
| Intégration multi-services | `@SpringBootTest`, `MockRestServiceServer`, Testcontainers | D, avec C pour L4 |
| Concurrence | `ExecutorService`, `CountDownLatch`, répétitions | A (L3) et C (L4) |
| Résilience (délais, pannes) | Resilience4j, WireMock ou arrêt de conteneurs | D |
| Analyse : testé vs vérification formelle | Section du rapport | D |

**Rapport technique :** un fichier Markdown par lot dans `docs/rapport/`, assemblé en S8. Chaque section suit le même plan : architecture, protocole, choix d'implémentation, difficultés et solutions, résultats de tests.

**README :** prérequis, commande unique de lancement, ports et URL du tableau de bord. Il est mis à jour par chaque PR qui change la manière de lancer le projet.

**Points de vigilance :**

- Ne pas bloquer le démarrage de Spring avec la boucle infinie du philosophe : elle doit tourner dans un thread dédié.
- Tout état partagé doit être thread-safe, car un serveur web traite les requêtes en parallèle. C'est l'objet même de la partie 3.
- Pour L4, concevoir et valider le protocole sur papier avant de coder : c'est le lot qui déborde le plus facilement.
- Les failles de L2 sont un résultat attendu, il ne faut pas les corriger dans L2 : on les documente, puis on les corrige dans L3.
- L'énoncé demande que chacun sache expliquer et défendre le code. Les relectures croisées de PR servent aussi à ça : tout le monde doit comprendre L4, pas seulement C.
